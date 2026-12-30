package com.flowpilot.app.data.backup

import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.ConditionNode
import com.flowpilot.app.data.model.RuleCondition
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.data.model.SoundPreset
import com.flowpilot.app.data.model.TriggerDefinitions
import com.flowpilot.app.data.model.normalizedTriggers
import com.flowpilot.app.data.model.triggerViews
import com.flowpilot.app.data.model.validIntervalConfig
import com.flowpilot.app.engine.NfcTagUtils
import com.flowpilot.app.actions.TemplateRenderer
import com.flowpilot.app.actions.WebhookExecutor
import com.flowpilot.app.data.security.SecretCipher
import com.flowpilot.app.actions.VariableCatalog
import com.flowpilot.app.actions.MusicLinkValidator
import com.flowpilot.app.actions.CalendarExecutor
import com.flowpilot.app.actions.ClipboardExecutor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Applied again at the repository boundary, including callers that bypass JSON parsing. */
internal object ImportValidator {
    const val MAX_DOCUMENT_BYTES = 8 * 1024 * 1024
    const val MAX_PLAINTEXT_BYTES = 3 * 1024 * 1024
    const val MAX_RULES = 1000
    const val MAX_ITEMS = 100
    const val MAX_STRING = 64 * 1024

    private val json = Json { encodeDefaults = true }
    private val safeLegacyCacheName = Regex("^tts_[A-Za-z0-9-]+_[0-9a-f]{16}\\.wav$")
    private val safeContentCacheName = Regex("^tts_[0-9a-f]{32}\\.wav$")
    private const val MIN_TTS_RATE = 0.5f
    private const val MAX_TTS_RATE = 2.0f
    private val packageName = Regex("^[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+$")
    private val bluetoothAddress = Regex("(?i)^[0-9a-f]{2}(:[0-9a-f]{2}){5}$")

    private fun webUri(value: String, httpsOnly: Boolean = false): Boolean = try {
        val uri = java.net.URI(value.trim())
        uri.scheme?.lowercase() in (if (httpsOnly) setOf("https") else setOf("http", "https")) &&
            !uri.host.isNullOrBlank() && uri.userInfo == null
    } catch (_: Exception) { false }

    private fun validateLabel(label: String) {
        require(label.length <= com.flowpilot.app.data.model.Automation.MAX_LABEL_LENGTH) { "Invalid label" }
    }

    private fun validateCondition(condition: RuleCondition) {
        require(com.flowpilot.app.data.model.validStateTarget(condition.type.name, condition.stateValue))
        when (condition.type) {
            com.flowpilot.app.data.model.ConditionType.BATTERY_BELOW,
            com.flowpilot.app.data.model.ConditionType.BATTERY_ABOVE ->
                require(condition.batteryLevel in 0..100) { "Invalid battery condition" }
            com.flowpilot.app.data.model.ConditionType.TIME_BETWEEN ->
                require(condition.startMinute in 0..1439 && condition.endMinute in 0..1439) { "Invalid time condition" }
            com.flowpilot.app.data.model.ConditionType.DAYS_OF_WEEK ->
                require(condition.days.all { it in 1..7 }) { "Invalid days condition" }
            com.flowpilot.app.data.model.ConditionType.INSIDE_AREA, com.flowpilot.app.data.model.ConditionType.OUTSIDE_AREA ->
                require(com.flowpilot.app.engine.isValidGeofenceConfig(condition.areaLatitude, condition.areaLongitude, condition.areaRadius))
            com.flowpilot.app.data.model.ConditionType.LIGHT_ABOVE, com.flowpilot.app.data.model.ConditionType.LIGHT_BELOW ->
                require(condition.lightLux in 0..1_000_000)
            com.flowpilot.app.data.model.ConditionType.BLUETOOTH_DEVICE_DISCONNECTED,
            com.flowpilot.app.data.model.ConditionType.BLUETOOTH_DEVICE_CONNECTED ->
                require(condition.bluetoothDeviceAddress.isEmpty() || bluetoothAddress.matches(condition.bluetoothDeviceAddress)) {
                    "Invalid Bluetooth condition"
                }
            com.flowpilot.app.data.model.ConditionType.APP_NOT_IN_FOREGROUND,
            com.flowpilot.app.data.model.ConditionType.APP_IN_FOREGROUND ->
                require(condition.appPackage.length <= 255 && condition.appName.length <= 200) { "Invalid app condition" }
            com.flowpilot.app.data.model.ConditionType.VARIABLE_EQUALS ->
                require(com.flowpilot.app.actions.VariableStore.isValidName(condition.variableName) && condition.variableValue.length <= com.flowpilot.app.actions.VariableStore.MAX_VALUE_LENGTH) {
                    "Invalid variable condition"
                }
            else -> Unit
        }
    }

