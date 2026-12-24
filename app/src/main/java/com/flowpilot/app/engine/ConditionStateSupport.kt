package com.flowpilot.app.engine

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.BatteryManager
import androidx.core.location.LocationManagerCompat
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import com.flowpilot.app.actions.VariableStore
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.RingerModeCondition
import com.flowpilot.app.data.model.flattenConditions
import com.flowpilot.app.data.model.deviceEvents
import com.flowpilot.app.data.model.normalizedTriggers

/**
 * Which on-demand [LiveSystemState] fields the enabled rules' conditions need.
 * Fields no rule uses are never read (and no receiver is registered for them).
 */
data class ConditionStateDemand(
    val bluetoothDevices: Boolean = false,
    val headset: Boolean = false,
    val dnd: Boolean = false,
    val ringer: Boolean = false,
    val airplane: Boolean = false,
    val mobileData: Boolean = false,
    val wifiEnabled: Boolean = false,
    val location: Boolean = false,
    val battery: Boolean = false,
    val variables: Boolean = false,
    val foreground: Boolean = false,
    val lock: Boolean = false,
    val light: Boolean = false,
    val flip: Boolean = false,
    val area: Boolean = false,
    val calls: Boolean = false,
    val media: Boolean = false,
    val settings: Set<String> = emptySet(),
    val hasSettingTriggers: Boolean = false,
) {
    companion object {
        private val settingTypes = deviceEvents.map { it.name }.toSet() - setOf(
            "MOBILE_DATA_ON", "MOBILE_DATA_OFF", "AIRPLANE_MODE_ON", "AIRPLANE_MODE_OFF",
            "LOCATION_ON", "LOCATION_OFF", "DEVICE_LOCKED",
        )
        fun from(rules: List<Automation>): ConditionStateDemand {
            val types = rules.filter { it.enabled }
                .flatMap { (it.conditionTree?.flattenConditions() ?: it.conditions) + (it.flow?.branch?.flattenConditions() ?: emptyList()) }
                .mapTo(mutableSetOf()) { it.type }
            val watched = rules.asSequence().filter { it.enabled }.flatMap { it.normalizedTriggers() }
                .map { it.event }.filter { it in deviceEvents }.toSet()
            watched.forEach { types.add(ConditionType.valueOf(it.name)) }
            val settings = types.mapNotNullTo(mutableSetOf()) { type ->
                val name = type.name
                if (name !in settingTypes) null else name.removeSuffix("_ON").removeSuffix("_OFF")
            }
            return ConditionStateDemand(
                settings = settings,
                hasSettingTriggers = watched.isNotEmpty(),
                lock = ConditionType.DEVICE_UNLOCKED in types || ConditionType.DEVICE_LOCKED in types,
                area = ConditionType.INSIDE_AREA in types || ConditionType.OUTSIDE_AREA in types,
                light = ConditionType.LIGHT_BELOW in types || ConditionType.LIGHT_ABOVE in types,
                flip = ConditionType.FACE_UP in types || ConditionType.FACE_DOWN in types,
                calls = ConditionType.CALL_ACTIVE in types || ConditionType.CALL_RINGING in types || ConditionType.CALL_IDLE in types,
                media = ConditionType.MEDIA_PLAYING in types || ConditionType.MEDIA_PAUSED in types,
                bluetoothDevices = ConditionType.BLUETOOTH_DEVICE_CONNECTED in types || ConditionType.BLUETOOTH_DEVICE_DISCONNECTED in types,
                headset = ConditionType.HEADSET_CONNECTED in types || ConditionType.HEADSET_DISCONNECTED in types,
                dnd = ConditionType.DND_ON in types || ConditionType.DND_OFF in types,
                ringer = ConditionType.RINGER_MODE in types,
                airplane = ConditionType.AIRPLANE_MODE_ON in types || ConditionType.AIRPLANE_MODE_OFF in types,
                mobileData = ConditionType.MOBILE_DATA_ON in types || ConditionType.MOBILE_DATA_OFF in types,
                wifiEnabled = ConditionType.WIFI_ENABLED in types || ConditionType.WIFI_DISABLED in types,
                location = ConditionType.LOCATION_ON in types || ConditionType.LOCATION_OFF in types,
                variables = ConditionType.VARIABLE_EQUALS in types,
                foreground = ConditionType.APP_IN_FOREGROUND in types || ConditionType.APP_NOT_IN_FOREGROUND in types,
                battery = ConditionType.CHARGER_TYPE in types || ConditionType.BATTERY_TEMPERATURE_ABOVE in types,
            )
        }
    }
}

/** Pure decoders for platform values; kept free of Android calls so JVM tests can cover them. */
object ConditionStateDecoders {
    private const val TYPE_WIRED_HEADSET = 3
    private const val TYPE_WIRED_HEADPHONES = 4
    private const val TYPE_BLUETOOTH_SCO = 7
    private const val TYPE_BLUETOOTH_A2DP = 8
    private const val TYPE_USB_DEVICE = 11
    private const val TYPE_USB_HEADSET = 22
    private const val TYPE_BLE_HEADSET = 26
    private const val TYPE_HEARING_AID = 23

    private const val FILTER_PRIORITY = 2
    private const val FILTER_NONE = 3
    private const val FILTER_ALARMS = 4

    private val headsetTypes = setOf(
        TYPE_WIRED_HEADSET, TYPE_WIRED_HEADPHONES, TYPE_BLUETOOTH_SCO, TYPE_BLUETOOTH_A2DP,
        TYPE_USB_DEVICE, TYPE_USB_HEADSET, TYPE_BLE_HEADSET, TYPE_HEARING_AID,
    )
    private val bluetoothTypes = setOf(TYPE_BLUETOOTH_SCO, TYPE_BLUETOOTH_A2DP, TYPE_BLE_HEADSET, TYPE_HEARING_AID)

