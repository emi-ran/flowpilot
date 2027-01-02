package com.flowpilot.app.ui

import com.flowpilot.app.data.backup.BackupManager
import com.flowpilot.app.data.model.hasTrigger
import com.flowpilot.app.data.model.flattenConditions

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.flowpilot.app.BuildConfig
import com.flowpilot.app.R
import com.flowpilot.app.actions.CommandUserService
import com.flowpilot.app.actions.JsonCommandParser
import com.flowpilot.app.actions.ShizukuShell
import com.flowpilot.app.data.backup.ImportStrategy
import com.flowpilot.app.ui.util.labelRes
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.update.AppVersion
import com.flowpilot.app.update.GitHubReleaseClient
import com.flowpilot.app.update.UpdatePolicy
import com.flowpilot.app.update.UpdateRelease
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.ExecutionHistoryEntry
import com.flowpilot.app.data.model.SkippedTriggerEntry
import com.flowpilot.app.engine.ManualRuleRunner
import com.flowpilot.app.engine.ManualRunResult
import com.flowpilot.app.engine.AutomationService
import com.flowpilot.app.engine.GeofenceDiagnostic
import com.flowpilot.app.permission.CapabilityManager
import com.flowpilot.app.permission.CapabilityStatus
import com.flowpilot.app.permission.PermissionKind
import com.flowpilot.app.permission.requiredPermissions
import com.flowpilot.app.permission.ShizukuState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.UUID

data class AutomationUI(
    val rule: Automation,
    val capability: CapabilityStatus,
    val geofenceDiagnostic: GeofenceDiagnostic? = null,
)

enum class UpdateCheckStatus {
    IDLE,
    UP_TO_DATE,
    FAILED,
}

sealed class JsonRuleImportOutcome {
    data class Success(val rule: Automation) : JsonRuleImportOutcome()
    data class Failure(val reason: Reason) : JsonRuleImportOutcome()

    enum class Reason {
        INVALID_JSON,
        INPUT_TOO_LARGE,
        INVALID_SCHEMA,
        UNSUPPORTED_VERSION,
        UNSUPPORTED_ACTION,
        NOT_CREATE_RULE,
        INVALID_PARAMETERS,
        MAX_RULES_REACHED,
        REDACTED_VALUES,
        UNKNOWN,
    }
}

/** Accepts a CREATE_RULE command or a bare rule object; either way the rule arrives turned off. */
internal fun parseCreateRuleJsonForImport(input: String): Pair<Automation?, JsonRuleImportOutcome.Reason?> {
    val rawJson = stripCodeFence(input)
    val bare = JsonCommandParser.parseBareRule(rawJson.trim())
    // A placeholder stands for a value the export removed, so it must not be stored as one.
    if (bare is JsonCommandParser.Result.CreateRule && BackupManager.REDACTED_PLACEHOLDER in rawJson) {
        return null to JsonRuleImportOutcome.Reason.REDACTED_VALUES
    }
    return when (val parsed = bare ?: JsonCommandParser.parse(rawJson.trim())) {
        is JsonCommandParser.Result.CreateRule -> parsed.rule.copy(enabled = false) to null
        is JsonCommandParser.Result.Success -> null to JsonRuleImportOutcome.Reason.NOT_CREATE_RULE
        is JsonCommandParser.Result.Error -> null to when (parsed.reason) {
            JsonCommandParser.ErrorReason.INVALID_JSON -> unreadableImportReason(rawJson)
            JsonCommandParser.ErrorReason.INPUT_TOO_LARGE -> JsonRuleImportOutcome.Reason.INPUT_TOO_LARGE
            JsonCommandParser.ErrorReason.INVALID_SCHEMA -> JsonRuleImportOutcome.Reason.INVALID_SCHEMA
            JsonCommandParser.ErrorReason.UNSUPPORTED_VERSION -> JsonRuleImportOutcome.Reason.UNSUPPORTED_VERSION
            JsonCommandParser.ErrorReason.UNSUPPORTED_ACTION -> JsonRuleImportOutcome.Reason.UNSUPPORTED_ACTION
            JsonCommandParser.ErrorReason.INVALID_PARAMETERS -> JsonRuleImportOutcome.Reason.INVALID_PARAMETERS
        }
    }
}

