package com.flowpilot.app.actions

import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.NotificationDismissScope
import com.flowpilot.app.data.model.VibrationPattern
import com.flowpilot.app.data.model.SoundPreset
import kotlinx.serialization.Serializable

/** Result of attempting to execute an action. Kept honest — never claims success on a no-op. */
data class ActionResult(
    val success: Boolean,
    val message: String,
    val resultCode: ActionResultCode? = null,
    val resultArgs: List<String> = emptyList(),
    val diagnostic: ActionDiagnostic? = null,
    /** Optional stable reason; derived from [diagnostic]/[resultCode] when absent. */
    val reasonCode: com.flowpilot.app.diagnostics.ReasonCode? = null,
    /** Optional short, payload-free detail (sanitized again before storage). */
    val detail: String? = null,
)

/** Payload-free diagnostic metadata. Lengths are capped to avoid retaining unbounded input data. */
@Serializable
data class ActionDiagnostic(
    val reason: ActionDiagnosticReason,
    val expectedLength: Int? = null,
    val observedLength: Int? = null,
) {
    init {
        require(expectedLength == null || expectedLength in 0..1000)
        require(observedLength == null || observedLength in 0..1000)
    }
}

@Serializable
enum class ActionDiagnosticReason {
    MALFORMED_LINK,
    INVALID_LINK_COMPONENTS,
    UNSUPPORTED_LINK_HOST,
    INVALID_LINK_PATH,
    MISSING_VIDEO_ID,
    MULTIPLE_VIDEO_IDS,
    INVALID_VIDEO_ID_LENGTH,
    INVALID_VIDEO_ID_CHARACTERS,
    SHIZUKU_NOT_RUNNING,
    SHIZUKU_PERMISSION_REQUIRED,
    BLUETOOTH_PERMISSION_REQUIRED,
    SETTINGS_PERMISSION_REQUIRED,
    DND_PERMISSION_REQUIRED,
    VOLUME_PERMISSION_REQUIRED,
    VOLUME_BELOW_MINIMUM,
    SYSTEM_COMMAND_FAILED,
    STATE_UNAVAILABLE,
    STATE_MISMATCH,
    TARGET_APP_UNAVAILABLE,
    INVALID_INPUT,
    HANDLER_UNAVAILABLE,
    NOTIFICATION_PERMISSION_REQUIRED,
    PHONE_PERMISSION_REQUIRED,
    SMS_PERMISSION_REQUIRED,
    MEDIA_SESSION_UNAVAILABLE,
    NOT_NOTIFICATION_TRIGGER,
    NOTIFICATION_LISTENER_DISCONNECTED,
    NETWORK_TIMEOUT,
    NETWORK_FAILURE,
    CAMERA_PERMISSION_REQUIRED,
    OVERLAY_PERMISSION_REQUIRED,
    CAMERA_UNAVAILABLE,
    SCREEN_LOCKED,
    PHOTO_NOT_SAVED,
}

/** Locale-neutral outcome metadata persisted by execution history. */
@Serializable
enum class ActionResultCode {
    COMPLETED,
    STATE_ENABLED,
    STATE_DISABLED,
    NOTIFICATION_POSTED,
    SMS_SENT,
    PERMISSION_REQUIRED,
    EXECUTION_CANCELLED,
    REQUEST_UNVERIFIED,
    JSON_CONFIRMED,
    ALREADY_IN_STATE,
}

data class ActionParameters(
    /** Already rendered once; transient and never included in execution history. */
    val jsonCommandSource: String = "",
    /** Optional shared secret split from the rule source; never rendered or logged. */
    val jsonCommandToken: String = "",
    val notificationTitle: String = "",
    val notificationBody: String = "",
    val vibrationPattern: VibrationPattern = VibrationPattern.PULSE,
    val vibrationDurationMs: Int = 220,
    val vibrationAmplitude: Int = 180,
    val mediaVolumePercent: Int = 50,
    val notificationVolumePercent: Int = 50,
    val alarmVolumePercent: Int = 50,
    val mediaTargetPackage: String = "",
    val musicAppPackage: String = "",
    val musicQuery: String = "",
    val musicLink: String = "",
    val soundPreset: SoundPreset = SoundPreset.NOTIFICATION,
    val soundUri: String = "",
    val soundDurationMs: Int = 3_000,
    val soundStopOnUnlock: Boolean = false,
    val photoCamera: com.flowpilot.app.data.model.PhotoCamera = com.flowpilot.app.data.model.PhotoCamera.BACK,
    val photoMethod: com.flowpilot.app.data.model.PhotoMethod = com.flowpilot.app.data.model.PhotoMethod.AUTOMATIC,
    val photoMirror: Boolean = false,
    val launchPackage: String = "",
    val url: String = "",
    val ttsText: String = "",
    val ttsVoiceName: String = "",
    val ttsSpeechRate: Float = 1.0f,
    val ttsAudioFileName: String = "",
    /**
     * Set by [ActionParametersFactory] when the TTS template cannot produce speakable text.
     * The message is intentionally generic and never contains rendered template content.
     */
    val ttsTemplateError: String? = null,
    val alarmHour: Int = 7,
    val alarmMinute: Int = 0,
    val alarmDays: List<Int> = emptyList(),
    val alarmMessage: String = "",
    val timerDurationSeconds: Int = 300,
    val timerMessage: String = "",
    val calendarTitle: String = "",
    val calendarDescription: String = "",
    val calendarLocation: String = "",
    val calendarAccountName: String = "",
    val calendarAccountType: String = "",
    val calendarName: String = "",
    val calendarStartMillis: Long = 0L,
    val calendarEndMillis: Long = 0L,
    val calendarRepeat: String = "NONE",
    val calendarReminderMinutes: Int = -1,
    val webhookMethod: String = "POST",
    val webhookUrl: String = "",
    val webhookHeaders: String = "",
    val webhookBody: String = "",
    val webhookTimeoutSeconds: Int = 10,
    val phoneNumber: String = "",
    val screenBrightnessPercent: Int = 50,
    val variableName: String = "",
    val variableValue: String = "",
    val targetRuleName: String = "",
    val targetRuleEnabled: Boolean = true,
    /** 0 = no automatic revert. */
    val revertAfterMinutes: Int = 0,
    val forceStopPackage: String = "",
    val smsRecipient: String = "",
    val smsMessage: String = "",
    val dismissScope: NotificationDismissScope = NotificationDismissScope.THIS,
    /**
     * Transient identity of the notification that triggered the rule. Set only by the engine for
     * NOTIFICATION_RECEIVED events; never persisted, logged or shown in history.
     */
    val triggerNotificationKey: String = "",
    val triggerNotificationPackage: String = "",
    /** Rendered clipboard text; transient and never logged or written to execution history. */
    val clipboardText: String = "",
    val termux: com.flowpilot.app.data.model.TermuxCommand = com.flowpilot.app.data.model.TermuxCommand(),
    val termuxArguments: List<String>? = null,
    /** Null for rule actions. Set by JSON dispatch for message-supplied actions. */
    val termuxRemoteTokenMatched: Boolean? = null,
)

/** A capability-aware executor for one family of system actions. */
interface ActionExecutor {
    val supportedTypes: Set<ActionType>
    fun execute(action: ActionType, parameters: ActionParameters = ActionParameters()): ActionResult

    /** Executors that need to suspend (synthesis, IO) override this; the default stays synchronous. */
    suspend fun executeAsync(action: ActionType, parameters: ActionParameters): ActionResult =
        execute(action, parameters)
}
