package com.flowpilot.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.normalizeTriggerStorage
import com.flowpilot.app.data.model.normalizedTriggers
import com.flowpilot.app.data.model.ExecutionHistoryEntry
import com.flowpilot.app.data.model.SkippedTriggerEntry
import com.flowpilot.app.data.security.SecretCipher
import com.flowpilot.app.engine.EngineWake
import com.flowpilot.app.engine.AutomationService
import com.flowpilot.app.engine.GeofenceTransition
import com.flowpilot.app.engine.GeofenceDiagnostic
import com.flowpilot.app.engine.GeofenceDiagnosticErrorCode
import com.flowpilot.app.engine.GeofenceDiagnosticStatus
import com.flowpilot.app.engine.GeofenceEvent
import com.flowpilot.app.ui.util.applyAppLocale
import com.flowpilot.app.ui.util.automaticAutomationName
import com.flowpilot.app.ui.util.localizedForAppLanguage
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.Serializable

private const val DATA_STORE_NAME = "automations"

/**
 * Copies a corrupt DataStore file to a timestamped sibling backup before DataStore replaces it.
 * Throws if the backup cannot be written completely so the caller will not overwrite the original.
 */
internal fun backupCorruptDataStoreFile(file: File): File {
    val parent = file.parentFile ?: throw IOException("Missing DataStore directory")
    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
    val backupFile = File(parent, "${file.name}.corrupt.$timestamp")
    if (!file.exists()) return backupFile
    if (backupFile.exists()) throw IOException("Corrupt DataStore backup already exists")
    file.inputStream().use { input ->
        backupFile.outputStream().use { output ->
            input.copyTo(output)
            output.fd.sync()
        }
    }
    if (backupFile.length() != file.length()) {
        throw IOException("Corrupt DataStore backup size mismatch")
    }
    return backupFile
}

private object AutomationsDataStore {
    private val lock = Any()
    @Volatile
    private var instance: DataStore<Preferences>? = null

    fun get(context: Context): DataStore<Preferences> = instance ?: synchronized(lock) {
        instance ?: run {
            val appContext = context.applicationContext
            val storeFile = { appContext.preferencesDataStoreFile(DATA_STORE_NAME) }
            PreferenceDataStoreFactory.create(
                corruptionHandler = ReplaceFileCorruptionHandler {
                    backupCorruptDataStoreFile(storeFile())
                    emptyPreferences()
                },
                produceFile = storeFile,
            ).also { instance = it }
        }
    }
}

private val Context.dataStore: DataStore<Preferences>
    get() = AutomationsDataStore.get(this)

/** Persists automation rules as JSON in a single DataStore preferences key. */
class AutomationRepository(private val context: Context) {

    @Serializable
    data class PendingFlow(
        val id: String,
        val revision: Long,
        val dueAt: Long,
        val triggerIndex: Int = 0,
        /** AES-GCM encrypted [PendingEventValues], or null when no event values are needed. */
        val eventValuesCiphertext: String? = null,
    ) {
        override fun toString(): String =
            "PendingFlow(id=$id, revision=$revision, dueAt=$dueAt, triggerIndex=$triggerIndex, hasEventValues=${!eventValuesCiphertext.isNullOrEmpty()})"
    }

    private val pendingFlowKey = stringPreferencesKey("pending_rule_flows")
    private val pendingFlowSerializer = ListSerializer(PendingFlow.serializer())

    private fun decodePendingFlows(raw: String?): List<PendingFlow> =
        if (raw == null) emptyList() else json.decodeFromString(pendingFlowSerializer, raw)

    val pendingFlows: Flow<List<PendingFlow>> = context.dataStore.data.map { prefs ->
        val rules = prefs[key]?.let(::safeDecode).orEmpty().associateBy { it.id }
        try { decodePendingFlows(prefs[pendingFlowKey]).filter { item -> rules[item.id]?.let { it.enabled && it.executionRevision == item.revision } == true } } catch (_: Exception) { emptyList() }
    }

    /** Cheap deadline check; stale entries are still consumed and validated before dispatch. */
    suspend fun hasDuePendingFlow(now: Long): Boolean =
        try { decodePendingFlows(context.dataStore.data.first()[pendingFlowKey]).any { it.dueAt <= now } }
        catch (_: Exception) { false }

    suspend fun hasPendingFlows(): Boolean =
        try { decodePendingFlows(context.dataStore.data.first()[pendingFlowKey]).isNotEmpty() }
        catch (_: Exception) { true }

    /**
     * Persists a waiting flow entry. Only encrypted event values referenced by actions after the
     * wait may be stored in [eventValuesCiphertext]; plaintext event payloads are never stored.
     */
    suspend fun enqueueFlow(
        id: String,
        revision: Long,
        dueAt: Long,
        restart: Boolean,
        triggerIndex: Int,
        eventValuesCiphertext: String? = null,
    ) = withStateLock {
        context.dataStore.edit { prefs ->
            val stored = loadRulesForWrite(prefs)?.firstOrNull { it.id == id }
            if (stored?.enabled != true || stored.executionRevision != revision || stored.isCoolingDown(System.currentTimeMillis())) return@edit
            val pending = decodePendingFlows(prefs[pendingFlowKey]).filter { item ->
                item.id != id || item.revision == revision
            }
            if (!restart && pending.any { it.id == id }) return@edit
            val entry = PendingFlow(id, revision, dueAt, triggerIndex, eventValuesCiphertext)
            prefs[pendingFlowKey] = json.encodeToString(pendingFlowSerializer, pending.filterNot { it.id == id } + entry)
        }
        EngineWake.wake()
    }

    suspend fun cancelPendingFlow(id: String) = withStateLock {
        context.dataStore.edit { prefs ->
            val pending = decodePendingFlows(prefs[pendingFlowKey])
            prefs[pendingFlowKey] = json.encodeToString(pendingFlowSerializer, pending.filterNot { it.id == id })
        }
    }

    /** Claims due entries atomically before any action dispatch. */
    suspend fun consumeDueFlows(now: Long): List<PendingFlow> = withStateLock {
        var due = emptyList<PendingFlow>()
        context.dataStore.edit { prefs ->
            val pending = decodePendingFlows(prefs[pendingFlowKey])
            due = pending.filter { it.dueAt <= now }
            if (due.isNotEmpty()) prefs[pendingFlowKey] = json.encodeToString(pendingFlowSerializer, pending.filter { it.dueAt > now })
        }
        due
    }

    /**
     * Atomically verifies stored rules are readable before consuming due pending flows.
     * Returns null without consuming anything when stored rules exist but cannot be decoded.
     */
    suspend fun consumeDueFlowsIfRulesReadable(now: Long): Pair<List<Automation>, List<PendingFlow>>? = withStateLock {
        var result: Pair<List<Automation>, List<PendingFlow>>? = null
        context.dataStore.edit { prefs ->
            val raw = prefs[key]
            val rules = if (raw == null) {
                emptyList()
            } else {
                try {
                    RulesCache.decoded(raw, ::decodeRules)
                } catch (_: Exception) {
                    return@edit
                }
            }
            val pending = decodePendingFlows(prefs[pendingFlowKey])
            val due = pending.filter { it.dueAt <= now }
            if (due.isNotEmpty()) {
                prefs[pendingFlowKey] = json.encodeToString(pendingFlowSerializer, pending.filter { it.dueAt > now })
            }
            result = rules to due
        }
        result
    }

    data class ExecutionReservation(
        val rule: Automation,
        val revision: Long,
        val token: String,
        val previousLastTriggeredAt: Long,
    )