/**
 * AI answers often wrap JSON in a Markdown code fence. Removes one fence around the whole input and
 * leaves everything else unchanged. Only the in-app import uses this, never external commands.
 */
private fun stripCodeFence(input: String): String {
    val lines = input.trim().lines()
    if (lines.size < 2 || !OPENING_FENCE.matches(lines.first()) || lines.last().trim() != "```") return input
    val body = lines.subList(1, lines.lastIndex)
    // A fence line inside means several blocks with other text between them.
    if (body.any { it.trimStart().startsWith("```") }) return input
    return body.joinToString("\n")
}

private val OPENING_FENCE = Regex("```[ \\t]*[A-Za-z0-9_+-]*[ \\t]*")

/** The command reader rejects arrays and nesting, so well-formed JSON of another shape is not a syntax error. */
private fun unreadableImportReason(rawJson: String): JsonRuleImportOutcome.Reason {
    val root = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(rawJson.trim()) }
        .getOrNull() as? kotlinx.serialization.json.JsonObject
        ?: return JsonRuleImportOutcome.Reason.INVALID_JSON
    val action = (root["action"] as? kotlinx.serialization.json.JsonPrimitive)?.content
    return if (action == JsonCommandParser.CREATE_RULE) JsonRuleImportOutcome.Reason.INVALID_SCHEMA
    else JsonRuleImportOutcome.Reason.NOT_CREATE_RULE
}

