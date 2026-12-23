@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.flowpilot.app.ui.screens

import com.flowpilot.app.data.model.*
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.draw.rotate
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flowpilot.app.R
import com.flowpilot.app.ui.components.RuleTileSwitch
import com.flowpilot.app.ui.components.addRuleTile
import com.flowpilot.app.ui.components.SecondaryActionButton
import androidx.compose.ui.text.style.TextOverflow
import com.flowpilot.app.ui.components.SectionHeader
import com.flowpilot.app.ui.util.automaticAutomationName
import com.flowpilot.app.ui.util.localizedDescription
import com.flowpilot.app.ui.util.localizedLabel
import android.content.Intent
import android.provider.Settings
import android.media.MediaMetadataRetriever
import android.media.RingtoneManager
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Tune
import kotlinx.coroutines.launch
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.AutomationPreset
import com.flowpilot.app.data.model.ConditionCombinator
import com.flowpilot.app.data.model.ConditionNode
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.RingerModeCondition
import com.flowpilot.app.data.model.RuleCondition
import com.flowpilot.app.data.model.flattenConditions
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.actions.MusicLinkValidator
import com.flowpilot.app.ui.components.rememberMusicAppAvailability
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.engine.isValidGeofenceConfig
import com.flowpilot.app.data.model.VibrationPattern
import com.flowpilot.app.data.model.SoundPreset
import com.flowpilot.app.actions.ActionParameters
import com.flowpilot.app.actions.SoundExecutor
import com.flowpilot.app.actions.TtsExecutor
import com.flowpilot.app.actions.TtsManager
import com.flowpilot.app.actions.VibrationExecutor
import com.flowpilot.app.actions.WebhookExecutor
import com.flowpilot.app.ui.AppViewModel
import com.flowpilot.app.ui.JsonRuleImportOutcome
import com.flowpilot.app.ui.components.ImportJsonDialog
import com.flowpilot.app.ui.components.ActionCardItem
import com.flowpilot.app.ui.components.ActionPicker
import com.flowpilot.app.ui.components.AppPicker
import com.flowpilot.app.ui.components.BluetoothDevicePickerField
import com.flowpilot.app.ui.components.ConditionPicker
import com.flowpilot.app.ui.components.SelectionRow
import com.flowpilot.app.ui.components.TriggerCardItem
import com.flowpilot.app.ui.components.TriggerPicker
import com.flowpilot.app.ui.components.TtsSettings
import com.flowpilot.app.ui.components.canSaveTtsConfiguration
import com.flowpilot.app.ui.components.WifiSsidPickerField
import com.flowpilot.app.ui.components.bringIntoViewOnFocusOrChange
import com.flowpilot.app.ui.components.rememberActionsReorderState
import com.flowpilot.app.ui.components.actionDragTarget
import com.flowpilot.app.ui.components.actionDragHandle
import androidx.compose.material.icons.filled.DragHandle
import com.flowpilot.app.engine.NfcTagUtils
import com.flowpilot.app.analysis.AutomationConflict
import com.flowpilot.app.analysis.AutomationConflictAnalyzer
import com.flowpilot.app.ui.components.ConflictWarningDialog
import com.flowpilot.app.ui.components.rememberCalendarSelectionState