    data class ImportResult(
        val count: Int,
        val missingTtsCount: Int,
        val importedRules: List<Automation> = emptyList(),
    )

    internal val rawDataStore: DataStore<Preferences>
        get() = context.dataStore

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val listSerializer = ListSerializer(Automation.serializer())
    private val historySerializer = ListSerializer(ExecutionHistoryEntry.serializer())
    private val skippedTriggerSerializer = ListSerializer(SkippedTriggerEntry.serializer())
    private val geofenceTransitionListSerializer = ListSerializer(GeofenceTransition.serializer())
    private val geofenceDiagnosticListSerializer = ListSerializer(GeofenceDiagnostic.serializer())

    private val key = stringPreferencesKey("rules")
    private val corruptBackupKey = stringPreferencesKey("rules_backup_unreadable")
    private val duplicateBackupKey = stringPreferencesKey("rules_backup_duplicate_ids")
    private val executionRevisionKey = longPreferencesKey("execution_revision")
    private val historyKey = stringPreferencesKey("execution_history")
    private val skippedTriggersKey = stringPreferencesKey("skipped_triggers")
    private val geofenceQueueKey = stringPreferencesKey("geofence_event_queue")
    private val geofenceDiagnosticsKey = stringPreferencesKey("geofence_diagnostics")
    private val engineKey = androidx.datastore.preferences.core.booleanPreferencesKey("engine_enabled")
    private val languageKey = stringPreferencesKey("app_language")
    private val themeKey = stringPreferencesKey("app_theme")
    private val updateAutoCheckKey =
        androidx.datastore.preferences.core.booleanPreferencesKey("update_auto_check")
    private val updateLastCheckKey = longPreferencesKey("update_last_check")
    private val updateSkippedVersionKey = stringPreferencesKey("update_skipped_version")
    private val updateRemindAfterKey = longPreferencesKey("update_remind_after")
    private val tutorialCompletedKey =
        androidx.datastore.preferences.core.booleanPreferencesKey("tutorial_completed")