internal suspend fun duplicateRuleResult(duplicate: suspend () -> Automation?): Result<Automation> =
    try {
        Result.success(duplicate() ?: error("Source rule no longer exists"))
    } catch (cancellation: kotlinx.coroutines.CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Result.failure(error)
    }

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = AutomationRepository(app)
    private val capabilities = CapabilityManager(app)
    private val manualRunner = ManualRuleRunner(app, repository)

    val automations = MutableStateFlow<List<AutomationUI>>(emptyList())
    val rulesLoadFailed = MutableStateFlow(false)
    val pendingFlows = repository.pendingFlows.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun cancelPendingFlow(id: String) { launchRulesWrite { repository.cancelPendingFlow(id) } }

    val executionHistory: StateFlow<List<ExecutionHistoryEntry>> = repository.executionHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val skippedTriggers: StateFlow<List<SkippedTriggerEntry>> = repository.skippedTriggers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val hasUsageAccess = MutableStateFlow(false)
    val hasWriteSettings = MutableStateFlow(false)
    val hasWriteSecureSettings = MutableStateFlow(false)
    val hasNotifications = MutableStateFlow(false)
    val hasNotificationPolicy = MutableStateFlow(false)
    val hasNotificationListener = MutableStateFlow(false)
    val notificationListenerStatus = MutableStateFlow(CapabilityStatus.PERMISSION_REQUIRED)
    val hasWifiPermissions = MutableStateFlow(false)
    val hasFineLocation = MutableStateFlow(false)
    val hasBackgroundLocation = MutableStateFlow(false)
    val isLocationServiceEnabled = MutableStateFlow(false)
    val hasBluetoothConnectPermission = MutableStateFlow(false)
    val hasReadPhoneStatePermission = MutableStateFlow(false)
    val hasCallPhonePermission = MutableStateFlow(false)
    val hasSendSmsPermission = MutableStateFlow(false)
    val hasReceiveSmsPermission = MutableStateFlow(false)
    val hasNfcHardware = MutableStateFlow(false)
    val isNfcEnabled = MutableStateFlow(false)
    val ignoresBatteryOptimizations = MutableStateFlow(false)
    val canScheduleExactAlarms = MutableStateFlow(true)
    val shizukuState = MutableStateFlow(ShizukuState.NOT_INSTALLED)
    val engineRunning = AutomationService.running
    val engineFailure = AutomationService.failure
    val engineFailureState = AutomationService.failureState
    val engineEnabled = repository.isEngineEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val appLanguage: StateFlow<String> = repository.appLanguage
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "system")
    val geofenceDiagnostics: StateFlow<Map<String, GeofenceDiagnostic>> = repository.geofenceDiagnostics
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    // Release APKs are signed with a different key, so an update check in a debug build can only
    // offer an APK the installer must reject. Keep development builds out of the release channel.
    private val currentVersion: AppVersion? =
        if (BuildConfig.DEBUG) null else AppVersion.parse(BuildConfig.VERSION_NAME)
    private val updateClient: GitHubReleaseClient? = currentVersion?.let(::GitHubReleaseClient)

    val updateAutoCheck: StateFlow<Boolean> = repository.updatePreferences
        .map { it.autoCheckEnabled }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val _updateAvailable = MutableStateFlow<UpdateRelease?>(null)
    val updateAvailable: StateFlow<UpdateRelease?> = _updateAvailable.asStateFlow()

    private val _updateDialogVisible = MutableStateFlow(false)
    val updateDialogVisible: StateFlow<Boolean> = _updateDialogVisible.asStateFlow()

    private val _updateBannerDismissed = MutableStateFlow(false)
    val updateBannerDismissed: StateFlow<Boolean> = _updateBannerDismissed.asStateFlow()

    private val _updateChecking = MutableStateFlow(false)
    val updateChecking: StateFlow<Boolean> = _updateChecking.asStateFlow()

    private val _updateStatus = MutableStateFlow(UpdateCheckStatus.IDLE)
    val updateStatus: StateFlow<UpdateCheckStatus> = _updateStatus.asStateFlow()

    private val _tutorialVisible = MutableStateFlow(false)
    val tutorialVisible: StateFlow<Boolean> = _tutorialVisible.asStateFlow()

    private val _tutorialPresetsRequested = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val tutorialPresetsRequested: SharedFlow<Unit> = _tutorialPresetsRequested.asSharedFlow()

    fun startTutorial() {
        _tutorialVisible.value = true
    }

    fun finishTutorial() {
        _tutorialVisible.value = false
        viewModelScope.launch {
            repository.setTutorialCompleted(true)
        }
    }

    fun requestTutorialPresets() {
        finishTutorial()
        _tutorialPresetsRequested.tryEmit(Unit)
    }

    fun setUpdateAutoCheck(enabled: Boolean) {
        viewModelScope.launch {
            repository.setUpdateAutoCheck(enabled)
        }
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (BuildConfig.DEBUG) return
        if (_updateChecking.value) return
        val client = updateClient
        if (client == null) {
            if (manual) _updateStatus.value = UpdateCheckStatus.FAILED
            return
        }
        _updateChecking.value = true
        if (manual) _updateStatus.value = UpdateCheckStatus.IDLE
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            try {
                val release = client.latestUpdate().getOrElse { throw it }
                repository.recordUpdateCheck(now)
                if (release == null) {
                    if (manual) _updateStatus.value = UpdateCheckStatus.UP_TO_DATE
                    return@launch
                }
                val prefs = repository.updatePreferences.first()
                if (UpdatePolicy.shouldPrompt(
                        release = release,
                        skippedVersion = prefs.skippedVersion,
                        remindAfter = prefs.remindAfter,
                        now = now,
                        manual = manual,
                    )
                ) {
                    _updateAvailable.value = release
                    _updateBannerDismissed.value = false
                    _updateDialogVisible.value = true
                    _updateStatus.value = UpdateCheckStatus.IDLE
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                repository.recordUpdateCheck(now)
                if (manual) _updateStatus.value = UpdateCheckStatus.FAILED
            } finally {
                _updateChecking.value = false
            }
        }
    }

    fun openUpdateDialog() {
        if (_updateAvailable.value != null) _updateDialogVisible.value = true
    }

    fun dismissUpdateDialog() {
        _updateDialogVisible.value = false
    }

    fun dismissUpdateBanner() {
        _updateBannerDismissed.value = true
    }

    fun remindUpdateLater() {
        _updateDialogVisible.value = false
        _updateAvailable.value = null
        viewModelScope.launch {
            repository.remindUpdateAfter(System.currentTimeMillis() + UpdatePolicy.REMIND_INTERVAL_MS)
        }
    }

    fun skipUpdateVersion() {
        val release = _updateAvailable.value ?: return
        _updateDialogVisible.value = false
        _updateAvailable.value = null
        viewModelScope.launch {
            repository.skipUpdateVersion(release.tagName)
        }
    }

    fun setAppLanguage(language: String) {
        viewModelScope.launch {
            repository.setAppLanguage(language)
        }
    }

    val appTheme: StateFlow<String> = repository.appTheme
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "dark")

    fun setAppTheme(theme: String) {
        viewModelScope.launch {
            repository.setAppTheme(theme)
        }
    }

    private val app get() = getApplication<Application>()

    init {
        observeRules()
        observeGeofenceDiagnostics()
        AutomationService.loadFailure(app)
        autoCheckForUpdatesIfDue()
        refreshPermissions()
        viewModelScope.launch {
            while (true) {
                delay(2_000)
                val status = capabilities.notificationListenerStatus()
                if (notificationListenerStatus.value != status) {
                    notificationListenerStatus.value = status
                    hasNotificationListener.value = status != CapabilityStatus.PERMISSION_REQUIRED
                    remapRules(repository.automations.first())
                }
            }
        }
        try {
            rikka.shizuku.Shizuku.addBinderReceivedListenerSticky {
                refreshPermissions()
                if (capabilities.shizukuState() == ShizukuState.READY) {
                    optimizeBackgroundWithShizuku()
                }
            }
        } catch (_: Throwable) {}
        viewModelScope.launch {
            if (!repository.tutorialCompleted.first()) _tutorialVisible.value = true
        }
    }

    private fun autoCheckForUpdatesIfDue() {
        if (BuildConfig.DEBUG) return
        viewModelScope.launch {
            val prefs = repository.updatePreferences.first()
            if (!prefs.autoCheckEnabled) return@launch
            if (!UpdatePolicy.isAutoCheckDue(prefs.lastCheckAt, System.currentTimeMillis())) return@launch
            checkForUpdates(manual = false)
        }
    }

    private fun observeRules() {
        viewModelScope.launch {
            repository.automations.collect { rules -> remapRules(rules) }
        }
        viewModelScope.launch {
            repository.rulesLoadFailed.collect { failed -> rulesLoadFailed.value = failed }
        }
    }

    private fun observeGeofenceDiagnostics() {
        viewModelScope.launch {
            geofenceDiagnostics.collect { remapRules(repository.automations.first()) }
        }
    }

    private fun remapRules(rules: List<Automation>) {
        automations.value = rules.sortedByDescending { it.createdAt }
            .map { rule ->
                val actionStatuses = (rule.effectiveActions + rule.flow?.elseActions.orEmpty()).map { capabilities.statusFor(it, rule.photoMethod) }
                val allConditions = (rule.conditionTree?.flattenConditions() ?: rule.conditions) + rule.flow?.branch?.flattenConditions().orEmpty()
                val listenerStatus = capabilities.notificationListenerStatus()

                // Check trigger/condition prerequisites for Wi-Fi, Bluetooth, NFC, notifications, media, and phone calls
                val hasWifiTriggerOrCond = rule.hasTrigger(com.flowpilot.app.data.model.TriggerEvent.WIFI_CONNECTED, com.flowpilot.app.data.model.TriggerEvent.WIFI_DISCONNECTED) ||
                    allConditions.any { it.type == com.flowpilot.app.data.model.ConditionType.WIFI_CONNECTED || it.type == com.flowpilot.app.data.model.ConditionType.WIFI_DISCONNECTED }

                val hasNotificationListenerTrigger = rule.hasTrigger(
                    com.flowpilot.app.data.model.TriggerEvent.NOTIFICATION_RECEIVED,
                    com.flowpilot.app.data.model.TriggerEvent.MEDIA_PLAYING,
                    com.flowpilot.app.data.model.TriggerEvent.MEDIA_PAUSED,
                    com.flowpilot.app.data.model.TriggerEvent.MEDIA_TRACK_CHANGED,
                )
                val hasBluetoothTrigger = rule.hasTrigger(com.flowpilot.app.data.model.TriggerEvent.BLUETOOTH_CONNECTED, com.flowpilot.app.data.model.TriggerEvent.BLUETOOTH_DISCONNECTED) ||
                    allConditions.any { it.type == com.flowpilot.app.data.model.ConditionType.BLUETOOTH_DEVICE_CONNECTED || it.type == com.flowpilot.app.data.model.ConditionType.BLUETOOTH_DEVICE_DISCONNECTED }
                val hasNfcTagTrigger = rule.hasTrigger(com.flowpilot.app.data.model.TriggerEvent.NFC_TAG_SCANNED)
                val hasCallTrigger = rule.hasTrigger(com.flowpilot.app.data.model.TriggerEvent.CALL_RINGING, com.flowpilot.app.data.model.TriggerEvent.CALL_ANSWERED, com.flowpilot.app.data.model.TriggerEvent.CALL_OUTGOING, com.flowpilot.app.data.model.TriggerEvent.CALL_ENDED)
                val hasFlipTrigger = rule.hasTrigger(com.flowpilot.app.data.model.TriggerEvent.DEVICE_FLIPPED_DOWN, com.flowpilot.app.data.model.TriggerEvent.DEVICE_FLIPPED_UP)

                val required = requiredPermissions(rule)
                val triggerStatus = when {
                    hasWifiTriggerOrCond && !capabilities.hasWifiPermissions() -> CapabilityStatus.PERMISSION_REQUIRED
                    hasBluetoothTrigger && !capabilities.hasBluetoothAdapter() -> CapabilityStatus.UNSUPPORTED
                    hasBluetoothTrigger && !capabilities.hasBluetoothConnectPermission() -> CapabilityStatus.PERMISSION_REQUIRED
                    (hasNotificationListenerTrigger || PermissionKind.NOTIFICATION_LISTENER in required) && listenerStatus != CapabilityStatus.AVAILABLE -> listenerStatus
                    hasNfcTagTrigger && !capabilities.hasNfcHardware() -> CapabilityStatus.UNSUPPORTED
                    hasNfcTagTrigger && !capabilities.isNfcEnabled() -> CapabilityStatus.PERMISSION_REQUIRED
                    rule.hasTrigger(com.flowpilot.app.data.model.TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED) && !com.flowpilot.app.engine.MobileNetworkTracker.isSupported(getApplication<Application>()) -> CapabilityStatus.UNSUPPORTED
                    (hasCallTrigger || PermissionKind.PHONE_STATE in required) && !capabilities.hasReadPhoneStatePermission() -> CapabilityStatus.PERMISSION_REQUIRED
                    hasFlipTrigger && !capabilities.hasFlipSensors() -> CapabilityStatus.UNSUPPORTED
                    else -> CapabilityStatus.AVAILABLE
                }

                // Access the checks above do not cover: usage (app triggers/conditions), incoming SMS, geofence location.
                val missingAccess =
                    (PermissionKind.USAGE in required && !capabilities.hasUsageAccess()) ||
                        (PermissionKind.RECEIVE_SMS in required && !capabilities.hasReceiveSmsPermission()) ||
                        (PermissionKind.BACKGROUND_LOCATION in required &&
                            !(capabilities.hasBackgroundLocation() && capabilities.isLocationServiceEnabled()))
                val accessStatus =
                    if (missingAccess) CapabilityStatus.PERMISSION_REQUIRED else CapabilityStatus.AVAILABLE

                val allStatuses = actionStatuses + triggerStatus + accessStatus

                val aggregate = when {
                    allStatuses.any { it == CapabilityStatus.UNSUPPORTED } -> CapabilityStatus.UNSUPPORTED
                    allStatuses.any { it == CapabilityStatus.SHIZUKU_REQUIRED } -> CapabilityStatus.SHIZUKU_REQUIRED
                    allStatuses.any { it == CapabilityStatus.PERMISSION_REQUIRED } -> CapabilityStatus.PERMISSION_REQUIRED
                    allStatuses.any { it == CapabilityStatus.LISTENER_DISCONNECTED } -> CapabilityStatus.LISTENER_DISCONNECTED
                    else -> CapabilityStatus.AVAILABLE
                }
                AutomationUI(rule, aggregate, geofenceDiagnostics.value[rule.id])
            }
    }

    fun refreshPermissions() {
        val c = capabilities
        hasUsageAccess.value = c.hasUsageAccess()
        hasWriteSettings.value = c.hasWriteSettings()
        hasWriteSecureSettings.value = c.hasWriteSecureSettings()
        shizukuState.value = c.shizukuState()
        hasNotifications.value = if (Build.VERSION.SDK_INT >= 33) {
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
        hasNotificationPolicy.value = c.hasNotificationPolicyAccess()
        hasNotificationListener.value = c.hasNotificationListenerAccess()
        notificationListenerStatus.value = c.notificationListenerStatus()
        if (notificationListenerStatus.value == CapabilityStatus.LISTENER_DISCONNECTED) {
            com.flowpilot.app.engine.FlowPilotNotificationListener.ensureBound(app, force = true)
        }
        hasWifiPermissions.value = c.hasWifiPermissions()
        hasFineLocation.value = c.hasFineLocation()
        hasBackgroundLocation.value = c.hasBackgroundLocation()
        isLocationServiceEnabled.value = c.isLocationServiceEnabled()
        hasBluetoothConnectPermission.value = c.hasBluetoothConnectPermission()
        hasReadPhoneStatePermission.value = c.hasReadPhoneStatePermission()
        hasCallPhonePermission.value = c.hasCallPhonePermission()
        hasSendSmsPermission.value = c.hasSendSmsPermission()
        hasReceiveSmsPermission.value = c.hasReceiveSmsPermission()
        hasNfcHardware.value = c.hasNfcHardware()
        isNfcEnabled.value = c.isNfcEnabled()
        ignoresBatteryOptimizations.value = c.isIgnoringBatteryOptimizations()
        canScheduleExactAlarms.value = c.canScheduleExactAlarms()

        viewModelScope.launch { AutomationService.reconcileEnabled(app) }

        // Re-evaluate capability pills on every rule card immediately.
        viewModelScope.launch { remapRules(repository.automations.first()) }
    }

    /** Show the Shizuku grant dialog (requires Shizuku running). */
    fun requestShizukuPermission() {
        ShizukuShell.instance.requestPermission()
    }

    /** When Shizuku is ready and WRITE_SECURE_SETTINGS is missing, grant it through Shizuku. */
    fun grantSecureSettingsViaShizuku(done: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = ShizukuShell.instance.run("pm grant ${app.packageName} android.permission.WRITE_SECURE_SETTINGS").first == 0
            optimizeBackgroundWithShizuku()
            if (ok) refreshPermissions()
            done(ok)
        }
    }

    private fun optimizeBackgroundWithShizuku() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (ShizukuShell.instance.hasPermission()) {
                    CommandUserService.backgroundOptimizationCommands.forEach { ShizukuShell.instance.run(it) }
                }
            } catch (_: Throwable) {}
        }
    }

    fun addRule(
        name: String?,
        triggerEvent: com.flowpilot.app.data.model.TriggerEvent,
        appPackage: String,
        appName: String,
        actions: List<com.flowpilot.app.data.model.ActionType>,
        actionDelays: List<Int> = emptyList(),
        cooldownMinutes: Int = 0,
        flow: com.flowpilot.app.data.model.RuleFlow? = null,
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
        termux: com.flowpilot.app.data.model.TermuxCommand = com.flowpilot.app.data.model.TermuxCommand(),
        geofenceName: String = "",
        geofenceLatitude: Double = 0.0,
        geofenceLongitude: Double = 0.0,
        geofenceRadiusMeters: Int = 150,
        ruleId: String = UUID.randomUUID().toString(),
        onSaved: () -> Unit = {},
    ) {
        launchRulesWrite {
            repository.add(
                name = name.orEmpty(),
                triggerEvent = triggerEvent,
                appPackage = appPackage,
                appName = appName,
                actions = actions,
                actionDelays = actionDelays,
                cooldownMinutes = cooldownMinutes,
                flow = flow,
                label = label,
                flipScreenOffDetection = flipScreenOffDetection,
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
                phoneNumber = phoneNumber,
                smsSenderFilter = smsSenderFilter,
                smsMatchMode = smsMatchMode,
                smsKeyword = smsKeyword,
                smsRecipient = smsRecipient,
                smsMessage = smsMessage,
                clipboardText = clipboardText,
                termux = termux,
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
                id = ruleId,
            )
            startEngine()
            onSaved()
        }
    }

    /** Runs a rules write; unreadable stored rules refuse the write (raw data is backed up) instead of crashing. */
    private fun launchRulesWrite(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (_: AutomationRepository.CorruptRulesException) {
                android.util.Log.w("AppViewModel", "Rules write refused: stored rules unreadable")
            }
        }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        // The write re-encrypts every rule, so move the switch now; the stored value confirms it.
        automations.value = automations.value.map {
            if (it.rule.id == id) it.copy(rule = it.rule.copy(enabled = enabled)) else it
        }
        launchRulesWrite {
            repository.setEnabled(id, enabled)
            refreshPermissions()
            if (enabled) startEngine()
        }
    }

    fun duplicateRule(
        source: Automation,
        copyName: String,
        onResult: (Result<Automation>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(duplicateRuleResult { repository.duplicate(source.id, copyName) })
        }
    }

    fun updateRule(rule: Automation) {
        launchRulesWrite {
            repository.update(rule)
            refreshPermissions()
        }
    }

    fun delete(id: String) {
        launchRulesWrite { repository.delete(id) }
    }

    fun deleteMany(ids: Set<String>) {
        launchRulesWrite { repository.deleteMany(ids) }
    }

    fun clearHistory() {
        viewModelScope.launch { repository.clearHistory() }
    }

    fun clearSkippedTriggers() {
        viewModelScope.launch { repository.clearSkippedTriggers() }
    }

    fun startEngine() {
        viewModelScope.launch { AutomationService.setEnabled(app, true) }
    }

    fun stopEngine() {
        viewModelScope.launch { AutomationService.setEnabled(app, false) }
    }

    // Retained across configuration changes. Never store a password in saved instance state.
    internal data class BackupDocument(val name: String, val content: String, val count: Int)
    internal var pendingDocument: BackupDocument? = null

    internal suspend fun createDocument(password: String?, rules: List<Automation>? = null): BackupDocument? =
        withContext(Dispatchers.IO) {
            val targets = rules ?: repository.automations.first()
            if (targets.isEmpty()) return@withContext null
            val manager = com.flowpilot.app.data.backup.BackupManager
            val data = if (password == null) exportBackup(targets) else exportEncryptedBackup(targets, password)
            require(data.toByteArray().size <= manager.MAX_DOCUMENT_BYTES)
            BackupDocument(
                if (password == null) manager.generateBackupFileName() else manager.generateEncryptedBackupFileName(),
                data, targets.size,
            )
        }

    fun exportBackup(rules: List<Automation>? = null): String {
        val targets = rules ?: automations.value.map { it.rule }
        return com.flowpilot.app.data.backup.BackupManager.exportToString(targets)
    }

    fun exportEncryptedBackup(rules: List<Automation>? = null, password: String): String {
        val targets = rules ?: automations.value.map { it.rule }
        return com.flowpilot.app.data.backup.BackupManager.exportEncryptedToString(targets, password)
    }

    fun exportSingleRule(rule: Automation): String {
        return com.flowpilot.app.data.backup.BackupManager.exportSingleToString(rule)
    }

    fun exportSingleEncryptedRule(rule: Automation, password: String): String {
        return com.flowpilot.app.data.backup.BackupManager.exportEncryptedSingleToString(rule, password)
    }

    fun decryptEncryptedBackup(content: String, password: String): Result<List<Automation>> {
        return com.flowpilot.app.data.backup.BackupManager.parseEncryptedImport(content, password)
    }

    fun importRuleFromJson(
        rawJson: String,
        onResult: (JsonRuleImportOutcome) -> Unit,
    ) {
        val (rule, reason) = parseCreateRuleJsonForImport(rawJson)
        if (rule == null) {
            onResult(JsonRuleImportOutcome.Failure(reason ?: JsonRuleImportOutcome.Reason.UNKNOWN))
            return
        }
        viewModelScope.launch {
            try {
                val result = repository.importAutomations(listOf(rule), ImportStrategy.MERGE)
                val savedRule = result.importedRules.firstOrNull() ?: rule
                refreshPermissions()
                onResult(JsonRuleImportOutcome.Success(savedRule))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: IllegalArgumentException) {
                val failureReason = if (error.message?.contains("Too many automations") == true) {
                    JsonRuleImportOutcome.Reason.MAX_RULES_REACHED
                } else {
                    JsonRuleImportOutcome.Reason.INVALID_PARAMETERS
                }
                onResult(JsonRuleImportOutcome.Failure(failureReason))
            } catch (_: Exception) {
                onResult(JsonRuleImportOutcome.Failure(JsonRuleImportOutcome.Reason.UNKNOWN))
            }
        }
    }

    fun importAutomations(
        rules: List<Automation>,
        strategy: com.flowpilot.app.data.backup.ImportStrategy,
        onResult: (Result<AutomationRepository.ImportResult>) -> Unit,
    ) {
        viewModelScope.launch {
            if (rules.isEmpty()) {
                onResult(Result.failure(Exception("No automations found in backup")))
                return@launch
            }
            val result = runCatching { repository.importAutomations(rules, strategy) }
            if (result.isSuccess) refreshPermissions()
            onResult(result)
        }
    }

    fun importAutomations(
        jsonString: String,
        strategy: com.flowpilot.app.data.backup.ImportStrategy,
        onResult: (Result<AutomationRepository.ImportResult>) -> Unit,
    ) {
        viewModelScope.launch {
            val parseResult = com.flowpilot.app.data.backup.BackupManager.parseImport(jsonString)
            if (parseResult.isFailure) {
                onResult(Result.failure(parseResult.exceptionOrNull() ?: Exception("Unknown error")))
                return@launch
            }
            val importedRules = parseResult.getOrNull() ?: emptyList()
            if (importedRules.isEmpty()) {
                onResult(Result.failure(Exception("No automations found in backup")))
                return@launch
            }
            val result = runCatching { repository.importAutomations(importedRules, strategy) }
            if (result.isSuccess) refreshPermissions()
            onResult(result)
        }
    }

    fun shareRule(rule: Automation, password: String? = null) {
        try {
            val content = if (password != null) {
                exportSingleEncryptedRule(rule, password)
            } else {
                exportSingleRule(rule)
            }
            val fileName = if (password != null) {
                com.flowpilot.app.data.backup.BackupManager.generateEncryptedRuleFileName(rule.name)
            } else {
                com.flowpilot.app.data.backup.BackupManager.generateRuleFileName(rule.name)
            }
            val uri = com.flowpilot.app.data.backup.BackupManager.prepareShareFile(app, fileName, content)

            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = android.content.ClipData.newRawUri(fileName, uri)
                putExtra(Intent.EXTRA_SUBJECT, app.getString(R.string.backup_share_rule_subject, rule.name))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, app.getString(R.string.backup_share_rule_title)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(chooser)
        } catch (e: Exception) {
            android.util.Log.e("AppViewModel", "Unable to share rule backup")
        }
    }

    internal suspend fun backupChooser(document: BackupDocument): Intent = withContext(Dispatchers.IO) {
        val uri = com.flowpilot.app.data.backup.BackupManager.prepareShareFile(app, document.name, document.content)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, app.getString(R.string.backup_share_all_subject, document.count))
            clipData = android.content.ClipData.newRawUri(document.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(send, app.getString(R.string.settings_backup_title))
    }

    fun shareBackup(rules: List<Automation>? = null, password: String? = null) {
        viewModelScope.launch {
            try {
                val document = createDocument(password, rules) ?: return@launch
                app.startActivity(backupChooser(document).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                android.widget.Toast.makeText(app, R.string.backup_share_failed, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    /**
     * Executes only the provided rule's actions manually.
     * Bypasses triggers and conditions, does not alter lastTriggeredAt or enabled state.
     * Runs off the main dispatcher and invokes callback with overall result.
     */
    fun runRuleNow(rule: Automation, callback: (ManualRunResult) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = manualRunner.run(rule, appLanguage.value)
            withContext(Dispatchers.Main) {
                callback(result)
            }
        }
    }
}