@Composable
fun CreateScreen(
    vm: AppViewModel,
    initialPreset: com.flowpilot.app.data.model.AutomationPreset? = null,
    inspectRule: (Automation) -> Unit = {},
    importedRule: (Automation) -> Unit = inspectRule,
    showConflictWarning: Boolean = true,
    done: () -> Unit,
) {
    BackHandler(onBack = done)
    val context = LocalContext.current
    val view = LocalView.current
    val musicAppAvailable = rememberMusicAppAvailability()
    val calendarSelection = rememberCalendarSelectionState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val actionValidationTarget = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    var validationRequest by remember { mutableIntStateOf(0) }
    var actionValidationVisible by remember { mutableStateOf(false) }
    val existingRules by vm.automations.collectAsState()
    var pendingConflicts by remember { mutableStateOf<List<AutomationConflict>>(emptyList()) }
    var pendingCandidate by remember { mutableStateOf<Automation?>(null) }
    var pendingSave by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showRunConfirm by remember { mutableStateOf(false) }
    var flow by remember { mutableStateOf(com.flowpilot.app.data.model.RuleFlow()) }
    var event by remember { mutableStateOf(TriggerEvent.APP_OPENED) }
    val now = java.time.LocalTime.now()
    var scheduledMinute by remember { mutableIntStateOf(now.hour * 60 + now.minute) }
    var scheduledDays by remember { mutableStateOf(emptySet<Int>()) }
    var intervalMinutes by remember { mutableStateOf<Int?>(null) }
    var windowStartMinute by remember { mutableStateOf<Int?>(null) }
    var windowEndMinute by remember { mutableStateOf<Int?>(null) }
    var batteryLevel by remember { mutableIntStateOf(50) }
    var wifiSsid by remember { mutableStateOf("") }
    var bluetoothDeviceAddress by remember { mutableStateOf("") }
    var bluetoothDeviceName by remember { mutableStateOf("") }
    var nfcTagId by remember { mutableStateOf("") }
    var notificationAppPackage by remember { mutableStateOf("") }
    var notificationAppName by remember { mutableStateOf("") }
    var notificationKeyword by remember { mutableStateOf("") }
    var mediaTriggerPackage by remember { mutableStateOf("") }
    var mediaTargetPackage by remember { mutableStateOf("") }
    var musicAppPackage by remember { mutableStateOf("") }
    var musicQuery by remember { mutableStateOf("") }
    var musicLink by remember { mutableStateOf("") }
    var showMediaTargetApps by remember { mutableStateOf(false) }
    var phoneNumber by remember { mutableStateOf("") }
    var flipScreenOffDetection by remember { mutableStateOf(false) }
    var conditions by remember { mutableStateOf(emptyList<RuleCondition>()) }
    var conditionTree by remember { mutableStateOf<ConditionNode?>(null) }
    var showConditionPicker by remember { mutableStateOf(false) }
    var notificationTitle by remember { mutableStateOf("FlowPilot") }
    val defaultNotificationBody = stringResource(R.string.default_notification_body)
    var notificationBody by remember { mutableStateOf(defaultNotificationBody) }
    var vibrationPattern by remember { mutableStateOf(VibrationPattern.PULSE) }
    var vibrationDurationMs by remember { mutableIntStateOf(220) }
    var vibrationAmplitude by remember { mutableIntStateOf(180) }
    var mediaVolumePercent by remember { mutableIntStateOf(50) }
    var notificationVolumePercent by remember { mutableIntStateOf(50) }
    var alarmVolumePercent by remember { mutableIntStateOf(50) }
    var soundPreset by remember { mutableStateOf(SoundPreset.NOTIFICATION) }
    var soundUri by remember { mutableStateOf("") }
    var soundName by remember { mutableStateOf("") }
    var soundDurationMs by remember { mutableIntStateOf(3_000) }
    var soundStopOnUnlock by remember { mutableStateOf(false) }
    var launchPackage by remember { mutableStateOf("") }
    var launchAppName by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var alarmHour by remember { mutableIntStateOf(7) }
    var alarmMinute by remember { mutableIntStateOf(0) }
    var alarmMessage by remember { mutableStateOf("") }
    var alarmDays by remember { mutableStateOf<List<Int>>(emptyList()) }
    var showAlarmTimePicker by remember { mutableStateOf(false) }
    var calendarAccountName by remember { mutableStateOf("") }
    var calendarAccountType by remember { mutableStateOf("") }
    var calendarName by remember { mutableStateOf("") }
    var calendarTitle by remember { mutableStateOf("") }
    var calendarDescription by remember { mutableStateOf("") }
    var calendarLocation by remember { mutableStateOf("") }
    var calendarStartMillis by remember { mutableLongStateOf(0L) }
    var calendarEndMillis by remember { mutableLongStateOf(0L) }
    var calendarRepeat by remember { mutableStateOf("NONE") }
    var calendarReminderMinutes by remember { mutableIntStateOf(-1) }
    var timerDurationSeconds by remember { mutableIntStateOf(300) }
    var timerMessage by remember { mutableStateOf("") }
    var cooldownMinutes by remember { mutableIntStateOf(0) }
    var label by remember { mutableStateOf("") }
    var webhookMethod by remember { mutableStateOf("POST") }
    var webhookUrl by remember { mutableStateOf("") }
    var webhookHeaders by remember { mutableStateOf("") }
    var webhookBody by remember { mutableStateOf("") }
    var webhookTimeoutSeconds by remember { mutableIntStateOf(10) }
    var jsonCommandSource by remember { mutableStateOf("") }
    val newRuleId = remember { java.util.UUID.randomUUID().toString() }
    var tileSlot by remember { mutableStateOf<Int?>(null) }
    var tileIcon by remember { mutableStateOf(com.flowpilot.app.quicksettings.RuleTileIcons.DEFAULT) }
    var ttsText by remember { mutableStateOf("") }
    var ttsVoiceName by remember { mutableStateOf("") }
    var ttsSpeechRate by remember { mutableFloatStateOf(1.0f) }
    var ttsAudioFileName by remember { mutableStateOf("") }
    val ttsManager = remember(context) { TtsManager(context) }
    val previewTts = remember(context, ttsManager) { TtsExecutor(context, ttsManager) }
    DisposableEffect(previewTts) { onDispose { previewTts.stopPreview() } }
    val previewVibration = remember(context) { VibrationExecutor(context) }
    val previewSound = remember(context) { SoundExecutor(context) }
    val sourceSoundDurationMs = remember(soundPreset, soundUri) { soundSourceDurationMs(context, soundPreset, soundUri) }
    DisposableEffect(previewSound) { onDispose { previewSound.stopPreview() } }
    val soundPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        soundPreset = SoundPreset.CUSTOM
        soundUri = uri.toString()
        soundName = uri.lastPathSegment?.substringAfterLast('/') ?: "Custom audio"
        soundSourceDurationMs(context, SoundPreset.CUSTOM, uri.toString())?.let { soundDurationMs = it.coerceIn(1_000, 60_000) }
    }
    var lightLux by remember { mutableIntStateOf(50) }
    var shakeThreshold by remember { mutableFloatStateOf(com.flowpilot.app.data.model.Automation.DEFAULT_SHAKE_THRESHOLD) }
    var screenBrightnessPercent by remember { mutableIntStateOf(50) }
    var forceStopPackage by remember { mutableStateOf("") }
    var forceStopAppName by remember { mutableStateOf("") }
    var dismissScope by remember { mutableStateOf(com.flowpilot.app.data.model.NotificationDismissScope.THIS) }
    var showForceStopApps by remember { mutableStateOf(false) }
    var smsSenderFilter by remember { mutableStateOf("") }
    var smsMatchMode by remember { mutableStateOf(com.flowpilot.app.data.model.SmsMatchMode.CONTAINS) }
    var smsKeyword by remember { mutableStateOf("") }
    var smsRecipient by remember { mutableStateOf("") }
    var smsMessage by remember { mutableStateOf("") }
    var clipboardText by remember { mutableStateOf("") }
    var geofenceName by remember { mutableStateOf("") }
    var geofenceLatitude by remember { mutableStateOf(0.0) }
    var geofenceLongitude by remember { mutableStateOf(0.0) }
    var geofenceRadiusMeters by remember { mutableIntStateOf(150) }
    var actions by remember { mutableStateOf(emptyList<ActionType>()) }
    var actionDelays by remember { mutableStateOf(emptyList<Int>()) }
    val onReorderActions: (Int, Int) -> Unit = { fromIndex, toIndex ->
        if (fromIndex != toIndex && fromIndex in actions.indices && toIndex in actions.indices) {
            val newActions = actions.toMutableList()
            val item = newActions.removeAt(fromIndex)
            newActions.add(toIndex, item)
            actions = newActions

            val newDelays = actionDelays.toMutableList()
            while (newDelays.size < actions.size) newDelays.add(0)
            val delayItem = newDelays.removeAt(fromIndex)
            newDelays.add(toIndex, delayItem)
            actionDelays = newDelays
        }
    }
    val reorderState = rememberActionsReorderState(
        actionsCount = { actions.size },
        onReorder = onReorderActions,
    )
    var editingActionIndex by remember { mutableStateOf<Int?>(null) }
    var pkg by remember { mutableStateOf("") }
    var appName by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var showLaunchApps by remember { mutableStateOf(false) }
    var showActions by remember { mutableStateOf(false) }
    var showPresets by remember { mutableStateOf(false) }
    var showImportJson by remember { mutableStateOf(false) }
    var importJsonSubmitting by remember { mutableStateOf(false) }
    var importJsonError by remember { mutableStateOf<String?>(null) }

    var triggerItems by remember { mutableStateOf(emptyList<TriggerDefinition>()) }
    val triggerDefinitions = if (triggerItems.size > 1 || triggerItems.firstOrNull() is TriggerDefinition.DeviceState ||
        triggerItems.firstOrNull() is TriggerDefinition.MobileNetworkChanged ||
        (triggerItems.firstOrNull() as? TriggerDefinition.Notification)?.let { it.notificationTitleFilter.isNotEmpty() || it.notificationMessageFilter.isNotEmpty() || it.notificationTitleMatchMode != com.flowpilot.app.data.model.NotificationMatchMode.CONTAINS || it.notificationMessageMatchMode != com.flowpilot.app.data.model.NotificationMatchMode.CONTAINS } == true ||
        (triggerItems.firstOrNull() as? TriggerDefinition.Schedule)?.intervalMinutes != null
    ) TriggerDefinitions(items = triggerItems) else null
    val invalidAction = when {
                                    ActionType.CREATE_CALENDAR_EVENT in actions && (!calendarSelection.valid(calendarAccountName, calendarAccountType, calendarName) || !com.flowpilot.app.actions.CalendarExecutor.validEditorTimes(calendarStartMillis, calendarEndMillis)) -> ActionType.CREATE_CALENDAR_EVENT
                                    ActionType.LAUNCH_APP in actions && launchPackage.isEmpty() -> ActionType.LAUNCH_APP
                                    ActionType.FORCE_STOP_APP in actions && forceStopPackage.isEmpty() -> ActionType.FORCE_STOP_APP
                                    ActionType.OPEN_URL in actions && !isWebUrl(url) -> ActionType.OPEN_URL
                                    ActionType.MUSIC_SEARCH in actions && (!musicAppAvailable(musicAppPackage) || !MusicLinkValidator.isSupportedPackage(musicAppPackage) || musicQuery.isBlank()) -> ActionType.MUSIC_SEARCH
                                    ActionType.MUSIC_PLAY_LINK in actions && (!musicAppAvailable(musicAppPackage) || !MusicLinkValidator.isValidTemplate(musicAppPackage, musicLink)) -> ActionType.MUSIC_PLAY_LINK
                                    ActionType.HTTP_WEBHOOK in actions && (!isWebUrl(webhookUrl) || WebhookExecutor.validateHeaders(webhookHeaders) != null) -> ActionType.HTTP_WEBHOOK
                                    ActionType.EXECUTE_JSON_COMMAND in actions && (jsonCommandSource.isBlank() || jsonCommandSource.length > com.flowpilot.app.actions.TemplateRenderer.MAX_TEMPLATE_LENGTH) -> ActionType.EXECUTE_JSON_COMMAND
                                    ActionType.PLAY_SOUND in actions && soundPreset == SoundPreset.CUSTOM && soundUri.isEmpty() -> ActionType.PLAY_SOUND
                                    ActionType.SPEAK_TEXT in actions && !canSaveTtsConfiguration(ttsText, ttsSpeechRate, ttsAudioFileName, triggerItems.map { it.event }, ttsManager) -> ActionType.SPEAK_TEXT
                                    ActionType.DIAL_NUMBER in actions && phoneNumber.trim().isEmpty() -> ActionType.DIAL_NUMBER
                                    ActionType.CALL_NUMBER in actions && phoneNumber.trim().isEmpty() -> ActionType.CALL_NUMBER
                                    ActionType.SEND_SMS in actions && (smsRecipient.isBlank() || smsMessage.isBlank()) -> ActionType.SEND_SMS
                                    ActionType.DRAFT_SMS in actions && smsRecipient.isBlank() && smsMessage.isBlank() -> ActionType.DRAFT_SMS
                                    ActionType.DISMISS_NOTIFICATION in actions && triggerItems.none { it.event == com.flowpilot.app.data.model.TriggerEvent.NOTIFICATION_RECEIVED } -> ActionType.DISMISS_NOTIFICATION
                                    ActionType.COPY_TO_CLIPBOARD in actions && com.flowpilot.app.actions.ClipboardExecutor.validationReason(clipboardText) != null -> ActionType.COPY_TO_CLIPBOARD
                                    else -> null
                                }
    val actionValidationMessage = when (invalidAction) {
                                    ActionType.CREATE_CALENDAR_EVENT -> R.string.validation_action_calendar
                                    ActionType.LAUNCH_APP, ActionType.FORCE_STOP_APP -> R.string.validation_action_app
                                    ActionType.OPEN_URL -> R.string.validation_action_url
                                    ActionType.MUSIC_SEARCH, ActionType.MUSIC_PLAY_LINK -> R.string.validation_action_music
                                    ActionType.HTTP_WEBHOOK -> R.string.validation_action_webhook
                                    ActionType.EXECUTE_JSON_COMMAND -> R.string.validation_action_json
                                    ActionType.PLAY_SOUND -> R.string.validation_action_sound
                                    ActionType.SPEAK_TEXT -> R.string.validation_action_speech
                                    ActionType.DIAL_NUMBER, ActionType.CALL_NUMBER -> R.string.validation_action_phone
                                    ActionType.SEND_SMS, ActionType.DRAFT_SMS -> R.string.validation_action_sms
                                    ActionType.DISMISS_NOTIFICATION -> R.string.validation_action_dismiss_notification
                                    ActionType.COPY_TO_CLIPBOARD -> R.string.validation_action_clipboard
                                    else -> R.string.validation_action_generic
                                }

    val applyPreset: (com.flowpilot.app.data.model.AutomationPreset) -> Unit = { preset ->
        val t = preset.template
        name = t.name
        event = t.triggerEvent
        triggerItems = t.normalizedTriggers()
        pkg = t.appPackage
        appName = t.appName
        scheduledMinute = t.scheduledMinute
        scheduledDays = t.scheduledDays
        intervalMinutes = t.intervalMinutes
        windowStartMinute = t.windowStartMinute
        windowEndMinute = t.windowEndMinute
        batteryLevel = t.batteryLevel
        wifiSsid = t.wifiSsid
        bluetoothDeviceAddress = t.bluetoothDeviceAddress
        bluetoothDeviceName = t.bluetoothDeviceName
        nfcTagId = t.nfcTagId
        notificationAppPackage = t.notificationAppPackage
        notificationAppName = t.notificationAppName
        notificationKeyword = t.notificationKeyword
        mediaTriggerPackage = t.mediaTriggerPackage
        mediaTargetPackage = t.mediaTargetPackage
        musicAppPackage = t.musicAppPackage
        musicQuery = t.musicQuery
        musicLink = t.musicLink
        phoneNumber = t.phoneNumber
        flipScreenOffDetection = t.flipScreenOffDetection
        lightLux = t.lightLux
        shakeThreshold = t.shakeThreshold
        smsSenderFilter = t.smsSenderFilter
        smsMatchMode = t.smsMatchMode
        smsKeyword = t.smsKeyword
        smsRecipient = t.smsRecipient
        smsMessage = t.smsMessage
        clipboardText = t.clipboardText
        geofenceName = t.geofenceName
        geofenceLatitude = t.geofenceLatitude
        geofenceLongitude = t.geofenceLongitude
        geofenceRadiusMeters = t.geofenceRadiusMeters
        conditions = t.conditions
        conditionTree = t.conditionTree?.let { simplifyConditionTree(it) }
        actions = t.effectiveActions
        actionDelays = t.effectiveActionDelays
        cooldownMinutes = t.cooldownMinutes
        notificationTitle = t.notificationTitle
        notificationBody = t.notificationBody
        vibrationPattern = t.vibrationPattern
        vibrationDurationMs = t.vibrationDurationMs
        vibrationAmplitude = t.vibrationAmplitude
        mediaVolumePercent = t.mediaVolumePercent
        notificationVolumePercent = t.notificationVolumePercent
        alarmVolumePercent = t.alarmVolumePercent
        soundPreset = t.soundPreset
        soundUri = t.soundUri
        soundName = t.soundName
        soundDurationMs = t.soundDurationMs
        soundStopOnUnlock = t.soundStopOnUnlock
        launchPackage = t.launchPackage
        launchAppName = t.launchAppName
        url = t.url
        alarmHour = t.alarmHour
        alarmMinute = t.alarmMinute
        alarmMessage = t.alarmMessage
        alarmDays = t.alarmDays
        calendarAccountName = t.calendarAccountName
        calendarAccountType = t.calendarAccountType
        calendarName = t.calendarName
        calendarTitle = t.calendarTitle
        calendarDescription = t.calendarDescription
        calendarLocation = t.calendarLocation
        calendarStartMillis = t.calendarStartMillis
        calendarEndMillis = t.calendarEndMillis
        calendarRepeat = t.calendarRepeat
        calendarReminderMinutes = t.calendarReminderMinutes
        timerDurationSeconds = t.timerDurationSeconds
        timerMessage = t.timerMessage
        webhookMethod = t.webhookMethod
        webhookUrl = t.webhookUrl
        webhookHeaders = t.webhookHeaders
        webhookBody = t.webhookBody
        webhookTimeoutSeconds = t.webhookTimeoutSeconds
        jsonCommandSource = t.jsonCommandSource
        ttsText = t.ttsText
        ttsVoiceName = t.ttsVoiceName
        ttsSpeechRate = t.ttsSpeechRate
        ttsAudioFileName = t.ttsAudioFileName
        screenBrightnessPercent = t.screenBrightnessPercent
        forceStopPackage = t.forceStopPackage
        forceStopAppName = t.forceStopAppName
        dismissScope = t.dismissScope

        val localizedPresetTitle = context.getString(preset.titleRes)
        name = localizedPresetTitle
        if (wifiSsid == "Ev Wi-Fi") {
            wifiSsid = context.getString(R.string.preset_home_wifi_placeholder)
        }
        if (preset.id == "preset_sms_location_responder") {
            smsKeyword = context.getString(R.string.preset_sms_location_keyword)
            smsMessage = context.getString(R.string.preset_sms_location_message)
        }
        if (preset.id == "preset_full_battery") {
            notificationTitle = context.getString(R.string.preset_full_battery_notif_title)
            notificationBody = context.getString(R.string.preset_full_battery_notif_body)
        }

        scope.launch {
            snackbarHostState.showSnackbar(context.getString(R.string.preset_applied_snackbar, localizedPresetTitle))
        }
    }

    LaunchedEffect(initialPreset) {
        initialPreset?.let { applyPreset(it) }
    }

    if (showPresets) {
        com.flowpilot.app.ui.components.PresetsBottomSheet(
            onSelectPreset = { preset ->
                applyPreset(preset)
            },
            onDismiss = { showPresets = false },
        )
    }

    if (showImportJson) {
        ImportJsonDialog(
            isSubmitting = importJsonSubmitting,
            errorMessage = importJsonError,
            onErrorDismissed = { importJsonError = null },
            onImport = { rawJson ->
                importJsonSubmitting = true
                importJsonError = null
                vm.importRuleFromJson(rawJson) { outcome ->
                    importJsonSubmitting = false
                    when (outcome) {
                        is JsonRuleImportOutcome.Success -> {
                            showImportJson = false
                            importJsonError = null
                            android.widget.Toast.makeText(
                                context,
                                R.string.import_json_created_snackbar,
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                            importedRule(outcome.rule)
                        }
                        is JsonRuleImportOutcome.Failure -> {
                            val resId = when (outcome.reason) {
                                JsonRuleImportOutcome.Reason.INVALID_JSON -> R.string.import_json_error_invalid_json
                                JsonRuleImportOutcome.Reason.INPUT_TOO_LARGE -> R.string.import_json_error_too_large
                                JsonRuleImportOutcome.Reason.INVALID_SCHEMA -> R.string.import_json_error_invalid_schema
                                JsonRuleImportOutcome.Reason.UNSUPPORTED_VERSION -> R.string.import_json_error_unsupported_version
                                JsonRuleImportOutcome.Reason.UNSUPPORTED_ACTION -> R.string.import_json_error_unsupported_action
                                JsonRuleImportOutcome.Reason.NOT_CREATE_RULE -> R.string.import_json_error_not_create_rule
                                JsonRuleImportOutcome.Reason.INVALID_PARAMETERS -> R.string.import_json_error_invalid_parameters
                                JsonRuleImportOutcome.Reason.MAX_RULES_REACHED -> R.string.import_json_error_max_rules
                                JsonRuleImportOutcome.Reason.UNKNOWN -> R.string.import_json_error_unknown
                            }
                            importJsonError = context.getString(resId)
                        }
                    }
                }
            },
            onDismiss = {
                if (!importJsonSubmitting) {
                    showImportJson = false
                    importJsonError = null
                }
            },
        )
    }

    if (showLaunchApps) AppPicker(select = { p, n -> launchPackage = p; launchAppName = n; showLaunchApps = false }, selectedPackage = launchPackage, onDismiss = { showLaunchApps = false })
    if (showForceStopApps) AppPicker(select = { p, n -> forceStopPackage = p; forceStopAppName = n; showForceStopApps = false }, selectedPackage = forceStopPackage, onDismiss = { showForceStopApps = false })
    if (showMediaTargetApps) AppPicker(select = { p, _ -> mediaTargetPackage = p; showMediaTargetApps = false }, selectedPackage = mediaTargetPackage, onDismiss = { showMediaTargetApps = false })
    val excludedConditions = remember(triggerItems) { correspondingConditions(triggerItems) }
    if (showConditionPicker) {
        ConditionPickerDialog(
            excluded = excludedConditions,
            onAdd = { cond ->
                conditions = conditions + cond
                showConditionPicker = false
            },
            onDismiss = { showConditionPicker = false },
        )
    }
    if (showActions) {
        val currentSelected = editingActionIndex?.let { if (it < actions.size) actions[it] else null }
        ActionPicker(
            selected = currentSelected,
            unavailable = actions.toSet(),
            select = { chosen ->
                val idx = editingActionIndex
                if (idx != null && idx < actions.size) {
                    actions = actions.mapIndexed { i, a -> if (i == idx) chosen else a }
                } else {
                    actions = actions + chosen
                    actionDelays = actionDelays + 0
                }
                showActions = false
                editingActionIndex = null
            },
            onDismiss = {
                showActions = false
                editingActionIndex = null
            }
        )
    }
    if (showConflictWarning && pendingConflicts.isNotEmpty()) {
        ConflictWarningDialog(
            conflicts = pendingConflicts,
            onInspect = { id -> existingRules.firstOrNull { it.rule.id == id }?.rule?.let(inspectRule) },
            onOverride = {
                pendingCandidate?.let { candidate ->
                    val current = AutomationConflictAnalyzer.analyze(candidate, existingRules.map { it.rule })
                    if (current != pendingConflicts && current.isNotEmpty()) {
                        pendingConflicts = current
                    } else {
                        pendingSave?.invoke()
                        pendingCandidate = null
                        pendingSave = null
                        pendingConflicts = emptyList()
                    }
                }
            },
            onDismiss = { pendingCandidate = null; pendingSave = null; pendingConflicts = emptyList() },
        )
    }
    if (showAlarmTimePicker) {
        val alarmPickerState = rememberTimePickerState(alarmHour, alarmMinute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showAlarmTimePicker = false },
            confirmButton = { TextButton({ alarmHour = alarmPickerState.hour; alarmMinute = alarmPickerState.minute; showAlarmTimePicker = false }) { Text(stringResource(R.string.btn_ok)) } },
            dismissButton = { TextButton({ showAlarmTimePicker = false }) { Text(stringResource(R.string.btn_cancel)) } },
            text = { TimePicker(alarmPickerState) },
        )
    }

    if (showRunConfirm) {
        val hasDirectCall = actions.any { it == ActionType.CALL_NUMBER }
        val runConfirmDesc = stringResource(R.string.test_run_now_confirm_desc)
        val warning = if (hasDirectCall) stringResource(R.string.test_run_now_warning_call) else ""
        AlertDialog(
            onDismissRequest = { showRunConfirm = false },
            title = { Text(stringResource(R.string.test_run_now_confirm_title)) },
            text = {
                val invalidMusicLink = ActionType.MUSIC_PLAY_LINK in actions && !MusicLinkValidator.isValidTemplate(musicAppPackage, musicLink)
                val musicWarning = if (actions.any { it == ActionType.MUSIC_SEARCH || it == ActionType.MUSIC_PLAY_LINK }) stringResource(R.string.music_template_manual_warning) else ""
                Text(if (ActionType.CREATE_CALENDAR_EVENT in actions && !calendarSelection.valid(calendarAccountName, calendarAccountType, calendarName)) stringResource(R.string.calendar_selection_required) else if (ActionType.CREATE_CALENDAR_EVENT in actions && !com.flowpilot.app.actions.CalendarExecutor.validEditorTimes(calendarStartMillis, calendarEndMillis)) stringResource(R.string.calendar_invalid_range) else if (actions.any { it == ActionType.MUSIC_SEARCH || it == ActionType.MUSIC_PLAY_LINK } && !musicAppAvailable(musicAppPackage)) stringResource(R.string.music_app_unavailable) else if (invalidMusicLink) stringResource(R.string.music_link_invalid) else "$runConfirmDesc$warning$musicWarning")
            },
            confirmButton = {
                TextButton({
                    showRunConfirm = false
                    val currentFormRule = Automation(
                        flow = normalizedFlow(flow, actions),
                        id = newRuleId,
                        name = name.ifBlank { "New automation" },
                        enabled = true,
                        triggerEvent = event,
                        triggerDefinitions = triggerDefinitions,
                        appPackage = pkg,
                        appName = appName,
                        action = actions.firstOrNull() ?: ActionType.SHOW_NOTIFICATION,
                        actions = actions,
                        actionDelays = actions.indices.map { actionDelays.getOrElse(it) { 0 } },
                        scheduledMinute = scheduledMinute,
                        scheduledDays = scheduledDays,
                        intervalMinutes = intervalMinutes,
                        windowStartMinute = windowStartMinute,
                        windowEndMinute = windowEndMinute,
                        batteryLevel = batteryLevel,
                        wifiSsid = wifiSsid,
                        bluetoothDeviceAddress = bluetoothDeviceAddress,
                        bluetoothDeviceName = bluetoothDeviceName,
                        nfcTagId = nfcTagId.trim(),
                        flipScreenOffDetection = flipScreenOffDetection,
                        notificationAppPackage = notificationAppPackage,
                        notificationAppName = notificationAppName,
                        notificationKeyword = notificationKeyword,
                        mediaTriggerPackage = mediaTriggerPackage,
                        mediaTargetPackage = mediaTargetPackage,
                        musicAppPackage = musicAppPackage,
                        musicQuery = musicQuery,
                        musicLink = musicLink,
                        conditions = conditions,
                        conditionTree = conditionTree,
                        notificationTitle = notificationTitle,
                        notificationBody = notificationBody,
                        vibrationPattern = vibrationPattern,
                        vibrationDurationMs = vibrationDurationMs,
                        vibrationAmplitude = vibrationAmplitude,
                        mediaVolumePercent = mediaVolumePercent,
                        notificationVolumePercent = notificationVolumePercent,
                        alarmVolumePercent = alarmVolumePercent,
                        soundPreset = soundPreset,
                        soundUri = soundUri,
                        soundName = soundName,
                        soundDurationMs = soundDurationMs,
                        soundStopOnUnlock = soundStopOnUnlock,
                        launchPackage = launchPackage,
                        launchAppName = launchAppName,
                        url = url,
                        alarmHour = alarmHour,
                        alarmMinute = alarmMinute,
                        alarmMessage = alarmMessage,
                        alarmDays = alarmDays,
                        calendarAccountName = calendarAccountName,
                        calendarAccountType = calendarAccountType,
                        calendarName = calendarName,
                        calendarTitle = calendarTitle,
                        calendarDescription = calendarDescription,
                        calendarLocation = calendarLocation,
                        calendarStartMillis = calendarStartMillis,
                        calendarEndMillis = calendarEndMillis,
                        calendarRepeat = calendarRepeat,
                        calendarReminderMinutes = calendarReminderMinutes,
                        timerDurationSeconds = timerDurationSeconds,
                        timerMessage = timerMessage,
                        cooldownMinutes = cooldownMinutes,
                        label = label,
                        webhookMethod = webhookMethod,
                        webhookUrl = webhookUrl,
                        webhookHeaders = webhookHeaders,
                        webhookBody = webhookBody,
                        webhookTimeoutSeconds = webhookTimeoutSeconds,
                        jsonCommandSource = jsonCommandSource,
                        ttsText = ttsText,
                        ttsVoiceName = ttsVoiceName,
                        ttsSpeechRate = ttsSpeechRate,
                        ttsAudioFileName = ttsAudioFileName,
                        phoneNumber = phoneNumber.trim(),
                        smsSenderFilter = smsSenderFilter.trim(),
                        smsMatchMode = smsMatchMode,
                        smsKeyword = smsKeyword.trim(),
                        smsRecipient = smsRecipient.trim(),
                        smsMessage = smsMessage,
                        clipboardText = clipboardText,
                        lightLux = lightLux,
                        shakeThreshold = shakeThreshold,
                        screenBrightnessPercent = screenBrightnessPercent,
                        forceStopPackage = forceStopPackage,
                        forceStopAppName = forceStopAppName,
                        dismissScope = dismissScope,
                        geofenceName = geofenceName,
                        geofenceLatitude = geofenceLatitude,
                        geofenceLongitude = geofenceLongitude,
                        geofenceRadiusMeters = geofenceRadiusMeters,
                        createdAt = System.currentTimeMillis(),
                    )
                    vm.runRuleNow(currentFormRule) { result ->
                        scope.launch {
                            val msg = if (result.failureCount == 0) {
                                context.getString(R.string.test_run_executed_success, result.successCount)
                            } else {
                                context.getString(R.string.test_run_executed_errors, result.successCount, result.failureCount, result.failureMessages.joinToString(", "))
                            }
                            snackbarHostState.showSnackbar(msg)
                        }
                    }
                }, enabled = (ActionType.CREATE_CALENDAR_EVENT !in actions || (calendarSelection.valid(calendarAccountName, calendarAccountType, calendarName) && com.flowpilot.app.actions.CalendarExecutor.validEditorTimes(calendarStartMillis, calendarEndMillis))) && (actions.none { it == ActionType.MUSIC_SEARCH || it == ActionType.MUSIC_PLAY_LINK } || musicAppAvailable(musicAppPackage)) && (ActionType.MUSIC_PLAY_LINK !in actions || MusicLinkValidator.isValidTemplate(musicAppPackage, musicLink))) {
                    Text(stringResource(R.string.btn_run_now))
                }
            },
            dismissButton = {
                TextButton({ showRunConfirm = false }) { Text(stringResource(R.string.btn_cancel)) }
            },
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.create_title),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = { IconButton(done) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.content_desc_back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        Column(
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            var showAdvanced by remember { mutableStateOf(false) }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Card(
                    onClick = { showPresets = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Default.GridView,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.presets_banner_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(R.string.presets_banner_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Card(
                    onClick = {
                        importJsonError = null
                        showImportJson = true
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Default.DataObject,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.import_json_entry_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(R.string.import_json_entry_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
                    .bringIntoViewOnFocusOrChange(name),
                shape = RoundedCornerShape(16.dp),
                label = { Text(stringResource(R.string.automation_name_label)) },
                placeholder = { Text(if (triggerItems.isEmpty()) "" else if (appName.isNotEmpty()) stringResource(R.string.create_app_opened_placeholder, appName) else "${event.localizedLabel()}...") },
                singleLine = true,
            )

            if (actions.isNotEmpty() && triggerItems.isNotEmpty()) {
                // One-line rule summary: first trigger (+N more) → actions.
                val extraTriggers = triggerItems.size - 1
                val whenText = triggerItems.first().event.localizedLabel() +
                    if (extraTriggers > 0) " +$extraTriggers" else ""
                val doText = actions.map { it.localizedLabel() }.joinToString(", ")
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                ) {
                    Text(
                        "$whenText → $doText",
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            SectionHeader(
                title = stringResource(R.string.section_when),
                modifier = Modifier.padding(top = 10.dp, bottom = 10.dp),
            )
            com.flowpilot.app.ui.components.TriggerListEditor(triggerItems, validationRequest) { updated ->
                if (updated != triggerItems) flow = flow.copy(holdMinutes = emptyList())
                triggerItems = updated
                if (updated.isEmpty()) return@TriggerListEditor
                val first = Automation(id = "", name = "", createdAt = 0).withTrigger(updated.first())
                event = first.triggerEvent
                    pkg = first.appPackage
                    appName = first.appName
                    batteryLevel = first.batteryLevel
                    scheduledMinute = first.scheduledMinute
                    scheduledDays = first.scheduledDays
                    intervalMinutes = first.intervalMinutes
                    windowStartMinute = first.windowStartMinute
                    windowEndMinute = first.windowEndMinute
                    wifiSsid = first.wifiSsid
                    bluetoothDeviceAddress = first.bluetoothDeviceAddress
                    bluetoothDeviceName = first.bluetoothDeviceName
                    nfcTagId = first.nfcTagId
                    notificationAppPackage = first.notificationAppPackage
                    notificationAppName = first.notificationAppName
                    notificationKeyword = first.notificationKeyword
                    mediaTriggerPackage = first.mediaTriggerPackage
                    flipScreenOffDetection = first.flipScreenOffDetection
                    shakeThreshold = first.shakeThreshold
                    lightLux = first.lightLux
                    smsSenderFilter = first.smsSenderFilter
                    smsMatchMode = first.smsMatchMode
                    smsKeyword = first.smsKeyword
                    geofenceName = first.geofenceName
                    geofenceLatitude = first.geofenceLatitude
                    geofenceLongitude = first.geofenceLongitude
                    geofenceRadiusMeters = first.geofenceRadiusMeters
            }

            SectionHeader(
                title = stringResource(R.string.section_conditions_title),
                hint = stringResource(R.string.section_conditions_hint),
                modifier = Modifier.padding(top = 26.dp, bottom = 10.dp),
            )

            ConditionsSection(
                excludedConditions = excludedConditions,
                conditions = conditions,
                conditionTree = conditionTree,
                onAddCondition = { showConditionPicker = true },
                onRemoveCondition = { index ->
                    conditions = conditions.filterIndexed { i, _ -> i != index }
                },
                onUpdateCondition = { index, updated ->
                    conditions = conditions.mapIndexed { i, c -> if (i == index) updated else c }
                },
                onTreeChange = { tree ->
                    conditionTree = tree
                    // Legacy readers/exports keep a flat list; the tree stays authoritative when present.
                    conditions = tree?.flattenConditions().orEmpty()
                },
            )

            FlowOptions(flow = flow, onChange = { flow = it }, triggers = triggerItems, configuredActions = actions)

            if (actions.size > 1) {
                SectionHeader(
                    title = stringResource(R.string.section_do, actions.size),
                    modifier = Modifier.padding(top = 26.dp, bottom = 10.dp),
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.DragHandle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                stringResource(R.string.hold_to_reorder),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                )
            } else {
                SectionHeader(
                    title = stringResource(if (actions.isEmpty()) R.string.section_do_empty else R.string.section_do_single),
                    modifier = Modifier.padding(top = 26.dp, bottom = 10.dp),
                )
            }

            if (actionValidationVisible && actions.isEmpty()) {
                Text(stringResource(actionValidationMessage), color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.bringIntoViewRequester(actionValidationTarget))
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                actions.forEachIndexed { index, act ->
                    key(act) {
                        if (actionValidationVisible && act == invalidAction) {
                            Text(stringResource(actionValidationMessage), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.bringIntoViewRequester(actionValidationTarget))
                        }
                        ActionCardItem(
                            index = index,
                            action = act,
                            delaySeconds = actionDelays.getOrElse(index) { 0 },
                            totalActions = actions.size,
                            triggerEvents = triggerItems.map { it.event },
                            cardModifier = Modifier.actionDragTarget(index, reorderState).then(
                                if (actionValidationVisible && act == invalidAction) Modifier.border(1.dp, MaterialTheme.colorScheme.error, RoundedCornerShape(18.dp)) else Modifier),
                            dragModifier = Modifier.actionDragHandle({ index }, reorderState),
                            isDragging = reorderState.draggedIndex == index,
                            onMoveUp = if (index > 0) { { onReorderActions(index, index - 1) } } else null,
                            onMoveDown = if (index < actions.size - 1) { { onReorderActions(index, index + 1) } } else null,
                            onDelayChange = { newDelay ->
                                val safeDelay = newDelay.coerceIn(0, 300)
                                val currentList = actionDelays.toMutableList()
                                while (currentList.size <= index) currentList.add(0)
                                currentList[index] = safeDelay
                                actionDelays = currentList
                            },
                            onChangeAction = {
                                editingActionIndex = index
                                showActions = true
                            },
                            onRemoveAction = {
                                actions = actions.filterIndexed { i, _ -> i != index }
                                actionDelays = actionDelays.filterIndexed { i, _ -> i != index }
                            },
                            // Notification
                            notificationTitle = notificationTitle,
                            notificationBody = notificationBody,
                            onNotificationTitleChange = { notificationTitle = it },
                            onNotificationBodyChange = { notificationBody = it },
                            // Vibration
                            vibrationPattern = vibrationPattern,
                            vibrationDurationMs = vibrationDurationMs,
                            vibrationAmplitude = vibrationAmplitude,
                            onVibrationPatternChange = { vibrationPattern = it },
                            onVibrationDurationChange = { vibrationDurationMs = it },
                            onVibrationAmplitudeChange = { vibrationAmplitude = it },
                            onPreviewVibration = { pattern, dur, amp ->
                                previewVibration.execute(
                                    ActionType.VIBRATE,
                                    ActionParameters(vibrationPattern = pattern, vibrationDurationMs = dur, vibrationAmplitude = amp),
                                )
                            },
                            // Sound
                            soundPreset = soundPreset,
                            soundName = soundName,
                            soundDurationMs = soundDurationMs,
                            sourceSoundDurationMs = sourceSoundDurationMs,
                            onSoundPresetChange = { preset ->
                                soundPreset = preset
                                if (preset != SoundPreset.CUSTOM) soundUri = ""
                            },
                            onSoundDurationChange = { soundDurationMs = it },
                            soundStopOnUnlock = soundStopOnUnlock,
                            onSoundStopOnUnlockChange = { soundStopOnUnlock = it },
                            onPreviewSound = {
                                previewSound.execute(
                                    ActionType.PLAY_SOUND,
                                    ActionParameters(soundPreset = soundPreset, soundUri = soundUri, soundDurationMs = soundDurationMs, soundStopOnUnlock = soundStopOnUnlock),
                                )
                            },
                            onStopPreviewSound = previewSound::stopPreview,
                            onChooseCustomSound = { soundPicker.launch(arrayOf("audio/*")) },
                            // Volume
                            mediaVolumePercent = mediaVolumePercent,
                            onMediaVolumeChange = { mediaVolumePercent = it },
                            notificationVolumePercent = notificationVolumePercent,
                            onNotificationVolumeChange = { notificationVolumePercent = it },
                            alarmVolumePercent = alarmVolumePercent,
                            onAlarmVolumeChange = { alarmVolumePercent = it },
                            // Launch app
                            launchAppName = launchAppName,
                            launchPackage = launchPackage,
                            onChooseLaunchApp = { showLaunchApps = true },
                            mediaTargetPackage = mediaTargetPackage,
                            onChooseMediaTarget = { showMediaTargetApps = true },
                            onClearMediaTarget = { mediaTargetPackage = "" },
                            musicAppPackage = musicAppPackage,
                            onMusicAppPackageChange = { musicAppPackage = it },
                            musicQuery = musicQuery,
                            onMusicQueryChange = { musicQuery = it },
                            musicLink = musicLink,
                            onMusicLinkChange = { musicLink = it },
                            // URL
                            url = url,
                            onUrlChange = { url = it },
                            // Alarm
                            alarmHour = alarmHour,
                            alarmMinute = alarmMinute,
                            alarmMessage = alarmMessage,
                            alarmDays = alarmDays,
                            onChooseAlarmTime = { showAlarmTimePicker = true },
                            onAlarmMessageChange = { alarmMessage = it },
                            onAlarmDaysChange = { alarmDays = it },
                            calendarSelection = calendarSelection,
                            calendarAccountName = calendarAccountName,
                            calendarAccountType = calendarAccountType,
                            calendarName = calendarName,
                            onCalendarSelect = { calendarAccountName = it.accountName; calendarAccountType = it.accountType; calendarName = it.name },
                            calendarTitle = calendarTitle,
                            calendarDescription = calendarDescription,
                            calendarLocation = calendarLocation,
                            calendarStartMillis = calendarStartMillis,
                            calendarEndMillis = calendarEndMillis,
                            calendarRepeat = calendarRepeat,
                            calendarReminderMinutes = calendarReminderMinutes,
                            onCalendarTitleChange = { calendarTitle = it },
                            onCalendarDescriptionChange = { calendarDescription = it },
                            onCalendarLocationChange = { calendarLocation = it },
                            onCalendarStartChange = { calendarStartMillis = it },
                            onCalendarEndChange = { calendarEndMillis = it },
                            onCalendarRepeatChange = { calendarRepeat = it },
                            onCalendarReminderMinutesChange = { calendarReminderMinutes = it },
                            // Timer
                            timerDurationSeconds = timerDurationSeconds,
                            timerMessage = timerMessage,
                            onTimerDurationChange = { timerDurationSeconds = it },
                            onTimerMessageChange = { timerMessage = it },
                            // Webhook
                            webhookMethod = webhookMethod,
                            webhookUrl = webhookUrl,
                            webhookHeaders = webhookHeaders,
                            webhookBody = webhookBody,
                            webhookTimeoutSeconds = webhookTimeoutSeconds,
                            onWebhookMethodChange = { webhookMethod = it },
                            onWebhookUrlChange = { webhookUrl = it },
                            onWebhookHeadersChange = { webhookHeaders = it },
                            onWebhookBodyChange = { webhookBody = it },
                            onWebhookTimeoutChange = { webhookTimeoutSeconds = it },
                            jsonCommandSource = jsonCommandSource,
                            onJsonCommandSourceChange = { jsonCommandSource = it },
                            // TTS
                            ttsContent = {
                                TtsSettings(
                                    text = ttsText,
                                    voiceName = ttsVoiceName,
                                    speechRate = ttsSpeechRate,
                                    audioFileName = ttsAudioFileName,
                                    triggerEvents = triggerItems.map { it.event },
                                    setText = { ttsText = it },
                                    setVoiceName = { ttsVoiceName = it },
                                    setSpeechRate = { ttsSpeechRate = it },
                                    ttsManager = ttsManager,
                                    ttsExecutor = previewTts,
                                )
                            },
                            // Phone
                            phoneNumber = phoneNumber,
                            onPhoneNumberChange = { phoneNumber = it },
                            // Brightness
                            screenBrightnessPercent = screenBrightnessPercent,
                            onScreenBrightnessChange = { screenBrightnessPercent = it },
                            // Force stop app
                            forceStopAppName = forceStopAppName,
                            forceStopPackage = forceStopPackage,
                            dismissScope = dismissScope,
                            onDismissScopeChange = { dismissScope = it },
                            onOpenForceStopAppPicker = { showForceStopApps = true },
                            // SMS
                            smsRecipient = smsRecipient,
                            onSmsRecipientChange = { smsRecipient = it },
                            smsMessage = smsMessage,
                            onSmsMessageChange = { smsMessage = it },
                            clipboardText = clipboardText,
                            onClipboardTextChange = { clipboardText = it },
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        editingActionIndex = null
                        showActions = true
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.btn_add_action))
                }
                if (actions.isNotEmpty() && triggerItems.isNotEmpty()) {
                    SecondaryActionButton(
                        onClick = { showRunConfirm = true },
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_test))
                    }
                }
            }

            ElseActions(flow = flow, onChange = { flow = it }, configuredActions = actions)

            Spacer(Modifier.height(16.dp))

            val advancedChevronRotation by animateFloatAsState(
                targetValue = if (showAdvanced) 180f else 0f,
                animationSpec = tween(durationMillis = 250, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
                label = "advancedChevronRotation",
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAdvanced = !showAdvanced }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Tune, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        val cdText = if (cooldownMinutes == 0) stringResource(R.string.cooldown_none) else "${cooldownMinutes}m"
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.advanced_options), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                stringResource(R.string.cooldown_prefix, cdText),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.rotate(advancedChevronRotation),
                        )
                    }
                    AnimatedVisibility(
                        visible = showAdvanced,
                        enter = expandVertically(
                            animationSpec = tween(durationMillis = 350, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
                        ) + fadeIn(
                            animationSpec = tween(durationMillis = 250)
                        ),
                        exit = shrinkVertically(
                            animationSpec = tween(durationMillis = 250, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
                        ) + fadeOut(
                            animationSpec = tween(durationMillis = 150)
                        ),
                    ) {
                        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                            RuleCooldownSettings(cooldownMinutes) { cooldownMinutes = it }
                            Spacer(Modifier.height(12.dp))
                            RuleLabelField(label) { label = it }
                            Spacer(Modifier.height(12.dp))
                            RuleTileSwitch(tileSlot, tileIcon, existingRules.map { it.rule }, { tileIcon = it }) { tileSlot = it }
                        }
                    }
                }
            }

            Spacer(Modifier.height(28.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(done, Modifier.weight(1f).height(50.dp), shape = RoundedCornerShape(16.dp)) { Text(stringResource(R.string.btn_cancel)) }
                Button(
                    onClick = {
                        if (hasIncompleteCondition(conditions, conditionTree)) {
                            android.widget.Toast.makeText(context, R.string.condition_incomplete, android.widget.Toast.LENGTH_LONG).show()
                            return@Button
                        }
                        val valid = triggerItems.isNotEmpty() && triggerItems.all { it.isValidTriggerDefinition() } &&
                            (ActionType.CREATE_CALENDAR_EVENT !in actions || (calendarSelection.valid(calendarAccountName, calendarAccountType, calendarName) && com.flowpilot.app.actions.CalendarExecutor.validEditorTimes(calendarStartMillis, calendarEndMillis))) &&
                            (ActionType.LAUNCH_APP !in actions || launchPackage.isNotEmpty()) &&
                            (ActionType.FORCE_STOP_APP !in actions || forceStopPackage.isNotEmpty()) &&
                            (ActionType.OPEN_URL !in actions || isWebUrl(url)) &&
                            (actions.none { it == ActionType.MUSIC_SEARCH || it == ActionType.MUSIC_PLAY_LINK } || musicAppAvailable(musicAppPackage)) &&
                            (ActionType.MUSIC_SEARCH !in actions || (MusicLinkValidator.isSupportedPackage(musicAppPackage) && musicQuery.isNotBlank())) &&
                            (ActionType.MUSIC_PLAY_LINK !in actions || MusicLinkValidator.isValidTemplate(musicAppPackage, musicLink)) &&
                            (ActionType.HTTP_WEBHOOK !in actions || (isWebUrl(webhookUrl) && WebhookExecutor.validateHeaders(webhookHeaders) == null)) &&
                            (ActionType.EXECUTE_JSON_COMMAND !in actions || (jsonCommandSource.isNotBlank() && jsonCommandSource.length <= com.flowpilot.app.actions.TemplateRenderer.MAX_TEMPLATE_LENGTH)) &&
                            (ActionType.PLAY_SOUND !in actions || soundPreset != SoundPreset.CUSTOM || soundUri.isNotEmpty()) &&
                            (ActionType.SPEAK_TEXT !in actions || canSaveTtsConfiguration(ttsText, ttsSpeechRate, ttsAudioFileName, triggerItems.map { it.event }, ttsManager)) &&
                            (ActionType.DIAL_NUMBER !in actions && ActionType.CALL_NUMBER !in actions || phoneNumber.trim().isNotEmpty()) &&
                            (ActionType.SEND_SMS !in actions || (smsRecipient.trim().isNotEmpty() && smsMessage.trim().isNotEmpty())) &&
                            (ActionType.DRAFT_SMS !in actions || (smsRecipient.trim().isNotEmpty() || smsMessage.trim().isNotEmpty())) &&
                            (ActionType.DISMISS_NOTIFICATION !in actions || triggerItems.any { it.event == com.flowpilot.app.data.model.TriggerEvent.NOTIFICATION_RECEIVED }) &&
                            (ActionType.COPY_TO_CLIPBOARD !in actions || com.flowpilot.app.actions.ClipboardExecutor.validationReason(clipboardText) == null) &&
                            actions.isNotEmpty()
                        if (!valid) {
                            if (triggerItems.isEmpty() || triggerItems.any { !it.isValidTriggerDefinition() }) {
                                validationRequest++
                            } else {
                                actionValidationVisible = true
                                view.announceForAccessibility(context.getString(actionValidationMessage))
                                scope.launch {
                                    androidx.compose.runtime.withFrameNanos { }
                                    actionValidationTarget.bringIntoView()
                                }
                            }
                            return@Button
                        }
                        actionValidationVisible = false
                        val finalName = name.ifBlank {
                            automaticAutomationName(
                                context = context,
                                trigger = event,
                                actions = actions,
                                appName = appName,
                                appPackage = pkg,
                                scheduledMinute = scheduledMinute,
                                batteryLevel = batteryLevel,
                                wifiSsid = wifiSsid,
                                bluetoothDeviceName = bluetoothDeviceName,
                                bluetoothDeviceAddress = bluetoothDeviceAddress,
                                nfcTagId = nfcTagId.trim(),
                                notificationAppName = notificationAppName,
                                notificationAppPackage = notificationAppPackage,
                                lightLux = lightLux,
                                geofenceName = geofenceName,
                                geofenceRadiusMeters = geofenceRadiusMeters,
                                intervalMinutes = intervalMinutes,
                                windowStartMinute = windowStartMinute,
                                windowEndMinute = windowEndMinute,
                            )
                        }
                        val conflictCandidate = Automation(
                            flow = normalizedFlow(flow, actions),
                            id = newRuleId,
                            name = finalName,
                            triggerEvent = event,
                        triggerDefinitions = triggerDefinitions,
                            appPackage = pkg,
                            scheduledMinute = scheduledMinute,
                            scheduledDays = scheduledDays,
                            intervalMinutes = intervalMinutes,
                            windowStartMinute = windowStartMinute,
                            windowEndMinute = windowEndMinute,
                            batteryLevel = batteryLevel,
                            wifiSsid = wifiSsid,
                            bluetoothDeviceAddress = bluetoothDeviceAddress,
                            nfcTagId = nfcTagId.trim(),
                            notificationAppPackage = notificationAppPackage,
                            notificationKeyword = notificationKeyword,
                            mediaTriggerPackage = mediaTriggerPackage,
                            mediaTargetPackage = mediaTargetPackage,
                            conditions = conditions,
                            conditionTree = conditionTree,
                            lightLux = lightLux,
                            shakeThreshold = shakeThreshold,
                            smsSenderFilter = smsSenderFilter.trim(),
                            smsMatchMode = smsMatchMode,
                            smsKeyword = smsKeyword.trim(),
                            geofenceLatitude = geofenceLatitude,
                            geofenceLongitude = geofenceLongitude,
                            geofenceRadiusMeters = geofenceRadiusMeters,
                            action = actions.firstOrNull() ?: ActionType.NFC_ON,
                            actions = actions,
                            createdAt = System.currentTimeMillis(),
                        )
                        val saveRule = {
                            vm.addRule(
                                name = finalName,
                                triggerEvent = event,
                        triggerDefinitions = triggerDefinitions,
                                appPackage = pkg,
                                appName = appName,
                                actions = actions,
                                actionDelays = actionDelays,
                                cooldownMinutes = cooldownMinutes,
                                flow = normalizedFlow(flow, actions),
                                label = label,
                                flipScreenOffDetection = flipScreenOffDetection,
                                scheduledMinute = scheduledMinute,
                                scheduledDays = scheduledDays,
                                batteryLevel = batteryLevel,
                                wifiSsid = wifiSsid,
                                bluetoothDeviceAddress = bluetoothDeviceAddress,
                                bluetoothDeviceName = bluetoothDeviceName,
                                nfcTagId = nfcTagId.trim(),
                                notificationAppPackage = notificationAppPackage,
                                notificationAppName = notificationAppName,
                                notificationKeyword = notificationKeyword,
                                mediaTriggerPackage = mediaTriggerPackage,
                                mediaTargetPackage = mediaTargetPackage,
                                musicAppPackage = musicAppPackage,
                                musicQuery = musicQuery,
                                musicLink = musicLink,
                                conditions = conditions,
                                conditionTree = conditionTree,
                                notificationTitle = notificationTitle,
                                notificationBody = notificationBody,
                                vibrationPattern = vibrationPattern,
                                vibrationDurationMs = vibrationDurationMs,
                                vibrationAmplitude = vibrationAmplitude,
                                mediaVolumePercent = mediaVolumePercent,
                                notificationVolumePercent = notificationVolumePercent,
                                alarmVolumePercent = alarmVolumePercent,
                                soundPreset = soundPreset,
                                soundUri = soundUri,
                                soundName = soundName,
                                soundDurationMs = soundDurationMs,
                                soundStopOnUnlock = soundStopOnUnlock,
                                launchPackage = launchPackage,
                                launchAppName = launchAppName,
                                url = url,
                                ttsText = ttsText,
                                ttsVoiceName = ttsVoiceName,
                                ttsSpeechRate = ttsSpeechRate,
                                ttsAudioFileName = ttsAudioFileName,
                                alarmHour = alarmHour,
                                alarmMinute = alarmMinute,
                                alarmMessage = alarmMessage,
                                alarmDays = alarmDays,
                                calendarAccountName = calendarAccountName,
                                calendarAccountType = calendarAccountType,
                                calendarName = calendarName,
                                calendarTitle = calendarTitle,
                                calendarDescription = calendarDescription,
                                calendarLocation = calendarLocation,
                                calendarStartMillis = calendarStartMillis,
                                calendarEndMillis = calendarEndMillis,
                                calendarRepeat = calendarRepeat,
                                calendarReminderMinutes = calendarReminderMinutes,
                                timerDurationSeconds = timerDurationSeconds,
                                timerMessage = timerMessage,
                                webhookMethod = webhookMethod,
                                webhookUrl = webhookUrl,
                                webhookHeaders = webhookHeaders,
                                webhookBody = webhookBody,
                                webhookTimeoutSeconds = webhookTimeoutSeconds,
                                jsonCommandSource = jsonCommandSource,
                                phoneNumber = phoneNumber.trim(),
                                smsSenderFilter = smsSenderFilter.trim(),
                                smsMatchMode = smsMatchMode,
                                smsKeyword = smsKeyword.trim(),
                                smsRecipient = smsRecipient.trim(),
                                smsMessage = smsMessage,
                                clipboardText = clipboardText,
                                lightLux = lightLux,
                                shakeThreshold = shakeThreshold,
                                screenBrightnessPercent = screenBrightnessPercent,
                                forceStopPackage = forceStopPackage,
                                forceStopAppName = forceStopAppName,
                                dismissScope = dismissScope,
                                geofenceName = geofenceName,
                                geofenceLatitude = geofenceLatitude,
                                geofenceLongitude = geofenceLongitude,
                                geofenceRadiusMeters = geofenceRadiusMeters,
                                ruleId = newRuleId,
                                onSaved = { tileSlot?.let { addRuleTile(context, it, newRuleId, finalName, tileIcon) } },
                            )
                            done()
                        }
                        val conflicts = AutomationConflictAnalyzer.analyze(conflictCandidate, existingRules.map { it.rule })
                        if (conflicts.isEmpty()) saveRule()
                        else {
                            pendingCandidate = conflictCandidate
                            pendingSave = saveRule
                            pendingConflicts = conflicts
                        }
                    },
                    modifier = Modifier.weight(1f).height(50.dp),
                    enabled = triggerItems.isNotEmpty() && actions.isNotEmpty(),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(stringResource(R.string.btn_save))
                }
            }
        }
    }
}
}

@Composable
fun PhoneCallTriggerExplanation() {
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.create_phone_filter_unavailable),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun DeviceFlipTriggerSettings(
    allowScreenOff: Boolean,
    onToggleAllowScreenOff: (Boolean) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        stringResource(R.string.create_allow_screen_off_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        if (allowScreenOff) stringResource(R.string.create_screen_off_on_desc)
                        else stringResource(R.string.create_screen_off_off_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                com.flowpilot.app.ui.components.FollowSwitch(allowScreenOff, onToggleAllowScreenOff)
            }
            if (allowScreenOff) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.battery_notice_text),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun PhoneActionSettings(
    actionType: ActionType,
    phoneNumber: String,
    onPhoneNumberChange: (String) -> Unit,
) {
    Text(
        if (actionType == ActionType.CALL_NUMBER) stringResource(R.string.create_call_recipient) else stringResource(R.string.create_dialer_number),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 16.dp),
    )
    if (actionType == ActionType.CALL_NUMBER) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)),
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.phone_call_action_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
    OutlinedTextField(
        value = phoneNumber,
        onValueChange = onPhoneNumberChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .bringIntoViewOnFocusOrChange(phoneNumber),
        shape = RoundedCornerShape(16.dp),
        label = { Text(stringResource(R.string.trigger_phone_number_label)) },
        placeholder = { Text("+905551234567") },
        singleLine = true,
    )
}

