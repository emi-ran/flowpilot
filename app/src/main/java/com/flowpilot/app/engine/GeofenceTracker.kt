package com.flowpilot.app.engine

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.util.Log
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.data.model.Automation
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingClient
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Wraps Google Play Services GeofencingClient to register, synchronize, and tear down system geofences.
 *
 * Uses hardware-backed system geofencing with PendingIntent delivery for zero-battery idle drain.
 * Tracks registrations only for the current process. System geofences can disappear after reboot or
 * app update, so each new engine process registers the current desired set again.
 */
class GeofenceTracker(
    private val context: Context,
    private val repository: AutomationRepository = AutomationRepository(context),
    private val clientProvider: () -> GeofencingClient = { LocationServices.getGeofencingClient(context) },
    val retryPolicy: GeofenceRetryPolicy = GeofenceRetryPolicy(),
) {
    companion object {
        private const val TAG = "GeofenceTracker"
        const val GEOFENCE_PENDING_INTENT_REQUEST_CODE = 4001
        private const val MAX_EVENT_AGE_MS = 2 * 60 * 60 * 1000L // 2 hours
    }

    private val geofencingClient: GeofencingClient by lazy { clientProvider() }
    // Google Play Services registrations can disappear after reboot, app update, or data restore.
    // Process-local state forces each new engine process to reconcile desired fences with the OS.
    private val registeredRules = ConcurrentHashMap<String, Automation>()

    private val isUpdating = AtomicBoolean(false)
    private var systemRegistrationsReconciled = false
    private val removeLateRegistrations = AtomicBoolean(false)

    private val geofencePendingIntent: PendingIntent by lazy {
        val intent = Intent(context, GeofenceBroadcastReceiver::class.java).apply {
            action = GeofenceBroadcastReceiver.ACTION_GEOFENCE_TRANSITION
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        PendingIntent.getBroadcast(context, GEOFENCE_PENDING_INTENT_REQUEST_CODE, intent, flags)
    }

    /**
     * Reconciles registered system geofences against desired rules list.
     * Prevents race condition between asynchronous removal and re-addition of modified rules.
     * When a rule is modified, its ID is removed first; only after removal succeeds is the new fence registered.
     * Purely new IDs are registered independently.
     * If an update is already in progress, subsequent poll cycles skip to prevent state drift.
     */
    @Synchronized
    fun updateListeningPolicy(rules: List<Automation>) {
        removeLateRegistrations.set(false)
        if (isUpdating.get()) {
            return
        }
        // Revision-scoped IDs from a previous process are not in registeredRules. Remove the
        // PendingIntent's complete registration set once before rebuilding current demand.
        if (!systemRegistrationsReconciled) {
            isUpdating.set(true)
            try {
                geofencingClient.removeGeofences(geofencePendingIntent)
                    .addOnSuccessListener {
                        registeredRules.clear()
                        systemRegistrationsReconciled = true
                        isUpdating.set(false)
                    }
                    .addOnFailureListener { e ->
                        val errorCode = GeofenceDiagnosticErrorCode.fromThrowable(e, unregisterOperation = true)
                        Log.w(TAG, "Failed to reconcile surviving geofences (${errorCode.name})")
                        isUpdating.set(false)
                    }
            } catch (e: Exception) {
                val errorCode = GeofenceDiagnosticErrorCode.fromThrowable(e, unregisterOperation = true)
                Log.w(TAG, "Failed to reconcile surviving geofences (${errorCode.name})")
                isUpdating.set(false)
            }
            return
        }

        val diff = calculateGeofenceDiff(registeredRules, rules)
        if (diff.toRemoveIds.isEmpty() && diff.toAdd.isEmpty()) {
            return
        }

        val prereqs = evaluatePrerequisites()
        val desiredOrPrereqsChanged = retryPolicy.updateDesiredState(rules, prereqs)

        val toRemoveIds = diff.toRemoveIds
        val (toReAdd, purelyNew) = diff.toAdd.partition { it.id in toRemoveIds }

        // Clean up retry records for purely removed rules (deleted or disabled, not in toReAdd)
        val purelyRemovedIds = toRemoveIds.filter { id -> toReAdd.none { it.id == id } }
        if (purelyRemovedIds.isNotEmpty()) {
            retryPolicy.clearRules(purelyRemovedIds)
        }

        val shouldAttemptReAdd = toReAdd.isNotEmpty() && (desiredOrPrereqsChanged || retryPolicy.shouldAttemptRegistration(toReAdd, prereqs))
        val shouldAttemptNew = purelyNew.isNotEmpty() && (desiredOrPrereqsChanged || retryPolicy.shouldAttemptRegistration(purelyNew, prereqs))

        val hasPurelyRemoved = purelyRemovedIds.isNotEmpty()
        val willRemove = hasPurelyRemoved || (toRemoveIds.isNotEmpty() && shouldAttemptReAdd)
        val willAttemptDirectNew = shouldAttemptNew

        val totalOps = (if (willRemove) 1 else 0) + (if (willAttemptDirectNew) 1 else 0)
        if (totalOps == 0) {
            return
        }

        if (!isUpdating.compareAndSet(false, true)) {
            return
        }

        val activeOps = AtomicInteger(totalOps)
        val onOpFinished = {
            if (activeOps.decrementAndGet() <= 0) {
                isUpdating.set(false)
            }
        }

        // 1. Process removals first (modified rules + deleted/disabled rules)
        if (willRemove) {
            try {
                geofencingClient.removeGeofences(toRemoveIds)
                    .addOnSuccessListener {
                        Log.i(TAG, "Unregistered ${toRemoveIds.size} geofence(s)")
                        toRemoveIds.forEach { registeredRules.remove(it) }
                        recordUnregistration(toRemoveIds)

                        // Only re-add modified rules if remove succeeded AND retry policy allows
                        if (toReAdd.isNotEmpty() && shouldAttemptReAdd) {
                            checkPrerequisitesAndRegister(toReAdd, onComplete = onOpFinished)
                        } else {
                            onOpFinished()
                        }
                    }
                    .addOnFailureListener { e ->
                        val errorCode = GeofenceDiagnosticErrorCode.fromThrowable(e, unregisterOperation = true)
                        Log.w(TAG, "Failed to unregister geofences (${errorCode.name})")
                        if (toReAdd.isNotEmpty()) {
                            retryPolicy.recordFailure(toReAdd.map { it.id }, toReAdd, errorCode.message)
                        }
                        recordRegistrationFailure(toRemoveIds, errorCode)
                        // Remove failed: do NOT add toReAdd rules to avoid ID collision and state drift!
                        onOpFinished()
                    }
            } catch (e: SecurityException) {
                val errorCode = GeofenceDiagnosticErrorCode.UNREGISTER_SECURITY_ERROR
                Log.w(TAG, "SecurityException while removing geofences (${errorCode.name})")
                if (toReAdd.isNotEmpty()) {
                    retryPolicy.recordFailure(toReAdd.map { it.id }, toReAdd, errorCode.message)
                }
                recordRegistrationFailure(toRemoveIds, errorCode)
                onOpFinished()
            } catch (e: Exception) {
                val errorCode = GeofenceDiagnosticErrorCode.fromThrowable(e, unregisterOperation = true)
                Log.e(TAG, "Unexpected error removing geofences (${errorCode.name})")
                if (toReAdd.isNotEmpty()) {
                    retryPolicy.recordFailure(toReAdd.map { it.id }, toReAdd, errorCode.message)
                }
                recordRegistrationFailure(toRemoveIds, errorCode)
                onOpFinished()
            }
        }

        // 2. Purely new IDs can be registered immediately
        if (willAttemptDirectNew) {
            checkPrerequisitesAndRegister(purelyNew, onComplete = onOpFinished)
        }
    }

    fun evaluatePrerequisites(): GeofencePrerequisitesResult {
        val hasFine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasBackground = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        } else true
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val isLocEnabled = if (lm == null) false else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                lm.isLocationEnabled
            } else {
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            }
        }

        return evaluateGeofencePrerequisites(
            hasFineLocation = hasFine,
            hasCoarseLocation = hasCoarse,
            hasBackgroundLocation = hasBackground,
            isLocationEnabled = isLocEnabled,
        )
    }

    private fun checkPrerequisitesAndRegister(
        rulesToAdd: List<Automation>,
        onComplete: () -> Unit,
    ) {
        if (rulesToAdd.isEmpty()) {
            onComplete()
            return
        }

        val prereqResult = evaluatePrerequisites()

        when (prereqResult) {
            is GeofencePrerequisitesResult.Ready -> {
                Log.i(TAG, "Geofence prerequisites verified (fine=${prereqResult.isFine}). Registering ${rulesToAdd.size} rule(s)...")
                registerGeofences(rulesToAdd, onComplete)
            }
            is GeofencePrerequisitesResult.MissingLocationPermission -> {
                val errorCode = GeofenceDiagnosticErrorCode.MISSING_LOCATION_PERMISSION
                Log.w(TAG, "Cannot register geofences: ${errorCode.message}")
                retryPolicy.recordFailure(rulesToAdd.map { it.id }, rulesToAdd, errorCode.message)
                recordRegistrationFailure(rulesToAdd.map { it.id }, errorCode)
                onComplete()
            }
            is GeofencePrerequisitesResult.MissingBackgroundLocation -> {
                val errorCode = GeofenceDiagnosticErrorCode.MISSING_BACKGROUND_LOCATION
                Log.w(TAG, "Cannot register geofences: ${errorCode.message}")
                retryPolicy.recordFailure(rulesToAdd.map { it.id }, rulesToAdd, errorCode.message)
                recordRegistrationFailure(rulesToAdd.map { it.id }, errorCode)
                onComplete()
            }
            is GeofencePrerequisitesResult.LocationServicesDisabled -> {
                val errorCode = GeofenceDiagnosticErrorCode.LOCATION_SERVICES_DISABLED
                Log.w(TAG, "Cannot register geofences: ${errorCode.message}")
                retryPolicy.recordFailure(rulesToAdd.map { it.id }, rulesToAdd, errorCode.message)
                recordRegistrationFailure(rulesToAdd.map { it.id }, errorCode)
                onComplete()
            }
        }
    }

    private fun registerGeofences(
        rulesToAdd: List<Automation>,
        onComplete: () -> Unit,
    ) {
        val geofenceList = rulesToAdd.map { rule ->
            Geofence.Builder()
                .setRequestId(rule.id)
                .setCircularRegion(
                    rule.geofenceLatitude,
                    rule.geofenceLongitude,
                    rule.geofenceRadiusMeters.toFloat(),
                )
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
                .setNotificationResponsiveness(5_000)
                .build()
        }

        val request = GeofencingRequest.Builder()
            .setInitialTrigger(0)
            .addGeofences(geofenceList)
            .build()

        try {
            geofencingClient.addGeofences(request, geofencePendingIntent)
                .addOnSuccessListener {
                    if (removeLateRegistrations.get()) {
                        geofencingClient.removeGeofences(rulesToAdd.map { it.id })
                        onComplete()
                        return@addOnSuccessListener
                    }
                    Log.i(TAG, "Successfully registered ${rulesToAdd.size} geofence(s) with system")
                    rulesToAdd.forEach { registeredRules[it.id] = it }
                    retryPolicy.recordSuccess(rulesToAdd.map { it.id })
                    recordRegistration(rulesToAdd.map { it.id })
                    onComplete()
                }
                .addOnFailureListener { e ->
                    val errorCode = GeofenceDiagnosticErrorCode.fromThrowable(e)
                    Log.e(TAG, "Failed to register geofences with Google Play Services (${errorCode.name})")
                    retryPolicy.recordFailure(rulesToAdd.map { it.id }, rulesToAdd, errorCode.message)
                    recordRegistrationFailure(rulesToAdd.map { it.id }, errorCode)
                    onComplete()
                }
        } catch (e: SecurityException) {
            val errorCode = GeofenceDiagnosticErrorCode.REGISTRATION_SECURITY_ERROR
            Log.e(TAG, "SecurityException registering geofences (${errorCode.name})")
            retryPolicy.recordFailure(rulesToAdd.map { it.id }, rulesToAdd, errorCode.message)
            recordRegistrationFailure(rulesToAdd.map { it.id }, errorCode)
            onComplete()
        } catch (e: Exception) {
            val errorCode = GeofenceDiagnosticErrorCode.fromThrowable(e)
            Log.e(TAG, "Unexpected error registering geofences (${errorCode.name})")
            retryPolicy.recordFailure(rulesToAdd.map { it.id }, rulesToAdd, errorCode.message)
            recordRegistrationFailure(rulesToAdd.map { it.id }, errorCode)
            onComplete()
        }
    }

    /**
     * Drains pending geofence transitions from the persistent queue in AutomationRepository.
     * Discards any transitions older than MAX_EVENT_AGE_MS.
     */
    suspend fun drainTransitions(): List<GeofenceTransition> {
        val drained = repository.drainGeofenceEvents()
        if (drained.isEmpty()) return emptyList()
        val now = System.currentTimeMillis()
        val (fresh, stale) = drained.partition { now - it.timestamp <= MAX_EVENT_AGE_MS }
        if (stale.isNotEmpty()) {
            Log.w(TAG, "Discarded ${stale.size} stale geofence transition(s)")
        }
        return fresh
    }

    /**
     * Stops the geofence tracker.
     * If removeSystemGeofences is false (e.g. temporary service recreation or lifecycle restart while engine
     * is still enabled), hardware-backed geofences remain active in Google Play Services so incoming transitions
     * continue waking up the engine via GeofenceBroadcastReceiver.
     * If removeSystemGeofences is true (engine disabled by user), all geofences are unregistered from the OS.
     */
    @Synchronized
    fun stop(removeSystemGeofences: Boolean = false) {
        if (!removeSystemGeofences) {
            Log.d(TAG, "GeofenceTracker stopped while engine remains enabled; retaining system geofences")
            return
        }
        retryPolicy.reset()
        removeLateRegistrations.set(true)
        val allIds = registeredRules.keys.toList()
        try {
            geofencingClient.removeGeofences(geofencePendingIntent)
                .addOnSuccessListener {
                    Log.i(TAG, "Removed all ${allIds.size} geofence(s) on stop (engine disabled)")
                    recordUnregistration(allIds)
                }
                .addOnFailureListener { e ->
                    val errorCode = GeofenceDiagnosticErrorCode.fromThrowable(e, unregisterOperation = true)
                    Log.w(TAG, "Failed to remove geofences on stop (${errorCode.name})")
                    recordRegistrationFailure(allIds, errorCode)
                }
        } catch (e: Exception) {
            val errorCode = GeofenceDiagnosticErrorCode.fromThrowable(e, unregisterOperation = true)
            Log.w(TAG, "Failed to remove geofences on stop (${errorCode.name})")
            recordRegistrationFailure(allIds, errorCode)
        }
        registeredRules.clear()
    }

    fun getRegisteredRules(): Map<String, Automation> = registeredRules.toMap()

    private fun recordRegistration(automationIds: List<String>) {
        CoroutineScope(Dispatchers.IO).launch { repository.recordGeofenceRegistration(automationIds) }
    }

    private fun recordUnregistration(automationIds: List<String>) {
        CoroutineScope(Dispatchers.IO).launch { repository.recordGeofenceUnregistration(automationIds) }
    }

    private fun recordRegistrationFailure(automationIds: List<String>, errorCode: GeofenceDiagnosticErrorCode) {
        CoroutineScope(Dispatchers.IO).launch { repository.recordGeofenceRegistrationFailure(automationIds, errorCode) }
    }
}