    /**
     * Rejects imported trees that the evaluator or UI cannot represent safely:
     * nesting beyond [ConditionNode.MAX_DEPTH], more than [ConditionNode.MAX_LEAVES] leaves,
     * and empty groups (which would silently change a rule's meaning).
     */
    private fun validateConditionTree(node: ConditionNode) {
        var leaves = 0
        fun walk(current: ConditionNode, depth: Int) {
            when (current) {
                is ConditionNode.Leaf -> {
                    leaves += 1
                    require(leaves <= ConditionNode.MAX_LEAVES) { "Too many condition leaves" }
                    validateCondition(current.condition)
                }
                is ConditionNode.Group -> {
                    require(depth <= ConditionNode.MAX_DEPTH) { "Condition tree too deep" }
                    require(current.children.isNotEmpty()) { "Empty condition group" }
                    current.children.forEach { child -> walk(child, depth + 1) }
                }
            }
        }
        walk(node, 1)
    }

    /**
     * Validates the TTS fields at the import trust boundary. Availability uses the whole rule's
     * trigger union so multi-trigger rules may reference any of their event variables.
     */
    private fun validateTts(rule: Automation) {
        val hasSpeech = ActionType.SPEAK_TEXT in rule.effectiveActions
        require(rule.ttsText.length <= TemplateRenderer.MAX_TEMPLATE_LENGTH) { "TTS template too long" }
        require(
            rule.ttsAudioFileName.isEmpty() ||
                safeLegacyCacheName.matches(rule.ttsAudioFileName) ||
                safeContentCacheName.matches(rule.ttsAudioFileName),
        ) { "Unsafe cache reference" }
        if (hasSpeech || rule.ttsAudioFileName.isNotEmpty()) {
            require(rule.ttsSpeechRate.isFinite() && rule.ttsSpeechRate in MIN_TTS_RATE..MAX_TTS_RATE) {
                "Invalid speech rate"
            }
        }
        if (hasSpeech) {
            require(rule.ttsText.isNotBlank() || safeLegacyCacheName.matches(rule.ttsAudioFileName)) {
                "Missing TTS text or legacy audio"
            }
        }
        if (rule.ttsText.isNotBlank()) {
            val triggers = rule.normalizedTriggers().map { it.event }
            require(VariableCatalog.isTemplateValid(rule.ttsText, triggers)) { "Invalid TTS template" }
        }
    }

    /**
     * DISMISS_NOTIFICATION needs the triggering notification, so a rule using it must have at
     * least one NOTIFICATION_RECEIVED trigger. Mixed-trigger rules stay valid; non-notification
     * events fail the action at run time with a clear error.
     */
    private fun validateDismissNotification(rule: Automation) {
        if (ActionType.DISMISS_NOTIFICATION !in rule.effectiveActions) return
        require(rule.normalizedTriggers().any { it.event == TriggerEvent.NOTIFICATION_RECEIVED }) {
            "Dismiss notification requires a notification trigger"
        }
    }

    /** Clipboard templates use the same variable-availability rule as TTS templates. */
    private fun validateClipboard(rule: Automation) {
        require(rule.clipboardText.length <= TemplateRenderer.MAX_TEMPLATE_LENGTH) { "Clipboard template too long" }
        if (rule.clipboardText.isNotBlank()) {
            val triggers = rule.normalizedTriggers().map { it.event }
            require(VariableCatalog.isTemplateValid(rule.clipboardText, triggers)) { "Invalid clipboard template" }
        }
    }

