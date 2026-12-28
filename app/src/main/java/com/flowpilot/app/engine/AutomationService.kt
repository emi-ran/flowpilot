package com.flowpilot.app.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.flowpilot.app.MainActivity
import com.flowpilot.app.R
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.ui.util.selectedLocaleContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Holds the automation engine in a foreground "special use" service so it survives
 * normal lifecycle changes and can keep polling the foreground app. The ongoing
 * notification explains why the service is running (required on Android 14+).
 */
class AutomationService : Service() {

    private val lifecycleScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lifecycleLock = Mutex()
    @Volatile
    private var engine: AutomationEngine? = null

    internal fun isEngineRunning(): Boolean = engine?.running == true

    internal fun notifyScheduleAlarm() {
        engine?.notifyScheduleAlarm()
    }

    override fun onCreate() {
        super.onCreate()
        activeService = this
        loadFailure(this)
        createChannel()
        if (!startForegroundCompat()) {
            stopSelf()
            return
        }
        lifecycleScope.launch {
            AutomationRepository(applicationContext).appLanguage
                .drop(1)
                .collect {
                    refreshNotificationLocale(this@AutomationService)
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!startForegroundCompat()) {
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        // (Re)start the engine if it died.
        lifecycleScope.launch {
            try {
                lifecycleLock.withLock {
                    if (!AutomationRepository(applicationContext).isEngineEnabled.first()) {
                        engine?.stop()
                        stopSelfResult(startId)
                        return@withLock
                    }
                    ensureEngineRunning()
                    com.flowpilot.app.widget.FlowPilotWidgetProvider.updateAllWidgets(this@AutomationService)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                engine?.stop()
                reportStartupFailure(this@AutomationService)
                Log.e("AutomationService", "Engine reconciliation failed (${e.javaClass.simpleName})")
                stopSelfResult(startId)
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Ensure service and engine remain active even if the task/activity is swiped away from Recents
        if (!startForegroundCompat()) {
            stopSelf()
            return
        }
        // onStartCommand owns persisted-enabled reconciliation; never restart from stale task callback.
    }

    override fun onDestroy() {
        lifecycleScope.cancel()
        engine?.stop()
        engine = null
        if (activeService === this) {
            activeService = null
            mutableRunning.value = false
        }
        com.flowpilot.app.widget.FlowPilotWidgetProvider.updateAllWidgets(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureEngineRunning() {
        val current = engine ?: AutomationEngine(
            this,
            onRunningChanged = { running ->
                if (activeService === this) {
                    mutableRunning.value = running
                    if (running) clearFailure(this)
                    com.flowpilot.app.widget.FlowPilotWidgetProvider.updateAllWidgets(this)
                }
            },
            onFailure = { if (activeService === this) reportStartupFailure(this) },
            onPollFailure = { pollName, errorClass ->
                if (activeService === this) reportPollFailure(this, pollName, errorClass)
            },
            onPollRecovered = { pollName ->
                if (activeService === this) clearPollFailure(this, pollName)
            },
        ).also { engine = it }
        current.start()
    }

    private fun createChannel() {
        val localeContext = selectedLocaleContext()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            localeContext.getString(R.string.notif_channel_engine),
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            description = localeContext.getString(R.string.notif_channel_engine_desc)
            setShowBadge(false)
            setSound(null, AudioAttributes.Builder().build())
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        nm.createNotificationChannel(channel)
        ensureFailureChannel(this)
    }

    private fun startForegroundCompat(): Boolean {
        try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val hasBackgroundLocationPerm = checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
                val hasFineLocationPerm = checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
                val hasCoarseLocationPerm = checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
                val types = foregroundServiceTypes(
                    hasBackgroundLocation = hasBackgroundLocationPerm,
                    hasFineLocation = hasFineLocationPerm,
                    hasCoarseLocation = hasCoarseLocationPerm,
                )
                startForeground(NOTIF_ID, notification, types)
            } else {
                startForeground(NOTIF_ID, notification)
            }
            return true
        } catch (_: Throwable) {
            reportStartupFailure(this)
            Log.e("AutomationService", "startForegroundCompat failed")
            return false
        }
    }

    private fun buildNotification(): Notification {
        val localeContext = selectedLocaleContext()
        val openIntent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle(localeContext.getString(R.string.notif_engine_title))
            .setContentText(localeContext.getString(R.string.notif_engine_text))
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pi)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .build()
    }

    sealed interface EngineFailure {
        data object Startup : EngineFailure
        data class Poll(val pollName: String, val errorClass: String) : EngineFailure
    }

    internal enum class ScheduleAlarmOutcome {
        DISABLED,
        NOTIFIED_RUNNING,
        STARTED_SERVICE,
        SERVICE_START_BLOCKED,
    }

    companion object {
        private val controlMutex = Mutex()
        private val eventExecutionAuthorization = EventExecutionAuthorization()
        @Volatile
        private var activeService: AutomationService? = null
        private val mutableRunning = MutableStateFlow(false)
        val running = mutableRunning.asStateFlow()
        private val mutableFailure = MutableStateFlow(false)
        val failure = mutableFailure.asStateFlow()
        private val mutableFailureState = MutableStateFlow<EngineFailure?>(null)
        val failureState = mutableFailureState.asStateFlow()

        internal fun foregroundServiceTypes(
            hasBackgroundLocation: Boolean,
            hasFineLocation: Boolean,
            hasCoarseLocation: Boolean,
        ): Int = if (hasBackgroundLocation && (hasFineLocation || hasCoarseLocation)) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        }

        internal fun parseStoredFailure(raw: String?): EngineFailure? {
            if (raw.isNullOrBlank()) return null
            val match = Regex("""^poll failed:\s*([^\s(]+)\s*\(([^)]+)\)$""").matchEntire(raw.trim())
            return if (match != null) EngineFailure.Poll(match.groupValues[1], match.groupValues[2])
            else EngineFailure.Startup
        }

        @Synchronized
        fun loadFailure(context: Context) {
            val state = parseStoredFailure(
                context.getSharedPreferences(STATUS_PREFS, Context.MODE_PRIVATE).getString(STARTUP_FAILURE_KEY, null),
            )
            mutableFailureState.value = state
            mutableFailure.value = state != null
        }

        @Synchronized
        private fun clearFailure(context: Context) {
            context.getSharedPreferences(STATUS_PREFS, Context.MODE_PRIVATE)
                .edit().remove(STARTUP_FAILURE_KEY).apply()
            mutableFailureState.value = null
            mutableFailure.value = false
        }

        @Synchronized
        fun clearPollFailure(context: Context, pollName: String) {
            val current = mutableFailureState.value ?: parseStoredFailure(
                context.getSharedPreferences(STATUS_PREFS, Context.MODE_PRIVATE).getString(STARTUP_FAILURE_KEY, null),
            )
            if (current is EngineFailure.Poll && current.pollName == pollName) {
                clearFailure(context)
                try {
                    (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
                        ?.cancel(FAILURE_NOTIF_ID)
                } catch (_: Exception) {
                    Log.w("AutomationService", "Failure notification cancellation unavailable")
                }
                com.flowpilot.app.widget.FlowPilotWidgetProvider.updateAllWidgets(context)
            }
        }

        suspend fun setEnabled(context: Context, enabled: Boolean) = control(context) {
            setEngineEnabled(enabled)
            enabled
        }

        suspend fun toggleEnabled(context: Context) = control(context) { toggleEngineEnabled() }

        suspend fun reconcileEnabled(context: Context) = control(context) { isEngineEnabled.first() }

        /**
         * Starts the service only when enabled and not already running; avoids unnecessary background
         * startForegroundService calls from system broadcasts such as TIME_SET.
         */
        internal suspend fun reconcileEnabledIfStopped(context: Context): Boolean = controlMutex.withLock {
            withContext(NonCancellable) {
                val enabled = AutomationRepository(context.applicationContext).isEngineEnabled.first()
                if (!enabled) {
                    eventExecutionAuthorization.invalidate()
                    clearTransientEventState()
                    ScheduleAlarmScheduler.cancel(context)
                    stop(context)
                    clearFailure(context)
                    return@withContext true
                }
                val live = activeService
                if (live != null && live.isEngineRunning()) true else start(context)
            }
        }

        /**
         * Serializes schedule-alarm handoff with engine disable. If the service is already running,
         * wakes the engine loop directly without calling startForegroundService from the background.
         */
        internal suspend fun handleScheduleAlarm(
            context: Context,
            scheduledAtMs: Long,
            wakeLock: ScheduleWakeLock? = null,
        ): ScheduleAlarmOutcome = controlMutex.withLock {
            withContext(NonCancellable) {
                val enabled = AutomationRepository(context.applicationContext).isEngineEnabled.first()
                if (!enabled) {
                    ScheduleAlarmHandoff.clear()
                    ScheduleAlarmScheduler.cancel(context)
                    return@withContext ScheduleAlarmOutcome.DISABLED
                }
                ScheduleAlarmHandoff.record(scheduledAtMs, wakeLock)
                val live = activeService
                if (live != null && live.isEngineRunning()) {
                    live.notifyScheduleAlarm()
                    ScheduleAlarmOutcome.NOTIFIED_RUNNING
                } else if (start(context)) {
                    ScheduleAlarmOutcome.STARTED_SERVICE
                } else {
                    ScheduleAlarmOutcome.SERVICE_START_BLOCKED
                }
            }
        }

        /** Authorizes a just-drained transient event batch against current persisted engine state. */
        internal suspend fun authorizeEventExecution(context: Context): EventExecutionAuthorization.Token? = controlMutex.withLock {
            eventExecutionAuthorization.authorize(
                AutomationRepository(context.applicationContext).isEngineEnabled.first(),
            )
        }

        /**
         * Serializes each sensitive event action with disabling. The action begins while this lock is held,
         * so disable cannot complete between authorization and dispatch. The action may suspend; the lock
         * intentionally stays held until it finishes, matching the previous synchronous contract.
         */
        internal suspend fun <T> executeIfEventAuthorized(
            authorization: EventExecutionAuthorization.Token,
            execute: suspend () -> T,
        ): T? = controlMutex.withLock {
            if (eventExecutionAuthorization.isAuthorized(authorization)) execute() else null
        }

        /** Serializes event intake with enabled-state changes, preventing disabled-state queue replay. */
        suspend fun enqueueSmsIfEngineEnabled(
            context: Context,
            sender: String,
            body: String,
            timestamp: Long,
        ): Boolean = enqueueIfEngineEnabled(context) {
            val demand = TriggerListenerDemand.from(AutomationRepository(context.applicationContext).automations.first())
            demand.needs(com.flowpilot.app.data.model.TriggerEvent.SMS_RECEIVED) &&
                SmsEventTracker.enqueueIfEnabled(true, sender, body, timestamp)
        }

        /** Serializes event intake with enabled-state changes, preventing disabled-state queue replay. */
        suspend fun enqueueNotificationIfEngineEnabled(
            context: Context,
            event: TransientNotificationEvent,
        ): Boolean = enqueueIfEngineEnabled(context) {
            val demand = TriggerListenerDemand.from(AutomationRepository(context.applicationContext).automations.first())
            demand.needs(com.flowpilot.app.data.model.TriggerEvent.NOTIFICATION_RECEIVED) &&
                FlowPilotNotificationListener.enqueueIfEnabled(true, event)
        }

        private suspend fun enqueueIfEngineEnabled(
            context: Context,
            enqueue: suspend () -> Boolean,
        ): Boolean = controlMutex.withLock {
            if (!AutomationRepository(context.applicationContext).isEngineEnabled.first()) return@withLock false
            enqueue()
        }

        // Never acquire this lock from engineLifetime: controls only enqueue Android commands.
        private suspend fun control(
            context: Context,
            preference: suspend AutomationRepository.() -> Boolean,
        ): Boolean = controlMutex.withLock {
            withContext(NonCancellable) {
                try {
                    val enabled = AutomationRepository(context.applicationContext).preference()
                    if (enabled) start(context) else {
                        eventExecutionAuthorization.invalidate()
                        clearTransientEventState()
                        ScheduleAlarmScheduler.cancel(context)
                        stop(context)
                        clearFailure(context)
                        com.flowpilot.app.widget.FlowPilotWidgetProvider.updateAllWidgets(context)
                        true
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    reportStartupFailure(context)
                    false
                }
            }
        }

        // Channel settings are immutable after creation. New ID upgrades older loud channel.
        private const val CHANNEL_ID = "engine_silent_v2"
        private const val FAILURE_CHANNEL_ID = "engine_startup_failure"
        private const val NOTIF_ID = 1001
        private const val FAILURE_NOTIF_ID = 1002
        private const val STATUS_PREFS = "automation_service_status"
        private const val STARTUP_FAILURE_KEY = "startup_failure"

        private fun ensureFailureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val localeContext = context.selectedLocaleContext()
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                manager.createNotificationChannel(
                    NotificationChannel(
                        FAILURE_CHANNEL_ID,
                        localeContext.getString(R.string.notif_channel_engine_failure),
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ).apply {
                        description = localeContext.getString(R.string.notif_channel_engine_failure_desc)
                    },
                )
            }
        }

        @Synchronized
        fun reportPollFailure(context: Context, pollName: String, errorClass: String) {
            mutableFailureState.value = EngineFailure.Poll(pollName, errorClass)
            mutableFailure.value = true
            try {
                context.getSharedPreferences(STATUS_PREFS, Context.MODE_PRIVATE)
                    .edit().putString(STARTUP_FAILURE_KEY, "poll failed: $pollName ($errorClass)").apply()
            } catch (_: Exception) {
                Log.w("AutomationService", "Failure status persistence unavailable")
            }
            com.flowpilot.app.widget.FlowPilotWidgetProvider.updateAllWidgets(context)
            try {
                ensureFailureChannel(context)
                val localeContext = context.selectedLocaleContext()
                val openIntent = Intent(context, MainActivity::class.java)
                val pendingIntent = PendingIntent.getActivity(
                    context, 1, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Notification.Builder(context, FAILURE_CHANNEL_ID)
                } else {
                    @Suppress("DEPRECATION")
                    Notification.Builder(context)
                }
                val notification = builder
                    .setContentTitle(localeContext.getString(R.string.notif_engine_poll_failure_title))
                    .setContentText(localeContext.getString(R.string.notif_engine_poll_failure_text, pollName, errorClass))
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_ERROR)
                    .build()
                (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
                    ?.notify(FAILURE_NOTIF_ID, notification)
            } catch (_: Exception) {
                Log.w("AutomationService", "Failure notification unavailable")
            }
        }

        @Synchronized
        fun reportStartupFailure(context: Context) {
            mutableFailureState.value = EngineFailure.Startup
            mutableFailure.value = true
            try {
                context.getSharedPreferences(STATUS_PREFS, Context.MODE_PRIVATE)
                    .edit().putString(STARTUP_FAILURE_KEY, "startup failed").apply()
            } catch (_: Exception) {
                Log.w("AutomationService", "Failure status persistence unavailable")
            }
            com.flowpilot.app.widget.FlowPilotWidgetProvider.updateAllWidgets(context)
            try {
                ensureFailureChannel(context)
                val localeContext = context.selectedLocaleContext()
                val openIntent = Intent(context, MainActivity::class.java)
                val pendingIntent = PendingIntent.getActivity(
                    context, 1, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Notification.Builder(context, FAILURE_CHANNEL_ID)
                } else {
                    @Suppress("DEPRECATION")
                    Notification.Builder(context)
                }
                val notification = builder
                    .setContentTitle(localeContext.getString(R.string.notif_engine_failure_title))
                    .setContentText(localeContext.getString(R.string.notif_engine_failure_text))
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_ERROR)
                    .build()
                (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
                    ?.notify(FAILURE_NOTIF_ID, notification)
            } catch (_: Exception) {
                Log.w("AutomationService", "Failure notification unavailable")
            }
        }

        fun refreshNotificationLocale(context: Context) {
            val service = activeService
            if (service != null) {
                service.createChannel()
                ensureFailureChannel(context)
                try {
                    val nm = service.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(NOTIF_ID, service.buildNotification())
                } catch (e: Exception) {
                    Log.w("AutomationService", "Failed to update foreground notification on locale switch", e)
                }
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val localeContext = context.selectedLocaleContext()
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        localeContext.getString(R.string.notif_channel_engine),
                        NotificationManager.IMPORTANCE_MIN,
                    ).apply {
                        description = localeContext.getString(R.string.notif_channel_engine_desc)
                        setShowBadge(false)
                        setSound(null, AudioAttributes.Builder().build())
                        enableVibration(false)
                        lockscreenVisibility = Notification.VISIBILITY_SECRET
                    }
                    nm?.createNotificationChannel(channel)
                }
                ensureFailureChannel(context)
            }

            val state = mutableFailureState.value ?: parseStoredFailure(
                context.getSharedPreferences(STATUS_PREFS, Context.MODE_PRIVATE).getString(STARTUP_FAILURE_KEY, null),
            )
            when (state) {
                is EngineFailure.Poll -> reportPollFailure(context, state.pollName, state.errorClass)
                is EngineFailure.Startup -> reportStartupFailure(context)
                null -> Unit
            }

            com.flowpilot.app.widget.FlowPilotWidgetProvider.updateAllWidgets(context)
        }

        private fun start(context: Context): Boolean {
            return try {
                val intent = Intent(context, AutomationService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (_: Throwable) {
                reportStartupFailure(context)
                Log.e("AutomationService", "Failed to start AutomationService")
                false
            }
        }

        private fun stop(context: Context) {
            context.stopService(Intent(context, AutomationService::class.java))
        }

        private fun clearTransientEventState() {
            SmsEventTracker.clear()
            FlowPilotNotificationListener.clearTransientState()
            ScheduleAlarmHandoff.clear()
        }
    }
}
