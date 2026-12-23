@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.flowpilot.app.ui.components

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.flowpilot.app.R
import com.flowpilot.app.data.model.MobileNetworkType
import com.flowpilot.app.data.model.SmsMatchMode
import com.flowpilot.app.data.model.NotificationMatchMode
import com.flowpilot.app.data.model.TriggerDefinition
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.engine.nextIntervalOccurrence
import com.flowpilot.app.ui.util.formatIntervalScheduleSummary
import com.flowpilot.app.ui.util.formatNextIntervalRun
import com.flowpilot.app.ui.util.localizedLabel
import com.flowpilot.app.ui.util.localizedDescription
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

fun triggerIcon(event: TriggerEvent): ImageVector = when (event) {
    TriggerEvent.APP_OPENED -> Icons.Default.Apps
    TriggerEvent.APP_CLOSED -> Icons.Default.Close
    TriggerEvent.CHARGER_CONNECTED, TriggerEvent.CHARGER_DISCONNECTED -> Icons.Default.Power
    TriggerEvent.BATTERY_BELOW, TriggerEvent.BATTERY_ABOVE -> Icons.Default.BatteryAlert
    TriggerEvent.SCREEN_ON, TriggerEvent.SCREEN_OFF -> Icons.Default.StayCurrentPortrait
    TriggerEvent.TIME_SCHEDULE -> Icons.Default.Schedule
    TriggerEvent.HOTSPOT_ON -> Icons.Default.WifiTethering
    TriggerEvent.HOTSPOT_OFF -> Icons.Default.WifiTetheringOff
    TriggerEvent.BLUETOOTH_ON -> Icons.Default.Bluetooth
    TriggerEvent.BLUETOOTH_OFF -> Icons.Default.BluetoothDisabled
    TriggerEvent.NFC_ON -> Icons.Default.Nfc
    TriggerEvent.NFC_OFF -> Icons.Default.Contactless
    TriggerEvent.BATTERY_SAVER_ON -> Icons.Default.BatterySaver
    TriggerEvent.BATTERY_SAVER_OFF -> Icons.Default.BatteryFull
    TriggerEvent.DARK_THEME_ON -> Icons.Default.DarkMode
    TriggerEvent.DARK_THEME_OFF -> Icons.Default.LightMode
    TriggerEvent.AUTO_ROTATE_ON -> Icons.Default.ScreenRotation
    TriggerEvent.AUTO_ROTATE_OFF -> Icons.Default.ScreenLockRotation
    TriggerEvent.AUTO_BRIGHTNESS_ON -> Icons.Default.BrightnessAuto
    TriggerEvent.AUTO_BRIGHTNESS_OFF -> Icons.Default.BrightnessMedium
    TriggerEvent.TORCH_ON -> Icons.Default.FlashlightOn
    TriggerEvent.TORCH_OFF -> Icons.Default.FlashlightOff
    TriggerEvent.AIRPLANE_MODE_ON -> Icons.Default.AirplanemodeActive
    TriggerEvent.AIRPLANE_MODE_OFF -> Icons.Default.AirplanemodeInactive
    TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED -> Icons.Default.SignalCellularAlt
    TriggerEvent.MOBILE_DATA_ON -> Icons.Default.DataUsage
    TriggerEvent.MOBILE_DATA_OFF -> Icons.Default.DataSaverOff
    TriggerEvent.LOCATION_ON -> Icons.Default.LocationOn
    TriggerEvent.LOCATION_OFF -> Icons.Default.LocationOff
    TriggerEvent.DEVICE_LOCKED -> Icons.Default.Lock
    TriggerEvent.MEDIA_VOLUME -> Icons.Default.VolumeUp
    TriggerEvent.NOTIFICATION_VOLUME -> Icons.Default.NotificationsActive
    TriggerEvent.ALARM_VOLUME -> Icons.Default.Alarm
    TriggerEvent.SCREEN_BRIGHTNESS -> Icons.Default.Brightness6
    TriggerEvent.SCREEN_TIMEOUT -> Icons.Default.Timer
    TriggerEvent.WIFI_ENABLED -> Icons.Default.SignalWifi4Bar
    TriggerEvent.WIFI_DISABLED -> Icons.Default.SignalWifiOff
    TriggerEvent.WIFI_CONNECTED -> Icons.Default.Wifi
    TriggerEvent.WIFI_DISCONNECTED -> Icons.Default.WifiOff
    TriggerEvent.BLUETOOTH_CONNECTED, TriggerEvent.BLUETOOTH_DISCONNECTED -> Icons.Default.Bluetooth
    TriggerEvent.NFC_TAG_SCANNED -> Icons.Default.Nfc
    TriggerEvent.NOTIFICATION_RECEIVED -> Icons.Default.NotificationsActive
    TriggerEvent.CALL_RINGING, TriggerEvent.CALL_ANSWERED, TriggerEvent.CALL_OUTGOING, TriggerEvent.CALL_ENDED -> Icons.Default.Phone
    TriggerEvent.DEVICE_FLIPPED_DOWN, TriggerEvent.DEVICE_FLIPPED_UP -> Icons.Default.ScreenRotation
    TriggerEvent.DEVICE_SHAKE -> Icons.Default.Vibration
    TriggerEvent.DEVICE_UNLOCKED -> Icons.Default.LockOpen
    TriggerEvent.LIGHT_BELOW, TriggerEvent.LIGHT_ABOVE -> Icons.Default.LightMode
    TriggerEvent.SMS_RECEIVED -> Icons.Default.Sms
    TriggerEvent.GEOFENCE_ENTER -> Icons.Default.LocationOn
    TriggerEvent.MEDIA_PLAYING -> Icons.Default.PlayArrow
    TriggerEvent.MEDIA_PAUSED -> Icons.Default.Pause
    TriggerEvent.MEDIA_TRACK_CHANGED -> Icons.Default.MusicNote
    TriggerEvent.GEOFENCE_EXIT -> Icons.Default.LocationOff
    TriggerEvent.RINGER_NORMAL -> Icons.Default.NotificationsActive
    TriggerEvent.RINGER_VIBRATE -> Icons.Default.Vibration
    TriggerEvent.RINGER_SILENT -> Icons.Default.NotificationsOff
    TriggerEvent.DND_ENABLED -> Icons.Default.DoNotDisturb
    TriggerEvent.DND_DISABLED -> Icons.Default.DoNotDisturbOff
    TriggerEvent.HEADSET_CONNECTED -> Icons.Default.Headphones
    TriggerEvent.HEADSET_DISCONNECTED -> Icons.Default.HeadsetOff
}