    fun validate(rules: List<Automation>, validateTtsFields: Boolean = true) {
        require(rules.size <= MAX_RULES) { "Too many rules" }
        require(rules.all { it.id.isNotBlank() } && rules.map { it.id }.toSet().size == rules.size) {
            "Blank or duplicate rule ID"
        }
        fun checkStrings(element: kotlinx.serialization.json.JsonElement) {
            when (element) {
                is JsonObject -> element.values.forEach(::checkStrings)
                is JsonArray -> element.forEach(::checkStrings)
                is JsonPrimitive -> if (element.isString) require(element.content.length <= MAX_STRING) { "Field too large" }
            }
        }
        rules.forEach { r ->
            checkStrings(json.encodeToJsonElement(Automation.serializer(), r))
            require(com.flowpilot.app.data.model.validStateTarget(r.triggerEvent.name, r.stateValue)) { "Invalid device-state target" }
            r.flow?.let { flow ->
                require(flow.waitMinutes in 0..1440 && flow.waitSeconds in 0..59 && flow.totalWaitSeconds <= com.flowpilot.app.data.model.RuleFlow.MAX_WAIT_SECONDS && flow.holdMinutes.size <= TriggerDefinitions.MAX_TRIGGERS && flow.holdMinutes.all { it in 0..1440 }) { "Invalid flow duration" }
                require(flow.elseActions.size <= MAX_ITEMS) { "Too many flow actions" }
                require(flow.branch != null || flow.elseActions.isEmpty()) { "Else requires a branch" }
                flow.branch?.let { require(it.children.isNotEmpty()) { "Empty branch" }; validateConditionTree(it) }
                val triggers = r.normalizedTriggers()
                flow.holdMinutes.forEachIndexed { index, minutes ->
                    if (minutes > 0) require(triggers.getOrNull(index)?.event in setOf(TriggerEvent.HOTSPOT_ON, TriggerEvent.HOTSPOT_OFF, TriggerEvent.TORCH_ON, TriggerEvent.TORCH_OFF)) { "Unsupported hold trigger" }
                }
                if (flow.elseActions.isNotEmpty()) {
                    validate(listOf(r.copy(flow = null, actions = flow.elseActions, actionDelays = emptyList())), validateTtsFields)
                }
            }
            if (validateTtsFields) {
                validateTts(r)
                validateDismissNotification(r)
            }
            if (validateTtsFields) validateClipboard(r)
            r.triggerDefinitions?.let { definitions ->
                require(definitions.version == 1) { "Unsupported trigger version" }
                require(definitions.items.size in 1..TriggerDefinitions.MAX_TRIGGERS) { "Invalid trigger count" }
                require(
                    definitions.items.all {
                        it !is com.flowpilot.app.data.model.TriggerDefinition.DeviceState ||
                            (it.event in com.flowpilot.app.data.model.deviceEvents &&
                                com.flowpilot.app.data.model.validStateTarget(it.event.name, it.target))
                    },
                ) { "Invalid device-state trigger" }
                // Validate each isolated payload using exactly the legacy trigger contracts.
                listOf(r).triggerViews().forEach { validate(listOf(it.copy(flow = null)), validateTtsFields = false) }
                return@forEach
            }
            require(r.actions.size <= MAX_ITEMS && r.actionDelays.size <= MAX_ITEMS && r.conditions.size <= MAX_ITEMS) { "Too many rule items" }
            require(r.actionDelays.size <= r.effectiveActions.size && r.actionDelays.all { it in 0..300 }) { "Invalid action delays" }
            when (r.triggerEvent) {
                TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED -> require(com.flowpilot.app.data.model.validMobileNetworkTransition(r.mobileNetworkFrom, r.mobileNetworkTo)) { "Invalid mobile network transition" }
                TriggerEvent.TIME_SCHEDULE -> require(r.scheduledMinute in 0..1439 && r.scheduledDays.all { it in 1..7 } && validIntervalConfig(r.intervalMinutes, r.windowStartMinute, r.windowEndMinute)) { "Invalid schedule" }
                TriggerEvent.BATTERY_BELOW, TriggerEvent.BATTERY_ABOVE -> require(r.batteryLevel in 0..100) { "Invalid battery level" }
                TriggerEvent.LIGHT_BELOW, TriggerEvent.LIGHT_ABOVE -> require(r.lightLux in 0..1000000) { "Invalid light level" }
                TriggerEvent.DEVICE_SHAKE -> require(
                    r.shakeThreshold.isFinite() &&
                        r.shakeThreshold in
                        com.flowpilot.app.data.model.Automation.MIN_SHAKE_THRESHOLD..
                        com.flowpilot.app.data.model.Automation.MAX_SHAKE_THRESHOLD,
                ) { "Invalid shake threshold" }
                TriggerEvent.BACK_DOUBLE_TAP -> require(
                    r.tapStrength.isFinite() &&
                        r.tapStrength in
                        com.flowpilot.app.data.model.Automation.MIN_TAP_STRENGTH..
                        com.flowpilot.app.data.model.Automation.MAX_TAP_STRENGTH,
                ) { "Invalid tap strength" }
                TriggerEvent.GEOFENCE_ENTER, TriggerEvent.GEOFENCE_EXIT -> require(r.geofenceLatitude.isFinite() && r.geofenceLatitude in -90.0..90.0 && r.geofenceLongitude.isFinite() && r.geofenceLongitude in -180.0..180.0 && r.geofenceRadiusMeters in 50..1000) { "Invalid location range" }
                else -> Unit
            }
            validateLabel(r.label)
            r.conditions.forEach { condition -> validateCondition(condition) }
            r.conditionTree?.let { validateConditionTree(it) }
            val actions = r.effectiveActions
            if (ActionType.VIBRATE in actions) require(r.vibrationDurationMs in 1..60000 && r.vibrationAmplitude in 1..255) { "Invalid vibration" }
            if (ActionType.SET_MEDIA_VOLUME in actions) require(r.mediaVolumePercent in 0..100) { "Invalid volume" }
            if (ActionType.SET_NOTIFICATION_VOLUME in actions) require(r.notificationVolumePercent in 0..100) { "Invalid notification volume" }
            if (ActionType.SET_ALARM_VOLUME in actions) require(r.alarmVolumePercent in 0..100) { "Invalid alarm volume" }
            if (ActionType.PLAY_SOUND in actions) require(r.soundDurationMs in 1..60000) { "Invalid sound duration" }
            if (ActionType.CREATE_ALARM in actions) require(r.alarmHour in 0..23 && r.alarmMinute in 0..59 && r.alarmDays.all { it in 1..7 }) { "Invalid alarm" }
            if (ActionType.START_TIMER in actions) require(r.timerDurationSeconds in 1..86400) { "Invalid timer" }
            if (ActionType.CREATE_CALENDAR_EVENT in actions) {
                require(CalendarExecutor.validConfiguredTimes(r.calendarStartMillis, r.calendarEndMillis)) { "Invalid calendar time" }
                require(CalendarExecutor.validOptions(r.calendarRepeat, r.calendarReminderMinutes)) { "Invalid calendar options" }
                val selection = listOf(r.calendarAccountName, r.calendarAccountType, r.calendarName)
                require(selection.all { it.isBlank() } || selection.all { it.isNotBlank() }) { "Invalid calendar selection" }
            }
            if (ActionType.SET_SCREEN_BRIGHTNESS in actions) require(r.screenBrightnessPercent in 0..100) { "Invalid brightness" }
            require(r.cooldownMinutes in 0..1440) { "Invalid cooldown" }
            require(listOf(r.webhookUrl, r.webhookHeaders, r.webhookBody, r.jsonCommandSource).none { SecretCipher.isEncrypted(it) }) { "Device-local secret references are not portable" }
            require(r.jsonCommandSource.length <= com.flowpilot.app.actions.TemplateRenderer.MAX_TEMPLATE_LENGTH) { "JSON command source too long" }
            require(r.termux.privateFields().none(SecretCipher::isEncrypted)) { "Device-local secret references are not portable" }
            require(r.termux.privateFields().all(String::isEmpty) || com.flowpilot.app.actions.TermuxArguments.isValid(r.termux)) {
                "Invalid Termux command fields"
            }
            when (r.triggerEvent) {
                TriggerEvent.APP_OPENED, TriggerEvent.APP_CLOSED -> require(packageName.matches(r.appPackage)) { "Invalid trigger package" }
                TriggerEvent.NOTIFICATION_RECEIVED -> require(r.notificationAppPackage.isBlank() || packageName.matches(r.notificationAppPackage)) { "Invalid notification package" }
                TriggerEvent.MEDIA_PLAYING, TriggerEvent.MEDIA_PAUSED, TriggerEvent.MEDIA_TRACK_CHANGED -> require(r.mediaTriggerPackage.isBlank() || packageName.matches(r.mediaTriggerPackage)) { "Invalid media trigger package" }
                TriggerEvent.BLUETOOTH_CONNECTED, TriggerEvent.BLUETOOTH_DISCONNECTED -> require(bluetoothAddress.matches(r.bluetoothDeviceAddress)) { "Invalid Bluetooth address" }
                TriggerEvent.NFC_TAG_SCANNED -> require(NfcTagUtils.isValidTagId(r.nfcTagId)) { "Invalid NFC tag" }
                else -> Unit
            }
            if (ActionType.LAUNCH_APP in actions) require(packageName.matches(r.launchPackage)) { "Invalid launch package" }
            if (ActionType.FORCE_STOP_APP in actions) require(packageName.matches(r.forceStopPackage)) { "Invalid force-stop package" }
            if (actions.any { it in setOf(ActionType.MEDIA_PLAY, ActionType.MEDIA_PAUSE, ActionType.MEDIA_TOGGLE, ActionType.MEDIA_NEXT, ActionType.MEDIA_PREVIOUS) }) require(r.mediaTargetPackage.isBlank() || packageName.matches(r.mediaTargetPackage)) { "Invalid media target package" }
            if (ActionType.MUSIC_SEARCH in actions || ActionType.MUSIC_PLAY_LINK in actions) require(MusicLinkValidator.isSupportedPackage(r.musicAppPackage)) { "Invalid music app" }
            if (ActionType.MUSIC_SEARCH in actions) require(r.musicQuery.isNotBlank()) { "Missing music query" }
            if (ActionType.MUSIC_PLAY_LINK in actions) require(MusicLinkValidator.isValidTemplate(r.musicAppPackage, r.musicLink)) { "Invalid music link" }
            if (ActionType.OPEN_URL in actions) require(webUri(r.url)) { "Invalid URL" }
            if (ActionType.DIAL_NUMBER in actions || ActionType.CALL_NUMBER in actions) require(r.phoneNumber.isNotBlank()) { "Missing phone number" }
            if (ActionType.SEND_SMS in actions) require(r.smsRecipient.isNotBlank() && r.smsMessage.isNotBlank()) { "Missing SMS fields" }
            if (ActionType.DRAFT_SMS in actions) require(r.smsRecipient.isNotBlank() || r.smsMessage.isNotBlank()) { "Missing SMS fields" }
            if (ActionType.COPY_TO_CLIPBOARD in actions) require(ClipboardExecutor.validationReason(r.clipboardText) == null) { "Invalid clipboard text" }
            if (ActionType.PLAY_SOUND in actions && r.soundPreset == SoundPreset.CUSTOM && r.soundUri.isNotEmpty()) {
                val uri = try { java.net.URI(r.soundUri) } catch (_: Exception) { null }
                require(uri != null && uri.scheme in setOf("content", "android.resource") && !uri.authority.isNullOrBlank()) { "Unsafe sound reference" }
            }
            // Sanitized exports intentionally omit webhook secrets; nonempty values must be safe.
            if (ActionType.HTTP_WEBHOOK in actions) {
                require(r.webhookMethod.trim().uppercase() in WebhookExecutor.ALLOWED_METHODS && r.webhookTimeoutSeconds in 1..300) { "Invalid webhook settings" }
                require(r.webhookUrl.isEmpty() || webUri(r.webhookUrl, httpsOnly = true)) { "Invalid webhook URL" }
                require(WebhookExecutor.validateHeaders(r.webhookHeaders) == null) { "Invalid webhook headers" }
                require(r.webhookMethod.trim().uppercase() in setOf("POST", "PUT", "PATCH") || r.webhookBody.isEmpty()) { "Invalid webhook body" }
            }
            if (r.triggerEvent == TriggerEvent.SMS_RECEIVED && r.smsMatchMode == com.flowpilot.app.data.model.SmsMatchMode.REGEX) {
                try { Regex(r.smsKeyword) } catch (_: IllegalArgumentException) { throw IllegalArgumentException("Invalid SMS pattern") }
            }
        }
    }
}
