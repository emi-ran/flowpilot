package com.flowpilot.app.data.model

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import com.flowpilot.app.data.security.SecretCipher

/**
 * Where / how an action can be executed, tied to the permission/access it needs.
 */
@Serializable
enum class CapabilityRequirement {
    /** Plain app with Usage Access only — no extra system powers needed. */
    NONE,

    /** Needs user-grantable special access to modify system settings (android.permission.WRITE_SETTINGS). */
    WRITE_SETTINGS,

    /** Needs the app to hold android.permission.WRITE_SECURE_SETTINGS (via ADB `pm grant`). */
    WRITE_SECURE_SETTINGS,

    /** Needs Shizuku running (and granted to this app). */
    SHIZUKU,

    /** Needs Android's notification runtime permission on Android 13+. */
    NOTIFICATIONS,
    /** Needs user-grantable notification listener access for media sessions. */
    NOTIFICATION_LISTENER,


    /** Needs user-grantable Notification Policy Access (Do Not Disturb access). */
    NOTIFICATION_POLICY,

    /** Needs a device vibrator. */
    VIBRATION,

    /** Needs android.permission.CALL_PHONE runtime permission to initiate phone calls directly. */
    CALL_PHONE,

    /** Needs calendar read and write permissions for direct event creation. */
    CALENDAR,

    /** Needs android.permission.SEND_SMS runtime permission to send SMS directly. */
    SEND_SMS,

    /** Not possible on this device at all (e.g. no NFC hardware). */
    UNSUPPORTED,
}

/** Groups actions shown in the picker (future actions slide into existing/new categories). */
@Serializable
enum class ActionCategory(val label: String) {
    CONNECTIVITY("Connectivity"),
    NFC("NFC"),
    BATTERY("Battery"),
    DISPLAY("Display"),
    ALERTS("Alerts"),
    AUDIO("Audio"),
    APPS_LINKS("Apps & Links"),
    CLOCK("Clock"),
    PHONE("Phone"),
    SMS("SMS"),
}