@Composable
fun NfcTagTriggerSettings(
    tagId: String,
    onTagIdChange: (String) -> Unit,
) {
    Text(stringResource(R.string.trigger_nfc_title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
    OutlinedTextField(
        value = tagId,
        onValueChange = { onTagIdChange(it.uppercase()) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .bringIntoViewOnFocusOrChange(tagId),
        shape = RoundedCornerShape(16.dp),
        label = { Text(stringResource(R.string.trigger_nfc_label)) },
        placeholder = { Text(stringResource(R.string.trigger_nfc_placeholder)) },
        supportingText = {
            Text(stringResource(R.string.trigger_nfc_help))
        },
        singleLine = true,
    )
}

@Composable
fun ActionDelaySetting(
    delaySeconds: Int,
    onDelayChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = if (delaySeconds > 0) stringResource(R.string.action_delay_before, delaySeconds) else stringResource(R.string.action_no_delay_label),
            style = MaterialTheme.typography.bodySmall,
            color = if (delaySeconds > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Slider(
        value = delaySeconds.toFloat(),
        onValueChange = { onDelayChange(it.toInt()) },
        valueRange = 0f..300f,
        steps = 0,
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
fun WifiTriggerSettings(
    ssid: String,
    setSsid: (String) -> Unit,
) {
    Text(stringResource(R.string.trigger_wifi_title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
    WifiSsidPickerField(
        ssid = ssid,
        onSsidChange = setSsid,
    )
}

@Composable
fun BluetoothTriggerSettings(
    address: String,
    name: String,
    onDeviceSelected: (address: String, name: String) -> Unit,
) {
    Text(stringResource(R.string.trigger_bluetooth_title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
    BluetoothDevicePickerField(address = address, name = name, onDeviceSelected = onDeviceSelected)
}

@Composable
fun NotificationTriggerSettings(
    appPackage: String,
    appName: String,
    keyword: String,
    chooseApp: () -> Unit,
    setKeyword: (String) -> Unit,
) {
    Text(stringResource(R.string.trigger_notif_title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
    SelectionRow(
        if (appPackage.isEmpty()) stringResource(R.string.cat_app) else appName,
        if (appPackage.isEmpty()) stringResource(R.string.notification_choose_app) else appPackage,
        chooseApp,
    )
    OutlinedTextField(
        value = keyword,
        onValueChange = setKeyword,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .bringIntoViewOnFocusOrChange(keyword),
        shape = RoundedCornerShape(16.dp),
        label = { Text(stringResource(R.string.trigger_notif_keyword_label)) },
        singleLine = true,
    )
}

@Composable
fun WebhookSettings(
    method: String,
    url: String,
    headers: String,
    body: String,
    timeoutSeconds: Int,
    setMethod: (String) -> Unit,
    setUrl: (String) -> Unit,
    setHeaders: (String) -> Unit,
    setBody: (String) -> Unit,
    setTimeoutSeconds: (Int) -> Unit,
) {
    Text(stringResource(R.string.trigger_webhook_title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
    var showTemplateVariables by remember { mutableStateOf(false) }

    val methods = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 8.dp),
    ) {
        methods.forEach { m ->
            FilterChip(
                selected = method.equals(m, ignoreCase = true),
                onClick = { setMethod(m) },
                label = { Text(m) },
            )
        }
    }

    OutlinedTextField(
        value = url,
        onValueChange = setUrl,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .bringIntoViewOnFocusOrChange(url),
        shape = RoundedCornerShape(16.dp),
        label = { Text(stringResource(R.string.action_url_label)) },
        singleLine = true,
    )

    val headerError = WebhookExecutor.validateHeaders(headers)
    OutlinedTextField(
        value = headers,
        onValueChange = setHeaders,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .bringIntoViewOnFocusOrChange(headers),
        shape = RoundedCornerShape(16.dp),
        label = { Text(stringResource(R.string.webhook_headers_label)) },
        placeholder = { Text("Content-Type: application/json\nAuthorization: Bearer token") },
        isError = headerError != null,
        supportingText = headerError?.let { err ->
            { Text(text = err, color = MaterialTheme.colorScheme.error) }
        },
        minLines = 2,
    )

    if (method.uppercase() in listOf("POST", "PUT", "PATCH")) {
        OutlinedTextField(
            value = body,
            onValueChange = setBody,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .bringIntoViewOnFocusOrChange(body),
            shape = RoundedCornerShape(16.dp),
            label = { Text(stringResource(R.string.webhook_body_label)) },
            placeholder = { Text("{\"event\": \"\${trigger}\", \"battery\": \${batteryPercent}}") },
            minLines = 3,
        )
    }

    TextButton(
        onClick = { showTemplateVariables = true },
        modifier = Modifier.padding(top = 4.dp),
    ) {
        Text(stringResource(R.string.webhook_view_vars))
    }

    if (showTemplateVariables) {
        WebhookTemplateVariablesDialog(onDismiss = { showTemplateVariables = false })
    }

    Text(stringResource(R.string.webhook_timeout_label, timeoutSeconds), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
    Slider(
        value = timeoutSeconds.toFloat(),
        onValueChange = { setTimeoutSeconds(it.toInt().coerceIn(1, 60)) },
        valueRange = 1f..60f,
        steps = 58,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun WebhookTemplateVariablesDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.webhook_vars_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    stringResource(R.string.create_webhook_vars_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                WebhookVariableRow("\${trigger}", "CHARGER_CONNECTED", stringResource(R.string.webhook_var_trigger_desc))
                WebhookVariableRow("\${batteryPercent}", "72", stringResource(R.string.webhook_var_battery_desc))
                WebhookVariableRow("\${isCharging}", "true", stringResource(R.string.webhook_var_charging_desc))
                WebhookVariableRow("\${wifiSsid}", "Home_5G", stringResource(R.string.webhook_var_wifi_desc))
                WebhookVariableRow("\${time}", "2026-09-01T12:34:56Z", stringResource(R.string.webhook_var_time_desc))
                WebhookVariableRow("\${timestamp}", "1788266096000", stringResource(R.string.webhook_var_timestamp_desc))
                Text(
                    stringResource(R.string.webhook_vars_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_close)) }
        },
    )
}

@Composable
private fun WebhookVariableRow(token: String, example: String, description: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(token, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.webhook_var_example, example), style = MaterialTheme.typography.bodySmall)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun RuleLabelField(label: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = label,
        onValueChange = { onChange(it.take(Automation.MAX_LABEL_LENGTH)) },
        label = { Text(stringResource(R.string.rule_label)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ConditionEditorCard(
    condition: RuleCondition,
    onUpdate: (RuleCondition) -> Unit,
    onRemove: () -> Unit,
) {
    val cond = condition
    var timePickerTarget by remember { mutableStateOf<Pair<Boolean, Int>?>(null) }
    var showAppPicker by remember { mutableStateOf(false) }
    if (showAppPicker) AppPicker(
        select = { p, n -> onUpdate(cond.copy(appPackage = p, appName = n)); showAppPicker = false },
        selectedPackage = cond.appPackage,
        onDismiss = { showAppPicker = false },
    )

    if (timePickerTarget != null) {
        val (isStart, initialMinute) = timePickerTarget!!
        val pickerState = rememberTimePickerState(initialMinute / 60, initialMinute % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { timePickerTarget = null },
            confirmButton = {
                TextButton({
                    val selectedMinute = pickerState.hour * 60 + pickerState.minute
                    onUpdate(if (isStart) cond.copy(startMinute = selectedMinute) else cond.copy(endMinute = selectedMinute))
                    timePickerTarget = null
                }) { Text(stringResource(R.string.btn_ok)) }
            },
            dismissButton = {
                TextButton({ timePickerTarget = null }) { Text(stringResource(R.string.btn_cancel)) }
            },
            text = { TimePicker(pickerState) },
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(cond.type.localizedLabel(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = { onRemove() },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Default.Close, stringResource(R.string.btn_remove_condition), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        }
                    }
                    if (cond.type == ConditionType.INSIDE_AREA || cond.type == ConditionType.OUTSIDE_AREA) {
                        val point = cond.areaLatitude.toString() + ", " + cond.areaLongitude
                        Text(cond.areaName.ifBlank { if (cond.areaLatitude == 0.0 && cond.areaLongitude == 0.0)
                            stringResource(R.string.place_hint) else point })
                        com.flowpilot.app.ui.components.PlacePicker(enabled = true) {
                            onUpdate(cond.copy(areaLatitude = it.lat, areaLongitude = it.lon, areaName = it.label.take(100)))
                        }
                        Text(stringResource(R.string.geofence_radius_label, cond.areaRadius))
                        Slider(value = cond.areaRadius.toFloat(), onValueChange = { onUpdate(cond.copy(areaRadius = it.toInt())) },
                            valueRange = 50f..1000f)
                        Text(cond.type.localizedDescription(), style = MaterialTheme.typography.bodySmall)
                    } else if (cond.type.name in com.flowpilot.app.data.model.levelSettings || cond.type == ConditionType.SCREEN_TIMEOUT) {
                        com.flowpilot.app.ui.components.DeviceValueEditor(cond.type.name, cond.stateValue) {
                            onUpdate(cond.copy(stateValue = it))
                        }
                    } else if (cond.type == ConditionType.LIGHT_BELOW || cond.type == ConditionType.LIGHT_ABOVE) {
                        OutlinedTextField(value = cond.lightLux.takeIf { it >= 0 }?.toString().orEmpty(),
                            onValueChange = { raw ->
                                if (raw.isEmpty()) onUpdate(cond.copy(lightLux = -1))
                                else raw.toIntOrNull()?.takeIf { it in 0..1_000_000 }?.let { onUpdate(cond.copy(lightLux = it)) }
                            }, singleLine = true, isError = cond.lightLux < 0,
                            label = { Text(stringResource(R.string.condition_light_lux)) },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                    } else if (cond.type == ConditionType.BATTERY_BELOW || cond.type == ConditionType.BATTERY_ABOVE) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                            Text("${cond.batteryLevel}%", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(44.dp))
                            Slider(
                                value = cond.batteryLevel.toFloat(),
                                onValueChange = { onUpdate(cond.copy(batteryLevel = it.toInt())) },
                                valueRange = 1f..100f,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else if (cond.type == ConditionType.WIFI_CONNECTED || cond.type == ConditionType.WIFI_DISCONNECTED) {
                        WifiSsidPickerField(
                            ssid = cond.wifiSsid,
                            onSsidChange = { onUpdate(cond.copy(wifiSsid = it)) },
                            label = stringResource(R.string.wifi_ssid_label),
                        )
                    } else if (cond.type == ConditionType.BLUETOOTH_DEVICE_CONNECTED || cond.type == ConditionType.BLUETOOTH_DEVICE_DISCONNECTED) {
                        Column(Modifier.padding(top = 4.dp)) {
                            BluetoothDevicePickerField(
                                address = cond.bluetoothDeviceAddress,
                                name = cond.bluetoothDeviceName.ifBlank {
                                    if (cond.bluetoothDeviceAddress.isBlank()) stringResource(R.string.cond_bluetooth_any_device) else ""
                                },
                                onDeviceSelected = { address, name ->
                                    onUpdate(cond.copy(bluetoothDeviceAddress = address, bluetoothDeviceName = name))
                                },
                            )
                            if (cond.bluetoothDeviceAddress.isNotBlank()) {
                                TextButton({ onUpdate(cond.copy(bluetoothDeviceAddress = "", bluetoothDeviceName = "")) }) {
                                    Text(stringResource(R.string.cond_bluetooth_any_device))
                                }
                            }
                        }
                    } else if (cond.type == ConditionType.APP_IN_FOREGROUND || cond.type == ConditionType.APP_NOT_IN_FOREGROUND) {
                        OutlinedCard(
                            onClick = { showAppPicker = true },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(
                                text = cond.appName.ifBlank { cond.appPackage }.ifBlank { stringResource(R.string.cond_app_foreground_choose) },
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    } else if (cond.type == ConditionType.VARIABLE_EQUALS) {
                        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = cond.variableName,
                                onValueChange = { onUpdate(cond.copy(variableName = it.filter { c -> c.isLetterOrDigit() || c in "_.-" }.take(40))) },
                                label = { Text(stringResource(R.string.cond_variable_name)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = cond.variableValue,
                                onValueChange = { onUpdate(cond.copy(variableValue = it.take(200))) },
                                label = { Text(stringResource(R.string.cond_variable_value)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else if (cond.type == ConditionType.CHARGER_TYPE) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            listOf(
                                com.flowpilot.app.data.model.ChargerTypeCondition.AC to R.string.cond_charger_ac,
                                com.flowpilot.app.data.model.ChargerTypeCondition.USB to R.string.cond_charger_usb,
                                com.flowpilot.app.data.model.ChargerTypeCondition.WIRELESS to R.string.cond_charger_wireless,
                            ).forEach { (type, labelRes) ->
                                FilterChip(
                                    selected = cond.chargerType == type,
                                    onClick = { onUpdate(cond.copy(chargerType = type)) },
                                    label = { Text(stringResource(labelRes)) },
                                )
                            }
                        }
                    } else if (cond.type == ConditionType.BATTERY_TEMPERATURE_ABOVE) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                            Text("${cond.temperatureC}°C", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(56.dp))
                            Slider(
                                value = cond.temperatureC.toFloat(),
                                onValueChange = { onUpdate(cond.copy(temperatureC = it.toInt())) },
                                valueRange = 25f..60f,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else if (cond.type == ConditionType.RINGER_MODE) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            listOf(
                                RingerModeCondition.NORMAL to R.string.cond_ringer_normal,
                                RingerModeCondition.VIBRATE to R.string.cond_ringer_vibrate,
                                RingerModeCondition.SILENT to R.string.cond_ringer_silent,
                            ).forEach { (mode, labelRes) ->
                                FilterChip(
                                    selected = cond.ringerMode == mode,
                                    onClick = { onUpdate(cond.copy(ringerMode = mode)) },
                                    label = { Text(stringResource(labelRes)) },
                                )
                            }
                        }
                    } else if (cond.type == ConditionType.TIME_BETWEEN) {
                        val startH = cond.startMinute / 60
                        val startM = cond.startMinute % 60
                        val endH = cond.endMinute / 60
                        val endM = cond.endMinute % 60
                        val isOvernight = cond.startMinute > cond.endMinute

                        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Card(
                                    onClick = { timePickerTarget = true to cond.startMinute },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerHigh),
                                ) {
                                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                        Text(stringResource(R.string.time_start), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("%02d:%02d".format(startH, startM), style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                                Card(
                                    onClick = { timePickerTarget = false to cond.endMinute },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerHigh),
                                ) {
                                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                        Text(stringResource(R.string.time_end), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("%02d:%02d".format(endH, endM), style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                            }
                            if (isOvernight) {
                                Text(
                                    stringResource(R.string.time_overnight_window),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 2.dp, top = 2.dp),
                                )
                            }
                        }
                    } else if (cond.type == ConditionType.DAYS_OF_WEEK) {
                        Column(Modifier.padding(top = 8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = cond.days.isEmpty(),
                                    onClick = { onUpdate(cond.copy(days = emptySet())) },
                                    label = { Text(stringResource(R.string.schedule_daily)) },
                                )
                                FilterChip(
                                    selected = cond.days == setOf(1, 2, 3, 4, 5),
                                    onClick = { onUpdate(cond.copy(days = setOf(1, 2, 3, 4, 5))) },
                                    label = { Text(stringResource(R.string.schedule_weekdays)) },
                                )
                                FilterChip(
                                    selected = cond.days == setOf(6, 7),
                                    onClick = { onUpdate(cond.copy(days = setOf(6, 7))) },
                                    label = { Text(stringResource(R.string.schedule_weekends)) },
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 8.dp)) {
                                listOf(
                                    1 to R.string.day_m,
                                    2 to R.string.day_t,
                                    3 to R.string.day_w,
                                    4 to R.string.day_th,
                                    5 to R.string.day_f,
                                    6 to R.string.day_sa,
                                    7 to R.string.day_su,
                                ).forEach { (day, labelRes) ->
                                    FilterChip(
                                        selected = cond.days.isNotEmpty() && day in cond.days,
                                        onClick = {
                                            val next = if (day in cond.days) cond.days - day else cond.days + day
                                            onUpdate(cond.copy(days = next))
                                        },
                                        label = { Text(stringResource(labelRes)) },
                                    )
                                }
                            }
                        }
                    }
        }
    }
}

private sealed interface PendingConditionAdd {
    data class InGroup(val path: List<Int>) : PendingConditionAdd
    data class NestedGroup(val path: List<Int>) : PendingConditionAdd
    data object RootLeaf : PendingConditionAdd
}

private fun updateNodeAt(
    node: ConditionNode,
    path: List<Int>,
    transform: (ConditionNode) -> ConditionNode,
): ConditionNode {
    if (path.isEmpty()) return transform(node)
    val group = node as? ConditionNode.Group ?: return node
    val index = path.first()
    if (index !in group.children.indices) return node
    return group.copy(
        children = group.children.mapIndexed { childIndex, child ->
            if (childIndex == index) updateNodeAt(child, path.drop(1), transform) else child
        },
    )
}

private fun removeNodeAt(root: ConditionNode, path: List<Int>): ConditionNode? {
    if (path.isEmpty()) return null
    val parentPath = path.dropLast(1)
    val index = path.last()
    return pruneEmptyGroups(
        updateNodeAt(root, parentPath) { parent ->
            if (parent is ConditionNode.Group && index in parent.children.indices) {
                parent.copy(children = parent.children.filterIndexed { i, _ -> i != index })
            } else {
                parent
            }
        },
    )
}

/** Drops groups left without children so locally saved trees stay importable. */
private fun pruneEmptyGroups(node: ConditionNode?): ConditionNode? = when (node) {
    null -> null
    is ConditionNode.Leaf -> node
    is ConditionNode.Group -> {
        val children = node.children.mapNotNull { child -> pruneEmptyGroups(child) }
        if (children.isEmpty()) null else node.copy(children = children)
    }
}

/**
 * Collapses single-child groups that add no meaning (no negation), so the editor never shows
 * a wrapper layer the user did not ask for. Logic is unchanged: one child AND/OR is that child.
 */
private fun simplifyConditionTree(node: ConditionNode): ConditionNode = when (node) {
    is ConditionNode.Leaf -> node
    is ConditionNode.Group -> {
        val children = node.children.map { simplifyConditionTree(it) }
        val group = node.copy(children = children)
        if (!group.negate && group.children.size == 1) {
            simplifyConditionTree(group.children.single())
        } else {
            group
        }
    }
}

internal fun hasIncompleteCondition(
    conditions: List<RuleCondition>,
    conditionTree: ConditionNode?,
): Boolean = (conditionTree?.flattenConditions() ?: conditions).any { c ->
    when (c.type) {
        ConditionType.INSIDE_AREA, ConditionType.OUTSIDE_AREA ->
            !isValidGeofenceConfig(c.areaLatitude, c.areaLongitude, c.areaRadius)
        ConditionType.LIGHT_ABOVE, ConditionType.LIGHT_BELOW -> c.lightLux !in 0..1_000_000
        ConditionType.APP_IN_FOREGROUND, ConditionType.APP_NOT_IN_FOREGROUND -> c.appPackage.isBlank()
        else -> false
    }
}

@Composable
fun ConditionsSection(
    excludedConditions: Set<ConditionType> = emptySet(),
    conditions: List<RuleCondition>,
    conditionTree: ConditionNode?,
    onAddCondition: () -> Unit,
    onRemoveCondition: (Int) -> Unit,
    onUpdateCondition: (Int, RuleCondition) -> Unit,
    onTreeChange: (ConditionNode?) -> Unit,
) {
    var pendingAdd by remember { mutableStateOf<PendingConditionAdd?>(null) }
    val leafCount = conditionTree?.flattenConditions()?.size ?: conditions.size
    val canAddLeaf = leafCount < ConditionNode.MAX_LEAVES

    val requestRemove: (List<Int>) -> Unit = { path ->
        conditionTree?.let { root ->
            onTreeChange(if (path.isEmpty()) null else removeNodeAt(root, path))
        }
    }
    val requestUpdate: (List<Int>, (ConditionNode) -> ConditionNode) -> Unit = { path, transform ->
        conditionTree?.let { root -> onTreeChange(updateNodeAt(root, path, transform)) }
    }

    pendingAdd?.let { request ->
        ConditionPickerDialog(
            excluded = excludedConditions,
            onAdd = { condition ->
                when (request) {
                    is PendingConditionAdd.InGroup -> conditionTree?.let { root ->
                        onTreeChange(
                            updateNodeAt(root, request.path) { group ->
                                if (group is ConditionNode.Group) {
                                    group.copy(children = group.children + ConditionNode.Leaf(condition))
                                } else {
                                    group
                                }
                            },
                        )
                    }
                    is PendingConditionAdd.NestedGroup -> conditionTree?.let { root ->
                        onTreeChange(
                            updateNodeAt(root, request.path) { group ->
                                if (group is ConditionNode.Group) {
                                    group.copy(
                                        children = group.children + ConditionNode.Group(
                                            children = listOf(ConditionNode.Leaf(condition)),
                                        ),
                                    )
                                } else {
                                    group
                                }
                            },
                        )
                    }
                    PendingConditionAdd.RootLeaf -> conditionTree?.let { root ->
                        if (root is ConditionNode.Leaf) {
                            onTreeChange(
                                ConditionNode.Group(
                                    children = listOf(root, ConditionNode.Leaf(condition)),
                                ),
                            )
                        }
                    }
                }
                pendingAdd = null
            },
            onDismiss = { pendingAdd = null },
        )
    }

    if (conditionTree == null) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            conditions.forEachIndexed { index, condition ->
                key(index) {
                    ConditionEditorCard(
                        condition = condition,
                        onUpdate = { updated -> onUpdateCondition(index, updated) },
                        onRemove = { onRemoveCondition(index) },
                    )
                }
            }
        }

        if (conditions.size >= 2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.condition_match_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(10.dp))
                CombinatorSelector(
                    selected = ConditionCombinator.AND,
                    onSelect = { selected ->
                        if (selected == ConditionCombinator.OR) {
                            onTreeChange(
                                ConditionNode.Group(
                                    combinator = ConditionCombinator.OR,
                                    children = conditions.map { ConditionNode.Leaf(it) },
                                ),
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = conditions.size <= ConditionNode.MAX_LEAVES,
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onAddCondition,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
        ) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.btn_add_condition))
        }
        if (conditions.size >= 2 && canAddLeaf) {
            TextButton(
                onClick = {
                    onTreeChange(
                        ConditionNode.Group(children = conditions.map { ConditionNode.Leaf(it) }),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.condition_nested_groups), style = MaterialTheme.typography.labelLarge)
            }
        }
    } else {
        if (conditionTree is ConditionNode.Leaf) {
            ConditionEditorCard(
                condition = conditionTree.condition,
                onUpdate = { updated -> onTreeChange(ConditionNode.Leaf(updated)) },
                onRemove = { onTreeChange(null) },
            )
            TextButton(
                onClick = { pendingAdd = PendingConditionAdd.RootLeaf },
                modifier = Modifier.fillMaxWidth(),
                enabled = canAddLeaf,
            ) {
                Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.btn_add_condition))
            }
        } else {
            ConditionNodeEditor(
                node = conditionTree,
                path = emptyList(),
                depth = 1,
                canAddLeaves = canAddLeaf,
                onUpdateNode = requestUpdate,
                onRemoveNode = requestRemove,
                onRequestAdd = { path, nested ->
                    pendingAdd = if (nested) {
                        PendingConditionAdd.NestedGroup(path)
                    } else {
                        PendingConditionAdd.InGroup(path)
                    }
                },
            )
        }
    }
}

@Composable
private fun CombinatorSelector(
    selected: ConditionCombinator,
    onSelect: (ConditionCombinator) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    SingleChoiceSegmentedButtonRow(modifier) {
        ConditionCombinator.entries.forEachIndexed { index, combinator ->
            SegmentedButton(
                selected = selected == combinator,
                onClick = { onSelect(combinator) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = ConditionCombinator.entries.size),
                enabled = enabled,
                label = {
                    Text(
                        stringResource(
                            if (combinator == ConditionCombinator.AND) {
                                R.string.condition_combinator_and
                            } else {
                                R.string.condition_combinator_or
                            },
                        ),
                        maxLines = 1,
                    )
                },
            )
        }
    }
}

@Composable
private fun GroupMatchSelector(
    combinator: ConditionCombinator,
    onSelect: (ConditionCombinator) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        AssistChip(
            onClick = { expanded = true },
            label = {
                Text(
                    stringResource(
                        if (combinator == ConditionCombinator.AND) {
                            R.string.condition_all_of
                        } else {
                            R.string.condition_any_of
                        },
                    ),
                )
            },
            trailingIcon = {
                Icon(Icons.Default.KeyboardArrowDown, null, modifier = Modifier.size(16.dp))
            },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ConditionCombinator.entries.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(
                                if (option == ConditionCombinator.AND) {
                                    R.string.condition_all_of
                                } else {
                                    R.string.condition_any_of
                                },
                            ),
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun conditionGroupSummary(group: ConditionNode.Group): String {
    val combinatorLabel = stringResource(
        if (group.combinator == ConditionCombinator.AND) {
            R.string.condition_combinator_and
        } else {
            R.string.condition_combinator_or
        },
    )
    if (group.children.isEmpty()) {
        return stringResource(
            if (group.negate) R.string.condition_group_empty_negated else R.string.condition_group_empty,
        )
    }
    return pluralStringResource(
        if (group.negate) R.plurals.condition_group_summary_negated else R.plurals.condition_group_summary,
        group.children.size,
        combinatorLabel,
        group.children.size,
    )
}

@Composable
private fun ConditionNodeEditor(
    node: ConditionNode,
    path: List<Int>,
    depth: Int,
    canAddLeaves: Boolean,
    onUpdateNode: (List<Int>, (ConditionNode) -> ConditionNode) -> Unit,
    onRemoveNode: (List<Int>) -> Unit,
    onRequestAdd: (List<Int>, Boolean) -> Unit,
) {
    when (node) {
        is ConditionNode.Leaf -> ConditionEditorCard(
            condition = node.condition,
            onUpdate = { updated -> onUpdateNode(path) { ConditionNode.Leaf(updated) } },
            onRemove = { onRemoveNode(path) },
        )
        is ConditionNode.Group -> {
            var expanded by remember(path) { mutableStateOf(true) }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (path.isNotEmpty()) {
                            IconButton(
                                onClick = { expanded = !expanded },
                            ) {
                                Icon(
                                    if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = stringResource(
                                        if (expanded) {
                                            R.string.btn_collapse_condition_group
                                        } else {
                                            R.string.btn_expand_condition_group
                                        },
                                    ),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        GroupMatchSelector(
                            combinator = node.combinator,
                            onSelect = { combinator ->
                                onUpdateNode(path) { current ->
                                    if (current is ConditionNode.Group) {
                                        current.copy(combinator = combinator)
                                    } else {
                                        current
                                    }
                                }
                            },
                        )
                        Spacer(Modifier.width(6.dp))
                        FilterChip(
                            selected = node.negate,
                            onClick = {
                                onUpdateNode(path) { current ->
                                    if (current is ConditionNode.Group) {
                                        current.copy(negate = !current.negate)
                                    } else {
                                        current
                                    }
                                }
                            },
                            label = {
                                Text(stringResource(R.string.condition_not), maxLines = 1)
                            },
                        )
                        if (!expanded) {
                            Text(
                                conditionGroupSummary(node),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (path.isNotEmpty()) {
                            IconButton(
                                onClick = { onRemoveNode(path) },
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    stringResource(R.string.btn_remove_condition_group),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    if (expanded) {
                        Column(
                            modifier = Modifier.padding(start = 8.dp, top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            node.children.forEachIndexed { index, child ->
                                key(index) {
                                    ConditionNodeEditor(
                                        node = child,
                                        path = path + index,
                                        depth = depth + 1,
                                        canAddLeaves = canAddLeaves,
                                        onUpdateNode = onUpdateNode,
                                        onRemoveNode = onRemoveNode,
                                        onRequestAdd = onRequestAdd,
                                    )
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = { onRequestAdd(path, false) },
                                    enabled = canAddLeaves,
                                ) {
                                    Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.btn_add_condition), maxLines = 1)
                                }
                                if (depth < 2 && canAddLeaves) {
                                    TextButton(
                                        onClick = { onRequestAdd(path, true) },
                                    ) {
                                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.btn_add_condition_group), maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConditionPickerDialog(
    excluded: Set<ConditionType> = emptySet(),
    onAdd: (RuleCondition) -> Unit,
    onDismiss: () -> Unit,
) {
    ConditionPicker(
        excluded = excluded,
        onAdd = onAdd,
        onDismiss = onDismiss,
    )
}

fun isWebUrl(value: String): Boolean {
    val uri = android.net.Uri.parse(value.trim())
    return uri.scheme in setOf("https", "http") && !uri.host.isNullOrBlank()
}

@Composable
fun AlarmSettings(
    hour: Int,
    minute: Int,
    message: String,
    chooseTime: () -> Unit,
    setMessage: (String) -> Unit,
) {
    Text(stringResource(R.string.create_alarm_section), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
    SelectionRow(stringResource(R.string.create_alarm_time), "%02d:%02d".format(hour, minute), chooseTime)
    OutlinedTextField(
        value = message,
        onValueChange = setMessage,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .bringIntoViewOnFocusOrChange(message),
        shape = RoundedCornerShape(16.dp),
        label = { Text(stringResource(R.string.create_label_optional)) },
        singleLine = true,
    )
}

@Composable
fun TimerSettings(
    durationSeconds: Int,
    message: String,
    setDurationSeconds: (Int) -> Unit,
    setMessage: (String) -> Unit,
) {
    val minutes = durationSeconds / 60
    Text(stringResource(R.string.create_timer_section), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
    Text(stringResource(R.string.create_timer_duration, if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else stringResource(R.string.create_minutes_short, minutes)), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 4.dp))

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 8.dp),
    ) {
        listOf(1 to "1m", 5 to "5m", 10 to "10m", 15 to "15m", 30 to "30m", 60 to "1h", 120 to "2h").forEach { (m, label) ->
            FilterChip(
                selected = durationSeconds == m * 60,
                onClick = { setDurationSeconds(m * 60) },
                label = { Text(label) },
            )
        }
    }

    Slider(
        value = (durationSeconds / 60).toFloat(),
        onValueChange = { setDurationSeconds((it.toInt() * 60).coerceIn(60, 86400)) },
        valueRange = 1f..1440f, // 1 minute to 24 hours
        steps = 0,
        modifier = Modifier.padding(top = 8.dp),
    )

    OutlinedTextField(
        value = message,
        onValueChange = setMessage,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .bringIntoViewOnFocusOrChange(message),
        shape = RoundedCornerShape(16.dp),
        label = { Text(stringResource(R.string.create_label_optional)) },
        singleLine = true,
    )
}

@Composable
private fun BatteryThresholdSettings(level: Int, setLevel: (Int) -> Unit) {
    Text(stringResource(R.string.create_threshold), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text("$level%", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 4.dp))
    Slider(
        value = level.toFloat(),
        onValueChange = { setLevel(it.toInt()) },
        valueRange = 1f..100f,
        steps = 0,
    )
}

@Composable
private fun NotificationSettings(
    title: String,
    body: String,
    setTitle: (String) -> Unit,
    setBody: (String) -> Unit,
) {
    Text(stringResource(R.string.create_notification_section), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
    OutlinedTextField(
        value = title,
        onValueChange = setTitle,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .bringIntoViewOnFocusOrChange(title),
        label = { Text(stringResource(R.string.create_title_label)) },
        singleLine = true,
    )
    OutlinedTextField(
        value = body,
        onValueChange = setBody,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .bringIntoViewOnFocusOrChange(body),
        label = { Text(stringResource(R.string.action_notif_body_label)) },
        minLines = 2,
    )
}

@Composable
private fun VibrationSettings(
    pattern: VibrationPattern,
    durationMs: Int,
    amplitude: Int,
    setPattern: (VibrationPattern) -> Unit,
    setDuration: (Int) -> Unit,
    setAmplitude: (Int) -> Unit,
    preview: (VibrationPattern, Int, Int) -> Unit,
) {
    Text(stringResource(R.string.create_vibration_section), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 8.dp),
    ) {
        VibrationPattern.entries.forEach { option ->
            FilterChip(selected = pattern == option, onClick = { setPattern(option); preview(option, durationMs, amplitude) }, label = { Text(option.label) })
        }
    }
    Text(stringResource(R.string.create_vibration_duration, durationMs), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
    Slider(
        value = durationMs.toFloat(),
        onValueChange = { setDuration(it.toInt()) },
        onValueChangeFinished = { preview(pattern, durationMs, amplitude) },
        valueRange = 80f..800f,
        steps = 0,
    )
    val strength = when {
        amplitude < 100 -> stringResource(R.string.create_strength_soft)
        amplitude < 200 -> stringResource(R.string.create_strength_normal)
        else -> stringResource(R.string.create_strength_strong)
    }
    Text(stringResource(R.string.create_strength_value, strength), style = MaterialTheme.typography.bodyMedium)
    Slider(
        value = amplitude.toFloat(),
        onValueChange = { setAmplitude(it.toInt()) },
        onValueChangeFinished = { preview(pattern, durationMs, amplitude) },
        valueRange = 1f..255f,
        steps = 0,
    )
}

@Composable
private fun MediaVolumeSettings(percent: Int, setPercent: (Int) -> Unit) {
    Text(stringResource(R.string.create_media_volume), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
    Text("$percent%", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 4.dp))
    Slider(
        value = percent.toFloat(),
        onValueChange = { setPercent(it.toInt()) },
        valueRange = 0f..100f,
        steps = 0,
    )
}

fun soundSourceDurationMs(context: android.content.Context, preset: SoundPreset, rawUri: String): Int? {
    val uri = when (preset) {
        SoundPreset.NOTIFICATION -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        SoundPreset.ALARM -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        SoundPreset.RINGTONE -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        SoundPreset.CUSTOM -> rawUri.takeIf { it.isNotBlank() }?.let(android.net.Uri::parse)
    } ?: return null
    return try {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull()
        } finally {
            retriever.release()
        }
    } catch (_: Throwable) {
        null
    }
}

@Composable
fun SoundSettings(
    preset: SoundPreset,
    customName: String,
    durationMs: Int,
    sourceDurationMs: Int?,
    setPreset: (SoundPreset) -> Unit,
    setDurationMs: (Int) -> Unit,
    preview: () -> Unit,
    stopPreview: () -> Unit,
    chooseFile: () -> Unit,
) {
    Text(stringResource(R.string.create_sound_section), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        SoundPreset.entries.forEach { option ->
            FilterChip(selected = preset == option, onClick = { setPreset(option) }, label = { Text(option.label) })
        }
    }
    if (preset == SoundPreset.CUSTOM) {
        Text(if (customName.isBlank()) stringResource(R.string.create_no_audio_file) else customName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
        OutlinedButton(onClick = chooseFile, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.create_choose_audio)) }
    }
    sourceDurationMs?.let { Text(stringResource(R.string.create_source_length, it / 1000), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp)) }
    Text(stringResource(R.string.create_play_for, durationMs / 1000), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
    Slider(value = durationMs.toFloat(), onValueChange = { setDurationMs(it.toInt()) }, valueRange = 1_000f..60_000f, steps = 59)
    OutlinedButton(onClick = preview, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.tts_btn_preview)) }
    TextButton(onClick = stopPreview) { Text(stringResource(R.string.create_stop_preview)) }
}

@Composable
fun RuleCooldownSettings(
    cooldownMinutes: Int,
    onCooldownChange: (Int) -> Unit,
) {
    Text(
        stringResource(R.string.create_cooldown),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 16.dp),
    )
    val options = listOf(0, 1, 5, 15, 60)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 8.dp),
    ) {
        options.forEach { minutes ->
            val label = if (minutes == 0) stringResource(R.string.cooldown_none) else stringResource(R.string.create_cooldown_minutes, minutes)
            FilterChip(
                selected = cooldownMinutes == minutes,
                onClick = { onCooldownChange(minutes) },
                label = { Text(label) },
            )
        }
    }
    Text(
        text = if (cooldownMinutes == 0) stringResource(R.string.create_cooldown_none_desc)
        else stringResource(R.string.create_cooldown_wait_desc, cooldownMinutes),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun ScheduleSettings(
    scheduledMinute: Int,
    scheduledDays: Set<Int>,
    chooseTime: () -> Unit,
    setDays: (Set<Int>) -> Unit,
) {
    val hour = scheduledMinute / 60
    val minute = scheduledMinute % 60
    SelectionRow(stringResource(R.string.create_time_label), "%02d:%02d".format(hour, minute), chooseTime)
    Text(stringResource(R.string.calendar_repeat), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = scheduledDays.isEmpty(), onClick = { setDays(emptySet()) }, label = { Text(stringResource(R.string.schedule_daily)) })
        FilterChip(selected = scheduledDays == setOf(1, 2, 3, 4, 5), onClick = { setDays(setOf(1, 2, 3, 4, 5)) }, label = { Text(stringResource(R.string.schedule_weekdays)) })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 8.dp)) {
        listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { index, label ->
            val day = index + 1
            FilterChip(
                selected = scheduledDays.isNotEmpty() && day in scheduledDays,
                onClick = {
                    val next = if (day in scheduledDays) scheduledDays - day else scheduledDays + day
                    setDays(next)
                },
                label = { Text(label) },
            )
        }
    }
}
