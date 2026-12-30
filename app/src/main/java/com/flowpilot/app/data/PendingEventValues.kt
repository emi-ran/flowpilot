package com.flowpilot.app.data

import com.flowpilot.app.actions.JsonCommandToken
import com.flowpilot.app.actions.TemplateContext
import com.flowpilot.app.actions.TemplateRenderer
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.security.SecretCipher
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Minimal, transient snapshot of event template values referenced by actions that run after a
 * wait. Always stored encrypted inside [AutomationRepository.PendingFlow.eventValuesCiphertext]
 * and never written to history, logs, run reports, UI, or backups.
 */
@Serializable
data class PendingEventValues(
    val timestamp: Long? = null,
    val batteryPercent: Int? = null,
    val isCharging: Boolean? = null,
    val wifiSsid: String? = null,
    val smsSender: String? = null,
    val smsBody: String? = null,
    val smsOtp: String? = null,
    val locationLat: Double? = null,
    val locationLng: Double? = null,
    val values: Map<String, String> = emptyMap(),
    val notificationKey: String? = null,
) {
    val isEmpty: Boolean
        get() = timestamp == null &&
            batteryPercent == null &&
            isCharging == null &&
            wifiSsid == null &&
            smsSender == null &&
            smsBody == null &&
            smsOtp == null &&
            locationLat == null &&
            locationLng == null &&
            values.isEmpty() &&
            notificationKey == null

    /** Redacts all captured event data so logs or exception messages never expose it. */
    override fun toString(): String = "PendingEventValues(redacted)"

    fun toTemplateContext(): TemplateContext = TemplateContext(
        timestamp = timestamp ?: System.currentTimeMillis(),
        batteryPercent = batteryPercent,
        isCharging = isCharging,
        wifiSsid = wifiSsid,
        smsSender = smsSender,
        smsBody = smsBody,
        smsOtp = smsOtp,
        locationLat = locationLat,
        locationLng = locationLng,
        values = values,
        notificationKey = notificationKey,
    )

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }

        /**
         * Captures only the event values referenced by actions that can run after [rule]'s wait
         * (both `actions` and `flow.elseActions`). Returns null when nothing is referenced so
         * callers never touch the Keystore.
         */
        fun capture(rule: Automation, context: TemplateContext): PendingEventValues? {
            val actions = (rule.effectiveActions + rule.flow?.elseActions.orEmpty()).toSet()
            val vars = LinkedHashSet<String>()
            for (template in templatesForActions(rule, actions)) {
                vars += TemplateRenderer.referencedVariables(template)
            }

            var timestamp: Long? = null
            var batteryPercent: Int? = null
            var isCharging: Boolean? = null
            var wifiSsid: String? = null
            var smsSender: String? = null
            var smsBody: String? = null
            var smsOtp: String? = null
            var locationLat: Double? = null
            var locationLng: Double? = null
            var notificationKey: String? = null
            val values = LinkedHashMap<String, String>()

            for (name in vars) {
                when (name) {
                    "trigger", "trigger.index", "rule.name",
                    "command.success", "command.status", "command.message", "command.id", "command.result" -> Unit
                    "time", "timestamp" -> timestamp = context.timestamp
                    "batteryPercent", "battery.percent" -> {
                        batteryPercent = context.batteryPercent
                        context.values[name]?.let { values[name] = it }
                    }
                    "isCharging", "charger.connected" -> {
                        isCharging = context.isCharging
                        context.values[name]?.let { values[name] = it }
                    }
                    "wifiSsid", "wifi.ssid" -> {
                        wifiSsid = context.wifiSsid ?: context.values["wifi.ssid"] ?: context.values["wifiSsid"]
                    }
                    "smsSender", "sms.sender" -> {
                        smsSender = context.smsSender ?: context.values["sms.sender"] ?: context.values["smsSender"]
                    }
                    "smsBody", "sms.body" -> {
                        smsBody = context.smsBody ?: context.values["sms.body"] ?: context.values["smsBody"]
                    }
                    "smsOtp", "sms.otp" -> {
                        smsOtp = context.smsOtp ?: context.values["sms.otp"] ?: context.values["smsOtp"]
                            ?: TemplateRenderer.extractOtp(context.smsBody ?: context.values["sms.body"])
                    }
                    "locationLat", "location.lat" -> {
                        locationLat = context.locationLat
                        context.values[name]?.let { values[name] = it }
                    }
                    "locationLng", "location.lng" -> {
                        locationLng = context.locationLng
                        context.values[name]?.let { values[name] = it }
                    }
                    "location.maps_url", "maps_url", "location.coords", "coords" -> {
                        locationLat = context.locationLat
                        locationLng = context.locationLng
                        context.values[name]?.let { values[name] = it }
                    }
                    // forRule falls back to the package when the rule has no app name.
                    "app.name" -> {
                        context.values[name]?.let { values[name] = it }
                        context.values["app.package"]?.let { values["app.package"] = it }
                    }
                    else -> {
                        context.values[name]?.let { values[name] = it }
                    }
                }
            }

            // ActionParametersFactory.resolveSmsRecipient falls back to smsSender when blank.
            if (smsSender == null && (ActionType.SEND_SMS in actions || ActionType.DRAFT_SMS in actions)) {
                if (rule.smsRecipient.isBlank() || rule.smsRecipient.contains("\${")) {
                    smsSender = context.smsSender ?: context.values["sms.sender"]
                }
            }

            // DISMISS_NOTIFICATION and nested JSON commands use the triggering notification key.
            if (ActionType.DISMISS_NOTIFICATION in actions || ActionType.EXECUTE_JSON_COMMAND in actions) {
                if (!context.notificationKey.isNullOrBlank()) {
                    notificationKey = context.notificationKey
                    context.values["notification.package"]?.let { values["notification.package"] = it }
                }
            }

            val snapshot = PendingEventValues(
                timestamp = timestamp,
                batteryPercent = batteryPercent,
                isCharging = isCharging,
                wifiSsid = wifiSsid,
                smsSender = smsSender,
                smsBody = smsBody,
                smsOtp = smsOtp,
                locationLat = locationLat,
                locationLng = locationLng,
                values = values,
                notificationKey = notificationKey,
            )
            return if (snapshot.isEmpty) null else snapshot
        }

        /** Always encrypts the serialized snapshot with AES-GCM; never passes through input. */
        fun encrypt(values: PendingEventValues): String =
            SecretCipher.encryptAlways(json.encodeToString(serializer(), values))

        /** Requires valid AES-GCM ciphertext and valid JSON; throws on any failure. */
        fun decrypt(ciphertext: String): PendingEventValues =
            json.decodeFromString(serializer(), SecretCipher.decryptRequired(ciphertext))

        private fun templatesForActions(rule: Automation, actions: Set<ActionType>): List<String> = buildList {
            for (action in actions) {
                when (action) {
                    ActionType.EXECUTE_JSON_COMMAND -> add(JsonCommandToken.split(rule.jsonCommandSource).template)
                    ActionType.RUN_TERMUX_COMMAND -> {
                        if (rule.termux.usesAdvanced) add(rule.termux.arguments)
                    }
                    ActionType.SHOW_NOTIFICATION -> {
                        add(rule.notificationTitle)
                        add(rule.notificationBody)
                    }
                    ActionType.MUSIC_SEARCH -> add(rule.musicQuery)
                    ActionType.MUSIC_PLAY_LINK -> add(rule.musicLink)
                    ActionType.OPEN_URL -> add(rule.url)
                    ActionType.SPEAK_TEXT -> add(rule.ttsText)
                    ActionType.CREATE_ALARM -> add(rule.alarmMessage)
                    ActionType.START_TIMER -> add(rule.timerMessage)
                    ActionType.CREATE_CALENDAR_EVENT -> {
                        add(rule.calendarTitle)
                        add(rule.calendarDescription)
                        add(rule.calendarLocation)
                    }
                    ActionType.HTTP_WEBHOOK -> {
                        add(rule.webhookUrl)
                        add(rule.webhookHeaders)
                        add(rule.webhookBody)
                    }
                    ActionType.OPEN_DIALER,
                    ActionType.DIAL_NUMBER,
                    ActionType.CALL_NUMBER -> add(rule.phoneNumber)
                    ActionType.SEND_SMS,
                    ActionType.DRAFT_SMS -> {
                        add(rule.smsRecipient)
                        add(rule.smsMessage)
                    }
                    ActionType.COPY_TO_CLIPBOARD -> add(rule.clipboardText)
                    else -> Unit
                }
            }
        }
    }
}