/**
 * Accent for a trigger, matching the colours used by the trigger picker so the selected trigger
 * card and the picker read as the same design. Only icon tiles, dots and value chips use it.
 */
fun triggerAccent(event: TriggerEvent): Color = when (event) {
    TriggerEvent.APP_OPENED -> Color(0xFF8AB4F8)
    TriggerEvent.APP_CLOSED -> Color(0xFFF28B82)
    TriggerEvent.CHARGER_CONNECTED -> Color(0xFF81C784)
    TriggerEvent.CHARGER_DISCONNECTED -> Color(0xFFFFB74D)
    TriggerEvent.BATTERY_ABOVE -> Color(0xFF81C784)
    TriggerEvent.BATTERY_BELOW -> Color(0xFFE57373)
    TriggerEvent.SCREEN_ON -> Color(0xFF4DD0E1)
    TriggerEvent.SCREEN_OFF -> Color(0xFF80CBC4)
    TriggerEvent.TIME_SCHEDULE -> Color(0xFFCE93D8)
    TriggerEvent.HOTSPOT_ON -> Color(0xFF4DB6AC)
    TriggerEvent.HOTSPOT_OFF -> Color(0xFF90A4AE)
    TriggerEvent.BLUETOOTH_ON -> Color(0xFF4DB6AC)
    TriggerEvent.BLUETOOTH_OFF -> Color(0xFF90A4AE)
    TriggerEvent.NFC_ON -> Color(0xFF4DB6AC)
    TriggerEvent.NFC_OFF -> Color(0xFF90A4AE)
    TriggerEvent.BATTERY_SAVER_ON -> Color(0xFF4DB6AC)
    TriggerEvent.BATTERY_SAVER_OFF -> Color(0xFF90A4AE)
    TriggerEvent.DARK_THEME_ON -> Color(0xFF4DB6AC)
    TriggerEvent.DARK_THEME_OFF -> Color(0xFF90A4AE)
    TriggerEvent.AUTO_ROTATE_ON -> Color(0xFF4DB6AC)
    TriggerEvent.AUTO_ROTATE_OFF -> Color(0xFF90A4AE)
    TriggerEvent.AUTO_BRIGHTNESS_ON -> Color(0xFF4DB6AC)
    TriggerEvent.AUTO_BRIGHTNESS_OFF -> Color(0xFF90A4AE)
    TriggerEvent.TORCH_ON -> Color(0xFF4DB6AC)
    TriggerEvent.TORCH_OFF -> Color(0xFF90A4AE)
    TriggerEvent.AIRPLANE_MODE_ON -> Color(0xFF4DB6AC)
    TriggerEvent.AIRPLANE_MODE_OFF -> Color(0xFF90A4AE)
    TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED -> Color(0xFF4DB6AC)
    TriggerEvent.MOBILE_DATA_ON -> Color(0xFF4DB6AC)
    TriggerEvent.MOBILE_DATA_OFF -> Color(0xFF90A4AE)
    TriggerEvent.LOCATION_ON -> Color(0xFF4DB6AC)
    TriggerEvent.LOCATION_OFF -> Color(0xFF90A4AE)
    TriggerEvent.DEVICE_LOCKED -> Color(0xFF4DB6AC)
    TriggerEvent.MEDIA_VOLUME -> Color(0xFF4DB6AC)
    TriggerEvent.NOTIFICATION_VOLUME -> Color(0xFF4DB6AC)
    TriggerEvent.ALARM_VOLUME -> Color(0xFF4DB6AC)
    TriggerEvent.SCREEN_BRIGHTNESS -> Color(0xFF4DB6AC)
    TriggerEvent.SCREEN_TIMEOUT -> Color(0xFF4DB6AC)
    TriggerEvent.WIFI_ENABLED -> Color(0xFF4DB6AC)
    TriggerEvent.WIFI_DISABLED -> Color(0xFF90A4AE)
    TriggerEvent.WIFI_CONNECTED -> Color(0xFF4FC3F7)
    TriggerEvent.WIFI_DISCONNECTED -> Color(0xFF81D4FA)
    TriggerEvent.BLUETOOTH_CONNECTED -> Color(0xFF80CBC4)
    TriggerEvent.BLUETOOTH_DISCONNECTED -> Color(0xFFB2DFDB)
    TriggerEvent.NFC_TAG_SCANNED -> Color(0xFFB39DDB)
    TriggerEvent.NOTIFICATION_RECEIVED -> Color(0xFFFFB74D)
    TriggerEvent.CALL_RINGING -> Color(0xFF81C784)
    TriggerEvent.CALL_ANSWERED -> Color(0xFF66BB6A)
    TriggerEvent.CALL_OUTGOING -> Color(0xFF4CAF50)
    TriggerEvent.CALL_ENDED -> Color(0xFFE57373)
    TriggerEvent.DEVICE_FLIPPED_DOWN -> Color(0xFFFF8A65)
    TriggerEvent.DEVICE_FLIPPED_UP -> Color(0xFFFFAB91)
    TriggerEvent.DEVICE_SHAKE -> Color(0xFFFF7043)
    TriggerEvent.DEVICE_UNLOCKED -> Color(0xFFFFD54F)
    TriggerEvent.LIGHT_BELOW -> Color(0xFFFFD54F)
    TriggerEvent.LIGHT_ABOVE -> Color(0xFFFFB74D)
    TriggerEvent.SMS_RECEIVED -> Color(0xFF4FC3F7)
    TriggerEvent.GEOFENCE_ENTER -> Color(0xFF26A69A)
    TriggerEvent.MEDIA_PLAYING, TriggerEvent.MEDIA_PAUSED, TriggerEvent.MEDIA_TRACK_CHANGED -> Color(0xFFCE93D8)
    TriggerEvent.GEOFENCE_EXIT -> Color(0xFFEF5350)
    TriggerEvent.RINGER_NORMAL -> Color(0xFF81C784)
    TriggerEvent.RINGER_VIBRATE -> Color(0xFFFFB74D)
    TriggerEvent.RINGER_SILENT -> Color(0xFFE57373)
    TriggerEvent.DND_ENABLED -> Color(0xFF9FA8DA)
    TriggerEvent.DND_DISABLED -> Color(0xFF90CAF9)
    TriggerEvent.HEADSET_CONNECTED -> Color(0xFF9FA8DA)
    TriggerEvent.HEADSET_DISCONNECTED -> Color(0xFFC5CAE9)
}