    /** True when any audio output device type is a wired, USB or Bluetooth headset-like output. */
    fun isHeadsetOutput(outputTypes: Collection<Int>): Boolean = outputTypes.any { it in headsetTypes }

    /** Bluetooth MAC addresses (upper-case) of Bluetooth audio outputs; invalid or blank addresses are ignored. */
    fun bluetoothAudioAddresses(outputs: Collection<Pair<Int, String>>): Set<String> =
        outputs.filter { it.first in bluetoothTypes && it.second.isNotBlank() }
            .mapTo(mutableSetOf()) { it.second.trim().uppercase() }

    /** Any interruption filter other than "all" (or unknown) means Do Not Disturb is active. */
    fun isDndActive(interruptionFilter: Int): Boolean =
        interruptionFilter == FILTER_PRIORITY || interruptionFilter == FILTER_NONE || interruptionFilter == FILTER_ALARMS

    fun ringerModeOf(audioManagerMode: Int): RingerModeCondition? = when (audioManagerMode) {
        AudioManager.RINGER_MODE_NORMAL -> RingerModeCondition.NORMAL
        AudioManager.RINGER_MODE_VIBRATE -> RingerModeCondition.VIBRATE
        AudioManager.RINGER_MODE_SILENT -> RingerModeCondition.SILENT
        else -> null
    }
}

/**
 * Synchronous one-shot readers for the on-demand condition fields. Each field is read only when
 * [ConditionStateDemand] asks for it and any failure degrades to null (unknown => condition false).
 */
class ConditionStateReader(context: Context) {
    private val appContext = context.applicationContext

    /**
     * Replays recent usage events to find the app currently on screen. Empty when events show none is
     * (screen off, or between two apps); null when there are no events, e.g. without Usage Access.
     * ACTIVITY_STOPPED is ignored: it can follow the next screen of the same app and always trails a pause.
     */
    private fun currentForegroundPackage(): String? {
        val usm = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as? android.app.usage.UsageStatsManager ?: return null
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(now - 60 * 60_000L, now) ?: return null
        var current: String? = null
        var seen = false
        val event = android.app.usage.UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            @Suppress("DEPRECATION")
            when (event.eventType) {
                android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND,
                android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED -> {
                    current = event.packageName
                    seen = true
                }
                android.app.usage.UsageEvents.Event.MOVE_TO_BACKGROUND,
                android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED -> {
                    if (current == event.packageName) current = null
                    seen = true
                }
            }
        }
        return current ?: "".takeIf { seen }
    }

    fun read(
        demand: ConditionStateDemand,
        base: LiveSystemState,
        trackedBluetoothAddresses: Set<String> = emptySet(),
    ): LiveSystemState {
        if (demand == ConditionStateDemand()) return base
        val audio = if (demand.headset || demand.bluetoothDevices) {
            appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        } else null
        val batteryIntent = if (demand.battery) safe {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } else null
        val outputs = if (audio != null) safe { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() } else null
        return base.copy(
            locked = if (demand.lock) safe { appContext.getSystemService(android.app.KeyguardManager::class.java)?.isDeviceLocked } else null,
            recentFix = if (demand.area) lazy { LocationFetcher.recentCoordinates(appContext) } else null,
            connectedBluetoothAddresses = if (demand.bluetoothDevices) {
                trackedBluetoothAddresses.mapTo(mutableSetOf()) { it.trim().uppercase() } +
                    ConditionStateDecoders.bluetoothAudioAddresses(
                        outputs.orEmpty().map { it.type to deviceAddress(it) },
                    )
            } else null,
            isHeadsetConnected = if (demand.headset && outputs != null) {
                ConditionStateDecoders.isHeadsetOutput(outputs.map(AudioDeviceInfo::getType))
            } else null,
            isDndOn = if (demand.dnd) safe {
                val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.let { ConditionStateDecoders.isDndActive(it.currentInterruptionFilter) }
            } else null,
            ringerMode = if (demand.ringer) safe {
                (appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)
                    ?.let { ConditionStateDecoders.ringerModeOf(it.ringerMode) }
            } else null,
            isAirplaneModeOn = if (demand.airplane) safe {
                Settings.Global.getInt(appContext.contentResolver, Settings.Global.AIRPLANE_MODE_ON) == 1
            } else null,
            isMobileDataOn = if (demand.mobileData) safe {
                val mobile = try {
                    if (appContext.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        appContext.getSystemService(android.telephony.TelephonyManager::class.java)?.isDataEnabled
                    } else null
                } catch (_: SecurityException) { null }
                mobile ?: (Settings.Global.getInt(appContext.contentResolver, "mobile_data") == 1)
            } else null,
            isWifiEnabled = if (demand.wifiEnabled) safe {
                stableWifiState((appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)?.wifiState)
            } else null,
            isLocationOn = if (demand.location) safe {
                (appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager)
                    ?.let { LocationManagerCompat.isLocationEnabled(it) }
            } else null,
            foregroundPackage = if (demand.foreground) safe { currentForegroundPackage() } else null,
            variables = if (demand.variables) safe { VariableStore(appContext).all() } else null,
            chargerPlugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
            batteryTemperatureC = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                ?.takeIf { it != Int.MIN_VALUE }?.let { it / 10f },
        )
    }

    private fun deviceAddress(device: AudioDeviceInfo): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) safe { device.address }.orEmpty() else ""

    private inline fun <T> safe(block: () -> T): T? = try {
        block()
    } catch (_: Exception) {
        null
    }
}