/** A concrete system action a rule can perform. */
@Serializable
enum class ActionType(val label: String, val category: ActionCategory, val requirement: CapabilityRequirement) {
    BLUETOOTH_ON("Turn Bluetooth on", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    BLUETOOTH_OFF("Turn Bluetooth off", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    BLUETOOTH_TOGGLE("Toggle Bluetooth", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    NFC_ON("Turn NFC on", ActionCategory.NFC, CapabilityRequirement.SHIZUKU),
    NFC_OFF("Turn NFC off", ActionCategory.NFC, CapabilityRequirement.SHIZUKU),
    NFC_TOGGLE("Toggle NFC", ActionCategory.NFC, CapabilityRequirement.SHIZUKU),
    BATTERY_SAVER_ON("Turn Battery Saver on", ActionCategory.BATTERY, CapabilityRequirement.WRITE_SECURE_SETTINGS),
    BATTERY_SAVER_OFF("Turn Battery Saver off", ActionCategory.BATTERY, CapabilityRequirement.WRITE_SECURE_SETTINGS),
    BATTERY_SAVER_TOGGLE("Toggle Battery Saver", ActionCategory.BATTERY, CapabilityRequirement.WRITE_SECURE_SETTINGS),
    DARK_THEME_ON("Turn Dark theme on", ActionCategory.DISPLAY, CapabilityRequirement.SHIZUKU),
    DARK_THEME_OFF("Turn Dark theme off", ActionCategory.DISPLAY, CapabilityRequirement.SHIZUKU),
    DARK_THEME_TOGGLE("Toggle Dark theme", ActionCategory.DISPLAY, CapabilityRequirement.SHIZUKU),
    AUTO_ROTATE_ON("Turn Auto-rotate on", ActionCategory.DISPLAY, CapabilityRequirement.WRITE_SETTINGS),
    AUTO_ROTATE_OFF("Turn Auto-rotate off", ActionCategory.DISPLAY, CapabilityRequirement.WRITE_SETTINGS),
    AUTO_ROTATE_TOGGLE("Toggle Auto-rotate", ActionCategory.DISPLAY, CapabilityRequirement.WRITE_SETTINGS),
    SHOW_NOTIFICATION("Show notification", ActionCategory.ALERTS, CapabilityRequirement.NOTIFICATIONS),
    DISMISS_NOTIFICATION("Dismiss notification", ActionCategory.ALERTS, CapabilityRequirement.NOTIFICATION_LISTENER),
    DND_ON("Turn Do Not Disturb on", ActionCategory.ALERTS, CapabilityRequirement.NOTIFICATION_POLICY),
    DND_OFF("Turn Do Not Disturb off", ActionCategory.ALERTS, CapabilityRequirement.NOTIFICATION_POLICY),
    DND_TOGGLE("Toggle Do Not Disturb", ActionCategory.ALERTS, CapabilityRequirement.NOTIFICATION_POLICY),
    VIBRATE("Vibrate", ActionCategory.ALERTS, CapabilityRequirement.VIBRATION),
    SOUND_PROFILE_NORMAL("Sound profile: Normal", ActionCategory.AUDIO, CapabilityRequirement.NOTIFICATION_POLICY),
    SOUND_PROFILE_VIBRATE("Sound profile: Vibrate", ActionCategory.AUDIO, CapabilityRequirement.NOTIFICATION_POLICY),
    SOUND_PROFILE_SILENT("Sound profile: Silent", ActionCategory.AUDIO, CapabilityRequirement.NOTIFICATION_POLICY),
    PLAY_SOUND("Play sound", ActionCategory.AUDIO, CapabilityRequirement.NONE),
    SET_MEDIA_VOLUME("Set media volume", ActionCategory.AUDIO, CapabilityRequirement.NONE),
    SET_NOTIFICATION_VOLUME("Set notification volume", ActionCategory.AUDIO, CapabilityRequirement.NONE),
    SET_ALARM_VOLUME("Set alarm volume", ActionCategory.AUDIO, CapabilityRequirement.NONE),
    MEDIA_PLAY("Play media", ActionCategory.AUDIO, CapabilityRequirement.NOTIFICATION_LISTENER),
    MEDIA_PAUSE("Pause media", ActionCategory.AUDIO, CapabilityRequirement.NOTIFICATION_LISTENER),
    MEDIA_TOGGLE("Toggle media playback", ActionCategory.AUDIO, CapabilityRequirement.NOTIFICATION_LISTENER),
    MEDIA_NEXT("Next track", ActionCategory.AUDIO, CapabilityRequirement.NOTIFICATION_LISTENER),
    MEDIA_PREVIOUS("Previous track", ActionCategory.AUDIO, CapabilityRequirement.NOTIFICATION_LISTENER),
    MUSIC_SEARCH("Search music", ActionCategory.AUDIO, CapabilityRequirement.NONE),
    MUSIC_PLAY_LINK("Play music link", ActionCategory.AUDIO, CapabilityRequirement.NONE),
    SPEAK_TEXT("Speak text (TTS)", ActionCategory.AUDIO, CapabilityRequirement.NONE),
    CREATE_ALARM("Create alarm", ActionCategory.CLOCK, CapabilityRequirement.NONE),
    START_TIMER("Start timer", ActionCategory.CLOCK, CapabilityRequirement.NONE),
    CREATE_CALENDAR_EVENT("Create calendar event", ActionCategory.CLOCK, CapabilityRequirement.CALENDAR),
    LAUNCH_APP("Launch app", ActionCategory.APPS_LINKS, CapabilityRequirement.NONE),
    OPEN_URL("Open URL", ActionCategory.APPS_LINKS, CapabilityRequirement.NONE),
    COPY_TO_CLIPBOARD("Copy to clipboard", ActionCategory.APPS_LINKS, CapabilityRequirement.NONE),
    RUN_TERMUX_COMMAND("Run Termux command", ActionCategory.APPS_LINKS, CapabilityRequirement.NONE),
    HTTP_WEBHOOK("Send HTTP webhook", ActionCategory.APPS_LINKS, CapabilityRequirement.NONE),
    EXECUTE_JSON_COMMAND("Execute JSON command", ActionCategory.APPS_LINKS, CapabilityRequirement.NONE),
    OPEN_DIALER("Open dialer", ActionCategory.PHONE, CapabilityRequirement.NONE),
    DIAL_NUMBER("Dial phone number", ActionCategory.PHONE, CapabilityRequirement.NONE),
    CALL_NUMBER("Call phone number directly", ActionCategory.PHONE, CapabilityRequirement.CALL_PHONE),
    SEND_SMS("Send SMS directly", ActionCategory.SMS, CapabilityRequirement.SEND_SMS),
    DRAFT_SMS("Prepare SMS draft", ActionCategory.SMS, CapabilityRequirement.NONE),
    MOBILE_DATA_ON("Turn Mobile Data on", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    MOBILE_DATA_OFF("Turn Mobile Data off", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    MOBILE_DATA_TOGGLE("Toggle Mobile Data", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    WIFI_ON("Turn Wi-Fi on", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    WIFI_OFF("Turn Wi-Fi off", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    WIFI_TOGGLE("Toggle Wi-Fi", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    AIRPLANE_MODE_ON("Turn Airplane mode on", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    AIRPLANE_MODE_OFF("Turn Airplane mode off", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    AIRPLANE_MODE_TOGGLE("Toggle Airplane mode", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    HOTSPOT_ON("Turn hotspot on", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    HOTSPOT_OFF("Turn hotspot off", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    HOTSPOT_TOGGLE("Toggle hotspot", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    TORCH_ON("Turn Flashlight on", ActionCategory.DISPLAY, CapabilityRequirement.NONE),
    TORCH_OFF("Turn Flashlight off", ActionCategory.DISPLAY, CapabilityRequirement.NONE),
    TORCH_TOGGLE("Toggle Flashlight", ActionCategory.DISPLAY, CapabilityRequirement.NONE),
    SET_SCREEN_BRIGHTNESS("Set screen brightness", ActionCategory.DISPLAY, CapabilityRequirement.WRITE_SETTINGS),
    AUTO_BRIGHTNESS_ON("Turn Auto-brightness on", ActionCategory.DISPLAY, CapabilityRequirement.WRITE_SETTINGS),
    AUTO_BRIGHTNESS_OFF("Turn Auto-brightness off", ActionCategory.DISPLAY, CapabilityRequirement.WRITE_SETTINGS),
    AUTO_BRIGHTNESS_TOGGLE("Toggle Auto-brightness", ActionCategory.DISPLAY, CapabilityRequirement.WRITE_SETTINGS),
    LOCK_SCREEN("Lock screen", ActionCategory.DISPLAY, CapabilityRequirement.SHIZUKU),
    FORCE_STOP_APP("Force stop app", ActionCategory.APPS_LINKS, CapabilityRequirement.SHIZUKU),
    LOCATION_ON("Turn Location on", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    LOCATION_OFF("Turn Location off", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    LOCATION_TOGGLE("Toggle Location", ActionCategory.CONNECTIVITY, CapabilityRequirement.SHIZUKU),
    SCREEN_TIMEOUT_15S("Screen timeout 15 seconds", ActionCategory.DISPLAY, CapabilityRequirement.WRITE_SETTINGS),
    SCREEN_TIMEOUT_30S("Screen timeout 30 seconds", ActionCategory.DISPLAY, CapabilityRequirement.WRITE_SETTINGS),
    SCREEN_TIMEOUT_1M("Screen timeout 1 minute", ActionCategory.DISPLAY, CapabilityRequirement.WRITE_SETTINGS),
    SCREEN_TIMEOUT_5M("Screen timeout 5 minutes", ActionCategory.DISPLAY, CapabilityRequirement.WRITE_SETTINGS),
    SCREEN_TIMEOUT_10M("Screen timeout 10 minutes", ActionCategory.DISPLAY, CapabilityRequirement.WRITE_SETTINGS),
    TAKE_SCREENSHOT("Take screenshot", ActionCategory.DISPLAY, CapabilityRequirement.SHIZUKU),
    /** What it needs depends on the rule's [PhotoMethod]; see requiredPermissions. */
    TAKE_PHOTO("Take photo", ActionCategory.DISPLAY, CapabilityRequirement.NONE),
    /** JSON-command only: sets a persistent variable. */
    SET_VARIABLE("Set variable", ActionCategory.APPS_LINKS, CapabilityRequirement.NONE),
    /** JSON-command only: enables or disables another rule by name. */
    SET_RULE_ENABLED("Enable or disable rule", ActionCategory.APPS_LINKS, CapabilityRequirement.NONE);

    companion object {
        fun fromId(id: String): ActionType? = entries.firstOrNull { it.name == id }
    }
}

/** Which camera TAKE_PHOTO uses. */
@Serializable
enum class PhotoCamera { BACK, FRONT }

/** How TAKE_PHOTO takes the picture. */
@Serializable
enum class PhotoMethod {
    /** The phone's camera app when Shizuku is ready, otherwise or on failure FlowPilot's camera. */
    AUTOMATIC,
    PHONE_CAMERA,
    FLOWPILOT,
}

/** Which notifications DISMISS_NOTIFICATION removes when a notification rule fires. */
@Serializable
enum class NotificationDismissScope {
    /** Only the notification that triggered the rule. */
    THIS,

    /** Every active notification posted by the triggering app. */
    ALL_FROM_PACKAGE,
}

/** Groups trigger choices in the picker. */
@Serializable
enum class TriggerCategory(val label: String) {
    APP("App"),
    POWER("Power"),
    DISPLAY("Display"),
    TIME("Time"),
    NETWORK("Network"),
    BLUETOOTH("Bluetooth"),
    NFC_TAG("NFC"),
    NOTIFICATION("Notification"),
    PHONE("Phone"),
    SMS("SMS"),
    MOTION("Motion"),
    LOCATION("Location"),
    MEDIA("Media"),
    SOUND("Sound"),
    AUDIO("Audio"),
}

@Serializable
enum class ConditionType(val label: String) {
    BATTERY_BELOW("Battery below level"),
    BATTERY_ABOVE("Battery above level"),
    CHARGER_CONNECTED("Charger connected"),
    CHARGER_DISCONNECTED("Charger disconnected"),
    SCREEN_ON("Screen is on"),
    SCREEN_OFF("Screen is off"),
    WIFI_CONNECTED("Connected to Wi-Fi"),
    WIFI_DISCONNECTED("Disconnected from Wi-Fi"),
    TIME_BETWEEN("Time is between"),
    DAYS_OF_WEEK("Days of week"),
    BLUETOOTH_DEVICE_CONNECTED("Bluetooth device connected"),
    HEADSET_CONNECTED("Headset connected"),
    DND_ON("Do Not Disturb is on"),
    RINGER_MODE("Ringer mode is"),
    AIRPLANE_MODE_ON("Airplane mode is on"),
    MOBILE_DATA_ON("Mobile data is on"),
    WIFI_ENABLED("Wi-Fi is turned on"),
    LOCATION_ON("Location is on"),
    CHARGER_TYPE("Charger type is"),
    BATTERY_TEMPERATURE_ABOVE("Battery temperature above"),
    VARIABLE_EQUALS("Variable equals"),
    APP_IN_FOREGROUND("App in foreground"),
    HOTSPOT_ON("Hotspot is on"),
    HOTSPOT_OFF("Hotspot is off"),
    BLUETOOTH_ON("Bluetooth is on"),
    BLUETOOTH_OFF("Bluetooth is off"),
    NFC_ON("NFC is on"),
    NFC_OFF("NFC is off"),
    BATTERY_SAVER_ON("Battery saver is on"),
    BATTERY_SAVER_OFF("Battery saver is off"),
    DARK_THEME_ON("Dark theme is on"),
    DARK_THEME_OFF("Dark theme is off"),
    AUTO_ROTATE_ON("Auto-rotate is on"),
    AUTO_ROTATE_OFF("Auto-rotate is off"),
    AUTO_BRIGHTNESS_ON("Auto-brightness is on"),
    AUTO_BRIGHTNESS_OFF("Auto-brightness is off"),
    TORCH_ON("Flashlight is on"),
    TORCH_OFF("Flashlight is off"),
    MEDIA_VOLUME("Media volume"),
    NOTIFICATION_VOLUME("Notification volume"),
    ALARM_VOLUME("Alarm volume"),
    SCREEN_BRIGHTNESS("Screen brightness"),
    SCREEN_TIMEOUT("Screen timeout"),
    WIFI_DISABLED("Wi-Fi is off"),
    BLUETOOTH_DEVICE_DISCONNECTED("Bluetooth device disconnected"),
    HEADSET_DISCONNECTED("Headset disconnected"),
    DND_OFF("Do Not Disturb is off"),
    AIRPLANE_MODE_OFF("Airplane mode is off"),
    LOCATION_OFF("Location is off"),
    MOBILE_DATA_OFF("Mobile data is off"),
    APP_NOT_IN_FOREGROUND("App is in the background or closed"),
    DEVICE_UNLOCKED("Device is unlocked"),
    DEVICE_LOCKED("Device is locked"),
    LIGHT_BELOW("Ambient light below"),
    LIGHT_ABOVE("Ambient light above"),
    FACE_UP("Device face up"),
    FACE_DOWN("Device face down"),
    CALL_RINGING("Phone is ringing"),
    CALL_ACTIVE("Call in progress"),
    CALL_IDLE("No active call"),
    MEDIA_PLAYING("Media is playing"),
    MEDIA_PAUSED("Media is paused"),
    INSIDE_AREA("Inside a location area"),
    OUTSIDE_AREA("Outside a location area"),
}

/** Ringer mode a [ConditionType.RINGER_MODE] condition compares against. */
@Serializable
enum class RingerModeCondition { NORMAL, VIBRATE, SILENT }

/** Plug source a [ConditionType.CHARGER_TYPE] condition compares against. */
@Serializable
enum class ChargerTypeCondition { AC, USB, WIRELESS }

@Serializable
data class RuleCondition(
    val type: ConditionType,
    val batteryLevel: Int = 50,
    val wifiSsid: String = "",
    val startMinute: Int = 23 * 60,
    val endMinute: Int = 7 * 60,
    val days: Set<Int> = emptySet(),
    /** Bonded device address for [ConditionType.BLUETOOTH_DEVICE_CONNECTED]; blank matches any device. */
    val bluetoothDeviceAddress: String = "",
    /** Cached device name for readable UI; the address remains the matcher. */
    val bluetoothDeviceName: String = "",
    /** Expected ringer mode for [ConditionType.RINGER_MODE]. */
    val ringerMode: RingerModeCondition = RingerModeCondition.NORMAL,
    /** Expected plug source for [ConditionType.CHARGER_TYPE]. */
    val chargerType: ChargerTypeCondition = ChargerTypeCondition.AC,
    /** Threshold in degrees Celsius for [ConditionType.BATTERY_TEMPERATURE_ABOVE]. */
    val temperatureC: Int = 40,
    /** Variable name and expected value for [ConditionType.VARIABLE_EQUALS]. */
    val variableName: String = "",
    val variableValue: String = "",
    /** Package and cached label for [ConditionType.APP_IN_FOREGROUND]. */
    val appPackage: String = "",
    val appName: String = "",
    val lightLux: Int = 100,
    val areaLatitude: Double = 0.0,
    val areaLongitude: Double = 0.0,
    val areaRadius: Int = 150,
    val areaName: String = "",
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val stateValue: Int = 30,
)

@Serializable
enum class ConditionCombinator { AND, OR }

/**
 * Optional condition tree for nested AND / OR / NOT logic.
 *
 * Rules without a tree keep the legacy flat-AND [Automation.conditions] behavior.
 */
@Serializable
sealed interface ConditionNode {
    /** A single condition, evaluated with the same semantics as the legacy flat list. */
    @Serializable
    @SerialName("leaf")
    data class Leaf(val condition: RuleCondition) : ConditionNode

    /**
     * A boolean group. An empty AND group matches, an empty OR group does not;
     * [negate] flips the combined result afterwards.
     */
    @Serializable
    @SerialName("group")
    data class Group(
        val combinator: ConditionCombinator = ConditionCombinator.AND,
        val negate: Boolean = false,
        val children: List<ConditionNode> = emptyList(),
    ) : ConditionNode

    companion object {
        /** Maximum supported group nesting; deeper imported trees are rejected. */
        const val MAX_DEPTH = 4

        /** Maximum number of leaves accepted in an imported tree. */
        const val MAX_LEAVES = 32
    }
}

/** Every leaf in document order, used to keep [Automation.conditions] in sync with a tree. */
fun ConditionNode.flattenConditions(): List<RuleCondition> = when (this) {
    is ConditionNode.Leaf -> listOf(condition)
    is ConditionNode.Group -> children.flatMap { it.flattenConditions() }
}

@Serializable
enum class VibrationPattern(val label: String) {
    PULSE("Pulse"),
    DOUBLE_TAP("Double tap"),
    ALERT("Alert"),
    HEARTBEAT("Heartbeat"),
    TRIPLE_TAP("Triple tap"),
    SOS("SOS"),
}

@Serializable
enum class SoundPreset(val label: String) {
    NOTIFICATION("Notification sound"),
    ALARM("Alarm sound"),
    RINGTONE("Ringtone"),
    CUSTOM("Custom audio file"),
}

@Serializable
data class TtsVoiceOption(
    val name: String,
    val locale: String,
    val displayName: String,
)

/** What event on a chosen app triggers a rule. */
@Serializable
enum class TriggerEvent(val label: String, val category: TriggerCategory) {
    APP_OPENED("App opened", TriggerCategory.APP),
    APP_CLOSED("App closed", TriggerCategory.APP),
    CHARGER_CONNECTED("Charger connected", TriggerCategory.POWER),
    CHARGER_DISCONNECTED("Charger disconnected", TriggerCategory.POWER),
    BATTERY_BELOW("Battery below level", TriggerCategory.POWER),
    BATTERY_ABOVE("Battery above level", TriggerCategory.POWER),
    SCREEN_ON("Screen turned on", TriggerCategory.DISPLAY),
    SCREEN_OFF("Screen turned off", TriggerCategory.DISPLAY),
    TIME_SCHEDULE("At scheduled time", TriggerCategory.TIME),
    WIFI_ENABLED("Wi-Fi turned on", TriggerCategory.NETWORK),
    HOTSPOT_ON("Hotspot turned on", TriggerCategory.NETWORK),
    HOTSPOT_OFF("Hotspot turned off", TriggerCategory.NETWORK),
    BLUETOOTH_ON("Bluetooth turned on", TriggerCategory.BLUETOOTH),
    BLUETOOTH_OFF("Bluetooth turned off", TriggerCategory.BLUETOOTH),
    NFC_ON("NFC turned on", TriggerCategory.NFC_TAG),
    NFC_OFF("NFC turned off", TriggerCategory.NFC_TAG),
    BATTERY_SAVER_ON("Battery saver turned on", TriggerCategory.POWER),
    BATTERY_SAVER_OFF("Battery saver turned off", TriggerCategory.POWER),
    DARK_THEME_ON("Dark theme turned on", TriggerCategory.DISPLAY),
    DARK_THEME_OFF("Dark theme turned off", TriggerCategory.DISPLAY),
    AUTO_ROTATE_ON("Auto-rotate turned on", TriggerCategory.DISPLAY),
    AUTO_ROTATE_OFF("Auto-rotate turned off", TriggerCategory.DISPLAY),
    AUTO_BRIGHTNESS_ON("Auto-brightness turned on", TriggerCategory.DISPLAY),
    AUTO_BRIGHTNESS_OFF("Auto-brightness turned off", TriggerCategory.DISPLAY),
    TORCH_ON("Flashlight turned on", TriggerCategory.DISPLAY),
    TORCH_OFF("Flashlight turned off", TriggerCategory.DISPLAY),
    AIRPLANE_MODE_ON("Airplane mode turned on", TriggerCategory.NETWORK),
    AIRPLANE_MODE_OFF("Airplane mode turned off", TriggerCategory.NETWORK),
    MOBILE_DATA_ON("Mobile data turned on", TriggerCategory.NETWORK),
    MOBILE_NETWORK_TYPE_CHANGED("Mobile network type changed", TriggerCategory.NETWORK),
    MOBILE_DATA_OFF("Mobile data turned off", TriggerCategory.NETWORK),
    LOCATION_ON("Location turned on", TriggerCategory.LOCATION),
    LOCATION_OFF("Location turned off", TriggerCategory.LOCATION),
    DEVICE_LOCKED("Device locked", TriggerCategory.DISPLAY),
    MEDIA_VOLUME("Media volume", TriggerCategory.AUDIO),
    NOTIFICATION_VOLUME("Notification volume", TriggerCategory.SOUND),
    ALARM_VOLUME("Alarm volume", TriggerCategory.SOUND),
    SCREEN_BRIGHTNESS("Screen brightness", TriggerCategory.DISPLAY),
    SCREEN_TIMEOUT("Screen timeout", TriggerCategory.DISPLAY),
    WIFI_DISABLED("Wi-Fi turned off", TriggerCategory.NETWORK),
    WIFI_CONNECTED("Connected to Wi-Fi", TriggerCategory.NETWORK),
    WIFI_DISCONNECTED("Disconnected from Wi-Fi", TriggerCategory.NETWORK),
    BLUETOOTH_CONNECTED("Bluetooth device connected", TriggerCategory.BLUETOOTH),
    BLUETOOTH_DISCONNECTED("Bluetooth device disconnected", TriggerCategory.BLUETOOTH),
    NFC_TAG_SCANNED("NFC tag scanned", TriggerCategory.NFC_TAG),
    NOTIFICATION_RECEIVED("Notification received", TriggerCategory.NOTIFICATION),
    CALL_RINGING("Incoming call ringing", TriggerCategory.PHONE),
    CALL_ANSWERED("Call active / answered", TriggerCategory.PHONE),
    CALL_OUTGOING("Outgoing call started", TriggerCategory.PHONE),
    CALL_ENDED("Call ended", TriggerCategory.PHONE),
    DEVICE_FLIPPED_DOWN("Device flipped face down", TriggerCategory.MOTION),
    DEVICE_FLIPPED_UP("Device flipped face up", TriggerCategory.MOTION),
    DEVICE_SHAKE("Device shaken", TriggerCategory.MOTION),
    BACK_DOUBLE_TAP("Double tap on back", TriggerCategory.MOTION),
    DEVICE_UNLOCKED("Device unlocked", TriggerCategory.DISPLAY),
    LIGHT_BELOW("Ambient light below level", TriggerCategory.DISPLAY),
    LIGHT_ABOVE("Ambient light above level", TriggerCategory.DISPLAY),
    SMS_RECEIVED("SMS received", TriggerCategory.SMS),
    GEOFENCE_ENTER("Entered location area", TriggerCategory.LOCATION),
    GEOFENCE_EXIT("Exited location area", TriggerCategory.LOCATION),
    MEDIA_PLAYING("Media started playing", TriggerCategory.MEDIA),
    MEDIA_PAUSED("Media paused", TriggerCategory.MEDIA),
    MEDIA_TRACK_CHANGED("Media track changed", TriggerCategory.MEDIA),
    RINGER_NORMAL("Ringer set to normal", TriggerCategory.SOUND),
    RINGER_VIBRATE("Ringer set to vibrate", TriggerCategory.SOUND),
    RINGER_SILENT("Ringer set to silent", TriggerCategory.SOUND),
    DND_ENABLED("Do Not Disturb turned on", TriggerCategory.SOUND),
    DND_DISABLED("Do Not Disturb turned off", TriggerCategory.SOUND),
    HEADSET_CONNECTED("Headset connected", TriggerCategory.AUDIO),
    HEADSET_DISCONNECTED("Headset disconnected", TriggerCategory.AUDIO);

    companion object {
        fun fromId(id: String): TriggerEvent? = entries.firstOrNull { it.name == id }
    }
}

/** Content match criteria for incoming SMS triggers. */
@Serializable
enum class SmsMatchMode(val label: String) {
    CONTAINS("Contains keyword"),
    EQUALS("Equals text exactly"),
    STARTS_WITH("Starts with text"),
    REGEX("Matches regex"),
    ANY("Any SMS"),
}

/**
 * A single automation rule.
 *
 * @property id stable identifier
 * @property name user-facing name
 * @property enabled whether the engine considers this rule
 * @property triggerEvent opened / closed / call / etc.
 * @property appPackage package that must open/close
 * @property appName cached display name for UI
 * @property action what to do when triggered
 * @property createdAt epoch millis
 * @property lastTriggeredAt epoch millis, 0 if never
 */
@Serializable
data class RuleFlow(
    val waitMinutes: Int = 0,
    val branch: ConditionNode.Group? = null,
    val elseActions: List<ActionType> = emptyList(),
    val holdMinutes: List<Int> = emptyList(),
    val restart: Boolean = false,
    /** Seconds on top of [waitMinutes]. Omitted when 0, so minute-only rules serialize as before. */
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val waitSeconds: Int = 0,
) {
    /** The one definition of "how long this rule waits"; 0 means it does not wait. */
    val totalWaitSeconds: Long get() = waitMinutes * 60L + waitSeconds

    /** When a rule triggered at [now] (epoch millis) continues, or null when it runs at once. */
    fun waitDueAt(now: Long): Long? = totalWaitSeconds.takeIf { it > 0 }?.let { now + it * 1000 }

    companion object {
        const val MAX_WAIT_SECONDS = 1440 * 60L
    }
}

@Serializable
data class Automation(
    val id: String,
    val name: String,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val flow: RuleFlow? = null,
    val enabled: Boolean = true,
    val triggerEvent: TriggerEvent = TriggerEvent.APP_OPENED,
    /** Non-null versioned OR list supersedes every legacy trigger field. */
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val triggerDefinitions: TriggerDefinitions? = null,
    /** Runtime-only source index; never written to exports, backups or storage. */
    @kotlinx.serialization.Transient
    val matchedTriggerIndex: Int = 0,
    val appPackage: String = "",
    val appName: String = "",
    val scheduledMinute: Int = 0,
    val scheduledDays: Set<Int> = emptySet(),
    val intervalMinutes: Int? = null,
    val windowStartMinute: Int? = null,
    val windowEndMinute: Int? = null,
    val batteryLevel: Int = 50,
    val wifiSsid: String = "",
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val mobileNetworkFrom: MobileNetworkType = MobileNetworkType.ANY,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val mobileNetworkTo: MobileNetworkType = MobileNetworkType.ANY,
    /** Bonded Bluetooth device selected for Bluetooth trigger matching. */
    val bluetoothDeviceAddress: String = "",
    /** Cached Bluetooth device name for readable rule UI; address remains matcher. */
    val bluetoothDeviceName: String = "",
    /** Normalized NFC tag ID (hex string, uppercase, without colons) selected for NFC tag trigger matching. */
    val nfcTagId: String = "",
    val notificationAppPackage: String = "",
    val notificationAppName: String = "",
    val notificationKeyword: String = "",
    val notificationTitleFilter: String = "",
    val notificationTitleMatchMode: NotificationMatchMode = NotificationMatchMode.CONTAINS,
    val notificationMessageFilter: String = "",
    val notificationMessageMatchMode: NotificationMatchMode = NotificationMatchMode.CONTAINS,
    /** Optional media-session package filter; empty matches any player. */
    val mediaTriggerPackage: String = "",
    /** Legacy flat-AND condition list; still authoritative when [conditionTree] is null. */
    val conditions: List<RuleCondition> = emptyList(),
    /**
     * Optional nested AND / OR / NOT tree. When present it supersedes [conditions] for evaluation;
     * [conditions] is kept as a flattened leaf list for backward-compatible readers and exports.
     * Null is never encoded so rules without a tree keep the exact legacy JSON shape.
     */
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val conditionTree: ConditionNode? = null,
    val notificationTitle: String = "FlowPilot",
    val notificationBody: String = "Automation ran",
    val vibrationPattern: VibrationPattern = VibrationPattern.PULSE,
    val vibrationDurationMs: Int = 220,
    val vibrationAmplitude: Int = 180,
    val mediaVolumePercent: Int = 50,
    val notificationVolumePercent: Int = 50,
    val alarmVolumePercent: Int = 50,
    /** Optional media-session target; empty selects the active player. */
    val mediaTargetPackage: String = "",
    val musicAppPackage: String = "",
    val musicQuery: String = "",
    val musicLink: String = "",
    val soundPreset: SoundPreset = SoundPreset.NOTIFICATION,
    val soundUri: String = "",
    val soundName: String = "",
    val soundDurationMs: Int = 3_000,
    val soundStopOnUnlock: Boolean = false,
    val photoCamera: PhotoCamera = PhotoCamera.BACK,
    val photoMethod: PhotoMethod = PhotoMethod.AUTOMATIC,
    /** FlowPilot's front camera only: preview and saved photo are mirrored together. */
    val photoMirror: Boolean = false,
    val launchPackage: String = "",
    val launchAppName: String = "",
    val url: String = "",
    val ttsText: String = "",
    val ttsVoiceName: String = "",
    val ttsSpeechRate: Float = 1.0f,
    val ttsAudioFileName: String = "",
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
    /** Template supplying the entire JSON command; never logged as execution output. */
    val jsonCommandSource: String = "",
    val termux: TermuxCommand = TermuxCommand(),
    /** Telephone number used for DIAL_NUMBER and CALL_NUMBER actions. */
    val phoneNumber: String = "",
    /** Sender filter for SMS_RECEIVED trigger (empty matches any). */
    val smsSenderFilter: String = "",
    /** Matching mode for SMS_RECEIVED trigger text. */
    val smsMatchMode: SmsMatchMode = SmsMatchMode.CONTAINS,
    /** Keyword or pattern for SMS_RECEIVED trigger. */
    val smsKeyword: String = "",
    /** Recipient telephone number or variable (${sms.sender}) for SEND_SMS / DRAFT_SMS actions. */
    val smsRecipient: String = "",
    /** Message text template for SEND_SMS / DRAFT_SMS actions. */
    val smsMessage: String = "",
    /** Text template copied to the clipboard by COPY_TO_CLIPBOARD; the rendered value is never logged or stored in history. */
    val clipboardText: String = "",
    val action: ActionType = ActionType.NFC_ON,
    val actions: List<ActionType> = emptyList(),
    /** Per-action optional delay in seconds (0..300), sequential with matching index in actions. */
    val actionDelays: List<Int> = emptyList(),
    /** Cooldown duration in minutes (0 means disabled, stored values clamp to 1440). Blocks automatic trigger evaluation when (now - lastTriggeredAt) < cooldown. */
    val cooldownMinutes: Int = 0,
    /** Optional free-text group label used by the home list filter; blank means unlabeled. */
    val label: String = "",
    /** Increments for each saved rule change, invalidating pending executions from older snapshots. */
    val executionRevision: Long = 0L,
    /** Durable automatic-execution lease; never contains action or webhook data. */
    val executionLeaseToken: String = "",
    val executionLeaseExpiresAt: Long = 0L,
    /** Whether motion/flip triggers should listen and evaluate even when the device screen is off. */
    val flipScreenOffDetection: Boolean = false,
    /** Threshold in lux for LIGHT_BELOW / LIGHT_ABOVE triggers. */
    val lightLux: Int = 10,
    /**
     * Required shake force (m/s^2 above gravity) for the DEVICE_SHAKE trigger.
     * Each rule keeps its own value, so a gentle shake can drive one automation while another needs a firm shake.
     */
    val shakeThreshold: Float = DEFAULT_SHAKE_THRESHOLD,
    /** Required force of the softer tap (m/s^2) for the BACK_DOUBLE_TAP trigger. */
    val tapStrength: Float = DEFAULT_TAP_STRENGTH,
    /** Screen brightness percent (0..100) for SET_SCREEN_BRIGHTNESS action. */
    val screenBrightnessPercent: Int = 50,
    /** Target package for FORCE_STOP_APP action. */
    val forceStopPackage: String = "",
    /** Cached target app display name for FORCE_STOP_APP action. */
    val forceStopAppName: String = "",
    /** Scope of the DISMISS_NOTIFICATION action (notification-triggered rules only). */
    val dismissScope: NotificationDismissScope = NotificationDismissScope.THIS,
    /** User-defined label for GEOFENCE_ENTER / GEOFENCE_EXIT triggers (e.g. "Home", "Work"). */
    val geofenceName: String = "",
    /** Target latitude for GEOFENCE_ENTER / GEOFENCE_EXIT triggers. */
    val geofenceLatitude: Double = 0.0,
    /** Target longitude for GEOFENCE_ENTER / GEOFENCE_EXIT triggers. */
    val geofenceLongitude: Double = 0.0,
    /** Target radius in meters for GEOFENCE_ENTER / GEOFENCE_EXIT triggers (default 150m, range 50..1000m). */
    val geofenceRadiusMeters: Int = 150,
    val createdAt: Long,
    val lastTriggeredAt: Long = 0L,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val stateValue: Int = 30,
) {
    /** Legacy SMS-generated names exposed sender filters; keep custom names unchanged. */
    val normalizedName: String
        get() = if (triggerEvent == TriggerEvent.SMS_RECEIVED &&
            LEGACY_SMS_GENERATED_NAME.matches(name)
        ) {
            "SMS Received · ${effectiveActions.joinToString(" + ") { it.label }}"
        } else {
            name
        }

    val effectiveActions: List<ActionType>
        get() = if (actions.isNotEmpty()) actions else listOf(action)

    val effectiveActionDelays: List<Int>
        get() {
            val count = effectiveActions.size
            return List(count) { i ->
                actionDelays.getOrNull(i)?.coerceIn(0, 300) ?: 0
            }
        }

    val effectiveCooldownMinutes: Int
        get() = cooldownMinutes.coerceIn(0, 1440)

    fun isCoolingDown(nowMs: Long): Boolean {
        val cdMinutes = effectiveCooldownMinutes
        if (cdMinutes <= 0 || lastTriggeredAt <= 0L) return false
        val elapsedMs = nowMs - lastTriggeredAt
        if (elapsedMs < 0L) return true // Future timestamp safety
        val cooldownMs = cdMinutes * 60_000L
        return elapsedMs < cooldownMs
    }

    val actionSummary: String
        get() {
            val delays = effectiveActionDelays
            return effectiveActions.mapIndexed { idx, act ->
                val delaySec = delays.getOrElse(idx) { 0 }
                if (delaySec > 0) "${act.label} (+${delaySec}s)" else act.label
            }.joinToString(" + ")
        }

    /**
     * Returns a copy with sensitive webhook and JSON source fields encrypted for storage.
     */
    fun withEncryptedSecrets(): Automation {
        val needsEncryption = webhookUrl.isNotEmpty() || webhookHeaders.isNotEmpty() || webhookBody.isNotEmpty() ||
            jsonCommandSource.isNotEmpty() || termux.privateFields().any(String::isNotEmpty)
        if (!needsEncryption) return this
        return copy(
            webhookUrl = SecretCipher.encrypt(webhookUrl),
            webhookHeaders = SecretCipher.encrypt(webhookHeaders),
            webhookBody = SecretCipher.encrypt(webhookBody),
            jsonCommandSource = SecretCipher.encrypt(jsonCommandSource),
            termux = termux.mapPrivateFields(SecretCipher::encrypt),
        )
    }

    /**
     * Returns a copy with sensitive webhook and JSON source fields decrypted for runtime/UI usage.
     */
    fun withDecryptedSecrets(): Automation {
        val needsDecryption = SecretCipher.isEncrypted(webhookUrl) ||
            SecretCipher.isEncrypted(webhookHeaders) ||
            SecretCipher.isEncrypted(webhookBody) || SecretCipher.isEncrypted(jsonCommandSource) ||
            termux.privateFields().any(SecretCipher::isEncrypted)
        if (!needsDecryption) return this
        return copy(
            webhookUrl = SecretCipher.decrypt(webhookUrl),
            webhookHeaders = SecretCipher.decrypt(webhookHeaders),
            webhookBody = SecretCipher.decrypt(webhookBody),
            jsonCommandSource = SecretCipher.decrypt(jsonCommandSource),
            termux = termux.mapPrivateFields(SecretCipher::decrypt),
        )
    }

    /**
     * Like [withDecryptedSecrets] but an undecryptable field keeps its stored ciphertext instead of
     * becoming empty, so a later save re-stores the original value rather than erasing it.
     * Use for UI/state loading.
     */
    fun withDecryptedSecretsPreservingUndecryptable(): Automation {
        fun open(value: String): String = SecretCipher.decryptOrNull(value) ?: value
        return copy(
            webhookUrl = open(webhookUrl),
            webhookHeaders = open(webhookHeaders),
            webhookBody = open(webhookBody),
            jsonCommandSource = open(jsonCommandSource),
            termux = termux.mapPrivateFields(::open),
        )
    }

    /**
     * Like [withDecryptedSecrets] but throws [com.flowpilot.app.data.security.SecretDecryptionException]
     * when any secret cannot be decrypted. Use before export, clone, or any persisted rewrite.
     */
    fun withDecryptedSecretsStrict(): Automation = copy(
        webhookUrl = SecretCipher.decryptStrict(webhookUrl),
        webhookHeaders = SecretCipher.decryptStrict(webhookHeaders),
        webhookBody = SecretCipher.decryptStrict(webhookBody),
        jsonCommandSource = SecretCipher.decryptStrict(jsonCommandSource),
        termux = termux.mapPrivateFields(SecretCipher::decryptStrict),
    )

    companion object {
        const val MAX_LABEL_LENGTH = 40

        /** Softest usable shake force handed to the detector. */
        const val MIN_SHAKE_THRESHOLD = 6f
        /** Firmest shake force; about what an 8 g accelerometer can report. */
        const val MAX_SHAKE_THRESHOLD = 60f
        /** Default required shake force (firm shake). */
        const val DEFAULT_SHAKE_THRESHOLD = 20f

        const val MIN_TAP_STRENGTH = 0.8f
        const val MAX_TAP_STRENGTH = 6f
        const val DEFAULT_TAP_STRENGTH = 1f

        val LEGACY_SMS_GENERATED_NAME = Regex("SMS from (?=[+0-9 ()./-]*[0-9][+0-9 ()./-]*[0-9][+0-9 ()./-]*[0-9][+0-9 ()./-]* · )[+0-9 ()./-]* · .+")
    }
}