@Composable
fun TriggerCardItem(
    event: TriggerEvent,
    onChangeTrigger: () -> Unit,
    onRemove: (() -> Unit)? = null,
    stateValue: Int = 50,
    onStateValue: (Int) -> Unit = {},
    // App
    pkg: String = "",
    appName: String = "",
    onOpenAppPicker: () -> Unit = {},
    // Schedule
    scheduledMinute: Int = 0,
    scheduledDays: Set<Int> = emptySet(),
    onOpenTimePicker: () -> Unit = {},
    onDaysChange: (Set<Int>) -> Unit = {},
    intervalMinutes: Int? = null,
    windowStartMinute: Int? = null,
    windowEndMinute: Int? = null,
    onIntervalConfigChange: (Int?, Int?, Int?) -> Unit = { _, _, _ -> },
    onOpenWindowStartPicker: () -> Unit = {},
    onOpenWindowEndPicker: () -> Unit = {},
    // Battery
    batteryLevel: Int = 50,
    onBatteryLevelChange: (Int) -> Unit = {},
    mobileNetworkFrom: MobileNetworkType = MobileNetworkType.ANY,
    mobileNetworkTo: MobileNetworkType = MobileNetworkType.ANY,
    onMobileNetworkFromChange: (MobileNetworkType) -> Unit = {},
    onMobileNetworkToChange: (MobileNetworkType) -> Unit = {},
    // Wi-Fi
    wifiSsid: String = "",
    onWifiSsidChange: (String) -> Unit = {},
    // Bluetooth
    bluetoothAddress: String = "",
    bluetoothName: String = "",
    onBluetoothChange: (String, String) -> Unit = { _, _ -> },
    // NFC
    nfcTagId: String = "",
    onNfcTagChange: (String) -> Unit = {},
    onScanNfcTag: () -> Unit = {},
    // Notification
    notificationAppPackage: String = "",
    notificationAppName: String = "",
    notificationKeyword: String = "",
    onOpenNotificationAppPicker: () -> Unit = {},
    onClearNotificationApp: () -> Unit = {},
    onNotificationKeywordChange: (String) -> Unit = {},
    notificationTitleFilter: String = "",
    notificationTitleMatchMode: NotificationMatchMode = NotificationMatchMode.CONTAINS,
    notificationMessageFilter: String = "",
    notificationMessageMatchMode: NotificationMatchMode = NotificationMatchMode.CONTAINS,
    onNotificationTitleFilterChange: (String) -> Unit = {},
    onNotificationTitleMatchModeChange: (NotificationMatchMode) -> Unit = {},
    onNotificationMessageFilterChange: (String) -> Unit = {},
    onNotificationMessageMatchModeChange: (NotificationMatchMode) -> Unit = {},
    mediaTriggerPackage: String = "",
    onOpenMediaAppPicker: () -> Unit = {},
    onClearMediaTriggerPackage: () -> Unit = {},
    // Flip
    flipScreenOffDetection: Boolean = false,
    onFlipScreenOffChange: (Boolean) -> Unit = {},
    // Light
    lightLux: Int = 10,
    onLightLuxChange: (Int) -> Unit = {},
    // Shake
    shakeThreshold: Float = com.flowpilot.app.data.model.Automation.DEFAULT_SHAKE_THRESHOLD,
    onShakeThresholdChange: (Float) -> Unit = {},
    // SMS
    smsSenderFilter: String = "",
    onSmsSenderFilterChange: (String) -> Unit = {},
    smsMatchMode: com.flowpilot.app.data.model.SmsMatchMode = com.flowpilot.app.data.model.SmsMatchMode.CONTAINS,
    onSmsMatchModeChange: (com.flowpilot.app.data.model.SmsMatchMode) -> Unit = {},
    smsKeyword: String = "",
    onSmsKeywordChange: (String) -> Unit = {},
    // Geofence
    geofenceName: String = "",
    onGeofenceNameChange: (String) -> Unit = {},
    geofenceLatitude: Double = 0.0,
    onGeofenceLatitudeChange: (Double) -> Unit = {},
    geofenceLongitude: Double = 0.0,
    onGeofenceLongitudeChange: (Double) -> Unit = {},
    onGeofencePointChange: (Double, Double, String) -> Unit = { _, _, _ -> },
    geofenceRadiusMeters: Int = 150,
    onGeofenceRadiusChange: (Int) -> Unit = {},
) {
    val context = LocalContext.current
    val accent = triggerAccent(event)
    var liveAmbientLux by remember { mutableStateOf<Float?>(null) }

    val isLightTrigger = event == TriggerEvent.LIGHT_BELOW || event == TriggerEvent.LIGHT_ABOVE
    DisposableEffect(isLightTrigger) {
        if (!isLightTrigger) return@DisposableEffect onDispose {}
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_LIGHT)
        if (sensor == null) {
            liveAmbientLux = null
            return@DisposableEffect onDispose {}
        }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(ev: SensorEvent) {
                if (ev.sensor.type == Sensor.TYPE_LIGHT) {
                    liveAmbientLux = ev.values.getOrNull(0)
                }
            }
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
        }
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose {
            sm.unregisterListener(listener)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp)) {
            // Main Trigger Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onChangeTrigger),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .background(accent.copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if ((event == TriggerEvent.APP_OPENED || event == TriggerEvent.APP_CLOSED) && pkg.isNotEmpty()) {
                        AppIconImage(
                            packageName = pkg,
                            modifier = Modifier.size(28.dp),
                            fallbackIcon = triggerIcon(event),
                        )
                    } else if (event == TriggerEvent.NOTIFICATION_RECEIVED && notificationAppPackage.isNotEmpty()) {
                        AppIconImage(
                            packageName = notificationAppPackage,
                            modifier = Modifier.size(28.dp),
                            fallbackIcon = triggerIcon(event),
                        )
                    } else {
                        Icon(
                            triggerIcon(event),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        event.localizedLabel(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val subtitle = when (event) {
                        TriggerEvent.APP_OPENED, TriggerEvent.APP_CLOSED -> if (pkg.isEmpty()) stringResource(R.string.tap_to_choose_app) else appName.ifBlank { pkg }
                        TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED -> mobileNetworkSummary(mobileNetworkFrom, mobileNetworkTo)
                        TriggerEvent.WIFI_CONNECTED, TriggerEvent.WIFI_DISCONNECTED -> if (wifiSsid.isBlank()) stringResource(R.string.trigger_wifi_any) else wifiSsid
                        TriggerEvent.BLUETOOTH_CONNECTED, TriggerEvent.BLUETOOTH_DISCONNECTED -> if (bluetoothAddress.isBlank()) stringResource(R.string.bluetooth_device_choose) else bluetoothName.ifBlank { bluetoothAddress }
                        TriggerEvent.TIME_SCHEDULE -> if (intervalMinutes != null) {
                            if (intervalMinutes in 1..1440) {
                                formatIntervalScheduleSummary(context, intervalMinutes, windowStartMinute, windowEndMinute)
                            } else {
                                stringResource(R.string.schedule_mode_repeating)
                            }
                        } else {
                            "%02d:%02d".format(scheduledMinute / 60, scheduledMinute % 60)
                        }
                        TriggerEvent.BATTERY_BELOW, TriggerEvent.BATTERY_ABOVE -> stringResource(R.string.detail_threshold_battery, batteryLevel)
                        TriggerEvent.CHARGER_CONNECTED -> stringResource(R.string.trigger_charger_connected_desc)
                        TriggerEvent.CHARGER_DISCONNECTED -> stringResource(R.string.trigger_charger_disconnected_desc)
                        TriggerEvent.HOTSPOT_ON,
                        TriggerEvent.HOTSPOT_OFF,
                        TriggerEvent.BLUETOOTH_ON,
                        TriggerEvent.BLUETOOTH_OFF,
                        TriggerEvent.NFC_ON,
                        TriggerEvent.NFC_OFF,
                        TriggerEvent.BATTERY_SAVER_ON,
                        TriggerEvent.BATTERY_SAVER_OFF,
                        TriggerEvent.DARK_THEME_ON,
                        TriggerEvent.DARK_THEME_OFF,
                        TriggerEvent.AUTO_ROTATE_ON,
                        TriggerEvent.AUTO_ROTATE_OFF,
                        TriggerEvent.AUTO_BRIGHTNESS_ON,
                        TriggerEvent.AUTO_BRIGHTNESS_OFF,
                        TriggerEvent.TORCH_ON,
                        TriggerEvent.TORCH_OFF,
                        TriggerEvent.AIRPLANE_MODE_ON,
                        TriggerEvent.AIRPLANE_MODE_OFF,
                        TriggerEvent.MOBILE_DATA_ON,
                        TriggerEvent.MOBILE_DATA_OFF,
                        TriggerEvent.LOCATION_ON,
                        TriggerEvent.LOCATION_OFF,
                        TriggerEvent.DEVICE_LOCKED,
                        TriggerEvent.MEDIA_VOLUME,
                        TriggerEvent.NOTIFICATION_VOLUME,
                        TriggerEvent.ALARM_VOLUME,
                        TriggerEvent.SCREEN_BRIGHTNESS,
                        TriggerEvent.SCREEN_TIMEOUT -> event.localizedDescription()
                        TriggerEvent.WIFI_ENABLED -> stringResource(R.string.trigger_wifi_enabled_desc)
                        TriggerEvent.WIFI_DISABLED -> stringResource(R.string.trigger_wifi_disabled_desc)
                        TriggerEvent.HEADSET_CONNECTED -> stringResource(R.string.trigger_headset_connected_desc)
                        TriggerEvent.HEADSET_DISCONNECTED -> stringResource(R.string.trigger_headset_disconnected_desc)
                        TriggerEvent.SCREEN_ON -> stringResource(R.string.trigger_screen_on_desc)
                        TriggerEvent.SCREEN_OFF -> stringResource(R.string.trigger_screen_off_desc)
                        TriggerEvent.DEVICE_FLIPPED_DOWN -> stringResource(R.string.trigger_device_flipped_down_desc)
                        TriggerEvent.DEVICE_FLIPPED_UP -> stringResource(R.string.trigger_device_flipped_up_desc)
                        TriggerEvent.NFC_TAG_SCANNED -> if (nfcTagId.isBlank()) stringResource(R.string.detail_tag_id, "—") else nfcTagId
                        TriggerEvent.NOTIFICATION_RECEIVED -> if (notificationAppPackage.isBlank()) stringResource(R.string.notification_choose_app) else notificationAppName.ifBlank { notificationAppPackage }
                        TriggerEvent.MEDIA_PLAYING, TriggerEvent.MEDIA_PAUSED, TriggerEvent.MEDIA_TRACK_CHANGED -> mediaTriggerPackage.ifBlank { stringResource(R.string.media_trigger_any) }
                        TriggerEvent.CALL_RINGING -> stringResource(R.string.trigger_call_ringing_desc)
                        TriggerEvent.CALL_ANSWERED -> stringResource(R.string.trigger_call_answered_desc)
                        TriggerEvent.CALL_OUTGOING -> stringResource(R.string.trigger_call_outgoing_desc)
                        TriggerEvent.CALL_ENDED -> stringResource(R.string.trigger_call_ended_desc)
                        TriggerEvent.DEVICE_SHAKE -> stringResource(R.string.trigger_device_shake_desc) + " · " + shakeStrengthLabel(shakeThreshold)
                        TriggerEvent.DEVICE_UNLOCKED -> stringResource(R.string.trigger_device_unlocked_desc)
                        TriggerEvent.LIGHT_BELOW, TriggerEvent.LIGHT_ABOVE -> stringResource(R.string.detail_threshold_light, lightLux)
                        TriggerEvent.RINGER_NORMAL -> stringResource(R.string.trigger_ringer_normal_desc)
                        TriggerEvent.RINGER_VIBRATE -> stringResource(R.string.trigger_ringer_vibrate_desc)
                        TriggerEvent.RINGER_SILENT -> stringResource(R.string.trigger_ringer_silent_desc)
                        TriggerEvent.DND_ENABLED -> stringResource(R.string.trigger_dnd_enabled_desc)
                        TriggerEvent.DND_DISABLED -> stringResource(R.string.trigger_dnd_disabled_desc)
                        TriggerEvent.SMS_RECEIVED -> {
                            val filterDesc = when (if (smsKeyword.isBlank()) SmsMatchMode.ANY else smsMatchMode) {
                                SmsMatchMode.ANY -> stringResource(R.string.sms_any_sms)
                                SmsMatchMode.CONTAINS -> stringResource(R.string.sms_contains_quoted, smsKeyword)
                                SmsMatchMode.EQUALS -> stringResource(R.string.sms_equals_quoted, smsKeyword)
                                SmsMatchMode.STARTS_WITH -> stringResource(R.string.sms_starts_with_quoted, smsKeyword)
                                SmsMatchMode.REGEX -> stringResource(R.string.sms_regex_quoted, smsKeyword)
                            }
                            filterDesc
                        }
                        TriggerEvent.GEOFENCE_ENTER -> {
                            val name = geofenceName.ifBlank {
                                if (geofenceLatitude != 0.0 || geofenceLongitude != 0.0) {
                                    "$geofenceLatitude, $geofenceLongitude"
                                } else stringResource(R.string.trigger_geofence_enter_desc)
                            }
                            stringResource(R.string.detail_geofence_area, name, geofenceRadiusMeters)
                        }
                        TriggerEvent.GEOFENCE_EXIT -> {
                            val name = geofenceName.ifBlank {
                                if (geofenceLatitude != 0.0 || geofenceLongitude != 0.0) {
                                    "$geofenceLatitude, $geofenceLongitude"
                                } else stringResource(R.string.trigger_geofence_exit_desc)
                            }
                            stringResource(R.string.detail_geofence_area, name, geofenceRadiusMeters)
                        }
                    }
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onRemove != null) {
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Default.DeleteOutline, stringResource(R.string.trigger_remove),
                            tint = MaterialTheme.colorScheme.error)
                    }
                }
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = stringResource(R.string.choose_trigger),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            DeviceValueEditor(event.name, stateValue, onStateValue)
            // Embedded specific controls if needed
            when (event) {
                TriggerEvent.APP_OPENED, TriggerEvent.APP_CLOSED -> {
                    Spacer(Modifier.height(10.dp))
                    OutlinedCard(
                        onClick = onOpenAppPicker,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(
                                packageName = pkg,
                                modifier = Modifier.size(28.dp),
                                fallbackIcon = Icons.Default.Apps,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (pkg.isEmpty()) stringResource(R.string.tap_to_choose_target_app) else "$appName ($pkg)",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                TriggerEvent.TIME_SCHEDULE -> {
                    val isRepeating = intervalMinutes != null
                    Spacer(Modifier.height(10.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !isRepeating,
                            onClick = {
                                if (isRepeating) onIntervalConfigChange(null, null, null)
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            label = { Text(stringResource(R.string.schedule_mode_fixed)) },
                        )
                        SegmentedButton(
                            selected = isRepeating,
                            onClick = {
                                if (!isRepeating) onIntervalConfigChange(15, null, null)
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            label = { Text(stringResource(R.string.schedule_mode_repeating)) },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    if (intervalMinutes == null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedCard(
                                onClick = onOpenTimePicker,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Schedule, null, tint = accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("%02d:%02d".format(scheduledMinute / 60, scheduledMinute % 60), style = MaterialTheme.typography.titleMedium)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(
                                    selected = scheduledDays.isEmpty(),
                                    onClick = { onDaysChange(emptySet()) },
                                    label = { Text(stringResource(R.string.schedule_daily)) },
                                )
                                FilterChip(
                                    selected = scheduledDays == setOf(1, 2, 3, 4, 5),
                                    onClick = { onDaysChange(setOf(1, 2, 3, 4, 5)) },
                                    label = { Text(stringResource(R.string.schedule_weekdays)) },
                                )
                            }
                        }
                        ScheduleDayOfWeekChips(scheduledDays = scheduledDays, onDaysChange = onDaysChange)
                    } else {
                        var useHours by remember(isRepeating) {
                            mutableStateOf(intervalMinutes > 0 && intervalMinutes % 60 == 0)
                        }
                        var intervalText by remember(isRepeating) {
                            mutableStateOf(
                                when {
                                    intervalMinutes <= 0 -> ""
                                    intervalMinutes % 60 == 0 -> (intervalMinutes / 60).toString()
                                    else -> intervalMinutes.toString()
                                }
                            )
                        }
                        LaunchedEffect(intervalMinutes) {
                            if (intervalMinutes > 0) {
                                val currentParsed = intervalText.toIntOrNull()
                                val currentTotal = if (currentParsed != null && currentParsed > 0) {
                                    if (useHours) currentParsed * 60 else currentParsed
                                } else 0
                                if (currentTotal != intervalMinutes) {
                                    if (intervalMinutes % 60 == 0) {
                                        useHours = true
                                        intervalText = (intervalMinutes / 60).toString()
                                    } else {
                                        useHours = false
                                        intervalText = intervalMinutes.toString()
                                    }
                                }
                            }
                        }
                        val intervalInvalid = intervalMinutes !in 1..1440
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = intervalText,
                                onValueChange = { raw ->
                                    val digits = raw.filter { it.isDigit() }.take(4)
                                    intervalText = digits
                                    val parsed = digits.toIntOrNull()
                                    val total = if (parsed != null && parsed > 0) {
                                        if (useHours) parsed * 60 else parsed
                                    } else 0
                                    onIntervalConfigChange(total, windowStartMinute, windowEndMinute)
                                },
                                label = { Text(stringResource(R.string.schedule_interval_label)) },
                                isError = intervalInvalid,
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Done,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.width(176.dp)) {
                                SegmentedButton(
                                    selected = !useHours,
                                    onClick = {
                                        if (useHours) {
                                            useHours = false
                                            val parsed = intervalText.toIntOrNull()
                                            val total = if (parsed != null && parsed > 0) parsed else 0
                                            onIntervalConfigChange(total, windowStartMinute, windowEndMinute)
                                        }
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                    icon = {},
                                    label = { Text(stringResource(R.string.schedule_unit_minutes), maxLines = 1) },
                                )
                                SegmentedButton(
                                    selected = useHours,
                                    onClick = {
                                        if (!useHours) {
                                            useHours = true
                                            val parsed = intervalText.toIntOrNull()
                                            val total = if (parsed != null && parsed > 0) parsed * 60 else 0
                                            onIntervalConfigChange(total, windowStartMinute, windowEndMinute)
                                        }
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                    icon = {},
                                    label = { Text(stringResource(R.string.schedule_unit_hours), maxLines = 1) },
                                )
                            }
                        }
                        if (intervalInvalid) {
                            Text(
                                text = stringResource(R.string.schedule_interval_error),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }

                        val hasWindow = windowStartMinute != null && windowEndMinute != null
                        val windowInvalid = hasWindow && windowStartMinute == windowEndMinute
                        val isOvernight = windowStartMinute != null && windowEndMinute != null && windowStartMinute > windowEndMinute

                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.schedule_window_switch),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(12.dp))
                            FollowSwitch(
                                checked = hasWindow,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        onIntervalConfigChange(intervalMinutes, 8 * 60, 22 * 60)
                                    } else {
                                        onIntervalConfigChange(intervalMinutes, null, null)
                                    }
                                },
                            )
                        }

                        if (windowStartMinute != null && windowEndMinute != null) {
                            val startMin = windowStartMinute
                            val endMin = windowEndMinute
                            val cardBorder = if (windowInvalid) {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                            } else {
                                CardDefaults.outlinedCardBorder()
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedCard(
                                    onClick = onOpenWindowStartPicker,
                                    shape = RoundedCornerShape(12.dp),
                                    border = cardBorder,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Default.Schedule, null, tint = accent, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = stringResource(R.string.schedule_window_start),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = "%02d:%02d".format(startMin / 60, startMin % 60),
                                                style = MaterialTheme.typography.titleMedium,
                                            )
                                        }
                                    }
                                }
                                OutlinedCard(
                                    onClick = onOpenWindowEndPicker,
                                    shape = RoundedCornerShape(12.dp),
                                    border = cardBorder,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Default.Schedule, null, tint = accent, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = stringResource(R.string.schedule_window_end),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = "%02d:%02d".format(endMin / 60, endMin % 60),
                                                style = MaterialTheme.typography.titleMedium,
                                            )
                                        }
                                    }
                                }
                            }
                            if (windowInvalid) {
                                Text(
                                    text = stringResource(R.string.schedule_window_same_error),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = scheduledDays.isEmpty(),
                                onClick = { onDaysChange(emptySet()) },
                                label = { Text(stringResource(R.string.schedule_daily)) },
                            )
                            FilterChip(
                                selected = scheduledDays == setOf(1, 2, 3, 4, 5),
                                onClick = { onDaysChange(setOf(1, 2, 3, 4, 5)) },
                                label = { Text(stringResource(R.string.schedule_weekdays)) },
                            )
                        }
                        ScheduleDayOfWeekChips(scheduledDays = scheduledDays, onDaysChange = onDaysChange)

                        val nextRun = remember(intervalMinutes, windowStartMinute, windowEndMinute, scheduledDays) {
                            nextIntervalOccurrence(
                                TriggerDefinition.Schedule(
                                    scheduledMinute = scheduledMinute,
                                    scheduledDays = scheduledDays,
                                    intervalMinutes = intervalMinutes,
                                    windowStartMinute = windowStartMinute,
                                    windowEndMinute = windowEndMinute,
                                ),
                                Instant.now(),
                                ZoneId.systemDefault(),
                            )
                        }
                        if (nextRun != null) {
                            Text(
                                text = formatNextIntervalRun(context, nextRun),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        Text(
                            text = stringResource(
                                if (isOvernight) R.string.schedule_helper_note_overnight
                                else R.string.schedule_helper_note,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = if (nextRun != null) 2.dp else 8.dp),
                        )
                    }
                }
                TriggerEvent.BATTERY_BELOW, TriggerEvent.BATTERY_ABOVE -> {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("$batteryLevel%", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(48.dp))
                        Slider(
                            value = batteryLevel.toFloat(),
                            onValueChange = { onBatteryLevelChange(it.toInt()) },
                            valueRange = 1f..100f,
                            steps = 0,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED -> {
                    Spacer(Modifier.height(10.dp))
                    MobileNetworkTypePicker(stringResource(R.string.mobile_network_from), mobileNetworkFrom, onMobileNetworkFromChange)
                    Spacer(Modifier.height(8.dp))
                    MobileNetworkTypePicker(stringResource(R.string.mobile_network_to), mobileNetworkTo, onMobileNetworkToChange)
                    Text(stringResource(R.string.trigger_mobile_network_changed_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    if (!com.flowpilot.app.data.model.validMobileNetworkTransition(mobileNetworkFrom, mobileNetworkTo)) {
                        Text(stringResource(R.string.mobile_network_invalid), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                TriggerEvent.WIFI_CONNECTED, TriggerEvent.WIFI_DISCONNECTED -> {
                    Spacer(Modifier.height(10.dp))
                    WifiSsidPickerField(
                        ssid = wifiSsid,
                        onSsidChange = onWifiSsidChange,
                        label = stringResource(R.string.wifi_ssid_label),
                    )
                }
                TriggerEvent.BLUETOOTH_CONNECTED, TriggerEvent.BLUETOOTH_DISCONNECTED -> {
                    Spacer(Modifier.height(10.dp))
                    BluetoothDevicePickerField(
                        address = bluetoothAddress,
                        name = bluetoothName,
                        onDeviceSelected = onBluetoothChange,
                    )
                }
                TriggerEvent.NFC_TAG_SCANNED -> {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = nfcTagId,
                        onValueChange = { onNfcTagChange(it.uppercase()) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.nfc_uid_label)) },
                        placeholder = { Text(stringResource(R.string.nfc_uid_placeholder)) },
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        supportingText = {
                            Text(stringResource(R.string.nfc_tap_instruction))
                        },
                    )
                }
                TriggerEvent.MEDIA_PLAYING, TriggerEvent.MEDIA_PAUSED, TriggerEvent.MEDIA_TRACK_CHANGED -> {
                    Spacer(Modifier.height(10.dp))
                    OutlinedCard(onClick = onOpenMediaAppPicker, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(packageName = mediaTriggerPackage, modifier = Modifier.size(28.dp), fallbackIcon = Icons.Default.MusicNote)
                            Spacer(Modifier.width(10.dp))
                            Text(mediaTriggerPackage.ifBlank { stringResource(R.string.media_trigger_any) },
                                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (mediaTriggerPackage.isNotEmpty()) {
                        TextButton(onClick = onClearMediaTriggerPackage) { Text(stringResource(R.string.media_trigger_any)) }
                    }
                }
                TriggerEvent.NOTIFICATION_RECEIVED -> {
                    Spacer(Modifier.height(10.dp))
                    OutlinedCard(
                        onClick = onOpenNotificationAppPicker,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(
                                packageName = notificationAppPackage,
                                modifier = Modifier.size(28.dp),
                                fallbackIcon = Icons.Default.NotificationsActive,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (notificationAppPackage.isEmpty()) stringResource(R.string.notification_any_app) else "$notificationAppName ($notificationAppPackage)",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (notificationAppPackage.isNotEmpty()) {
                        TextButton(onClick = onClearNotificationApp) { Text(stringResource(R.string.notification_any_app)) }
                    }
                    if (notificationKeyword.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = notificationKeyword,
                            onValueChange = onNotificationKeywordChange,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.notification_legacy_keyword)) },
                            supportingText = { Text(stringResource(R.string.notification_legacy_explanation)) },
                            shape = RoundedCornerShape(12.dp), singleLine = true,
                        )
                    }
                    NotificationFilterField(notificationTitleFilter, onNotificationTitleFilterChange,
                        notificationTitleMatchMode, onNotificationTitleMatchModeChange, stringResource(R.string.notification_title_filter),
                        leadingIcon = Icons.Default.Title)
                    NotificationFilterField(notificationMessageFilter, onNotificationMessageFilterChange,
                        notificationMessageMatchMode, onNotificationMessageMatchModeChange, stringResource(R.string.notification_message_filter),
                        leadingIcon = Icons.Default.Notes)
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Top) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp).size(14.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.notification_filters_explanation),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                TriggerEvent.DEVICE_FLIPPED_DOWN, TriggerEvent.DEVICE_FLIPPED_UP -> {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = flipScreenOffDetection,
                            onCheckedChange = onFlipScreenOffChange,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.flip_screen_off_label), style = MaterialTheme.typography.bodySmall)
                    }
                }
                TriggerEvent.LIGHT_BELOW, TriggerEvent.LIGHT_ABOVE -> {
                    Spacer(Modifier.height(12.dp))

                    // Live Lux Status Card
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(accent.copy(alpha = 0.16f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Default.LightMode,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.light_current_lux),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    if (liveAmbientLux != null) "%.0f lx".format(liveAmbientLux) else stringResource(R.string.light_reading_sensor),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            val ambientLux = liveAmbientLux
                            if (ambientLux != null) {
                                SecondaryActionButton(
                                    onClick = { onLightLuxChange(ambientLux.toInt().coerceIn(1, 1000)) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(stringResource(R.string.light_set_target), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Target Threshold Slider & Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (event == TriggerEvent.LIGHT_BELOW) stringResource(R.string.light_trigger_darker) else stringResource(R.string.light_trigger_brighter),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                "$lightLux lx",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = accent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }

                    Slider(
                        value = lightLux.toFloat().coerceIn(1f, 1000f),
                        onValueChange = { onLightLuxChange(it.toInt()) },
                        valueRange = 1f..1000f,
                        steps = 0,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    ) {
                        listOf(
                            5 to R.string.light_preset_dark_room,
                            20 to R.string.light_preset_dim_night,
                            100 to R.string.light_preset_indoor,
                            300 to R.string.light_preset_office,
                            600 to R.string.light_preset_daylight
                        ).forEach { (presetLux, stringRes) ->
                            val on = lightLux == presetLux
                            Surface(
                                onClick = { onLightLuxChange(presetLux) },
                                shape = RoundedCornerShape(10.dp),
                                color = if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 8.dp),
                                ) {
                                    Text("$presetLux", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (on) MaterialTheme.colorScheme.onSecondaryContainer else accent)
                                    Text(
                                        stringResource(stringRes),
                                        style = MaterialTheme.typography.labelSmall,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        maxLines = 2,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                TriggerEvent.DEVICE_SHAKE -> {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.shake_strength),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            shakeStrengthLabel(shakeThreshold),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.width(96.dp),
                        )
                        Slider(
                            value = shakeThreshold.coerceIn(
                                com.flowpilot.app.data.model.Automation.MIN_SHAKE_THRESHOLD,
                                com.flowpilot.app.data.model.Automation.MAX_SHAKE_THRESHOLD,
                            ),
                            onValueChange = { onShakeThresholdChange(it.roundToInt().toFloat()) },
                            valueRange = com.flowpilot.app.data.model.Automation.MIN_SHAKE_THRESHOLD..
                                com.flowpilot.app.data.model.Automation.MAX_SHAKE_THRESHOLD,
                            steps = 0,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(
                        stringResource(R.string.shake_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TriggerEvent.DEVICE_UNLOCKED -> {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.unlock_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TriggerEvent.SMS_RECEIVED -> {
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = smsSenderFilter,
                        onValueChange = onSmsSenderFilterChange,
                        label = { Text(stringResource(R.string.sms_sender_filter_label)) },
                        placeholder = { Text(stringResource(R.string.sms_sender_filter_placeholder)) },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Phone, null) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.sms_match_mode_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    ) {
                        SmsMatchMode.entries.forEach { mode ->
                            FilterChip(
                                selected = smsMatchMode == mode,
                                onClick = { onSmsMatchModeChange(mode) },
                                label = { Text(mode.localizedLabel(), style = MaterialTheme.typography.bodySmall) },
                                shape = RoundedCornerShape(8.dp),
                            )
                        }
                    }
                    if (smsMatchMode != SmsMatchMode.ANY) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = smsKeyword,
                            onValueChange = onSmsKeywordChange,
                            label = {
                                Text(
                                    when (smsMatchMode) {
                                        SmsMatchMode.EQUALS -> stringResource(R.string.sms_exact_text)
                                        SmsMatchMode.STARTS_WITH -> stringResource(R.string.sms_prefix_keyword)
                                        SmsMatchMode.REGEX -> stringResource(R.string.sms_regex_pattern)
                                        else -> stringResource(R.string.sms_keyword_phrase)
                                    }
                                )
                            },
                            placeholder = {
                                Text(
                                    when (smsMatchMode) {
                                        SmsMatchMode.EQUALS -> stringResource(R.string.sms_placeholder_equals)
                                        SmsMatchMode.STARTS_WITH -> stringResource(R.string.sms_placeholder_starts_with)
                                        SmsMatchMode.REGEX -> """e.g. \b\d{4,6}\b"""
                                        else -> stringResource(R.string.sms_placeholder_contains)
                                    }
                                )
                            },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Default.TextSnippet, null) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                    }
                }
                TriggerEvent.GEOFENCE_ENTER,
                TriggerEvent.GEOFENCE_EXIT -> {
                    val coroutineScope = rememberCoroutineScope()
                    var isAcquiringLocation by remember { mutableStateOf(false) }
                    val hasPoint = geofenceLatitude != 0.0 || geofenceLongitude != 0.0
                    var latText by remember(geofenceLatitude, hasPoint) {
                        mutableStateOf(if (hasPoint) geofenceLatitude.toString() else "")
                    }
                    var lngText by remember(geofenceLongitude, hasPoint) {
                        mutableStateOf(if (hasPoint) geofenceLongitude.toString() else "")
                    }

                    val lifecycle = LocalLifecycleOwner.current.lifecycle
                    fun hasBackgroundAccess() = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q ||
                        context.checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                            android.content.pm.PackageManager.PERMISSION_GRANTED
                    var hasBackgroundPermission by remember(context) { mutableStateOf(hasBackgroundAccess()) }
                    DisposableEffect(lifecycle, context) {
                        val observer = LifecycleEventObserver { _, state ->
                            if (state == Lifecycle.Event.ON_RESUME) hasBackgroundPermission = hasBackgroundAccess()
                        }
                        lifecycle.addObserver(observer)
                        onDispose { lifecycle.removeObserver(observer) }
                    }

                    Spacer(Modifier.height(12.dp))

                    OutlinedTextField(
                        value = geofenceName,
                        onValueChange = onGeofenceNameChange,
                        label = { Text(stringResource(R.string.geofence_name_label)) },
                        placeholder = { Text(stringResource(R.string.geofence_name_placeholder)) },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Place, null) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )

                    Spacer(Modifier.height(10.dp))

                    val updatePoint by rememberUpdatedState(onGeofencePointChange)
                    PlacePicker(enabled = !isAcquiringLocation) { place ->
                        updatePoint(place.lat, place.lon, place.label.take(100))
                        latText = place.lat.toString()
                        lngText = place.lon.toString()
                    }
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = {
                            coroutineScope.launch {
                                isAcquiringLocation = true
                                val coords = com.flowpilot.app.engine.LocationFetcher.getCoordinates(context, isBackgroundExecution = false)
                                if (coords != null) {
                                    updatePoint(coords.first, coords.second, "")
                                    latText = coords.first.toString()
                                    lngText = coords.second.toString()
                                }
                                isAcquiringLocation = false
                            }
                        },
                        enabled = !isAcquiringLocation,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        if (isAcquiringLocation) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.geofence_getting_location))
                        } else {
                            Icon(Icons.Default.MyLocation, null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.geofence_use_current_location))
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    val parsedLat = latText.toDoubleOrNull()
                    val isLatError = latText.isNotBlank() && (parsedLat == null || !parsedLat.isFinite() || parsedLat < -90.0 || parsedLat > 90.0)
                    val parsedLng = lngText.toDoubleOrNull()
                    val isLngError = lngText.isNotBlank() && (parsedLng == null || !parsedLng.isFinite() || parsedLng < -180.0 || parsedLng > 180.0)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = latText,
                            onValueChange = {
                                latText = it
                                val d = it.toDoubleOrNull()
                                if (d != null && d.isFinite() && d in -90.0..90.0) {
                                    onGeofenceLatitudeChange(d)
                                } else if (it.isBlank()) {
                                    onGeofenceLatitudeChange(0.0)
                                }
                            },
                            isError = isLatError,
                            supportingText = if (isLatError) {
                                { Text(stringResource(R.string.geofence_lat_error), style = MaterialTheme.typography.bodySmall) }
                            } else null,
                            label = { Text(stringResource(R.string.geofence_lat_label)) },
                            placeholder = { Text("41.0082") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        )
                        OutlinedTextField(
                            value = lngText,
                            onValueChange = {
                                lngText = it
                                val d = it.toDoubleOrNull()
                                if (d != null && d.isFinite() && d in -180.0..180.0) {
                                    onGeofenceLongitudeChange(d)
                                } else if (it.isBlank()) {
                                    onGeofenceLongitudeChange(0.0)
                                }
                            },
                            isError = isLngError,
                            supportingText = if (isLngError) {
                                { Text(stringResource(R.string.geofence_lng_error), style = MaterialTheme.typography.bodySmall) }
                            } else null,
                            label = { Text(stringResource(R.string.geofence_lng_label)) },
                            placeholder = { Text("28.9784") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Text(
                        stringResource(R.string.geofence_radius_label, geofenceRadiusMeters),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = geofenceRadiusMeters.toFloat(),
                        onValueChange = { onGeofenceRadiusChange(it.toInt()) },
                        valueRange = 50f..1000f,
                        steps = 18,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (!hasBackgroundPermission) {
                        Spacer(Modifier.height(12.dp))
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(
                                    stringResource(R.string.geofence_bg_perm_warning),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Spacer(Modifier.height(6.dp))
                                TextButton(
                                    onClick = {
                                        val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = android.net.Uri.fromParts("package", context.packageName, null)
                                            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(intent)
                                    },
                                    contentPadding = PaddingValues(horizontal = 0.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.geofence_grant_permission),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
                TriggerEvent.RINGER_NORMAL,
                TriggerEvent.RINGER_VIBRATE,
                TriggerEvent.RINGER_SILENT,
                TriggerEvent.DND_ENABLED,
                TriggerEvent.DND_DISABLED -> {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.sound_trigger_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    // Triggers with no extra configuration
                }
            }
        }
    }
}

@Composable
private fun ScheduleDayOfWeekChips(
    scheduledDays: Set<Int>,
    onDaysChange: (Set<Int>) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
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
                selected = scheduledDays.isNotEmpty() && day in scheduledDays,
                onClick = {
                    val next = if (day in scheduledDays) scheduledDays - day else scheduledDays + day
                    onDaysChange(next)
                },
                label = { Text(stringResource(labelRes), modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Readable name for the required shake force, mirroring the slider position. */
@Composable
private fun shakeStrengthLabel(threshold: Float): String = when {
    threshold < 12f -> stringResource(R.string.shake_level_light)
    threshold < 20f -> stringResource(R.string.shake_level_medium)
    threshold < 27f -> stringResource(R.string.shake_level_firm)
    else -> stringResource(R.string.shake_level_strong)
}

@Composable
private fun NotificationFilterField(
    value: String,
    onValueChange: (String) -> Unit,
    mode: NotificationMatchMode,
    onModeChange: (NotificationMatchMode) -> Unit,
    label: String,
    leadingIcon: ImageVector,
) {
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        leadingIcon = { Icon(leadingIcon, contentDescription = null) },
        shape = RoundedCornerShape(12.dp),
        singleLine = true,
    )
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NotificationMatchMode.entries.forEach { option ->
            FilterChip(
                selected = mode == option,
                onClick = { onModeChange(option) },
                label = {
                    Text(
                        stringResource(if (option == NotificationMatchMode.CONTAINS) R.string.notification_match_contains else R.string.notification_match_exact),
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
            )
        }
    }
}

@Composable
private fun MobileNetworkType.localizedNetworkLabel(): String = when (this) {
    MobileNetworkType.ANY -> stringResource(R.string.mobile_network_any)
    MobileNetworkType.TWO_G -> "2G"
    MobileNetworkType.THREE_G -> "3G"
    MobileNetworkType.FOUR_G -> "4G/LTE"
    MobileNetworkType.FIVE_G -> stringResource(R.string.mobile_network_5g)
    MobileNetworkType.FIVE_G_NSA -> "5G NSA"
    MobileNetworkType.FIVE_G_SA -> "5G SA"
}

@Composable
internal fun mobileNetworkSummary(from: MobileNetworkType, to: MobileNetworkType): String =
    stringResource(R.string.mobile_network_summary, from.localizedNetworkLabel(), to.localizedNetworkLabel())

@Composable
private fun MobileNetworkTypePicker(label: String, value: MobileNetworkType, onChange: (MobileNetworkType) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = value.localizedNetworkLabel(),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true).fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            MobileNetworkType.entries.forEach { type ->
                DropdownMenuItem(text = { Text(type.localizedNetworkLabel()) }, onClick = {
                    expanded = false
                    onChange(type)
                })
            }
        }
    }
}