    val appLanguage: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[languageKey] ?: "system"
    }

    val geofenceDiagnostics: Flow<Map<String, GeofenceDiagnostic>> = context.dataStore.data.map { prefs ->
        val diagnostics = prefs[geofenceDiagnosticsKey]
            ?.let(::safeDecodeGeofenceDiagnostics)
            .orEmpty()
        val migrated = diagnostics.map { it.sanitized() }
        val resolved = if (migrated != diagnostics) {
            val updated = context.dataStore.edit { migrateGeofenceDiagnostics(it) }
            updated[geofenceDiagnosticsKey]?.let(::safeDecodeGeofenceDiagnostics)?.map { it.sanitized() } ?: migrated
        } else {
            migrated
        }
        resolved.associateBy { it.automationId }
    }

    suspend fun syncPersistedLanguage(): String {
        val lang = appLanguage.first()
        persistLanguage(context, lang)
        applyAppLocale(context, lang)
        AutomationService.refreshNotificationLocale(context)
        return lang
    }

    suspend fun setAppLanguage(language: String) {
        persistLanguage(context, language)
        context.dataStore.edit { prefs ->
            prefs[languageKey] = language
        }
        applyAppLocale(context, language)
        AutomationService.refreshNotificationLocale(context)
    }

    val appTheme: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[themeKey] ?: "system"
    }

    data class UpdatePreferences(
        val autoCheckEnabled: Boolean,
        val lastCheckAt: Long,
        val skippedVersion: String?,
        val remindAfter: Long,
    )

    val updatePreferences: Flow<UpdatePreferences> = context.dataStore.data.map { prefs ->
        UpdatePreferences(
            autoCheckEnabled = prefs[updateAutoCheckKey] ?: true,
            lastCheckAt = prefs[updateLastCheckKey] ?: 0L,
            skippedVersion = prefs[updateSkippedVersionKey]?.takeIf { it.isNotBlank() },
            remindAfter = prefs[updateRemindAfterKey] ?: 0L,
        )
    }

    suspend fun setUpdateAutoCheck(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[updateAutoCheckKey] = enabled
        }
    }

    suspend fun recordUpdateCheck(at: Long) {
        context.dataStore.edit { prefs ->
            prefs[updateLastCheckKey] = at
        }
    }

    suspend fun skipUpdateVersion(tag: String) {
        context.dataStore.edit { prefs ->
            prefs[updateSkippedVersionKey] = tag
            prefs.remove(updateRemindAfterKey)
        }
    }

    suspend fun remindUpdateAfter(at: Long) {
        context.dataStore.edit { prefs ->
            prefs[updateRemindAfterKey] = at
        }
    }

    suspend fun setAppTheme(theme: String) {
        context.dataStore.edit { prefs ->
            prefs[themeKey] = theme
        }
    }

    val isEngineEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[engineKey] ?: true
    }

    suspend fun setEngineEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[engineKey] = enabled
        }
        notifyWidgets()
    }

    private val termuxEnabledKey = booleanPreferencesKey("termux_commands_enabled")
    private val termuxRemoteKey = booleanPreferencesKey("termux_commands_remote")

    private fun Preferences.termuxSettings() = com.flowpilot.app.actions.TermuxPreferences(
        enabled = this[termuxEnabledKey] == true,
        remote = this[termuxRemoteKey] == true,
    )

    internal val termuxPreferences = context.dataStore.data.map { it.termuxSettings() }

    internal suspend fun setTermuxEnabled(enabled: Boolean) = withStateLock {
        context.dataStore.edit { prefs ->
            prefs[termuxEnabledKey] = enabled
            if (!enabled) prefs[termuxRemoteKey] = false
        }
    }

    internal suspend fun setTermuxRemoteEnabled(enabled: Boolean) = withStateLock {
        context.dataStore.edit { prefs ->
            prefs[termuxRemoteKey] = enabled && prefs[termuxEnabledKey] == true
        }
    }

    val tutorialCompleted: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[tutorialCompletedKey] ?: false
    }

    suspend fun setTutorialCompleted(value: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[tutorialCompletedKey] = value
        }
    }

    suspend fun toggleEngineEnabled(): Boolean {
        val updated = context.dataStore.edit { prefs ->
            prefs[engineKey] = !(prefs[engineKey] ?: true)
        }
        notifyWidgets()
        return updated[engineKey] ?: true
    }

    val automations: Flow<List<Automation>> = context.dataStore.data.map { prefs ->
        prefs[key]?.let { raw ->
            RulesCache.opened(raw) {
                safeDecode(raw).map { stored ->
                    stored.withDecryptedSecretsPreservingUndecryptable().copy(name = stored.normalizedName)
                }
            }
        } ?: emptyList()
    }.distinctUntilChanged()

    /** True when stored rules exist but cannot be decoded. Never modifies or overwrites stored data. */
    val rulesLoadFailed: Flow<Boolean> = context.dataStore.data.map { prefs ->
        val raw = prefs[key] ?: return@map false
        try {
            RulesCache.decoded(raw, ::decodeRules)
            false
        } catch (_: Exception) {
            true
        }
    }

    val executionHistory: Flow<List<ExecutionHistoryEntry>> = context.dataStore.data.map { prefs ->
        val history = prefs[historyKey]?.let { safeDecodeHistory(it) }.orEmpty()
        val migratedHistory = history.map { it.sanitized() }
        if (migratedHistory != history) {
            val migrated = context.dataStore.edit { migrateHistory(it) }
            migrated[historyKey]?.let { safeDecodeHistory(it) }?.map { it.sanitized() } ?: migratedHistory
        } else {
            history
        }
    }

    suspend fun appendHistory(entry: ExecutionHistoryEntry) {
        context.dataStore.edit { prefs ->
            migrateHistory(prefs)
            val current = prefs[historyKey]?.let { safeDecodeHistory(it) } ?: emptyList()
            val sanitizedEntry = entry.sanitized()
            val updated = (listOf(sanitizedEntry) + current).take(MAX_HISTORY_ENTRIES)
            prefs[historyKey] = json.encodeToString(historySerializer, updated)
        }
    }

    suspend fun clearHistory() {
        context.dataStore.edit { prefs ->
            prefs.remove(historyKey)
        }
    }

    val skippedTriggers: Flow<List<SkippedTriggerEntry>> = context.dataStore.data.map { prefs ->
        prefs[skippedTriggersKey]?.let(::safeDecodeSkippedTriggers).orEmpty().map { it.sanitized() }
    }

    suspend fun recordSkippedTrigger(entry: SkippedTriggerEntry) = recordSkippedTriggers(listOf(entry))

    suspend fun recordSkippedTriggers(entries: List<SkippedTriggerEntry>) {
        if (entries.isEmpty()) return
        context.dataStore.edit { prefs ->
            var current = prefs[skippedTriggersKey]?.let(::safeDecodeSkippedTriggers).orEmpty()
            for (entry in entries) current = coalesceSkipped(current, entry.sanitized())
            prefs[skippedTriggersKey] = json.encodeToString(skippedTriggerSerializer, current)
        }
    }

    private fun coalesceSkipped(current: List<SkippedTriggerEntry>, safe: SkippedTriggerEntry): List<SkippedTriggerEntry> {
            val matchIndex = current.indexOfFirst { existing ->
                existing.ruleId == safe.ruleId &&
                    existing.trigger == safe.trigger &&
                    existing.reason == safe.reason &&
                    existing.conditionType == safe.conditionType &&
                    existing.conditionIndex == safe.conditionIndex &&
                    kotlin.math.abs(safe.timestamp - existing.timestamp) <= SkippedTriggerEntry.COALESCE_WINDOW_MS
            }
            return if (matchIndex >= 0) {
                val existing = current[matchIndex]
                val merged = existing.copy(
                    timestamp = maxOf(existing.timestamp, safe.timestamp),
                    count = existing.count + safe.count,
                )
                (listOf(merged) + current.filterIndexed { i, _ -> i != matchIndex }).take(SkippedTriggerEntry.MAX_ENTRIES)
            } else {
                (listOf(safe) + current).take(SkippedTriggerEntry.MAX_ENTRIES)
            }
    }

    suspend fun clearSkippedTriggers() {
        context.dataStore.edit { prefs ->
            prefs.remove(skippedTriggersKey)
        }
    }

    private fun safeDecodeSkippedTriggers(raw: String): List<SkippedTriggerEntry> = try {
        json.decodeFromString(skippedTriggerSerializer, raw)
    } catch (_: Exception) {
        emptyList()
    }

    suspend fun enqueueGeofenceEvents(events: List<GeofenceTransition>) {
        if (events.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[geofenceQueueKey]?.let { raw ->
                try {
                    json.decodeFromString(geofenceTransitionListSerializer, raw)
                } catch (_: Throwable) {
                    emptyList()
                }
            } ?: emptyList()
            // Retain up to 50 events to prevent unbounded storage
            val updated = (current + events).takeLast(50)
            prefs[geofenceQueueKey] = json.encodeToString(geofenceTransitionListSerializer, updated)
        }
        EngineWake.wake()
    }

    suspend fun drainGeofenceEvents(): List<GeofenceTransition> {
        var drained: List<GeofenceTransition> = emptyList()
        // Polled twice a second; open an edit only when something is queued.
        if (context.dataStore.data.first()[geofenceQueueKey].isNullOrBlank()) return drained
        context.dataStore.edit { prefs ->
            val raw = prefs[geofenceQueueKey]
            if (!raw.isNullOrBlank()) {
                drained = try {
                    json.decodeFromString(geofenceTransitionListSerializer, raw)
                } catch (_: Throwable) {
                    emptyList()
                }
                prefs.remove(geofenceQueueKey)
            }
        }
        return drained
    }

    suspend fun recordGeofenceRegistration(automationIds: List<String>, at: Long = System.currentTimeMillis()) {
        updateGeofenceDiagnostics(automationIds, clearReceiverError = true) { id, current ->
            current.copy(
                automationId = id,
                status = GeofenceDiagnosticStatus.REGISTERED,
                lastRegistrationAt = at,
                error = "",
                errorCode = null,
                updatedAt = at,
            ).sanitized()
        }
    }

    suspend fun recordGeofenceUnregistration(automationIds: List<String>, at: Long = System.currentTimeMillis()) {
        updateGeofenceDiagnostics(automationIds) { id, current ->
            current.copy(
                automationId = id,
                status = GeofenceDiagnosticStatus.UNREGISTERED,
                error = "",
                errorCode = null,
                updatedAt = at,
            ).sanitized()
        }
    }

    suspend fun recordGeofenceRegistrationFailure(
        automationIds: List<String>,
        errorCode: GeofenceDiagnosticErrorCode,
        at: Long = System.currentTimeMillis(),
    ) {
        updateGeofenceDiagnostics(automationIds) { id, current ->
            current.copy(
                automationId = id,
                status = GeofenceDiagnosticStatus.REGISTRATION_FAILED,
                error = errorCode.message,
                errorCode = errorCode,
                updatedAt = at,
            ).sanitized()
        }
    }

    suspend fun recordGeofenceRegistrationFailure(
        automationIds: List<String>,
        error: String,
        at: Long = System.currentTimeMillis(),
    ) {
        val (resolvedCode, safeError) = GeofenceDiagnosticErrorCode.resolveOrSanitize(
            rawError = error,
            status = GeofenceDiagnosticStatus.REGISTRATION_FAILED,
        )
        updateGeofenceDiagnostics(automationIds) { id, current ->
            current.copy(
                automationId = id,
                status = GeofenceDiagnosticStatus.REGISTRATION_FAILED,
                error = safeError.take(MAX_GEOFENCE_ERROR_LENGTH),
                errorCode = resolvedCode,
                updatedAt = at,
            ).sanitized()
        }
    }

    suspend fun recordGeofenceTransitions(transitions: List<GeofenceTransition>) {
        if (transitions.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[geofenceDiagnosticsKey]
                ?.let(::safeDecodeGeofenceDiagnostics)
                .orEmpty()
                .map { it.sanitized() }
                .associateBy { it.automationId }
                .toMutableMap()
            transitions.forEach { transition ->
                val prior = current[transition.automationId] ?: GeofenceDiagnostic(
                    automationId = transition.automationId,
                    status = GeofenceDiagnosticStatus.REGISTERED,
                )
                current[transition.automationId] = prior.copy(
                    status = when (transition.event) {
                        GeofenceEvent.ENTER -> GeofenceDiagnosticStatus.TRANSITION_ENTER
                        GeofenceEvent.EXIT -> GeofenceDiagnosticStatus.TRANSITION_EXIT
                    },
                    lastTransitionAt = transition.timestamp,
                    lastTransition = transition.event,
                    error = "",
                    errorCode = null,
                    updatedAt = transition.timestamp,
                ).sanitized()
            }
            current.remove(GEOFENCE_RECEIVER_DIAGNOSTIC_ID)
            prefs[geofenceDiagnosticsKey] = json.encodeToString(
                geofenceDiagnosticListSerializer,
                current.values.map { it.sanitized() },
            )
        }
    }

    suspend fun clearGeofenceReceiverError() {
        context.dataStore.edit { prefs ->
            val current = prefs[geofenceDiagnosticsKey]
                ?.let(::safeDecodeGeofenceDiagnostics)
                .orEmpty()
                .map { it.sanitized() }
                .associateBy { it.automationId }
                .toMutableMap()
            val removed = current.remove(GEOFENCE_RECEIVER_DIAGNOSTIC_ID) != null
            if (removed) {
                prefs[geofenceDiagnosticsKey] = json.encodeToString(
                    geofenceDiagnosticListSerializer,
                    current.values.map { it.sanitized() },
                )
            } else {
                migrateGeofenceDiagnostics(prefs)
            }
        }
    }

    suspend fun recordGeofenceReceiverError(
        errorCode: GeofenceDiagnosticErrorCode,
        at: Long = System.currentTimeMillis(),
    ) {
        updateGeofenceDiagnostics(listOf(GEOFENCE_RECEIVER_DIAGNOSTIC_ID)) { id, current ->
            current.copy(
                automationId = id,
                status = GeofenceDiagnosticStatus.RECEIVER_ERROR,
                error = errorCode.message,
                errorCode = errorCode,
                updatedAt = at,
            ).sanitized()
        }
    }

    suspend fun recordGeofenceReceiverError(error: String, at: Long = System.currentTimeMillis()) {
        val (resolvedCode, safeError) = GeofenceDiagnosticErrorCode.resolveOrSanitize(
            rawError = error,
            status = GeofenceDiagnosticStatus.RECEIVER_ERROR,
        )
        updateGeofenceDiagnostics(listOf(GEOFENCE_RECEIVER_DIAGNOSTIC_ID)) { id, current ->
            current.copy(
                automationId = id,
                status = GeofenceDiagnosticStatus.RECEIVER_ERROR,
                error = safeError.take(MAX_GEOFENCE_ERROR_LENGTH),
                errorCode = resolvedCode,
                updatedAt = at,
            ).sanitized()
        }
    }

    suspend fun add(
        name: String,
        triggerEvent: com.flowpilot.app.data.model.TriggerEvent,
        appPackage: String,
        appName: String,
        actions: List<com.flowpilot.app.data.model.ActionType>,
        actionDelays: List<Int> = emptyList(),
        cooldownMinutes: Int = 0,
        label: String = "",
        flipScreenOffDetection: Boolean = false,
        scheduledMinute: Int = 0,
        scheduledDays: Set<Int> = emptySet(),
        batteryLevel: Int = 50,
        wifiSsid: String = "",
        bluetoothDeviceAddress: String = "",
        bluetoothDeviceName: String = "",
        nfcTagId: String = "",
        notificationAppPackage: String = "",
        notificationAppName: String = "",
        notificationKeyword: String = "",
        mediaTriggerPackage: String = "",
        conditions: List<com.flowpilot.app.data.model.RuleCondition> = emptyList(),
        conditionTree: com.flowpilot.app.data.model.ConditionNode? = null,
        triggerDefinitions: com.flowpilot.app.data.model.TriggerDefinitions? = null,
        notificationTitle: String = "FlowPilot",
        notificationBody: String = "Automation ran",
        vibrationPattern: com.flowpilot.app.data.model.VibrationPattern = com.flowpilot.app.data.model.VibrationPattern.PULSE,
        vibrationDurationMs: Int = 220,
        vibrationAmplitude: Int = 180,
        mediaVolumePercent: Int = 50,
        notificationVolumePercent: Int = 50,
        alarmVolumePercent: Int = 50,
        mediaTargetPackage: String = "",
        musicAppPackage: String = "",
        musicQuery: String = "",
        musicLink: String = "",
        soundPreset: com.flowpilot.app.data.model.SoundPreset = com.flowpilot.app.data.model.SoundPreset.NOTIFICATION,
        soundUri: String = "",
        soundName: String = "",
        soundDurationMs: Int = 3_000,
        soundStopOnUnlock: Boolean = false,
        photoCamera: com.flowpilot.app.data.model.PhotoCamera = com.flowpilot.app.data.model.PhotoCamera.BACK,
        photoMethod: com.flowpilot.app.data.model.PhotoMethod = com.flowpilot.app.data.model.PhotoMethod.AUTOMATIC,
        photoMirror: Boolean = false,
        launchPackage: String = "",
        launchAppName: String = "",
        url: String = "",
        ttsText: String = "",
        ttsVoiceName: String = "",
        ttsSpeechRate: Float = 1.0f,
        ttsAudioFileName: String = "",
        alarmHour: Int = 7,
        alarmMinute: Int = 0,
        alarmDays: List<Int> = emptyList(),
        alarmMessage: String = "",
        timerDurationSeconds: Int = 300,
        timerMessage: String = "",
        calendarTitle: String = "",
        calendarDescription: String = "",
        calendarLocation: String = "",
        calendarAccountName: String = "",
        calendarAccountType: String = "",
        calendarName: String = "",
        calendarStartMillis: Long = 0L,
        calendarEndMillis: Long = 0L,
        calendarRepeat: String = "NONE",
        calendarReminderMinutes: Int = -1,
        webhookMethod: String = "POST",
        webhookUrl: String = "",
        webhookHeaders: String = "",
        webhookBody: String = "",
        webhookTimeoutSeconds: Int = 10,
        jsonCommandSource: String = "",
        termux: com.flowpilot.app.data.model.TermuxCommand = com.flowpilot.app.data.model.TermuxCommand(),
        phoneNumber: String = "",
        lightLux: Int = 10,
        shakeThreshold: Float = com.flowpilot.app.data.model.Automation.DEFAULT_SHAKE_THRESHOLD,
        tapStrength: Float = com.flowpilot.app.data.model.Automation.DEFAULT_TAP_STRENGTH,
        screenBrightnessPercent: Int = 50,
        forceStopPackage: String = "",
        forceStopAppName: String = "",
        dismissScope: com.flowpilot.app.data.model.NotificationDismissScope = com.flowpilot.app.data.model.NotificationDismissScope.THIS,
        smsSenderFilter: String = "",
        smsMatchMode: com.flowpilot.app.data.model.SmsMatchMode = com.flowpilot.app.data.model.SmsMatchMode.CONTAINS,
        smsKeyword: String = "",
        smsRecipient: String = "",
        smsMessage: String = "",
        clipboardText: String = "",
        geofenceName: String = "",
        geofenceLatitude: Double = 0.0,
        geofenceLongitude: Double = 0.0,
        geofenceRadiusMeters: Int = 150,
        id: String = UUID.randomUUID().toString(),
        flow: com.flowpilot.app.data.model.RuleFlow? = null,
    ): Automation {
        val primaryAction = actions.firstOrNull() ?: com.flowpilot.app.data.model.ActionType.NFC_ON
        val automaticName = automaticAutomationName(
            context = context.localizedForAppLanguage(appLanguage.first()),
            trigger = triggerEvent,
            actions = actions,
            appName = appName,
            appPackage = appPackage,
            scheduledMinute = scheduledMinute,
            batteryLevel = batteryLevel,
            wifiSsid = wifiSsid,
            bluetoothDeviceName = bluetoothDeviceName,
            bluetoothDeviceAddress = bluetoothDeviceAddress,
            nfcTagId = nfcTagId,
            notificationAppName = notificationAppName,
            notificationAppPackage = notificationAppPackage,
            lightLux = lightLux,
            geofenceName = geofenceName,
            geofenceRadiusMeters = geofenceRadiusMeters,
        )
        var rule = Automation(
            id = id,
            name = name.ifBlank { automaticName },
            triggerEvent = triggerEvent,
            appPackage = appPackage,
            appName = appName,
            scheduledMinute = scheduledMinute,
            scheduledDays = scheduledDays,
            batteryLevel = batteryLevel,
            wifiSsid = wifiSsid,
            bluetoothDeviceAddress = bluetoothDeviceAddress,
            bluetoothDeviceName = bluetoothDeviceName,
            nfcTagId = nfcTagId,
            notificationAppPackage = notificationAppPackage,
            notificationAppName = notificationAppName,
            notificationKeyword = notificationKeyword,
            mediaTriggerPackage = mediaTriggerPackage,
            conditions = conditions,
            conditionTree = conditionTree,
            triggerDefinitions = triggerDefinitions,
            notificationTitle = notificationTitle,
            notificationBody = notificationBody,
            vibrationPattern = vibrationPattern,
            vibrationDurationMs = vibrationDurationMs,
            vibrationAmplitude = vibrationAmplitude,
            mediaVolumePercent = mediaVolumePercent,
            notificationVolumePercent = notificationVolumePercent,
            alarmVolumePercent = alarmVolumePercent,
            mediaTargetPackage = mediaTargetPackage,
            musicAppPackage = musicAppPackage,
            musicQuery = musicQuery,
            musicLink = musicLink,
            soundPreset = soundPreset,
            soundUri = soundUri,
            soundName = soundName,
            soundDurationMs = soundDurationMs,
            soundStopOnUnlock = soundStopOnUnlock,
            photoCamera = photoCamera,
            photoMethod = photoMethod,
            photoMirror = photoMirror,
            launchPackage = launchPackage,
            launchAppName = launchAppName,
            url = url,
            ttsText = ttsText,
            ttsVoiceName = ttsVoiceName,
            ttsSpeechRate = ttsSpeechRate,
            ttsAudioFileName = ttsAudioFileName,
            alarmHour = alarmHour,
            alarmMinute = alarmMinute,
            alarmDays = alarmDays,
            alarmMessage = alarmMessage,
            timerDurationSeconds = timerDurationSeconds,
            timerMessage = timerMessage,
            calendarTitle = calendarTitle,
            calendarDescription = calendarDescription,
            calendarLocation = calendarLocation,
            calendarAccountName = calendarAccountName,
            calendarAccountType = calendarAccountType,
            calendarName = calendarName,
            calendarStartMillis = calendarStartMillis,
            calendarEndMillis = calendarEndMillis,
            calendarRepeat = calendarRepeat,
            calendarReminderMinutes = calendarReminderMinutes,
            webhookMethod = webhookMethod,
            webhookUrl = webhookUrl,
            webhookHeaders = webhookHeaders,
            webhookBody = webhookBody,
            webhookTimeoutSeconds = webhookTimeoutSeconds,
            jsonCommandSource = jsonCommandSource,
            termux = termux,
            phoneNumber = phoneNumber,
            smsSenderFilter = smsSenderFilter,
            smsMatchMode = smsMatchMode,
            smsKeyword = smsKeyword,
            smsRecipient = smsRecipient,
            smsMessage = smsMessage,
            clipboardText = clipboardText,
            lightLux = lightLux,
            shakeThreshold = shakeThreshold,
            tapStrength = tapStrength,
            screenBrightnessPercent = screenBrightnessPercent,
            forceStopPackage = forceStopPackage,
            forceStopAppName = forceStopAppName,
            dismissScope = dismissScope,
            geofenceName = geofenceName,
            geofenceLatitude = geofenceLatitude,
            geofenceLongitude = geofenceLongitude,
            geofenceRadiusMeters = geofenceRadiusMeters,
            action = primaryAction,
            flow = flow,
            actions = actions,
            actionDelays = actionDelays,
            cooldownMinutes = cooldownMinutes,
            label = label.trim().take(Automation.MAX_LABEL_LENGTH),
            flipScreenOffDetection = flipScreenOffDetection,
            createdAt = System.currentTimeMillis(),
        )
        withStateLock {
        editRules { prefs ->
            migrateHistory(prefs)
            val current = loadRulesForWrite(prefs) ?: emptyList()
            rule = rule.normalizeTriggerStorage().copy(executionRevision = nextExecutionRevision(prefs))
            val encryptedRule = rule.withEncryptedSecrets()
            check(current.none { it.id == rule.id }) { "Duplicate automation ID" }
            val updated = current.map { it.withEncryptedSecrets() } + encryptedRule
            prefs[key] = json.encodeToString(listSerializer, updated)
        }
        }
        cleanupOrphanTtsFiles()
        releaseOrphanTiles()
        notifyWidgets()
        return rule
    }

    /** Clones a rule through decrypted domain data so encrypted fields get fresh IVs. */
    suspend fun duplicate(
        sourceId: String,
        copyName: String,
        newId: String = UUID.randomUUID().toString(),
        createdAt: Long = System.currentTimeMillis(),
    ): Automation? {
        var clone: Automation? = null
        var createdCloneTtsFile: java.io.File? = null
        try {
            withStateLock {
            editRules { prefs ->
                migrateHistory(prefs)
                val current = loadRulesForWrite(prefs) ?: return@editRules
                val source = current.firstOrNull { it.id == sourceId }?.withDecryptedSecretsStrict() ?: return@editRules
                val ttsManager = com.flowpilot.app.actions.TtsManager(context)
                val cloneTtsFileName = if (source.ttsText.isNotBlank()) {
                    // Dynamic rules synthesize on demand; never duplicate audio.
                    ""
                } else {
                    source.ttsAudioFileName.takeIf { it.isNotBlank() }?.let { sourceFileName ->
                        val sourceFile = ttsManager.getCacheFile(sourceFileName)
                        if (sourceFile?.isFile != true || sourceFile.length() <= 0L) {
                            return@let ""
                        }
                        val targetFileName = ttsManager.computeCacheFileName(
                            newId,
                            source.ttsText,
                            source.ttsVoiceName,
                            source.ttsSpeechRate,
                        )
                        val targetFile = ttsManager.getCacheFile(targetFileName) ?: return@let ""
                        val targetExisted = targetFile.exists()
                        try {
                            sourceFile.copyTo(targetFile, overwrite = false)
                            createdCloneTtsFile = targetFile
                            targetFileName
                        } catch (error: java.io.IOException) {
                            if (!targetExisted) targetFile.delete()
                            throw error
                        }
                    }.orEmpty()
                }
                clone = source.copy(
                id = newId,
                    name = copyName,
                    enabled = false,
                    ttsAudioFileName = cloneTtsFileName,
                    createdAt = createdAt,
                    lastTriggeredAt = 0L,
                executionRevision = nextExecutionRevision(prefs),
            )
                check(current.none { it.id == newId }) { "Duplicate automation ID" }
                prefs[key] = json.encodeToString(
                    listSerializer,
                    current.map { it.withEncryptedSecrets() } + clone!!.withEncryptedSecrets(),
                )
            }
            }
        } catch (error: Throwable) {
            createdCloneTtsFile?.delete()
            throw error
        }
        if (clone != null) {
            cleanupOrphanTtsFiles()
            releaseOrphanTiles()
            notifyWidgets()
        }
        return clone
    }

    suspend fun update(rule: Automation) {
        withStateLock {
        editRules { prefs ->
            migrateHistory(prefs)
            val current = loadRulesForWrite(prefs) ?: emptyList()
            val revision = nextExecutionRevision(prefs)
            val updated = current.map {
                if (it.id == rule.id) {
                    revokePendingExecution(rule.normalizeTriggerStorage().copy(
                        name = rule.normalizedName,
                        executionRevision = revision,
                    )).withEncryptedSecrets()
                } else it.withEncryptedSecrets()
            }
            prefs[key] = json.encodeToString(listSerializer, updated)
            purgeStalePendingEventValues(prefs, updated)
        }
        }
        cleanupOrphanTtsFiles()
        releaseOrphanTiles()
        notifyWidgets()
    }

    suspend fun patchLastTriggeredAt(id: String, at: Long) {
        editRules(failSilently = true) { prefs ->
            migrateHistory(prefs)
            val current = loadRulesForWrite(prefs) ?: return@editRules
            val updated = current.map {
                val base = if (it.id == id) it.copy(lastTriggeredAt = at) else it
                base.withEncryptedSecrets()
            }
            prefs[key] = json.encodeToString(listSerializer, updated)
        }
    }

    /** Atomically claims an automatic run before any action side effect. */
    suspend fun reserveExecution(
        id: String,
        expectedRevision: Long,
        at: Long = System.currentTimeMillis(),
    ): ExecutionReservation? {
        var reservation: ExecutionReservation? = null
        withStateLock {
        editRules(failSilently = true) { prefs ->
            val current = loadRulesForWrite(prefs) ?: return@editRules
            val index = current.indexOfFirst { it.id == id }
            if (index < 0) return@editRules
            val stored = current[index]
            val rule = stored.withDecryptedSecrets()
            if (!rule.enabled || rule.executionRevision != expectedRevision ||
                rule.isCoolingDown(at) || rule.executionLeaseExpiresAt > at
            ) {
                return@editRules
            }
            val token = UUID.randomUUID().toString()
            val updated = current.toMutableList()
            updated[index] = stored.copy(
                lastTriggeredAt = at,
                executionLeaseToken = token,
                executionLeaseExpiresAt = at + EXECUTION_LEASE_MS,
            )
            prefs[key] = json.encodeToString(listSerializer, updated)
            reservation = ExecutionReservation(
                rule = rule.copy(
                    lastTriggeredAt = at,
                    executionLeaseToken = token,
                    executionLeaseExpiresAt = at + EXECUTION_LEASE_MS,
                ),
                revision = rule.executionRevision,
                token = token,
                previousLastTriggeredAt = rule.lastTriggeredAt,
            )
        }
        }
        return reservation
    }

    /** Releases a reservation only when its exact durable lease token still owns the rule. */
    suspend fun releaseExecutionReservation(reservation: ExecutionReservation, successful: Boolean) {
        withStateLock {
        editRules(failSilently = true) { prefs ->
            val current = loadRulesForWrite(prefs) ?: return@editRules
            val updated = current.map { stored ->
                if (stored.id == reservation.rule.id &&
                    stored.executionRevision == reservation.revision &&
                    stored.executionLeaseToken == reservation.token
                ) {
                    stored.copy(
                        lastTriggeredAt = if (successful) stored.lastTriggeredAt else reservation.previousLastTriggeredAt,
                        executionLeaseToken = "",
                        executionLeaseExpiresAt = 0L,
                    )
                } else stored
            }
            prefs[key] = json.encodeToString(listSerializer, updated)
        }
        }
    }

    /** Extends a live lease before a bounded action delay; stale owners cannot renew. */
    suspend fun renewExecutionReservation(
        reservation: ExecutionReservation,
        at: Long = System.currentTimeMillis(),
    ): Boolean {
        var renewed = false
        withStateLock {
        editRules(failSilently = true) { prefs ->
            val current = loadRulesForWrite(prefs) ?: return@editRules
            val updated = current.map { stored ->
                if (stored.id == reservation.rule.id &&
                    stored.enabled &&
                    stored.executionRevision == reservation.revision &&
                    stored.executionLeaseToken == reservation.token
                ) {
                    renewed = true
                    stored.copy(executionLeaseExpiresAt = at + EXECUTION_LEASE_MS)
                } else stored
            }
            prefs[key] = json.encodeToString(listSerializer, updated)
        }
        }
        return renewed
    }

    /** Valid only while rule still exists, is enabled, and has unchanged execution config. */
    suspend fun isExecutionAuthorized(id: String, revision: Long): Boolean =
        rawDataStore.data.first()[key]
            ?.let { safeDecode(it) }
            .orEmpty()
            .firstOrNull { it.id == id }
            ?.let { it.enabled && it.executionRevision == revision }
            ?: false

    suspend fun setEnabled(id: String, enabled: Boolean) {
        setEnabledChecked(id, enabled, termuxRemoteTokenMatched = null)
    }

    /** The check and update share the same snapshot, including both branches of the rule. */
    internal suspend fun setEnabledChecked(id: String, enabled: Boolean, termuxRemoteTokenMatched: Boolean?): Boolean {
        var denied = false
        withStateLock {
        editRules { prefs ->
            migrateHistory(prefs)
            val current = loadRulesForWrite(prefs) ?: return@editRules
            if (enabled && termuxRemoteTokenMatched != null && current.any {
                    it.id == id && prefs.termuxSettings().rejectsRuleEnable(it, termuxRemoteTokenMatched)
                }) {
                denied = true
                return@editRules
            }
            val revision = if (current.any { it.id == id && it.enabled != enabled }) {
                nextExecutionRevision(prefs)
            } else null
            val updated = current.map {
                val base = if (it.id == id && it.enabled != enabled) {
                    revokePendingExecution(it.copy(enabled = enabled, executionRevision = checkNotNull(revision)))
                } else it
                base.withEncryptedSecrets()
            }
            prefs[key] = json.encodeToString(listSerializer, updated)
            purgeStalePendingEventValues(prefs, updated)
        }
        }
        if (!denied) notifyWidgets()
        return !denied
    }

    suspend fun delete(id: String) {
        withStateLock {
        editRules { prefs ->
            migrateHistory(prefs)
            val current = loadRulesForWrite(prefs) ?: return@editRules
            val updated = current.filterNot { it.id == id }.map { it.withEncryptedSecrets() }
            prefs[key] = json.encodeToString(listSerializer, updated)
            purgeStalePendingEventValues(prefs, updated)
        }
        }
        cleanupOrphanTtsFiles()
        releaseOrphanTiles()
        notifyWidgets()
    }

    suspend fun deleteMany(ids: Set<String>) {
        if (ids.isEmpty()) return
        withStateLock {
        editRules { prefs ->
            migrateHistory(prefs)
            val current = loadRulesForWrite(prefs) ?: return@editRules
            val updated = current.filterNot { it.id in ids }.map { it.withEncryptedSecrets() }
            prefs[key] = json.encodeToString(listSerializer, updated)
            purgeStalePendingEventValues(prefs, updated)
        }
        }
        cleanupOrphanTtsFiles()
        releaseOrphanTiles()
        notifyWidgets()
    }

    suspend fun importAutomations(
        imported: List<Automation>,
        strategy: com.flowpilot.app.data.backup.ImportStrategy,
    ): ImportResult {
        com.flowpilot.app.data.backup.ImportValidator.validate(imported)
        if (imported.isEmpty()) return ImportResult(0, 0)
        var missingTtsCount = 0
        var persistedRules: List<Automation> = emptyList()
        val createdTtsFiles = mutableListOf<java.io.File>()
        val tts = com.flowpilot.app.actions.TtsManager(context)
        fun remapTts(rule: Automation, id: String): String {
            val hasSpeech = com.flowpilot.app.data.model.ActionType.SPEAK_TEXT in (rule.effectiveActions + rule.flow?.elseActions.orEmpty())
            if (rule.ttsText.isNotBlank()) {
                // Dynamic rules synthesize on demand; imported audio is never copied.
                return ""
            }
            if (rule.ttsAudioFileName.isEmpty()) {
                if (hasSpeech) missingTtsCount++
                return ""
            }
            val source = tts.getCacheFile(rule.ttsAudioFileName)
            if (source?.isFile != true || source.length() == 0L) {
                if (hasSpeech) missingTtsCount++
                return ""
            }
            val name = tts.computeCacheFileName(id, rule.ttsText, rule.ttsVoiceName, rule.ttsSpeechRate)
            val target = tts.getCacheFile(name) ?: run {
                if (hasSpeech) missingTtsCount++
                return ""
            }
            // createNewFile prevents deleting a pre-existing file on copy failure.
            check(target.createNewFile()) { "TTS cache target already exists" }
            createdTtsFiles.add(target)
            source.copyTo(target, overwrite = true)
            return name
        }
        try {
        withStateLock {
        editRules { prefs ->
            migrateHistory(prefs)
            val current = loadRulesForWrite(prefs) ?: emptyList()
            val finalRules = when (strategy) {
                com.flowpilot.app.data.backup.ImportStrategy.MERGE -> {
                    require(current.size + imported.size <= com.flowpilot.app.data.backup.ImportValidator.MAX_RULES) {
                        "Too many automations"
                    }
                    val remapped = imported.map { rule ->
                        val id = UUID.randomUUID().toString()
                        revokePendingExecution(rule.normalizeTriggerStorage().copy(
                            id = id,
                            ttsAudioFileName = remapTts(rule, id),
                            createdAt = System.currentTimeMillis(),
                            name = rule.normalizedName,
                            executionRevision = nextExecutionRevision(prefs),
                        ))
                    }
                    persistedRules = remapped
                    requireUniqueIds(current + remapped)
                    current.map { it.withEncryptedSecrets() } + remapped.map { it.withEncryptedSecrets() }
                }
                com.flowpilot.app.data.backup.ImportStrategy.REPLACE_ALL -> {
                    val remapped = imported.map { rule ->
                        val id = UUID.randomUUID().toString()
                        revokePendingExecution(rule.normalizeTriggerStorage().copy(
                            id = id,
                            ttsAudioFileName = remapTts(rule, id),
                            name = rule.normalizedName,
                            executionRevision = nextExecutionRevision(prefs),
                        ))
                    }
                    persistedRules = remapped
                    requireUniqueIds(remapped)
                    remapped.map { it.withEncryptedSecrets() }
                }
            }
            prefs[key] = json.encodeToString(listSerializer, finalRules)
            purgeStalePendingEventValues(prefs, finalRules)
        }
        }
        } catch (error: Throwable) {
            createdTtsFiles.forEach { it.delete() }
            throw error
        }
        cleanupOrphanTtsFiles()
        releaseOrphanTiles()
        notifyWidgets()
        return ImportResult(imported.size, missingTtsCount, persistedRules)
    }

    suspend fun replaceAll(rules: List<Automation>) {
        requireUniqueIds(rules)
        withStateLock {
        editRules { prefs ->
            migrateHistory(prefs)
            backupUnreadableRules(prefs)
            val encrypted = rules.map { rule ->
                revokePendingExecution(rule.copy(
                    name = rule.normalizedName,
                    executionRevision = nextExecutionRevision(prefs),
                )).withEncryptedSecrets()
            }
            prefs[key] = json.encodeToString(listSerializer, encrypted)
            purgeStalePendingEventValues(prefs, encrypted)
        }
        }
        cleanupOrphanTtsFiles()
        releaseOrphanTiles()
        notifyWidgets()
    }

    private fun notifyWidgets() {
        try {
            com.flowpilot.app.widget.FlowPilotWidgetProvider.updateAllWidgets(context)
        } catch (_: Throwable) {}
    }

    /** Read path: tolerant. Unreadable data shows as an empty list but is never written back. */
    private fun safeDecode(raw: String): List<Automation> = try {
        RulesCache.decoded(raw, ::decodeRules)
    } catch (_: Exception) {
        emptyList()
    }

    private fun decodeRules(raw: String): List<Automation> =
        recoverDuplicateIds(json.decodeFromString(listSerializer, raw)).map { it.normalizeTriggerStorage() }

    /** Thrown instead of overwriting rules that cannot be decoded; message is fixed and secret-free. */
    class CorruptRulesException : IllegalStateException("Stored rules are unreadable; write refused")

    /**
     * Write path: strict. Returns null when no rules are stored. Unreadable data throws
     * [CorruptRulesException] (the raw value is preserved by [editRules]); duplicate IDs are
     * re-IDed deterministically and the original raw value is backed up in the same transaction.
     */
    private fun loadRulesForWrite(prefs: MutablePreferences): List<Automation>? {
        val raw = prefs[key] ?: return null
        val parsed = try {
            json.decodeFromString(listSerializer, raw)
        } catch (_: Exception) {
            throw CorruptRulesException()
        }
        if (parsed.map { it.id }.toSet().size != parsed.size && prefs[duplicateBackupKey] == null) {
            prefs[duplicateBackupKey] = raw
        }
        return recoverDuplicateIds(parsed).map { it.normalizeTriggerStorage() }
    }

    /** Preserves unreadable raw rules before an intentional full replacement. */
    private fun backupUnreadableRules(prefs: MutablePreferences) {
        val raw = prefs[key] ?: return
        val readable = try {
            json.decodeFromString(listSerializer, raw)
            true
        } catch (_: Exception) {
            false
        }
        if (!readable && prefs[corruptBackupKey] == null) prefs[corruptBackupKey] = raw
    }

    /** Edits preferences; on [CorruptRulesException] the raw rules are backed up, nothing else changes. */
    private suspend fun editRules(
        failSilently: Boolean = false,
        transform: suspend (MutablePreferences) -> Unit,
    ): Preferences =
        try {
            context.dataStore.edit(transform)
        } catch (error: CorruptRulesException) {
            val backedUp = context.dataStore.edit { backupUnreadableRules(it) }
            if (!failSilently) throw error
            backedUp
        }

    private fun nextExecutionRevision(prefs: MutablePreferences): Long {
        val next = (prefs[executionRevisionKey] ?: 0L) + 1L
        prefs[executionRevisionKey] = next
        return next
    }

    private fun revokePendingExecution(rule: Automation): Automation = rule.copy(
        executionLeaseToken = "",
        executionLeaseExpiresAt = 0L,
    )

    /**
     * Immediately removes encrypted event value blobs for pending flows whose rule was deleted,
     * disabled, replaced, or changed revision, while keeping metadata-only entries so the engine
     * can still record the existing `EXECUTION_REVOKED` dropped-flow history entry at deadline.
     */
    private fun purgeStalePendingEventValues(prefs: MutablePreferences, rules: List<Automation>) {
        val raw = prefs[pendingFlowKey] ?: return
        val pending = try {
            decodePendingFlows(raw)
        } catch (_: Exception) {
            prefs.remove(pendingFlowKey)
            return
        }
        val byId = rules.associateBy { it.id }
        var changed = false
        val cleaned = pending.map { item ->
            val rule = byId[item.id]
            val stillValid = rule != null && rule.enabled && rule.executionRevision == item.revision
            if (!stillValid && item.eventValuesCiphertext != null) {
                changed = true
                item.copy(eventValuesCiphertext = null)
            } else {
                item
            }
        }
        if (changed) {
            prefs[pendingFlowKey] = json.encodeToString(pendingFlowSerializer, cleaned)
        }
    }

    private fun requireUniqueIds(rules: List<Automation>) {
        require(rules.map { it.id }.toSet().size == rules.size) { "Duplicate automation ID" }
    }

    /**
     * Fails closed to the first rule per ID (existing contract). The original raw JSON is backed up
     * under [duplicateBackupKey] before any write can drop the later duplicates.
     */
    private fun recoverDuplicateIds(rules: List<Automation>): List<Automation> =
        rules.distinctBy { it.id }

    /**
     * Holds the execution state lock. An action dispatched under the lock may itself change rules
     * (SET_RULE_ENABLED, CREATE_RULE), so a nested call in the same coroutine must not lock again.
     */
    private suspend fun <T> withStateLock(block: suspend () -> T): T =
        if (currentCoroutineContext()[StateLockHeld] != null) {
            block()
        } else {
            executionStateMutex.withLock { withContext(StateLockHeld) { block() } }
        }

    private object StateLockHeld : CoroutineContext.Element, CoroutineContext.Key<StateLockHeld> {
        override val key: CoroutineContext.Key<*> get() = this
    }

    /** Dispatches a confirmed saved rule only while its exact revision remains enabled. */
    suspend fun <T> dispatchSavedRuleIfAuthorized(
        id: String,
        revision: Long,
        block: suspend () -> T,
    ): T? = withStateLock {
        val stored = rawDataStore.data.first()[key]
            ?.let(::safeDecode)
            ?.firstOrNull { it.id == id }
        if (stored?.enabled == true && stored.executionRevision == revision) block() else null
    }

    /** Serializes in-process rule mutation with final authorization and dispatch. */
    suspend fun <T> dispatchIfAuthorized(
        reservation: ExecutionReservation,
        block: suspend () -> T,
    ): T? = withStateLock {
        val stored = rawDataStore.data.first()[key]
            ?.let(::safeDecode)
            ?.firstOrNull { it.id == reservation.rule.id }
        if (stored?.enabled == true &&
            stored.executionRevision == reservation.revision &&
            stored.executionLeaseToken == reservation.token &&
            stored.executionLeaseExpiresAt > System.currentTimeMillis()
        ) {
            block()
        } else null
    }

    private fun migrateHistory(prefs: MutablePreferences) {
        val raw = prefs[historyKey] ?: run {
            migrateGeofenceDiagnostics(prefs)
            return
        }
        val history = safeDecodeHistory(raw)
        val migrated = history.map { it.sanitized() }
        if (migrated != history) {
            prefs[historyKey] = json.encodeToString(historySerializer, migrated)
        }
        migrateGeofenceDiagnostics(prefs)
    }

    private fun migrateGeofenceDiagnostics(prefs: MutablePreferences) {
        val raw = prefs[geofenceDiagnosticsKey] ?: return
        val diagnostics = safeDecodeGeofenceDiagnostics(raw)
        val migrated = diagnostics.map { it.sanitized() }
        if (migrated != diagnostics) {
            prefs[geofenceDiagnosticsKey] = json.encodeToString(geofenceDiagnosticListSerializer, migrated)
        }
    }

    private fun safeDecodeHistory(raw: String): List<ExecutionHistoryEntry> = try {
        json.decodeFromString(historySerializer, raw)
    } catch (_: Exception) {
        emptyList()
    }

    private suspend fun updateGeofenceDiagnostics(
        automationIds: List<String>,
        clearReceiverError: Boolean = false,
        update: (String, GeofenceDiagnostic) -> GeofenceDiagnostic,
    ) {
        if (automationIds.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[geofenceDiagnosticsKey]
                ?.let(::safeDecodeGeofenceDiagnostics)
                .orEmpty()
                .map { it.sanitized() }
                .associateBy { it.automationId }
                .toMutableMap()
            val ruleIds = prefs[key]?.let(::safeDecode).orEmpty().mapTo(mutableSetOf()) { it.id }
            automationIds.map { registrationId ->
                if (registrationId in ruleIds) registrationId
                else registrationId.replace(Regex("#t[0-9]+_[0-4]$"), "")
            }.distinct().forEach { id ->
                val prior = current[id] ?: GeofenceDiagnostic(
                    automationId = id,
                    status = GeofenceDiagnosticStatus.UNREGISTERED,
                )
                current[id] = update(id, prior).sanitized()
            }
            if (clearReceiverError) {
                current.remove(GEOFENCE_RECEIVER_DIAGNOSTIC_ID)
            }
            prefs[geofenceDiagnosticsKey] = json.encodeToString(
                geofenceDiagnosticListSerializer,
                current.values.map { it.sanitized() },
            )
        }
    }

    private fun safeDecodeGeofenceDiagnostics(raw: String): List<GeofenceDiagnostic> = try {
        json.decodeFromString(geofenceDiagnosticListSerializer, raw)
    } catch (_: Exception) {
        emptyList()
    }

    companion object {
        const val MAX_HISTORY_ENTRIES = 100
        const val GEOFENCE_RECEIVER_DIAGNOSTIC_ID = "__geofence_receiver__"
        private const val MAX_GEOFENCE_ERROR_LENGTH = 300
        private const val EXECUTION_LEASE_MS = 10 * 60_000L
        private val executionStateMutex = Mutex()
        const val PREFS_LOCALE = "automation_locale_prefs"
        const val KEY_APP_LANGUAGE = "app_language"

        fun getPersistedLanguage(context: Context): String {
            val prefs = context.getSharedPreferences(PREFS_LOCALE, Context.MODE_PRIVATE)
            return prefs.getString(KEY_APP_LANGUAGE, null) ?: "system"
        }

        fun persistLanguage(context: Context, language: String) {
            context.getSharedPreferences(PREFS_LOCALE, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_APP_LANGUAGE, language)
                .apply()
        }
    }

    suspend fun migrateLegacySecretsIfNeeded() {
        context.dataStore.edit { prefs ->
            migrateHistory(prefs)
            val raw = prefs[key] ?: return@edit
            val list = safeDecode(raw)
            val hasPlaintext = list.any { rule ->
                (rule.webhookUrl.isNotEmpty() && !SecretCipher.isEncrypted(rule.webhookUrl)) ||
                (rule.webhookHeaders.isNotEmpty() && !SecretCipher.isEncrypted(rule.webhookHeaders)) ||
                (rule.webhookBody.isNotEmpty() && !SecretCipher.isEncrypted(rule.webhookBody)) ||
                (rule.jsonCommandSource.isNotEmpty() && !SecretCipher.isEncrypted(rule.jsonCommandSource)) ||
                rule.termux.privateFields().any { it.isNotEmpty() && !SecretCipher.isEncrypted(it) }
            }
            if (hasPlaintext) {
                val encryptedList = list.map { it.withEncryptedSecrets() }
                prefs[key] = json.encodeToString(listSerializer, encryptedList)
            }
        }
    }

    /** Unreadable storage must not free tiles, so this uses the strict decoder. */
    private suspend fun releaseOrphanTiles() {
        runCatching {
            val raw = context.dataStore.data.first()[key]
            val ids = raw?.let { decodeRules(it) }.orEmpty().mapTo(mutableSetOf()) { it.id }
            com.flowpilot.app.quicksettings.RuleTileSlots.retain(context, ids)
        }
    }

    private suspend fun cleanupOrphanTtsFiles() {
        try {
            // Never treat unreadable stored rules as "no rules": that would delete every audio file.
            val storedRaw = rawDataStore.data.first()[key]
            if (storedRaw != null) {
                try { decodeRules(storedRaw) } catch (_: Exception) { return }
            }
            val rules = automations.first()
            val usedFiles = rules.mapNotNull { it.ttsAudioFileName.takeIf { f -> f.isNotBlank() } }.toSet()
            com.flowpilot.app.actions.TtsManager(context).cleanup(activeFileNames = usedFiles)
        } catch (_: Throwable) {}
    }
}
