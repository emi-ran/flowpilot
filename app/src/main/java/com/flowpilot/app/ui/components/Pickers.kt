@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flowpilot.app.ui.components

import android.content.pm.ApplicationInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DoNotDisturb
import androidx.compose.material.icons.filled.DoNotDisturbOff
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Http
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhoneForwarded
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.PowerOff
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SignalCellularOff
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.StayCurrentLandscape
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.content.Context
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.flowpilot.app.R
import com.flowpilot.app.actions.TermuxPreferences
import com.flowpilot.app.camera.hasCameraHardware
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.data.model.*
import com.flowpilot.app.ui.util.labelRes
import com.flowpilot.app.ui.util.descriptionRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Item model for visual presentation in category-based picker dialogs. */
data class PickerItem<T>(
    val value: T,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val iconTint: Color? = null,
    val keywords: List<String> = emptyList(),
)

/** Visual category group with icon, label, description, and list of options. */
data class PickerCategoryGroup<T>(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val iconTint: Color? = null,
    val items: List<PickerItem<T>>,
)

fun <T> PickerItem<T>.displayTitle(context: Context): String = when (val v = value) {
    is TriggerEvent -> context.getString(v.labelRes)
    is ActionType -> context.getString(v.labelRes)
    is ConditionType -> context.getString(v.labelRes)
    else -> title
}

fun <T> PickerItem<T>.displaySubtitle(context: Context): String = when (val v = value) {
    is TriggerEvent -> context.getString(v.descriptionRes)
    is ActionType -> context.getString(v.descriptionRes)
    is ConditionType -> context.getString(v.descriptionRes)
    else -> subtitle
}

fun <T> PickerCategoryGroup<T>.displayLabel(context: Context): String {
    val catName = id
    val trCategory = TriggerCategory.entries.firstOrNull { it.name == catName }
    if (trCategory != null) return context.getString(trCategory.labelRes)
    val actCategory = ActionCategory.entries.firstOrNull { it.name == catName }
    if (actCategory != null) return context.getString(actCategory.labelRes)
    return when (catName) {
        "TIME" -> context.getString(R.string.cat_time)
        "POWER" -> context.getString(R.string.cat_power)
        "DISPLAY" -> context.getString(R.string.cat_display)
        "NETWORK" -> context.getString(R.string.cat_network)
        else -> label
    }
}

internal fun triggerPickerGroups(context: Context): List<PickerCategoryGroup<TriggerEvent>> =
    listOf(
        PickerCategoryGroup(
            id = TriggerCategory.APP.name,
            label = TriggerCategory.APP.label,
            icon = Icons.Default.Apps,
            iconTint = Color(0xFF8AB4F8),
            items = listOf(
                PickerItem(
                    value = TriggerEvent.APP_OPENED,
                    title = TriggerEvent.APP_OPENED.label,
                    subtitle = context.getString(TriggerEvent.APP_OPENED.descriptionRes),
                    icon = Icons.Default.Apps,
                    iconTint = Color(0xFF8AB4F8),
                    keywords = listOf("launch", "open", "start", "foreground", "package", "application"),
                ),
                PickerItem(
                    value = TriggerEvent.APP_CLOSED,
                    title = TriggerEvent.APP_CLOSED.label,
                    subtitle = context.getString(TriggerEvent.APP_CLOSED.descriptionRes),
                    icon = Icons.Default.Close,
                    iconTint = Color(0xFFF28B82),
                    keywords = listOf("exit", "close", "leave", "background", "quit", "application"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.MEDIA.name,
            label = TriggerCategory.MEDIA.label,
            icon = Icons.Default.MusicNote,
            iconTint = Color(0xFF81D4FA),
            items = listOf(
                PickerItem(TriggerEvent.MEDIA_PLAYING, TriggerEvent.MEDIA_PLAYING.label, "When media starts playing", Icons.Default.PlayArrow, keywords = listOf("media", "music", "play", "playing")),
                PickerItem(TriggerEvent.MEDIA_PAUSED, TriggerEvent.MEDIA_PAUSED.label, "When media pauses", Icons.Default.Pause, keywords = listOf("media", "music", "pause", "paused")),
                PickerItem(TriggerEvent.MEDIA_TRACK_CHANGED, TriggerEvent.MEDIA_TRACK_CHANGED.label, "When the current media track changes", Icons.Default.MusicNote, keywords = listOf("media", "music", "track", "song", "changed")),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.SOUND.name,
            label = TriggerCategory.SOUND.label,
            icon = Icons.Default.NotificationsActive,
            iconTint = Color(0xFF9FA8DA),
            items = listOf(
                PickerItem(TriggerEvent.NOTIFICATION_VOLUME, TriggerEvent.NOTIFICATION_VOLUME.label,
                    context.getString(TriggerEvent.NOTIFICATION_VOLUME.descriptionRes), Icons.Default.NotificationsActive,
                    keywords = listOf("notification", "volume")),
                PickerItem(TriggerEvent.ALARM_VOLUME, TriggerEvent.ALARM_VOLUME.label,
                    context.getString(TriggerEvent.ALARM_VOLUME.descriptionRes), Icons.Default.Alarm,
                    keywords = listOf("alarm", "volume")),
                PickerItem(
                    value = TriggerEvent.RINGER_NORMAL,
                    title = TriggerEvent.RINGER_NORMAL.label,
                    subtitle = context.getString(TriggerEvent.RINGER_NORMAL.descriptionRes),
                    icon = Icons.Default.NotificationsActive,
                    iconTint = Color(0xFF81C784),
                    keywords = listOf("sound", "ringer", "ring", "normal", "volume", "profile", "audio"),
                ),
                PickerItem(
                    value = TriggerEvent.RINGER_VIBRATE,
                    title = TriggerEvent.RINGER_VIBRATE.label,
                    subtitle = context.getString(TriggerEvent.RINGER_VIBRATE.descriptionRes),
                    icon = Icons.Default.Vibration,
                    iconTint = Color(0xFFFFB74D),
                    keywords = listOf("sound", "ringer", "vibrate", "vibration", "profile", "audio"),
                ),
                PickerItem(
                    value = TriggerEvent.RINGER_SILENT,
                    title = TriggerEvent.RINGER_SILENT.label,
                    subtitle = context.getString(TriggerEvent.RINGER_SILENT.descriptionRes),
                    icon = Icons.Default.NotificationsOff,
                    iconTint = Color(0xFFE57373),
                    keywords = listOf("sound", "ringer", "silent", "mute", "quiet", "profile", "audio"),
                ),
                PickerItem(
                    value = TriggerEvent.DND_ENABLED,
                    title = TriggerEvent.DND_ENABLED.label,
                    subtitle = context.getString(TriggerEvent.DND_ENABLED.descriptionRes),
                    icon = Icons.Default.DoNotDisturb,
                    iconTint = Color(0xFF9FA8DA),
                    keywords = listOf("dnd", "do not disturb", "focus", "interruption", "on", "enabled", "priority"),
                ),
                PickerItem(
                    value = TriggerEvent.DND_DISABLED,
                    title = TriggerEvent.DND_DISABLED.label,
                    subtitle = context.getString(TriggerEvent.DND_DISABLED.descriptionRes),
                    icon = Icons.Default.DoNotDisturbOff,
                    iconTint = Color(0xFF90CAF9),
                    keywords = listOf("dnd", "do not disturb", "focus", "interruption", "off", "disabled"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.POWER.name,
            label = TriggerCategory.POWER.label,
            icon = Icons.Default.Bolt,
            iconTint = Color(0xFFFBC65E),
            items = listOf(
                PickerItem(TriggerEvent.BATTERY_SAVER_ON, TriggerEvent.BATTERY_SAVER_ON.label,
                    context.getString(TriggerEvent.BATTERY_SAVER_ON.descriptionRes), Icons.Default.BatterySaver,
                    keywords = listOf("power", "saving", "low", "power", "on")),
                PickerItem(TriggerEvent.BATTERY_SAVER_OFF, TriggerEvent.BATTERY_SAVER_OFF.label,
                    context.getString(TriggerEvent.BATTERY_SAVER_OFF.descriptionRes), Icons.Default.BatteryFull,
                    keywords = listOf("power", "saving", "low", "power", "off")),
                PickerItem(
                    value = TriggerEvent.CHARGER_CONNECTED,
                    title = TriggerEvent.CHARGER_CONNECTED.label,
                    subtitle = context.getString(TriggerEvent.CHARGER_CONNECTED.descriptionRes),
                    icon = Icons.Default.Power,
                    iconTint = Color(0xFF81C784),
                    keywords = listOf("charger", "plug", "charging", "connected", "power", "ac", "usb"),
                ),
                PickerItem(
                    value = TriggerEvent.CHARGER_DISCONNECTED,
                    title = TriggerEvent.CHARGER_DISCONNECTED.label,
                    subtitle = context.getString(TriggerEvent.CHARGER_DISCONNECTED.descriptionRes),
                    icon = Icons.Default.PowerOff,
                    iconTint = Color(0xFFFFB74D),
                    keywords = listOf("charger", "unplug", "disconnected", "battery", "off"),
                ),
                PickerItem(
                    value = TriggerEvent.BATTERY_BELOW,
                    title = TriggerEvent.BATTERY_BELOW.label,
                    subtitle = context.getString(TriggerEvent.BATTERY_BELOW.descriptionRes),
                    icon = Icons.Default.BatteryAlert,
                    iconTint = Color(0xFFE57373),
                    keywords = listOf("battery", "level", "percentage", "low", "drain", "below", "percent"),
                ),
                PickerItem(
                    value = TriggerEvent.BATTERY_ABOVE,
                    title = TriggerEvent.BATTERY_ABOVE.label,
                    subtitle = context.getString(TriggerEvent.BATTERY_ABOVE.descriptionRes),
                    icon = Icons.Default.BatteryFull,
                    iconTint = Color(0xFF81C784),
                    keywords = listOf("battery", "level", "percentage", "high", "full", "above", "percent"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.BLUETOOTH.name,
            label = TriggerCategory.BLUETOOTH.label,
            icon = Icons.Default.Bluetooth,
            iconTint = Color(0xFF80CBC4),
            items = listOf(
                PickerItem(TriggerEvent.BLUETOOTH_ON, TriggerEvent.BLUETOOTH_ON.label,
                    context.getString(TriggerEvent.BLUETOOTH_ON.descriptionRes), Icons.Default.Bluetooth,
                    keywords = listOf("bluetooth", "bt", "radio", "on")),
                PickerItem(TriggerEvent.BLUETOOTH_OFF, TriggerEvent.BLUETOOTH_OFF.label,
                    context.getString(TriggerEvent.BLUETOOTH_OFF.descriptionRes), Icons.Default.BluetoothDisabled,
                    keywords = listOf("bluetooth", "bt", "radio", "off")),
                PickerItem(
                    value = TriggerEvent.BLUETOOTH_CONNECTED,
                    title = TriggerEvent.BLUETOOTH_CONNECTED.label,
                    subtitle = context.getString(TriggerEvent.BLUETOOTH_CONNECTED.descriptionRes),
                    icon = Icons.Default.Bluetooth,
                    iconTint = Color(0xFF80CBC4),
                    keywords = listOf("bluetooth", "bt", "device", "connect", "paired", "headphones", "speaker", "car"),
                ),
                PickerItem(
                    value = TriggerEvent.BLUETOOTH_DISCONNECTED,
                    title = TriggerEvent.BLUETOOTH_DISCONNECTED.label,
                    subtitle = context.getString(TriggerEvent.BLUETOOTH_DISCONNECTED.descriptionRes),
                    icon = Icons.Default.BluetoothDisabled,
                    iconTint = Color(0xFFB2DFDB),
                    keywords = listOf("bluetooth", "bt", "device", "disconnect", "unpair", "leave"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.AUDIO.name,
            label = TriggerCategory.AUDIO.label,
            icon = Icons.Default.Headphones,
            iconTint = Color(0xFF9FA8DA),
            items = listOf(
                PickerItem(TriggerEvent.MEDIA_VOLUME, TriggerEvent.MEDIA_VOLUME.label,
                    context.getString(TriggerEvent.MEDIA_VOLUME.descriptionRes), Icons.Default.VolumeUp,
                    keywords = listOf("media", "volume")),
                PickerItem(
                    value = TriggerEvent.HEADSET_CONNECTED,
                    title = TriggerEvent.HEADSET_CONNECTED.label,
                    subtitle = context.getString(TriggerEvent.HEADSET_CONNECTED.descriptionRes),
                    icon = Icons.Default.Headphones,
                    iconTint = Color(0xFF9FA8DA),
                    keywords = listOf("headset", "headphones", "earphones", "earbuds", "audio", "wired", "usb", "bluetooth", "plug", "connected"),
                ),
                PickerItem(
                    value = TriggerEvent.HEADSET_DISCONNECTED,
                    title = TriggerEvent.HEADSET_DISCONNECTED.label,
                    subtitle = context.getString(TriggerEvent.HEADSET_DISCONNECTED.descriptionRes),
                    icon = Icons.Default.HeadsetOff,
                    iconTint = Color(0xFFC5CAE9),
                    keywords = listOf("headset", "headphones", "earphones", "earbuds", "audio", "unplug", "disconnected", "removed"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.NFC_TAG.name,
            label = TriggerCategory.NFC_TAG.label,
            icon = Icons.Default.Nfc,
            iconTint = Color(0xFFB39DDB),
            items = listOf(
                PickerItem(TriggerEvent.NFC_ON, TriggerEvent.NFC_ON.label,
                    context.getString(TriggerEvent.NFC_ON.descriptionRes), Icons.Default.Nfc,
                    keywords = listOf("nfc", "on")),
                PickerItem(TriggerEvent.NFC_OFF, TriggerEvent.NFC_OFF.label,
                    context.getString(TriggerEvent.NFC_OFF.descriptionRes), Icons.Default.Contactless,
                    keywords = listOf("nfc", "off")),
                PickerItem(
                    value = TriggerEvent.NFC_TAG_SCANNED,
                    title = TriggerEvent.NFC_TAG_SCANNED.label,
                    subtitle = context.getString(TriggerEvent.NFC_TAG_SCANNED.descriptionRes),
                    icon = Icons.Default.Nfc,
                    iconTint = Color(0xFFB39DDB),
                    keywords = listOf("nfc", "tag", "scan", "rfid", "contactless", "tap", "card"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.DISPLAY.name,
            label = TriggerCategory.DISPLAY.label,
            icon = Icons.Default.ScreenRotation,
            iconTint = Color(0xFF4DD0E1),
            items = listOf(
                PickerItem(TriggerEvent.DARK_THEME_ON, TriggerEvent.DARK_THEME_ON.label,
                    context.getString(TriggerEvent.DARK_THEME_ON.descriptionRes), Icons.Default.DarkMode,
                    keywords = listOf("dark", "mode", "light", "theme", "on")),
                PickerItem(TriggerEvent.DARK_THEME_OFF, TriggerEvent.DARK_THEME_OFF.label,
                    context.getString(TriggerEvent.DARK_THEME_OFF.descriptionRes), Icons.Default.LightMode,
                    keywords = listOf("dark", "mode", "light", "theme", "off")),
                PickerItem(TriggerEvent.AUTO_ROTATE_ON, TriggerEvent.AUTO_ROTATE_ON.label,
                    context.getString(TriggerEvent.AUTO_ROTATE_ON.descriptionRes), Icons.Default.ScreenRotation,
                    keywords = listOf("rotation", "portrait", "on")),
                PickerItem(TriggerEvent.AUTO_ROTATE_OFF, TriggerEvent.AUTO_ROTATE_OFF.label,
                    context.getString(TriggerEvent.AUTO_ROTATE_OFF.descriptionRes), Icons.Default.ScreenLockRotation,
                    keywords = listOf("rotation", "portrait", "off")),
                PickerItem(TriggerEvent.AUTO_BRIGHTNESS_ON, TriggerEvent.AUTO_BRIGHTNESS_ON.label,
                    context.getString(TriggerEvent.AUTO_BRIGHTNESS_ON.descriptionRes), Icons.Default.BrightnessAuto,
                    keywords = listOf("adaptive", "brightness", "on")),
                PickerItem(TriggerEvent.AUTO_BRIGHTNESS_OFF, TriggerEvent.AUTO_BRIGHTNESS_OFF.label,
                    context.getString(TriggerEvent.AUTO_BRIGHTNESS_OFF.descriptionRes), Icons.Default.BrightnessMedium,
                    keywords = listOf("adaptive", "brightness", "off")),
                PickerItem(TriggerEvent.TORCH_ON, TriggerEvent.TORCH_ON.label,
                    context.getString(TriggerEvent.TORCH_ON.descriptionRes), Icons.Default.FlashlightOn,
                    keywords = listOf("torch", "flash", "on")),
                PickerItem(TriggerEvent.TORCH_OFF, TriggerEvent.TORCH_OFF.label,
                    context.getString(TriggerEvent.TORCH_OFF.descriptionRes), Icons.Default.FlashlightOff,
                    keywords = listOf("torch", "flash", "off")),
                PickerItem(TriggerEvent.DEVICE_LOCKED, TriggerEvent.DEVICE_LOCKED.label,
                    context.getString(TriggerEvent.DEVICE_LOCKED.descriptionRes), Icons.Default.Lock,
                    keywords = listOf("keyguard", "screen", "lock")),
                PickerItem(TriggerEvent.SCREEN_BRIGHTNESS, TriggerEvent.SCREEN_BRIGHTNESS.label,
                    context.getString(TriggerEvent.SCREEN_BRIGHTNESS.descriptionRes), Icons.Default.Brightness6,
                    keywords = listOf("screen", "brightness")),
                PickerItem(TriggerEvent.SCREEN_TIMEOUT, TriggerEvent.SCREEN_TIMEOUT.label,
                    context.getString(TriggerEvent.SCREEN_TIMEOUT.descriptionRes), Icons.Default.Timer,
                    keywords = listOf("screen", "timeout", "sleep")),
                PickerItem(
                    value = TriggerEvent.SCREEN_ON,
                    title = TriggerEvent.SCREEN_ON.label,
                    subtitle = context.getString(TriggerEvent.SCREEN_ON.descriptionRes),
                    icon = Icons.Default.StayCurrentPortrait,
                    iconTint = Color(0xFF4DD0E1),
                    keywords = listOf("screen", "display", "wake", "unlock", "on", "light"),
                ),
                PickerItem(
                    value = TriggerEvent.SCREEN_OFF,
                    title = TriggerEvent.SCREEN_OFF.label,
                    subtitle = context.getString(TriggerEvent.SCREEN_OFF.descriptionRes),
                    icon = Icons.Default.StayCurrentLandscape,
                    iconTint = Color(0xFF80DEEA),
                    keywords = listOf("screen", "display", "sleep", "lock", "off", "dim"),
                ),
                PickerItem(
                    value = TriggerEvent.DEVICE_UNLOCKED,
                    title = TriggerEvent.DEVICE_UNLOCKED.label,
                    subtitle = context.getString(TriggerEvent.DEVICE_UNLOCKED.descriptionRes),
                    icon = Icons.Default.LockOpen,
                    iconTint = Color(0xFF80CBC4),
                    keywords = listOf("unlock", "unlocked", "lockscreen", "fingerprint", "pin", "biometric", "face"),
                ),
                PickerItem(
                    value = TriggerEvent.LIGHT_BELOW,
                    title = TriggerEvent.LIGHT_BELOW.label,
                    subtitle = context.getString(TriggerEvent.LIGHT_BELOW.descriptionRes),
                    icon = Icons.Default.LightMode,
                    iconTint = Color(0xFFFFD54F),
                    keywords = listOf("light", "dark", "lux", "ambient", "sensor", "below", "dim"),
                ),
                PickerItem(
                    value = TriggerEvent.LIGHT_ABOVE,
                    title = TriggerEvent.LIGHT_ABOVE.label,
                    subtitle = context.getString(TriggerEvent.LIGHT_ABOVE.descriptionRes),
                    icon = Icons.Default.LightMode,
                    iconTint = Color(0xFFFFB74D),
                    keywords = listOf("light", "bright", "lux", "ambient", "sensor", "above", "sun"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.TIME.name,
            label = TriggerCategory.TIME.label,
            icon = Icons.Default.Schedule,
            iconTint = Color(0xFFCE93D8),
            items = listOf(
                PickerItem(
                    value = TriggerEvent.TIME_SCHEDULE,
                    title = TriggerEvent.TIME_SCHEDULE.label,
                    subtitle = context.getString(TriggerEvent.TIME_SCHEDULE.descriptionRes),
                    icon = Icons.Default.Schedule,
                    iconTint = Color(0xFFCE93D8),
                    keywords = listOf("time", "clock", "alarm", "schedule", "daily", "days", "cron", "minute", "repeat", "repeating", "interval", "every", "hour"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.NETWORK.name,
            label = TriggerCategory.NETWORK.label,
            icon = Icons.Default.Wifi,
            iconTint = Color(0xFF4FC3F7),
            items = listOf(
                PickerItem(TriggerEvent.HOTSPOT_ON, TriggerEvent.HOTSPOT_ON.label,
                    context.getString(TriggerEvent.HOTSPOT_ON.descriptionRes), Icons.Default.WifiTethering,
                    keywords = listOf("hotspot", "tethering", "on")),
                PickerItem(TriggerEvent.HOTSPOT_OFF, TriggerEvent.HOTSPOT_OFF.label,
                    context.getString(TriggerEvent.HOTSPOT_OFF.descriptionRes), Icons.Default.WifiTetheringOff,
                    keywords = listOf("hotspot", "tethering", "off")),
                PickerItem(TriggerEvent.AIRPLANE_MODE_ON, TriggerEvent.AIRPLANE_MODE_ON.label,
                    context.getString(TriggerEvent.AIRPLANE_MODE_ON.descriptionRes), Icons.Default.AirplanemodeActive,
                    keywords = listOf("flight", "on")),
                PickerItem(TriggerEvent.AIRPLANE_MODE_OFF, TriggerEvent.AIRPLANE_MODE_OFF.label,
                    context.getString(TriggerEvent.AIRPLANE_MODE_OFF.descriptionRes), Icons.Default.AirplanemodeInactive,
                    keywords = listOf("flight", "off")),
                PickerItem(TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED, context.getString(TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED.labelRes),
                    context.getString(TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED.descriptionRes), Icons.Default.SignalCellularAlt,
                    keywords = listOf("mobile", "network", "2g", "3g", "4g", "lte", "5g", "nsa", "sa", "sim")),
                PickerItem(TriggerEvent.MOBILE_DATA_ON, TriggerEvent.MOBILE_DATA_ON.label,
                    context.getString(TriggerEvent.MOBILE_DATA_ON.descriptionRes), Icons.Default.DataUsage,
                    keywords = listOf("cellular", "data", "on")),
                PickerItem(TriggerEvent.MOBILE_DATA_OFF, TriggerEvent.MOBILE_DATA_OFF.label,
                    context.getString(TriggerEvent.MOBILE_DATA_OFF.descriptionRes), Icons.Default.DataSaverOff,
                    keywords = listOf("cellular", "data", "off")),
                PickerItem(TriggerEvent.WIFI_ENABLED, TriggerEvent.WIFI_ENABLED.label,
                    context.getString(R.string.trigger_wifi_enabled_desc), Icons.Default.SignalWifi4Bar,
                    Color(0xFF4DB6AC), listOf("wifi", "wi-fi", "on", "enable", "wireless", "radio")),
                PickerItem(TriggerEvent.WIFI_DISABLED, TriggerEvent.WIFI_DISABLED.label,
                    context.getString(R.string.trigger_wifi_disabled_desc), Icons.Default.SignalWifiOff,
                    Color(0xFF90A4AE), listOf("wifi", "wi-fi", "off", "disable", "wireless", "radio")),
                PickerItem(
                    value = TriggerEvent.WIFI_CONNECTED,
                    title = TriggerEvent.WIFI_CONNECTED.label,
                    subtitle = context.getString(TriggerEvent.WIFI_CONNECTED.descriptionRes),
                    icon = Icons.Default.Wifi,
                    iconTint = Color(0xFF4FC3F7),
                    keywords = listOf("wifi", "wi-fi", "wireless", "network", "connect", "ssid", "wlan", "internet"),
                ),
                PickerItem(
                    value = TriggerEvent.WIFI_DISCONNECTED,
                    title = TriggerEvent.WIFI_DISCONNECTED.label,
                    subtitle = context.getString(TriggerEvent.WIFI_DISCONNECTED.descriptionRes),
                    icon = Icons.Default.WifiOff,
                    iconTint = Color(0xFF81D4FA),
                    keywords = listOf("wifi", "wi-fi", "wireless", "network", "disconnect", "ssid", "wlan", "leave"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.NOTIFICATION.name,
            label = TriggerCategory.NOTIFICATION.label,
            icon = Icons.Default.NotificationsActive,
            iconTint = Color(0xFFFFB74D),
            items = listOf(
                PickerItem(
                    value = TriggerEvent.NOTIFICATION_RECEIVED,
                    title = TriggerEvent.NOTIFICATION_RECEIVED.label,
                    subtitle = context.getString(TriggerEvent.NOTIFICATION_RECEIVED.descriptionRes),
                    icon = Icons.Default.NotificationsActive,
                    iconTint = Color(0xFFFFB74D),
                    keywords = listOf("notification", "alert", "message", "push", "keyword", "title", "text", "received"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.MOTION.name,
            label = TriggerCategory.MOTION.label,
            icon = Icons.Default.ScreenRotation,
            iconTint = Color(0xFFFF8A65),
            items = listOf(
                PickerItem(
                    value = TriggerEvent.DEVICE_FLIPPED_DOWN,
                    title = TriggerEvent.DEVICE_FLIPPED_DOWN.label,
                    subtitle = context.getString(TriggerEvent.DEVICE_FLIPPED_DOWN.descriptionRes),
                    icon = Icons.Default.StayCurrentLandscape,
                    iconTint = Color(0xFFFF8A65),
                    keywords = listOf("flip", "face down", "down", "sensor", "motion", "dnd", "mute", "table", "surface"),
                ),
                PickerItem(
                    value = TriggerEvent.DEVICE_FLIPPED_UP,
                    title = TriggerEvent.DEVICE_FLIPPED_UP.label,
                    subtitle = context.getString(TriggerEvent.DEVICE_FLIPPED_UP.descriptionRes),
                    icon = Icons.Default.StayCurrentPortrait,
                    iconTint = Color(0xFFFFAB91),
                    keywords = listOf("flip", "face up", "up", "sensor", "motion", "normal", "lift"),
                ),
                PickerItem(
                    value = TriggerEvent.DEVICE_SHAKE,
                    title = TriggerEvent.DEVICE_SHAKE.label,
                    subtitle = context.getString(TriggerEvent.DEVICE_SHAKE.descriptionRes),
                    icon = Icons.Default.Vibration,
                    iconTint = Color(0xFFFF7043),
                    keywords = listOf("shake", "motion", "accelerometer", "gesture", "movement", "vibrate"),
                ),
                PickerItem(
                    value = TriggerEvent.BACK_DOUBLE_TAP,
                    title = TriggerEvent.BACK_DOUBLE_TAP.label,
                    subtitle = context.getString(TriggerEvent.BACK_DOUBLE_TAP.descriptionRes),
                    icon = Icons.Default.TouchApp,
                    iconTint = Color(0xFFF4511E),
                    keywords = listOf("tap", "double tap", "back", "knock", "motion", "gesture"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.SMS.name,
            label = TriggerCategory.SMS.label,
            icon = Icons.Default.Sms,
            iconTint = Color(0xFF4FC3F7),
            items = listOf(
                PickerItem(
                    value = TriggerEvent.SMS_RECEIVED,
                    title = TriggerEvent.SMS_RECEIVED.label,
                    subtitle = context.getString(TriggerEvent.SMS_RECEIVED.descriptionRes),
                    icon = Icons.Default.Sms,
                    iconTint = Color(0xFF4FC3F7),
                    keywords = listOf("sms", "text", "message", "sender", "incoming", "received", "code", "otp"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.PHONE.name,
            label = TriggerCategory.PHONE.label,
            icon = Icons.Default.Phone,
            iconTint = Color(0xFF81C784),
            items = listOf(
                PickerItem(
                    value = TriggerEvent.CALL_RINGING,
                    title = TriggerEvent.CALL_RINGING.label,
                    subtitle = context.getString(TriggerEvent.CALL_RINGING.descriptionRes),
                    icon = Icons.Default.PhoneInTalk,
                    iconTint = Color(0xFF81C784),
                    keywords = listOf("phone", "call", "ring", "ringing", "incoming call"),
                ),
                PickerItem(
                    value = TriggerEvent.CALL_ANSWERED,
                    title = TriggerEvent.CALL_ANSWERED.label,
                    subtitle = context.getString(TriggerEvent.CALL_ANSWERED.descriptionRes),
                    icon = Icons.Default.Call,
                    iconTint = Color(0xFF66BB6A),
                    keywords = listOf("phone", "call", "answered", "active", "talk"),
                ),
                PickerItem(
                    value = TriggerEvent.CALL_OUTGOING,
                    title = TriggerEvent.CALL_OUTGOING.label,
                    subtitle = context.getString(TriggerEvent.CALL_OUTGOING.descriptionRes),
                    icon = Icons.Default.PhoneForwarded,
                    iconTint = Color(0xFF4CAF50),
                    keywords = listOf("phone", "call", "outgoing", "dialed"),
                ),
                PickerItem(
                    value = TriggerEvent.CALL_ENDED,
                    title = TriggerEvent.CALL_ENDED.label,
                    subtitle = context.getString(TriggerEvent.CALL_ENDED.descriptionRes),
                    icon = Icons.Default.CallEnd,
                    iconTint = Color(0xFFE57373),
                    keywords = listOf("phone", "call", "ended", "hang up", "reject", "finish"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.LOCATION.name,
            label = TriggerCategory.LOCATION.label,
            icon = Icons.Default.LocationOn,
            iconTint = Color(0xFF26A69A),
            items = listOf(
                PickerItem(TriggerEvent.LOCATION_ON, TriggerEvent.LOCATION_ON.label,
                    context.getString(TriggerEvent.LOCATION_ON.descriptionRes), Icons.Default.LocationOn,
                    keywords = listOf("gps", "on")),
                PickerItem(TriggerEvent.LOCATION_OFF, TriggerEvent.LOCATION_OFF.label,
                    context.getString(TriggerEvent.LOCATION_OFF.descriptionRes), Icons.Default.LocationOff,
                    keywords = listOf("gps", "off")),
                PickerItem(
                    value = TriggerEvent.GEOFENCE_ENTER,
                    title = TriggerEvent.GEOFENCE_ENTER.label,
                    subtitle = context.getString(TriggerEvent.GEOFENCE_ENTER.descriptionRes),
                    icon = Icons.Default.LocationOn,
                    iconTint = Color(0xFF26A69A),
                    keywords = listOf("location", "geofence", "gps", "enter", "arrive", "home", "work", "area"),
                ),
                PickerItem(
                    value = TriggerEvent.GEOFENCE_EXIT,
                    title = TriggerEvent.GEOFENCE_EXIT.label,
                    subtitle = context.getString(TriggerEvent.GEOFENCE_EXIT.descriptionRes),
                    icon = Icons.Default.LocationOff,
                    iconTint = Color(0xFFEF5350),
                    keywords = listOf("location", "geofence", "gps", "exit", "leave", "depart", "home", "work", "area"),
                ),
            ),
        ),
    )

internal fun actionPickerGroups(context: Context): List<PickerCategoryGroup<ActionType>> =
    listOf(
        PickerCategoryGroup(
            id = ActionCategory.SMS.name,
            label = ActionCategory.SMS.label,
            icon = Icons.Default.Sms,
            iconTint = Color(0xFF4FC3F7),
            items = listOf(
                PickerItem(
                    value = ActionType.SEND_SMS,
                    title = ActionType.SEND_SMS.label,
                    subtitle = context.getString(ActionType.SEND_SMS.descriptionRes),
                    icon = Icons.Default.Send,
                    iconTint = Color(0xFF00E676),
                    keywords = listOf("sms", "text", "message", "send", "auto sms", "background"),
                ),
                PickerItem(
                    value = ActionType.DRAFT_SMS,
                    title = ActionType.DRAFT_SMS.label,
                    subtitle = context.getString(ActionType.DRAFT_SMS.descriptionRes),
                    icon = Icons.Default.Drafts,
                    iconTint = Color(0xFF4FC3F7),
                    keywords = listOf("sms", "text", "message", "draft", "prepare", "compose"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = ActionCategory.PHONE.name,
            label = ActionCategory.PHONE.label,
            icon = Icons.Default.Phone,
            iconTint = Color(0xFF81C784),
            items = listOf(
                PickerItem(
                    value = ActionType.OPEN_DIALER,
                    title = ActionType.OPEN_DIALER.label,
                    subtitle = context.getString(ActionType.OPEN_DIALER.descriptionRes),
                    icon = Icons.Default.Phone,
                    iconTint = Color(0xFF81C784),
                    keywords = listOf("phone", "dialer", "call", "keypad", "open dialer"),
                ),
                PickerItem(
                    value = ActionType.DIAL_NUMBER,
                    title = ActionType.DIAL_NUMBER.label,
                    subtitle = context.getString(ActionType.DIAL_NUMBER.descriptionRes),
                    icon = Icons.Default.PhoneInTalk,
                    iconTint = Color(0xFF66BB6A),
                    keywords = listOf("phone", "dial", "number", "keypad", "prepare", "fill"),
                ),
                PickerItem(
                    value = ActionType.CALL_NUMBER,
                    title = ActionType.CALL_NUMBER.label,
                    subtitle = context.getString(ActionType.CALL_NUMBER.descriptionRes),
                    icon = Icons.Default.Call,
                    iconTint = Color(0xFF4CAF50),
                    keywords = listOf("phone", "call", "direct", "call phone", "auto call"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = ActionCategory.ALERTS.name,
            label = ActionCategory.ALERTS.label,
            icon = Icons.Default.Notifications,
            iconTint = Color(0xFFFFB74D),
            items = listOf(
                PickerItem(
                    value = ActionType.SHOW_NOTIFICATION,
                    title = ActionType.SHOW_NOTIFICATION.label,
                    subtitle = context.getString(ActionType.SHOW_NOTIFICATION.descriptionRes),
                    icon = Icons.Default.Notifications,
                    iconTint = Color(0xFFFFB74D),
                    keywords = listOf("notify", "notification", "banner", "message", "alert", "push"),
                ),
                PickerItem(
                    value = ActionType.DISMISS_NOTIFICATION,
                    title = ActionType.DISMISS_NOTIFICATION.label,
                    subtitle = context.getString(ActionType.DISMISS_NOTIFICATION.descriptionRes),
                    icon = Icons.Default.NotificationsOff,
                    iconTint = Color(0xFFFFB74D),
                    keywords = listOf("dismiss", "clear", "remove", "cancel", "notification", "swipe"),
                ),
                PickerItem(
                    value = ActionType.VIBRATE,
                    title = ActionType.VIBRATE.label,
                    subtitle = context.getString(ActionType.VIBRATE.descriptionRes),
                    icon = Icons.Default.Vibration,
                    iconTint = Color(0xFFFFCC80),
                    keywords = listOf("vibration", "haptic", "buzz", "pulse", "shake", "vibrate"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = ActionCategory.CLOCK.name,
            label = ActionCategory.CLOCK.label,
            icon = Icons.Default.Alarm,
            iconTint = Color(0xFFFFD54F),
            items = listOf(
                PickerItem(
                    value = ActionType.CREATE_ALARM,
                    title = ActionType.CREATE_ALARM.label,
                    subtitle = context.getString(ActionType.CREATE_ALARM.descriptionRes),
                    icon = Icons.Default.Alarm,
                    iconTint = Color(0xFFFFD54F),
                    keywords = listOf("alarm", "clock", "wake", "alert", "time", "set alarm"),
                ),
                PickerItem(
                    value = ActionType.CREATE_CALENDAR_EVENT,
                    title = ActionType.CREATE_CALENDAR_EVENT.label,
                    subtitle = context.getString(R.string.action_create_calendar_event_desc),
                    icon = Icons.Default.Event,
                    iconTint = Color(0xFFFFD54F),
                    keywords = listOf("calendar", "event", "meeting", "takvim", "etkinlik"),
                ),
                PickerItem(
                    value = ActionType.START_TIMER,
                    title = ActionType.START_TIMER.label,
                    subtitle = context.getString(ActionType.START_TIMER.descriptionRes),
                    icon = Icons.Default.HourglassEmpty,
                    iconTint = Color(0xFFFFCA28),
                    keywords = listOf("timer", "countdown", "clock", "stopwatch", "seconds", "minutes", "start timer"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = ActionCategory.AUDIO.name,
            label = ActionCategory.AUDIO.label,
            icon = Icons.AutoMirrored.Filled.VolumeUp,
            iconTint = Color(0xFF81D4FA),
            items = listOf(
                PickerItem(ActionType.MEDIA_PLAY, ActionType.MEDIA_PLAY.label, "Start media playback", Icons.Default.PlayArrow, keywords = listOf("media", "music", "play")),
                PickerItem(ActionType.MEDIA_PAUSE, ActionType.MEDIA_PAUSE.label, "Pause media playback", Icons.Default.Pause, keywords = listOf("media", "music", "pause")),
                PickerItem(ActionType.MEDIA_TOGGLE, ActionType.MEDIA_TOGGLE.label, "Toggle media playback", Icons.Default.PlayArrow, keywords = listOf("media", "music", "play", "pause", "toggle")),
                PickerItem(ActionType.MEDIA_NEXT, ActionType.MEDIA_NEXT.label, "Skip to the next track", Icons.Default.SkipNext, keywords = listOf("media", "music", "next", "skip")),
                PickerItem(ActionType.MEDIA_PREVIOUS, ActionType.MEDIA_PREVIOUS.label, "Return to the previous track", Icons.Default.SkipPrevious, keywords = listOf("media", "music", "previous", "skip")),
                PickerItem(ActionType.MUSIC_SEARCH, ActionType.MUSIC_SEARCH.label, "Search for music", Icons.Default.Search, keywords = listOf("music", "search", "spotify", "youtube")),
                PickerItem(ActionType.MUSIC_PLAY_LINK, ActionType.MUSIC_PLAY_LINK.label, "Play a music link", Icons.Default.MusicNote, keywords = listOf("music", "link", "spotify", "youtube")),
                PickerItem(
                    value = ActionType.SOUND_PROFILE_NORMAL,
                    title = ActionType.SOUND_PROFILE_NORMAL.label,
                    subtitle = context.getString(ActionType.SOUND_PROFILE_NORMAL.descriptionRes),
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    iconTint = Color(0xFF81D4FA),
                    keywords = listOf("sound", "profile", "ringer", "normal", "ring", "unmute", "audio"),
                ),
                PickerItem(
                    value = ActionType.SOUND_PROFILE_VIBRATE,
                    title = ActionType.SOUND_PROFILE_VIBRATE.label,
                    subtitle = context.getString(ActionType.SOUND_PROFILE_VIBRATE.descriptionRes),
                    icon = Icons.Default.Vibration,
                    iconTint = Color(0xFFFFCC80),
                    keywords = listOf("sound", "profile", "ringer", "vibrate", "vibration", "buzz"),
                ),
                PickerItem(
                    value = ActionType.SOUND_PROFILE_SILENT,
                    title = ActionType.SOUND_PROFILE_SILENT.label,
                    subtitle = context.getString(ActionType.SOUND_PROFILE_SILENT.descriptionRes),
                    icon = Icons.Default.DoNotDisturb,
                    iconTint = Color(0xFFE57373),
                    keywords = listOf("sound", "profile", "ringer", "silent", "mute", "silence"),
                ),
                PickerItem(
                    value = ActionType.DND_ON,
                    title = ActionType.DND_ON.label,
                    subtitle = context.getString(ActionType.DND_ON.descriptionRes),
                    icon = Icons.Default.DoNotDisturb,
                    iconTint = Color(0xFFE57373),
                    keywords = listOf("dnd", "do not disturb", "mute", "silence", "quiet", "dnd on", "zen"),
                ),
                PickerItem(
                    value = ActionType.DND_OFF,
                    title = ActionType.DND_OFF.label,
                    subtitle = context.getString(ActionType.DND_OFF.descriptionRes),
                    icon = Icons.Default.DoNotDisturbOff,
                    iconTint = Color(0xFF81C784),
                    keywords = listOf("dnd", "do not disturb", "unmute", "normal", "dnd off", "zen off"),
                ),
                PickerItem(
                    value = ActionType.DND_TOGGLE,
                    title = ActionType.DND_TOGGLE.label,
                    subtitle = context.getString(ActionType.DND_TOGGLE.descriptionRes),
                    icon = Icons.Default.DoNotDisturb,
                    iconTint = Color(0xFF81C784),
                    keywords = listOf("dnd", "do not disturb", "toggle", "switch", "flip", "değiştir"),
                ),
                PickerItem(
                    value = ActionType.PLAY_SOUND,
                    title = ActionType.PLAY_SOUND.label,
                    subtitle = context.getString(ActionType.PLAY_SOUND.descriptionRes),
                    icon = Icons.Default.MusicNote,
                    iconTint = Color(0xFF81D4FA),
                    keywords = listOf("audio", "sound", "ringtone", "alarm", "music", "tone", "play"),
                ),
                PickerItem(
                    value = ActionType.SET_MEDIA_VOLUME,
                    title = ActionType.SET_MEDIA_VOLUME.label,
                    subtitle = context.getString(ActionType.SET_MEDIA_VOLUME.descriptionRes),
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    iconTint = Color(0xFF4FC3F7),
                    keywords = listOf("volume", "sound", "media", "level", "audio", "loudness", "mute"),
                ),
                PickerItem(
                    value = ActionType.SET_NOTIFICATION_VOLUME,
                    title = ActionType.SET_NOTIFICATION_VOLUME.label,
                    subtitle = context.getString(R.string.action_set_notification_volume_desc),
                    icon = Icons.Default.Notifications,
                    iconTint = Color(0xFF4FC3F7),
                    keywords = listOf("volume", "sound", "notification", "ringtone", "bildirim", "ses", "zil"),
                ),
                PickerItem(
                    value = ActionType.SET_ALARM_VOLUME,
                    title = ActionType.SET_ALARM_VOLUME.label,
                    subtitle = context.getString(R.string.action_set_alarm_volume_desc),
                    icon = Icons.Default.Alarm,
                    iconTint = Color(0xFF4FC3F7),
                    keywords = listOf("volume", "sound", "alarm", "ses"),
                ),
                PickerItem(
                    value = ActionType.SPEAK_TEXT,
                    title = ActionType.SPEAK_TEXT.label,
                    subtitle = context.getString(ActionType.SPEAK_TEXT.descriptionRes),
                    icon = Icons.Default.RecordVoiceOver,
                    iconTint = Color(0xFF29B6F6),
                    keywords = listOf("tts", "speech", "voice", "talk", "speak", "text to speech", "read"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = ActionCategory.APPS_LINKS.name,
            label = ActionCategory.APPS_LINKS.label,
            icon = Icons.AutoMirrored.Filled.OpenInNew,
            iconTint = Color(0xFF80CBC4),
            items = listOf(
                PickerItem(
                    value = ActionType.LAUNCH_APP,
                    title = ActionType.LAUNCH_APP.label,
                    subtitle = context.getString(ActionType.LAUNCH_APP.descriptionRes),
                    icon = Icons.Default.Apps,
                    iconTint = Color(0xFF80CBC4),
                    keywords = listOf("launch", "open", "app", "application", "package", "start", "run"),
                ),
                PickerItem(
                    value = ActionType.FORCE_STOP_APP,
                    title = ActionType.FORCE_STOP_APP.label,
                    subtitle = context.getString(ActionType.FORCE_STOP_APP.descriptionRes),
                    icon = Icons.Default.Cancel,
                    iconTint = Color(0xFFEF5350),
                    keywords = listOf("force stop", "kill", "close", "terminate", "app", "application", "shizuku"),
                ),
                PickerItem(
                    value = ActionType.OPEN_URL,
                    title = ActionType.OPEN_URL.label,
                    subtitle = context.getString(ActionType.OPEN_URL.descriptionRes),
                    icon = Icons.Default.Language,
                    iconTint = Color(0xFF4DB6AC),
                    keywords = listOf("url", "link", "web", "browser", "http", "https", "site", "open"),
                ),
                PickerItem(
                    value = ActionType.COPY_TO_CLIPBOARD,
                    title = ActionType.COPY_TO_CLIPBOARD.label,
                    subtitle = context.getString(ActionType.COPY_TO_CLIPBOARD.descriptionRes),
                    icon = Icons.Default.ContentCopy,
                    iconTint = Color(0xFF4DB6AC),
                    keywords = listOf("copy", "clipboard", "paste", "text", "otp", "code", "panel", "pano", "kopyala"),
                ),
                PickerItem(
                    value = ActionType.RUN_TERMUX_COMMAND,
                    title = ActionType.RUN_TERMUX_COMMAND.label,
                    subtitle = context.getString(ActionType.RUN_TERMUX_COMMAND.descriptionRes),
                    icon = Icons.Default.Code,
                    iconTint = Color(0xFF4DB6AC),
                    keywords = listOf("termux", "script", "komut", "betik"),
                ),
                PickerItem(
                    value = ActionType.HTTP_WEBHOOK,
                    title = ActionType.HTTP_WEBHOOK.label,
                    subtitle = context.getString(ActionType.HTTP_WEBHOOK.descriptionRes),
                    icon = Icons.Default.Http,
                    iconTint = Color(0xFF26A69A),
                    keywords = listOf("webhook", "http", "https", "post", "get", "api", "rest", "ha", "home assistant", "discord", "ntfy", "curl"),
                ),
                PickerItem(
                    value = ActionType.EXECUTE_JSON_COMMAND,
                    title = ActionType.EXECUTE_JSON_COMMAND.label,
                    subtitle = context.getString(ActionType.EXECUTE_JSON_COMMAND.descriptionRes),
                    icon = Icons.Default.Http,
                    iconTint = Color(0xFF26A69A),
                    keywords = listOf("json", "command", "automation"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = ActionCategory.DISPLAY.name,
            label = ActionCategory.DISPLAY.label,
            icon = Icons.Default.ScreenRotation,
            iconTint = Color(0xFF4DD0E1),
            items = listOf(
                PickerItem(
                    value = ActionType.DARK_THEME_ON,
                    title = ActionType.DARK_THEME_ON.label,
                    subtitle = context.getString(ActionType.DARK_THEME_ON.descriptionRes),
                    icon = Icons.Default.DarkMode,
                    iconTint = Color(0xFF90CAF9),
                    keywords = listOf("dark", "dark mode", "dark theme", "night", "night mode", "uimode", "theme"),
                ),
                PickerItem(
                    value = ActionType.DARK_THEME_OFF,
                    title = ActionType.DARK_THEME_OFF.label,
                    subtitle = context.getString(ActionType.DARK_THEME_OFF.descriptionRes),
                    icon = Icons.Default.LightMode,
                    iconTint = Color(0xFFFFD54F),
                    keywords = listOf("light", "light mode", "light theme", "day", "day mode", "uimode", "theme"),
                ),
                PickerItem(
                    value = ActionType.DARK_THEME_TOGGLE,
                    title = ActionType.DARK_THEME_TOGGLE.label,
                    subtitle = context.getString(ActionType.DARK_THEME_TOGGLE.descriptionRes),
                    icon = Icons.Default.DarkMode,
                    iconTint = Color(0xFFFFD54F),
                    keywords = listOf("dark theme", "toggle", "switch", "flip", "değiştir"),
                ),
                PickerItem(
                    value = ActionType.AUTO_ROTATE_ON,
                    title = ActionType.AUTO_ROTATE_ON.label,
                    subtitle = context.getString(ActionType.AUTO_ROTATE_ON.descriptionRes),
                    icon = Icons.Default.ScreenRotation,
                    iconTint = Color(0xFF4DD0E1),
                    keywords = listOf("rotate", "rotation", "auto rotate", "orientation", "landscape", "portrait", "screen"),
                ),
                PickerItem(
                    value = ActionType.AUTO_ROTATE_OFF,
                    title = ActionType.AUTO_ROTATE_OFF.label,
                    subtitle = context.getString(ActionType.AUTO_ROTATE_OFF.descriptionRes),
                    icon = Icons.Default.StayCurrentPortrait,
                    iconTint = Color(0xFF80DEEA),
                    keywords = listOf("rotate", "rotation", "lock rotation", "portrait lock", "orientation", "screen lock", "disable auto rotate"),
                ),
                PickerItem(
                    value = ActionType.AUTO_ROTATE_TOGGLE,
                    title = ActionType.AUTO_ROTATE_TOGGLE.label,
                    subtitle = context.getString(ActionType.AUTO_ROTATE_TOGGLE.descriptionRes),
                    icon = Icons.Default.ScreenRotation,
                    iconTint = Color(0xFF80DEEA),
                    keywords = listOf("auto rotate", "toggle", "switch", "flip", "değiştir"),
                ),
                PickerItem(
                    value = ActionType.SET_SCREEN_BRIGHTNESS,
                    title = ActionType.SET_SCREEN_BRIGHTNESS.label,
                    subtitle = context.getString(ActionType.SET_SCREEN_BRIGHTNESS.descriptionRes),
                    icon = Icons.Default.BrightnessMedium,
                    iconTint = Color(0xFFFFD54F),
                    keywords = listOf("brightness", "screen", "display", "dim", "bright", "level", "percent"),
                ),
                PickerItem(
                    value = ActionType.AUTO_BRIGHTNESS_ON,
                    title = ActionType.AUTO_BRIGHTNESS_ON.label,
                    subtitle = context.getString(ActionType.AUTO_BRIGHTNESS_ON.descriptionRes),
                    icon = Icons.Default.BrightnessAuto,
                    iconTint = Color(0xFFFFB74D),
                    keywords = listOf("auto brightness", "automatic brightness", "adaptive brightness", "screen", "display", "light"),
                ),
                PickerItem(
                    value = ActionType.AUTO_BRIGHTNESS_OFF,
                    title = ActionType.AUTO_BRIGHTNESS_OFF.label,
                    subtitle = context.getString(ActionType.AUTO_BRIGHTNESS_OFF.descriptionRes),
                    icon = Icons.Default.BrightnessMedium,
                    iconTint = Color(0xFFFFCC80),
                    keywords = listOf("auto brightness", "manual brightness", "screen", "display", "disable auto brightness"),
                ),
                PickerItem(
                    value = ActionType.AUTO_BRIGHTNESS_TOGGLE,
                    title = ActionType.AUTO_BRIGHTNESS_TOGGLE.label,
                    subtitle = context.getString(ActionType.AUTO_BRIGHTNESS_TOGGLE.descriptionRes),
                    icon = Icons.Default.BrightnessAuto,
                    iconTint = Color(0xFFFFCC80),
                    keywords = listOf("auto brightness", "toggle", "switch", "flip", "değiştir"),
                ),
                PickerItem(
                    value = ActionType.SCREEN_TIMEOUT_15S,
                    title = ActionType.SCREEN_TIMEOUT_15S.label,
                    subtitle = context.getString(ActionType.SCREEN_TIMEOUT_15S.descriptionRes),
                    icon = Icons.Default.Timer,
                    iconTint = Color(0xFF4DD0E1),
                    keywords = listOf("screen timeout", "sleep", "display off", "15", "ekran zaman aşımı"),
                ),
                PickerItem(
                    value = ActionType.SCREEN_TIMEOUT_30S,
                    title = ActionType.SCREEN_TIMEOUT_30S.label,
                    subtitle = context.getString(ActionType.SCREEN_TIMEOUT_30S.descriptionRes),
                    icon = Icons.Default.Timer,
                    iconTint = Color(0xFF4DD0E1),
                    keywords = listOf("screen timeout", "sleep", "display off", "30", "ekran zaman aşımı"),
                ),
                PickerItem(
                    value = ActionType.SCREEN_TIMEOUT_1M,
                    title = ActionType.SCREEN_TIMEOUT_1M.label,
                    subtitle = context.getString(ActionType.SCREEN_TIMEOUT_1M.descriptionRes),
                    icon = Icons.Default.Timer,
                    iconTint = Color(0xFF4DD0E1),
                    keywords = listOf("screen timeout", "sleep", "display off", "1", "ekran zaman aşımı"),
                ),
                PickerItem(
                    value = ActionType.SCREEN_TIMEOUT_5M,
                    title = ActionType.SCREEN_TIMEOUT_5M.label,
                    subtitle = context.getString(ActionType.SCREEN_TIMEOUT_5M.descriptionRes),
                    icon = Icons.Default.Timer,
                    iconTint = Color(0xFF4DD0E1),
                    keywords = listOf("screen timeout", "sleep", "display off", "5", "ekran zaman aşımı"),
                ),
                PickerItem(
                    value = ActionType.SCREEN_TIMEOUT_10M,
                    title = ActionType.SCREEN_TIMEOUT_10M.label,
                    subtitle = context.getString(ActionType.SCREEN_TIMEOUT_10M.descriptionRes),
                    icon = Icons.Default.Timer,
                    iconTint = Color(0xFF4DD0E1),
                    keywords = listOf("screen timeout", "sleep", "display off", "10", "ekran zaman aşımı"),
                ),
                PickerItem(
                    value = ActionType.LOCK_SCREEN,
                    title = ActionType.LOCK_SCREEN.label,
                    subtitle = context.getString(ActionType.LOCK_SCREEN.descriptionRes),
                    icon = Icons.Default.Lock,
                    iconTint = Color(0xFFE57373),
                    keywords = listOf("lock", "screen", "display", "power", "turn off", "sleep", "shizuku"),
                ),
                PickerItem(
                    value = ActionType.TAKE_SCREENSHOT,
                    title = ActionType.TAKE_SCREENSHOT.label,
                    subtitle = context.getString(ActionType.TAKE_SCREENSHOT.descriptionRes),
                    icon = Icons.Default.Screenshot,
                    iconTint = Color(0xFF4DD0E1),
                    keywords = listOf("screenshot", "capture", "screen", "ekran görüntüsü", "shizuku"),
                ),
                PickerItem(
                    value = ActionType.TAKE_PHOTO,
                    title = ActionType.TAKE_PHOTO.label,
                    subtitle = context.getString(ActionType.TAKE_PHOTO.descriptionRes),
                    icon = Icons.Default.PhotoCamera,
                    iconTint = Color(0xFF4DD0E1),
                    keywords = listOf("photo", "camera", "picture", "selfie", "capture", "fotoğraf", "kamera", "özçekim", "resim"),
                ),
                PickerItem(
                    value = ActionType.TORCH_ON,
                    title = ActionType.TORCH_ON.label,
                    subtitle = context.getString(ActionType.TORCH_ON.descriptionRes),
                    icon = Icons.Default.FlashlightOn,
                    iconTint = Color(0xFFFFD54F),
                    keywords = listOf("flashlight", "torch", "flash", "light", "camera", "on", "enable"),
                ),
                PickerItem(
                    value = ActionType.TORCH_OFF,
                    title = ActionType.TORCH_OFF.label,
                    subtitle = context.getString(ActionType.TORCH_OFF.descriptionRes),
                    icon = Icons.Default.FlashlightOff,
                    iconTint = Color(0xFFFFF59D),
                    keywords = listOf("flashlight", "torch", "flash", "light", "camera", "off", "disable"),
                ),
                PickerItem(
                    value = ActionType.TORCH_TOGGLE,
                    title = ActionType.TORCH_TOGGLE.label,
                    subtitle = context.getString(ActionType.TORCH_TOGGLE.descriptionRes),
                    icon = Icons.Default.FlashlightOn,
                    iconTint = Color(0xFFFFE082),
                    keywords = listOf("flashlight", "torch", "flash", "light", "camera", "toggle", "switch", "flip"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = ActionCategory.BATTERY.name,
            label = ActionCategory.BATTERY.label,
            icon = Icons.Default.BatterySaver,
            iconTint = Color(0xFFAED581),
            items = listOf(
                PickerItem(
                    value = ActionType.BATTERY_SAVER_ON,
                    title = ActionType.BATTERY_SAVER_ON.label,
                    subtitle = context.getString(ActionType.BATTERY_SAVER_ON.descriptionRes),
                    icon = Icons.Default.BatterySaver,
                    iconTint = Color(0xFFAED581),
                    keywords = listOf("battery", "power saver", "battery saver", "save power", "energy", "saver on"),
                ),
                PickerItem(
                    value = ActionType.BATTERY_SAVER_OFF,
                    title = ActionType.BATTERY_SAVER_OFF.label,
                    subtitle = context.getString(ActionType.BATTERY_SAVER_OFF.descriptionRes),
                    icon = Icons.Default.Bolt,
                    iconTint = Color(0xFFFFD54F),
                    keywords = listOf("battery", "power saver", "battery saver", "normal power", "energy", "saver off"),
                ),
                PickerItem(
                    value = ActionType.BATTERY_SAVER_TOGGLE,
                    title = ActionType.BATTERY_SAVER_TOGGLE.label,
                    subtitle = context.getString(ActionType.BATTERY_SAVER_TOGGLE.descriptionRes),
                    icon = Icons.Default.BatterySaver,
                    iconTint = Color(0xFFFFD54F),
                    keywords = listOf("battery saver", "toggle", "switch", "flip", "değiştir"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = ActionCategory.CONNECTIVITY.name,
            label = ActionCategory.CONNECTIVITY.label,
            icon = Icons.Default.Bluetooth,
            iconTint = Color(0xFF80CBC4),
            items = listOf(
                PickerItem(ActionType.BLUETOOTH_ON, ActionType.BLUETOOTH_ON.label, "Turn Bluetooth radio on (requires Shizuku)", Icons.Default.Bluetooth, Color(0xFF80CBC4), listOf("bluetooth", "radio", "connectivity", "on", "enable", "shizuku")),
                PickerItem(ActionType.BLUETOOTH_OFF, ActionType.BLUETOOTH_OFF.label, "Turn Bluetooth radio off (requires Shizuku)", Icons.Default.BluetoothDisabled, Color(0xFFB2DFDB), listOf("bluetooth", "radio", "connectivity", "off", "disable", "shizuku")),
                PickerItem(
                    value = ActionType.BLUETOOTH_TOGGLE,
                    title = ActionType.BLUETOOTH_TOGGLE.label,
                    subtitle = context.getString(ActionType.BLUETOOTH_TOGGLE.descriptionRes),
                    icon = Icons.Default.Bluetooth,
                    iconTint = Color(0xFFB2DFDB),
                    keywords = listOf("bluetooth", "toggle", "switch", "flip", "değiştir"),
                ),
                PickerItem(ActionType.WIFI_ON, ActionType.WIFI_ON.label, "Turn Wi-Fi radio on (requires Shizuku)", Icons.Default.SignalWifi4Bar, Color(0xFF64B5F6), listOf("wifi", "wlan", "internet", "wireless", "on", "enable", "shizuku")),
                PickerItem(ActionType.WIFI_OFF, ActionType.WIFI_OFF.label, "Turn Wi-Fi radio off (requires Shizuku)", Icons.Default.SignalWifiOff, Color(0xFF90CAF9), listOf("wifi", "wlan", "internet", "wireless", "off", "disable", "shizuku")),
                PickerItem(
                    value = ActionType.WIFI_TOGGLE,
                    title = ActionType.WIFI_TOGGLE.label,
                    subtitle = context.getString(ActionType.WIFI_TOGGLE.descriptionRes),
                    icon = Icons.Default.SignalWifi4Bar,
                    iconTint = Color(0xFF90CAF9),
                    keywords = listOf("wi-fi", "wifi", "toggle", "switch", "flip", "değiştir"),
                ),
                PickerItem(ActionType.HOTSPOT_ON, ActionType.HOTSPOT_ON.label, "Turn portable hotspot on (requires Android 16+ and Shizuku)", Icons.Default.WifiTethering, Color(0xFF4DD0E1), listOf("hotspot", "tether", "tethering", "wifi", "share", "portable", "on", "enable", "android 16", "shizuku")),
                PickerItem(ActionType.HOTSPOT_OFF, ActionType.HOTSPOT_OFF.label, "Turn portable hotspot off (requires Android 16+ and Shizuku)", Icons.Default.WifiTetheringOff, Color(0xFF80DEEA), listOf("hotspot", "tether", "tethering", "wifi", "share", "portable", "off", "disable", "android 16", "shizuku")),
                PickerItem(
                    value = ActionType.HOTSPOT_TOGGLE,
                    title = ActionType.HOTSPOT_TOGGLE.label,
                    subtitle = context.getString(ActionType.HOTSPOT_TOGGLE.descriptionRes),
                    icon = Icons.Default.WifiTethering,
                    iconTint = Color(0xFF80DEEA),
                    keywords = listOf("hotspot", "toggle", "switch", "flip", "değiştir"),
                ),
                PickerItem(ActionType.MOBILE_DATA_ON, ActionType.MOBILE_DATA_ON.label, "Turn mobile cellular data on (requires Shizuku)", Icons.Default.SignalCellularAlt, Color(0xFF81C784), listOf("mobile data", "data", "cellular", "lte", "5g", "internet", "on", "enable", "shizuku")),
                PickerItem(ActionType.MOBILE_DATA_OFF, ActionType.MOBILE_DATA_OFF.label, "Turn mobile cellular data off (requires Shizuku)", Icons.Default.SignalCellularOff, Color(0xFFA5D6A7), listOf("mobile data", "data", "cellular", "lte", "5g", "internet", "off", "disable", "shizuku")),
                PickerItem(
                    value = ActionType.MOBILE_DATA_TOGGLE,
                    title = ActionType.MOBILE_DATA_TOGGLE.label,
                    subtitle = context.getString(ActionType.MOBILE_DATA_TOGGLE.descriptionRes),
                    icon = Icons.Default.SignalCellularAlt,
                    iconTint = Color(0xFFA5D6A7),
                    keywords = listOf("mobile data", "toggle", "switch", "flip", "değiştir"),
                ),
                PickerItem(ActionType.AIRPLANE_MODE_ON, ActionType.AIRPLANE_MODE_ON.label, "Turn Airplane mode on (requires Shizuku)", Icons.Default.AirplanemodeActive, Color(0xFFFFB74D), listOf("airplane", "flight", "mode", "connectivity", "offline", "on", "enable", "shizuku")),
                PickerItem(ActionType.AIRPLANE_MODE_OFF, ActionType.AIRPLANE_MODE_OFF.label, "Turn Airplane mode off (requires Shizuku)", Icons.Default.AirplanemodeInactive, Color(0xFFFFCC80), listOf("airplane", "flight", "mode", "connectivity", "online", "off", "disable", "shizuku")),
                PickerItem(
                    value = ActionType.AIRPLANE_MODE_TOGGLE,
                    title = ActionType.AIRPLANE_MODE_TOGGLE.label,
                    subtitle = context.getString(ActionType.AIRPLANE_MODE_TOGGLE.descriptionRes),
                    icon = Icons.Default.AirplanemodeActive,
                    iconTint = Color(0xFFFFCC80),
                    keywords = listOf("airplane mode", "toggle", "switch", "flip", "değiştir"),
                ),
                PickerItem(ActionType.LOCATION_ON, ActionType.LOCATION_ON.label, "Turn Location / GPS services on (requires Shizuku)", Icons.Default.LocationOn, Color(0xFF81C784), listOf("location", "gps", "position", "geo", "on", "enable", "shizuku")),
                PickerItem(ActionType.LOCATION_OFF, ActionType.LOCATION_OFF.label, "Turn Location / GPS services off (requires Shizuku)", Icons.Default.LocationOff, Color(0xFFE57373), listOf("location", "gps", "position", "geo", "off", "disable", "shizuku")),
                PickerItem(
                    value = ActionType.LOCATION_TOGGLE,
                    title = ActionType.LOCATION_TOGGLE.label,
                    subtitle = context.getString(ActionType.LOCATION_TOGGLE.descriptionRes),
                    icon = Icons.Default.LocationOn,
                    iconTint = Color(0xFFE57373),
                    keywords = listOf("location", "toggle", "switch", "flip", "değiştir"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = ActionCategory.NFC.name,
            label = ActionCategory.NFC.label,
            icon = Icons.Default.Nfc,
            iconTint = Color(0xFFB39DDB),
            items = listOf(
                PickerItem(
                    value = ActionType.NFC_ON,
                    title = ActionType.NFC_ON.label,
                    subtitle = context.getString(ActionType.NFC_ON.descriptionRes),
                    icon = Icons.Default.Nfc,
                    iconTint = Color(0xFFB39DDB),
                    keywords = listOf("nfc", "contactless", "beam", "tag", "nfc on", "enable"),
                ),
                PickerItem(
                    value = ActionType.NFC_OFF,
                    title = ActionType.NFC_OFF.label,
                    subtitle = context.getString(ActionType.NFC_OFF.descriptionRes),
                    icon = Icons.Default.Nfc,
                    iconTint = Color(0xFF9575CD),
                    keywords = listOf("nfc", "contactless", "beam", "tag", "nfc off", "disable"),
                ),
                PickerItem(
                    value = ActionType.NFC_TOGGLE,
                    title = ActionType.NFC_TOGGLE.label,
                    subtitle = context.getString(ActionType.NFC_TOGGLE.descriptionRes),
                    icon = Icons.Default.Nfc,
                    iconTint = Color(0xFF9575CD),
                    keywords = listOf("nfc", "toggle", "switch", "flip", "değiştir"),
                ),
            ),
        ),
    )

internal fun conditionPickerGroups(context: Context): List<PickerCategoryGroup<ConditionType>> =
    listOf(
        PickerCategoryGroup(
            id = "TIME",
            label = context.getString(R.string.picker_group_time_schedule),
            icon = Icons.Default.Schedule,
            iconTint = Color(0xFF64B5F6),
            items = listOf(
                PickerItem(
                    value = ConditionType.TIME_BETWEEN,
                    title = ConditionType.TIME_BETWEEN.label,
                    subtitle = context.getString(ConditionType.TIME_BETWEEN.descriptionRes),
                    icon = Icons.Default.Schedule,
                    iconTint = Color(0xFF64B5F6),
                    keywords = listOf("time", "hour", "minute", "between", "window", "night", "overnight", "clock", "saat"),
                ),
                PickerItem(
                    value = ConditionType.DAYS_OF_WEEK,
                    title = ConditionType.DAYS_OF_WEEK.label,
                    subtitle = context.getString(ConditionType.DAYS_OF_WEEK.descriptionRes),
                    icon = Icons.Default.Tune,
                    iconTint = Color(0xFF81C784),
                    keywords = listOf("day", "days", "week", "weekdays", "weekends", "monday", "sunday", "schedule", "gün"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = "POWER",
            label = context.getString(R.string.picker_group_power_battery),
            icon = Icons.Default.Bolt,
            iconTint = Color(0xFFFFD54F),
            items = listOf(
                PickerItem(ConditionType.BATTERY_SAVER_ON, ConditionType.BATTERY_SAVER_ON.label,
                    context.getString(ConditionType.BATTERY_SAVER_ON.descriptionRes), Icons.Default.BatterySaver,
                    keywords = listOf("power", "saving", "low", "power", "on")),
                PickerItem(ConditionType.BATTERY_SAVER_OFF, ConditionType.BATTERY_SAVER_OFF.label,
                    context.getString(ConditionType.BATTERY_SAVER_OFF.descriptionRes), Icons.Default.BatteryFull,
                    keywords = listOf("power", "saving", "low", "power", "off")),
                PickerItem(
                    value = ConditionType.BATTERY_BELOW,
                    title = ConditionType.BATTERY_BELOW.label,
                    subtitle = context.getString(ConditionType.BATTERY_BELOW.descriptionRes),
                    icon = Icons.Default.BatteryAlert,
                    iconTint = Color(0xFFE57373),
                    keywords = listOf("battery", "level", "percentage", "low", "below", "pil"),
                ),
                PickerItem(
                    value = ConditionType.BATTERY_ABOVE,
                    title = ConditionType.BATTERY_ABOVE.label,
                    subtitle = context.getString(ConditionType.BATTERY_ABOVE.descriptionRes),
                    icon = Icons.Default.BatteryFull,
                    iconTint = Color(0xFF81C784),
                    keywords = listOf("battery", "level", "percentage", "high", "above", "pil"),
                ),
                PickerItem(
                    value = ConditionType.CHARGER_CONNECTED,
                    title = ConditionType.CHARGER_CONNECTED.label,
                    subtitle = context.getString(ConditionType.CHARGER_CONNECTED.descriptionRes),
                    icon = Icons.Default.BatteryChargingFull,
                    iconTint = Color(0xFFFFD54F),
                    keywords = listOf("charger", "plugged", "charging", "power", "connected", "şarj"),
                ),
                PickerItem(
                    value = ConditionType.CHARGER_DISCONNECTED,
                    title = ConditionType.CHARGER_DISCONNECTED.label,
                    subtitle = context.getString(ConditionType.CHARGER_DISCONNECTED.descriptionRes),
                    icon = Icons.Default.PowerOff,
                    iconTint = Color(0xFFFFB74D),
                    keywords = listOf("charger", "unplugged", "discharging", "battery", "disconnected", "şarj"),
                ),
                PickerItem(
                    value = ConditionType.CHARGER_TYPE,
                    title = context.getString(ConditionType.CHARGER_TYPE.labelRes),
                    subtitle = context.getString(ConditionType.CHARGER_TYPE.descriptionRes),
                    icon = Icons.Default.Power,
                    iconTint = Color(0xFFFFB74D),
                    keywords = listOf("charger", "charging", "usb", "ac", "wireless", "şarj"),
                ),
                PickerItem(
                    value = ConditionType.BATTERY_TEMPERATURE_ABOVE,
                    title = context.getString(ConditionType.BATTERY_TEMPERATURE_ABOVE.labelRes),
                    subtitle = context.getString(ConditionType.BATTERY_TEMPERATURE_ABOVE.descriptionRes),
                    icon = Icons.Default.Thermostat,
                    iconTint = Color(0xFFFF8A65),
                    keywords = listOf("battery", "temperature", "hot", "heat", "sıcaklık", "pil"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = "DISPLAY",
            label = context.getString(R.string.picker_group_display),
            icon = Icons.Default.ScreenRotation,
            iconTint = Color(0xFF4DD0E1),
            items = listOf(
                PickerItem(ConditionType.DARK_THEME_ON, ConditionType.DARK_THEME_ON.label,
                    context.getString(ConditionType.DARK_THEME_ON.descriptionRes), Icons.Default.DarkMode,
                    keywords = listOf("dark", "mode", "light", "theme", "on")),
                PickerItem(ConditionType.DARK_THEME_OFF, ConditionType.DARK_THEME_OFF.label,
                    context.getString(ConditionType.DARK_THEME_OFF.descriptionRes), Icons.Default.LightMode,
                    keywords = listOf("dark", "mode", "light", "theme", "off")),
                PickerItem(ConditionType.AUTO_ROTATE_ON, ConditionType.AUTO_ROTATE_ON.label,
                    context.getString(ConditionType.AUTO_ROTATE_ON.descriptionRes), Icons.Default.ScreenRotation,
                    keywords = listOf("rotation", "portrait", "on")),
                PickerItem(ConditionType.AUTO_ROTATE_OFF, ConditionType.AUTO_ROTATE_OFF.label,
                    context.getString(ConditionType.AUTO_ROTATE_OFF.descriptionRes), Icons.Default.ScreenLockRotation,
                    keywords = listOf("rotation", "portrait", "off")),
                PickerItem(ConditionType.AUTO_BRIGHTNESS_ON, ConditionType.AUTO_BRIGHTNESS_ON.label,
                    context.getString(ConditionType.AUTO_BRIGHTNESS_ON.descriptionRes), Icons.Default.BrightnessAuto,
                    keywords = listOf("adaptive", "brightness", "on")),
                PickerItem(ConditionType.AUTO_BRIGHTNESS_OFF, ConditionType.AUTO_BRIGHTNESS_OFF.label,
                    context.getString(ConditionType.AUTO_BRIGHTNESS_OFF.descriptionRes), Icons.Default.BrightnessMedium,
                    keywords = listOf("adaptive", "brightness", "off")),
                PickerItem(ConditionType.TORCH_ON, ConditionType.TORCH_ON.label,
                    context.getString(ConditionType.TORCH_ON.descriptionRes), Icons.Default.FlashlightOn,
                    keywords = listOf("torch", "flash", "on")),
                PickerItem(ConditionType.TORCH_OFF, ConditionType.TORCH_OFF.label,
                    context.getString(ConditionType.TORCH_OFF.descriptionRes), Icons.Default.FlashlightOff,
                    keywords = listOf("torch", "flash", "off")),
                PickerItem(ConditionType.SCREEN_BRIGHTNESS, ConditionType.SCREEN_BRIGHTNESS.label,
                    context.getString(ConditionType.SCREEN_BRIGHTNESS.descriptionRes), Icons.Default.Brightness6,
                    keywords = listOf("screen", "brightness")),
                PickerItem(ConditionType.SCREEN_TIMEOUT, ConditionType.SCREEN_TIMEOUT.label,
                    context.getString(ConditionType.SCREEN_TIMEOUT.descriptionRes), Icons.Default.Timer,
                    keywords = listOf("screen", "timeout", "sleep")),
                PickerItem(ConditionType.DEVICE_UNLOCKED, ConditionType.DEVICE_UNLOCKED.label,
                    context.getString(ConditionType.DEVICE_UNLOCKED.descriptionRes), Icons.Default.LockOpen,
                    Color(0xFF81C9DE), listOf("device unlocked")),
                PickerItem(ConditionType.DEVICE_LOCKED, ConditionType.DEVICE_LOCKED.label,
                    context.getString(ConditionType.DEVICE_LOCKED.descriptionRes), Icons.Default.Lock,
                    Color(0xFF81C9DE), listOf("device locked")),
                PickerItem(ConditionType.LIGHT_BELOW, ConditionType.LIGHT_BELOW.label,
                    context.getString(ConditionType.LIGHT_BELOW.descriptionRes), Icons.Default.BrightnessLow,
                    Color(0xFF81C9DE), listOf("light below")),
                PickerItem(ConditionType.LIGHT_ABOVE, ConditionType.LIGHT_ABOVE.label,
                    context.getString(ConditionType.LIGHT_ABOVE.descriptionRes), Icons.Default.BrightnessHigh,
                    Color(0xFF81C9DE), listOf("light above")),
                PickerItem(ConditionType.FACE_UP, ConditionType.FACE_UP.label,
                    context.getString(ConditionType.FACE_UP.descriptionRes), Icons.Default.ScreenRotation,
                    Color(0xFF81C9DE), listOf("face up")),
                PickerItem(ConditionType.FACE_DOWN, ConditionType.FACE_DOWN.label,
                    context.getString(ConditionType.FACE_DOWN.descriptionRes), Icons.Default.FlipToBack,
                    Color(0xFF81C9DE), listOf("face down")),
                PickerItem(
                    value = ConditionType.SCREEN_ON,
                    title = ConditionType.SCREEN_ON.label,
                    subtitle = context.getString(ConditionType.SCREEN_ON.descriptionRes),
                    icon = Icons.Default.StayCurrentPortrait,
                    iconTint = Color(0xFF4DD0E1),
                    keywords = listOf("screen", "display", "on", "awake", "unlocked", "ekran"),
                ),
                PickerItem(
                    value = ConditionType.SCREEN_OFF,
                    title = ConditionType.SCREEN_OFF.label,
                    subtitle = context.getString(ConditionType.SCREEN_OFF.descriptionRes),
                    icon = Icons.Default.StayCurrentLandscape,
                    iconTint = Color(0xFF80DEEA),
                    keywords = listOf("screen", "display", "off", "locked", "sleep", "ekran"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = "NETWORK",
            label = context.getString(R.string.picker_group_network),
            icon = Icons.Default.Wifi,
            iconTint = Color(0xFF81D4FA),
            items = listOf(
                PickerItem(ConditionType.HOTSPOT_ON, ConditionType.HOTSPOT_ON.label,
                    context.getString(ConditionType.HOTSPOT_ON.descriptionRes), Icons.Default.WifiTethering,
                    keywords = listOf("hotspot", "tethering", "on")),
                PickerItem(ConditionType.HOTSPOT_OFF, ConditionType.HOTSPOT_OFF.label,
                    context.getString(ConditionType.HOTSPOT_OFF.descriptionRes), Icons.Default.WifiTetheringOff,
                    keywords = listOf("hotspot", "tethering", "off")),
                PickerItem(ConditionType.NFC_ON, ConditionType.NFC_ON.label,
                    context.getString(ConditionType.NFC_ON.descriptionRes), Icons.Default.Nfc,
                    keywords = listOf("nfc", "on")),
                PickerItem(ConditionType.NFC_OFF, ConditionType.NFC_OFF.label,
                    context.getString(ConditionType.NFC_OFF.descriptionRes), Icons.Default.Contactless,
                    keywords = listOf("nfc", "off")),
                PickerItem(ConditionType.WIFI_DISABLED, ConditionType.WIFI_DISABLED.label,
                    context.getString(ConditionType.WIFI_DISABLED.descriptionRes), Icons.Default.SignalWifiOff,
                    Color(0xFF81C9DE), listOf("wifi disabled")),
                PickerItem(ConditionType.AIRPLANE_MODE_OFF, ConditionType.AIRPLANE_MODE_OFF.label,
                    context.getString(ConditionType.AIRPLANE_MODE_OFF.descriptionRes), Icons.Default.AirplanemodeInactive,
                    Color(0xFF81C9DE), listOf("airplane mode off")),
                PickerItem(ConditionType.LOCATION_OFF, ConditionType.LOCATION_OFF.label,
                    context.getString(ConditionType.LOCATION_OFF.descriptionRes), Icons.Default.LocationOff,
                    Color(0xFF81C9DE), listOf("location off")),
                PickerItem(ConditionType.MOBILE_DATA_OFF, ConditionType.MOBILE_DATA_OFF.label,
                    context.getString(ConditionType.MOBILE_DATA_OFF.descriptionRes), Icons.Default.SignalCellularOff,
                    Color(0xFF81C9DE), listOf("mobile data off")),
                PickerItem(
                    value = ConditionType.WIFI_CONNECTED,
                    title = ConditionType.WIFI_CONNECTED.label,
                    subtitle = context.getString(ConditionType.WIFI_CONNECTED.descriptionRes),
                    icon = Icons.Default.Wifi,
                    iconTint = Color(0xFF4FC3F7),
                    keywords = listOf("wifi", "wi-fi", "ssid", "wireless", "connected", "network", "wlan"),
                ),
                PickerItem(
                    value = ConditionType.WIFI_DISCONNECTED,
                    title = ConditionType.WIFI_DISCONNECTED.label,
                    subtitle = context.getString(ConditionType.WIFI_DISCONNECTED.descriptionRes),
                    icon = Icons.Default.WifiOff,
                    iconTint = Color(0xFF81D4FA),
                    keywords = listOf("wifi", "wi-fi", "ssid", "disconnected", "network", "wlan"),
                ),
                PickerItem(
                    value = ConditionType.MOBILE_DATA_ON,
                    title = context.getString(ConditionType.MOBILE_DATA_ON.labelRes),
                    subtitle = context.getString(ConditionType.MOBILE_DATA_ON.descriptionRes),
                    icon = Icons.Default.SignalCellularAlt,
                    iconTint = Color(0xFF81C784),
                    keywords = listOf("mobile", "data", "cellular", "internet", "mobil", "veri"),
                ),
                PickerItem(
                    value = ConditionType.WIFI_ENABLED,
                    title = context.getString(ConditionType.WIFI_ENABLED.labelRes),
                    subtitle = context.getString(ConditionType.WIFI_ENABLED.descriptionRes),
                    icon = Icons.Default.SignalWifi4Bar,
                    iconTint = Color(0xFF4FC3F7),
                    keywords = listOf("wifi", "wi-fi", "radio", "enabled", "on"),
                ),
                PickerItem(
                    value = ConditionType.LOCATION_ON,
                    title = context.getString(ConditionType.LOCATION_ON.labelRes),
                    subtitle = context.getString(ConditionType.LOCATION_ON.descriptionRes),
                    icon = Icons.Default.LocationOn,
                    iconTint = Color(0xFFE57373),
                    keywords = listOf("location", "gps", "konum"),
                ),
                PickerItem(
                    value = ConditionType.AIRPLANE_MODE_ON,
                    title = context.getString(ConditionType.AIRPLANE_MODE_ON.labelRes),
                    subtitle = context.getString(ConditionType.AIRPLANE_MODE_ON.descriptionRes),
                    icon = Icons.Default.AirplanemodeActive,
                    iconTint = Color(0xFF90CAF9),
                    keywords = listOf("airplane", "flight", "aeroplane", "radio", "uçak"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = "APP",
            label = TriggerCategory.APP.label,
            icon = Icons.Default.Apps,
            iconTint = Color(0xFF8AB4F8),
            items = listOf(
                PickerItem(ConditionType.APP_NOT_IN_FOREGROUND, ConditionType.APP_NOT_IN_FOREGROUND.label,
                    context.getString(ConditionType.APP_NOT_IN_FOREGROUND.descriptionRes), Icons.Default.AppBlocking,
                    Color(0xFF81C9DE), listOf("app not in foreground")),
                PickerItem(
                    value = ConditionType.APP_IN_FOREGROUND,
                    title = context.getString(ConditionType.APP_IN_FOREGROUND.labelRes),
                    subtitle = context.getString(ConditionType.APP_IN_FOREGROUND.descriptionRes),
                    icon = Icons.Default.Apps,
                    iconTint = Color(0xFF4DB6AC),
                    keywords = listOf("app", "foreground", "uygulama", "ön plan"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = "BLUETOOTH",
            label = TriggerCategory.BLUETOOTH.label,
            icon = Icons.Default.Bluetooth,
            iconTint = Color(0xFF4DB6AC),
            items = listOf(
                PickerItem(ConditionType.BLUETOOTH_ON, ConditionType.BLUETOOTH_ON.label,
                    context.getString(ConditionType.BLUETOOTH_ON.descriptionRes), Icons.Default.Bluetooth,
                    keywords = listOf("bluetooth", "bt", "radio", "on")),
                PickerItem(ConditionType.BLUETOOTH_OFF, ConditionType.BLUETOOTH_OFF.label,
                    context.getString(ConditionType.BLUETOOTH_OFF.descriptionRes), Icons.Default.BluetoothDisabled,
                    keywords = listOf("bluetooth", "bt", "radio", "off")),
                PickerItem(ConditionType.BLUETOOTH_DEVICE_DISCONNECTED, ConditionType.BLUETOOTH_DEVICE_DISCONNECTED.label,
                    context.getString(ConditionType.BLUETOOTH_DEVICE_DISCONNECTED.descriptionRes), Icons.Default.BluetoothDisabled,
                    Color(0xFF81C9DE), listOf("bluetooth device disconnected")),
                PickerItem(
                    value = ConditionType.BLUETOOTH_DEVICE_CONNECTED,
                    title = context.getString(ConditionType.BLUETOOTH_DEVICE_CONNECTED.labelRes),
                    subtitle = context.getString(ConditionType.BLUETOOTH_DEVICE_CONNECTED.descriptionRes),
                    icon = Icons.Default.Bluetooth,
                    iconTint = Color(0xFF80CBC4),
                    keywords = listOf("bluetooth", "device", "paired", "connected", "bt"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = "SOUND",
            label = TriggerCategory.SOUND.label,
            icon = Icons.Default.NotificationsActive,
            iconTint = Color(0xFFFFB74D),
            items = listOf(
                PickerItem(ConditionType.NOTIFICATION_VOLUME, ConditionType.NOTIFICATION_VOLUME.label,
                    context.getString(ConditionType.NOTIFICATION_VOLUME.descriptionRes), Icons.Default.NotificationsActive,
                    keywords = listOf("notification", "volume")),
                PickerItem(ConditionType.ALARM_VOLUME, ConditionType.ALARM_VOLUME.label,
                    context.getString(ConditionType.ALARM_VOLUME.descriptionRes), Icons.Default.Alarm,
                    keywords = listOf("alarm", "volume")),
                PickerItem(ConditionType.DND_OFF, ConditionType.DND_OFF.label,
                    context.getString(ConditionType.DND_OFF.descriptionRes), Icons.Default.DoNotDisturbOff,
                    Color(0xFF81C9DE), listOf("dnd off")),
                PickerItem(
                    value = ConditionType.RINGER_MODE,
                    title = context.getString(ConditionType.RINGER_MODE.labelRes),
                    subtitle = context.getString(ConditionType.RINGER_MODE.descriptionRes),
                    icon = Icons.Default.Notifications,
                    iconTint = Color(0xFFFFB74D),
                    keywords = listOf("ringer", "ring", "vibrate", "silent", "sound", "profile", "zil", "sessiz"),
                ),
                PickerItem(
                    value = ConditionType.DND_ON,
                    title = context.getString(ConditionType.DND_ON.labelRes),
                    subtitle = context.getString(ConditionType.DND_ON.descriptionRes),
                    icon = Icons.Default.DoNotDisturb,
                    iconTint = Color(0xFFE57373),
                    keywords = listOf("dnd", "do not disturb", "silence", "focus", "rahatsız"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = "AUDIO",
            label = TriggerCategory.AUDIO.label,
            icon = Icons.Default.Headphones,
            iconTint = Color(0xFFBA68C8),
            items = listOf(
                PickerItem(ConditionType.MEDIA_VOLUME, ConditionType.MEDIA_VOLUME.label,
                    context.getString(ConditionType.MEDIA_VOLUME.descriptionRes), Icons.Default.VolumeUp,
                    keywords = listOf("media", "volume")),
                PickerItem(ConditionType.HEADSET_DISCONNECTED, ConditionType.HEADSET_DISCONNECTED.label,
                    context.getString(ConditionType.HEADSET_DISCONNECTED.descriptionRes), Icons.Default.HeadsetOff,
                    Color(0xFF81C9DE), listOf("headset disconnected")),
                PickerItem(
                    value = ConditionType.HEADSET_CONNECTED,
                    title = context.getString(ConditionType.HEADSET_CONNECTED.labelRes),
                    subtitle = context.getString(ConditionType.HEADSET_CONNECTED.descriptionRes),
                    icon = Icons.Default.Headset,
                    iconTint = Color(0xFFBA68C8),
                    keywords = listOf("headset", "headphones", "earphones", "usb", "wired", "audio", "kulaklık"),
                ),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.PHONE.name, label = TriggerCategory.PHONE.label,
            icon = Icons.Default.Phone, iconTint = Color(0xFF81C9DE),
            items = listOf(
                PickerItem(ConditionType.CALL_RINGING, ConditionType.CALL_RINGING.label,
                    context.getString(ConditionType.CALL_RINGING.descriptionRes), Icons.Default.PhoneInTalk,
                    Color(0xFF81C9DE), listOf("call ringing")),
                PickerItem(ConditionType.CALL_ACTIVE, ConditionType.CALL_ACTIVE.label,
                    context.getString(ConditionType.CALL_ACTIVE.descriptionRes), Icons.Default.Call,
                    Color(0xFF81C9DE), listOf("call active")),
                PickerItem(ConditionType.CALL_IDLE, ConditionType.CALL_IDLE.label,
                    context.getString(ConditionType.CALL_IDLE.descriptionRes), Icons.Default.CallEnd,
                    Color(0xFF81C9DE), listOf("call idle")),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.MEDIA.name, label = TriggerCategory.MEDIA.label,
            icon = Icons.Default.PlayCircle, iconTint = Color(0xFF81C9DE),
            items = listOf(
                PickerItem(ConditionType.MEDIA_PLAYING, ConditionType.MEDIA_PLAYING.label,
                    context.getString(ConditionType.MEDIA_PLAYING.descriptionRes), Icons.Default.PlayCircle,
                    Color(0xFF81C9DE), listOf("media playing")),
                PickerItem(ConditionType.MEDIA_PAUSED, ConditionType.MEDIA_PAUSED.label,
                    context.getString(ConditionType.MEDIA_PAUSED.descriptionRes), Icons.Default.PauseCircle,
                    Color(0xFF81C9DE), listOf("media paused")),
            ),
        ),
        PickerCategoryGroup(
            id = TriggerCategory.LOCATION.name, label = TriggerCategory.LOCATION.label,
            icon = Icons.Default.Place, iconTint = Color(0xFF81C9DE),
            items = listOf(
                PickerItem(ConditionType.INSIDE_AREA, ConditionType.INSIDE_AREA.label,
                    context.getString(ConditionType.INSIDE_AREA.descriptionRes), Icons.Default.LocationOn,
                    Color(0xFF81C9DE), listOf("inside area")),
                PickerItem(ConditionType.OUTSIDE_AREA, ConditionType.OUTSIDE_AREA.label,
                    context.getString(ConditionType.OUTSIDE_AREA.descriptionRes), Icons.Default.LocationOff,
                    Color(0xFF81C9DE), listOf("outside area")),
            ),
        ),
        PickerCategoryGroup(
            id = "VARIABLES",
            label = context.getString(R.string.picker_group_variables),
            icon = Icons.Default.Tune,
            iconTint = Color(0xFFCE93D8),
            items = listOf(
                PickerItem(
                    value = ConditionType.VARIABLE_EQUALS,
                    title = context.getString(ConditionType.VARIABLE_EQUALS.labelRes),
                    subtitle = context.getString(ConditionType.VARIABLE_EQUALS.descriptionRes),
                    icon = Icons.Default.Tune,
                    iconTint = Color(0xFFBA68C8),
                    keywords = listOf("variable", "state", "flag", "değişken"),
                ),
            ),
        ),
    )

/** Full-screen modal picker for triggers, grouped by category with search and icons. */
@Composable
fun TriggerPicker(
    selected: TriggerEvent?,
    select: (TriggerEvent) -> Unit,
    freeSlots: Int,
    selectEither: (TriggerEvent, TriggerEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val groups = remember(context) {
        val all = triggerPickerGroups(context)
        // Needs a gyroscope as well as an accelerometer, which not every phone has.
        if (com.flowpilot.app.engine.DoubleTapTracker.isAvailable(context)) all else all.map { group ->
            group.copy(items = group.items.filter { it.value != TriggerEvent.BACK_DOUBLE_TAP })
        }
    }

    ModernChoiceDialog(
        title = stringResource(R.string.choose_trigger),
        searchPlaceholder = stringResource(R.string.search_triggers_hint),
        groups = groups,
        isSelected = { it == selected },
        onSelect = { select(it) },
        either = EitherChoice(enabled = freeSlots >= 2, onSelect = selectEither),
        onDismiss = onDismiss,
    )
}

/** Full-screen modal picker for actions, excluding actions already configured on this rule. */
@Composable
fun ActionPicker(
    selected: ActionType?,
    unavailable: Set<ActionType>,
    select: (ActionType) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val allGroups = remember(context) { actionPickerGroups(context) }

    val repository = remember(context) { AutomationRepository(context.applicationContext) }
    val termux by repository.termuxPreferences.collectAsState(TermuxPreferences())
    val termuxHint = stringResource(R.string.termux_enable_in_settings)

    val availableGroups = remember(allGroups, unavailable, selected, termux.enabled) {
        // Timeout durations need no setup, so allowing one allows them all.
        val anyTimeout = ActionType.entries.any { it.name.startsWith("SCREEN_TIMEOUT_") && it !in unavailable }
        val hasCamera = context.hasCameraHardware()
        allGroups.mapNotNull { group ->
            val filteredItems = group.items.filter { item ->
                if (item.value == ActionType.RUN_TERMUX_COMMAND) return@filter termux.enabled
                if (item.value == ActionType.TAKE_PHOTO && !hasCamera && item.value != selected) return@filter false
                item.value == selected || item.value !in unavailable ||
                    (anyTimeout && item.value.name.startsWith("SCREEN_TIMEOUT_"))
            }
            if (filteredItems.isNotEmpty()) group.copy(items = filteredItems) else null
        }
    }

    ModernChoiceDialog(
        title = stringResource(R.string.choose_action),
        searchPlaceholder = stringResource(R.string.search_actions_hint),
        groups = availableGroups,
        searchNotice = { query -> termuxHint.takeIf { !termux.enabled && query.contains("termux", ignoreCase = true) } },
        isSelected = { it == selected },
        onSelect = select,
        onDismiss = onDismiss,
    )
}

private val actionAccents = mutableMapOf<ActionType, Color>()

/** Icon colour of an action, the same as in its picker. */
@Composable
fun actionAccent(action: ActionType): Color {
    val context = LocalContext.current
    val fallback = MaterialTheme.colorScheme.onSurfaceVariant
    return remember(action, fallback) {
        if (actionAccents.isEmpty()) actionPickerGroups(context).forEach { group ->
            group.items.forEach { item -> (item.iconTint ?: group.iconTint)?.let { actionAccents[item.value] = it } }
        }
        actionAccents[action] ?: fallback
    }
}

private val conditionLooks = mutableMapOf<ConditionType, Pair<ImageVector, Color?>>()

/** Icon and colour of a condition, the same as in its picker. */
@Composable
internal fun conditionLook(type: ConditionType): Pair<ImageVector, Color> {
    val context = LocalContext.current
    val fallback = MaterialTheme.colorScheme.onSurfaceVariant
    return remember(type, fallback) {
        if (conditionLooks.isEmpty()) conditionPickerGroups(context).forEach { group ->
            group.items.forEach { item -> conditionLooks[item.value] = item.icon to (item.iconTint ?: group.iconTint) }
        }
        val look = conditionLooks[type]
        (look?.first ?: Icons.Default.Tune) to (look?.second ?: fallback)
    }
}

/** Full-screen modal picker for conditions, grouped by category with search and icons. */
@Composable
fun ConditionPicker(
    excluded: Set<ConditionType> = emptySet(),
    onAdd: (RuleCondition) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val groups = remember(context) { conditionPickerGroups(context) }

    ModernChoiceDialog(
        title = stringResource(R.string.choose_condition),
        searchPlaceholder = stringResource(R.string.search_conditions_hint),
        groups = groups.mapNotNull { group ->
            val available = group.items.filterNot { it.value in excluded }
            if (available.isEmpty()) null else group.copy(items = available)
        },
        isSelected = { false },
        onSelect = { type ->
            onAdd(RuleCondition(type = type))
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

/** The "both directions" chip of a trigger pair; disabled when the rule has no room for two more. */
class EitherChoice<T>(val enabled: Boolean, val onSelect: (T, T) -> Unit)

/** Full-screen modal picker with search, category grouping, colored icons, and rich cards. */
@Composable
fun <T> ModernChoiceDialog(
    title: String,
    searchPlaceholder: String,
    groups: List<PickerCategoryGroup<T>>,
    isSelected: (T) -> Boolean,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    either: EitherChoice<T>? = null,
    searchNotice: ((String) -> String?)? = null,
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }

    val filteredGroups = remember(groups, searchQuery, context) { pickerResults(context, groups, searchQuery) }
    // Only rows the user opened or closed; the rest open when they hold the current value.
    val expandedOverrides = remember { mutableStateMapOf<String, Boolean>() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogSystemBarIcons()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                TopAppBar(
                    title = {
                        Text(
                            title,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        val closeDesc = stringResource(R.string.content_desc_close)
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.semantics { contentDescription = closeDesc },
                        ) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.content_desc_close))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(16.dp),
                    placeholder = {
                        Text(
                            searchPlaceholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = stringResource(R.string.content_desc_search),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            val clearDesc = stringResource(R.string.content_desc_clear_search)
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.semantics { contentDescription = clearDesc },
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    ),
                )

                Spacer(Modifier.height(8.dp))

                searchNotice?.invoke(searchQuery)?.let { notice ->
                    Text(notice, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
                }
                if (filteredGroups.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Default.SearchOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            Text(
                                stringResource(R.string.no_matches_found),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                stringResource(R.string.no_matches_found_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    // Open at the selected row; the row (or header) above it stays visible.
                    val initialScrollIndex = remember {
                        var header = 0
                        for (group in filteredGroups) {
                            val row = group.rows.indexOfFirst { row -> row.items.any { isSelected(it.value) } }
                            if (row >= 0) return@remember header + row
                            header += group.rows.size + 2 // header + rows + spacer
                        }
                        0
                    }
                    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialScrollIndex)

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .selectableGroup(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        filteredGroups.forEach { result ->
                            val group = result.group
                            item(key = "hdr-${group.id}") {
                                CategorySectionHeader(
                                    title = group.displayLabel(context),
                                    count = result.rows.size,
                                    icon = group.icon,
                                    iconTint = group.iconTint ?: MaterialTheme.colorScheme.primary,
                                )
                            }
                            items(
                                items = result.rows,
                                key = { "${group.id}-${it.items.first().value}" },
                            ) { row ->
                                val subject = row.subject
                                if (subject == null) {
                                    val item = row.items[0]
                                    PickerOptionCard(
                                        item = item,
                                        selected = isSelected(item.value),
                                        onClick = { onSelect(item.value) },
                                    )
                                } else {
                                    val holdsSelection = row.items.any { isSelected(it.value) }
                                    val expanded = expandedOverrides[subject.id] ?: holdsSelection
                                    PickerSubjectCard(
                                        subject = subject,
                                        items = row.items,
                                        expanded = expanded,
                                        isSelected = isSelected,
                                        onToggle = { expandedOverrides[subject.id] = !expanded },
                                        onSelect = onSelect,
                                        either = either,
                                    )
                                }
                            }
                            item(key = "spacer-${group.id}") {
                                Spacer(Modifier.height(6.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private val ShizukuHintRegex = Regex("\\s*\\((requires Shizuku|Shizuku gerekir)\\)")

/** Category header row with colored leading icon, name and item count pill. */
@Composable
private fun CategorySectionHeader(
    title: String,
    count: Int,
    icon: ImageVector,
    iconTint: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 4.dp, start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = title.uppercase(java.util.Locale.getDefault()),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
    }
}

/** One row for every variant of a subject; tapping it shows the variants as a segmented control. */
@Composable
private fun <T> PickerSubjectCard(
    subject: PickerSubject,
    items: List<PickerItem<T>>,
    expanded: Boolean,
    isSelected: (T) -> Boolean,
    onToggle: () -> Unit,
    onSelect: (T) -> Unit,
    either: EitherChoice<T>?,
) {
    val context = LocalContext.current
    val selectedItem = items.firstOrNull { isSelected(it.value) }
    val selected = selectedItem != null
    val icon = items.first().icon
    val tint = items.first().iconTint ?: MaterialTheme.colorScheme.primary
    fun needsShizuku(item: PickerItem<T>) = (item.value as? ActionType)?.requirement == CapabilityRequirement.SHIZUKU
    // One badge on the row when every option needs Shizuku, otherwise on the options that do.
    val allNeedShizuku = items.all { needsShizuku(it) }
    val chevronTurn by animateFloatAsState(if (expanded) 90f else 0f, label = "chevron")

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .semantics {
                    if (expanded) collapse { onToggle(); true } else expand { onToggle(); true }
                }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = if (selected) 0.25f else 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(subject.titleRes),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (allNeedShizuku) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
                        ) {
                            Text(
                                "Shizuku",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = selectedItem?.let { subject.optionLabel(context, it.value as Any) }
                        ?: items.joinToString(" · ") { subject.optionLabel(context, it.value as Any) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(chevronTurn),
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // One control per pair, so "turned on/off" and "connected/disconnected" read apart.
                val eitherLabel = stringResource(R.string.pick_opt_either)
                subject.segments.forEach { segment ->
                    val members = segment.variants.mapNotNull { variant -> items.firstOrNull { it.value == variant.value } }
                    if (members.isEmpty()) return@forEach
                    val cells = members.map { item ->
                        val label = subject.optionLabel(context, item.value as Any)
                        OptionCell(
                            label = if (!allNeedShizuku && needsShizuku(item)) "$label · Shizuku" else label,
                            selected = isSelected(item.value),
                            onClick = { onSelect(item.value) },
                        )
                    }
                    val pairCell = if (segment.either && either != null && members.size == 2) {
                        OptionCell(eitherLabel, enabled = either.enabled, action = true) {
                            either.onSelect(members[0].value, members[1].value)
                        }
                    } else {
                        null
                    }
                    OptionSegments(cells + listOfNotNull(pairCell))
                }
            }
        }
    }
}

/** Compact rounded card representing one picker option with leading icon, title, subtitle, check. */
@Composable
private fun <T> PickerOptionCard(
    item: PickerItem<T>,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val itemTitle = item.displayTitle(context)
    val needsShizuku = (item.value as? ActionType)?.requirement == CapabilityRequirement.SHIZUKU
    val itemSubtitle = item.displaySubtitle(context).let {
        // The requirement is shown as a badge instead of repeating it in every description.
        if (needsShizuku) it.replace(ShizukuHintRegex, "") else it
    }
    // No per-card animation: the picker closes on selection and dozens of animated cards made scrolling stutter.
    val containerColor = if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerLow
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    }
    val borderStroke = BorderStroke(1.dp, borderColor)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton,
            ),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = borderStroke,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val iconBg = (item.iconTint ?: MaterialTheme.colorScheme.primary).copy(alpha = if (selected) 0.25f else 0.15f)
            val iconColor = item.iconTint ?: MaterialTheme.colorScheme.primary

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp),
                )
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = itemTitle,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (needsShizuku) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
                        ) {
                            Text(
                                "Shizuku",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = itemSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (selected) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun SelectionRow(title: String, sub: String, click: () -> Unit) {
    Card(
        onClick = click,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    sub,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

data class AppDisplayItem(
    val packageName: String,
    val label: String,
    val appInfo: ApplicationInfo,
)

@Composable
fun AppPicker(
    select: (String, String) -> Unit,
    selectedPackage: String? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<AppDisplayItem>?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val installed = pm.getInstalledApplications(0)
            val launchable = installed
                .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                .map { info ->
                    AppDisplayItem(
                        packageName = info.packageName,
                        label = info.loadLabel(pm).toString(),
                        appInfo = info,
                    )
                }
                .sortedBy { it.label.lowercase() }

            withContext(Dispatchers.Main) {
                apps = launchable
                isLoading = false
            }
        }
    }

    val filtered = remember(query, apps) {
        val list = apps ?: emptyList()
        if (query.isBlank()) list
        else list.filter {
            it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(filtered, isLoading) {
        if (!isLoading && !selectedPackage.isNullOrBlank() && query.isBlank()) {
            val targetIndex = filtered.indexOfFirst { it.packageName == selectedPackage }
            if (targetIndex >= 0) {
                listState.scrollToItem(targetIndex)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogSystemBarIcons()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                TopAppBar(
                    title = {
                        Text(
                            stringResource(R.string.choose_app_title),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = { IconButton(onDismiss) { Icon(Icons.Default.Close, stringResource(R.string.content_desc_close)) } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp),
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text(stringResource(R.string.search_apps_placeholder)) },
                    singleLine = true,
                )

                if (isLoading) {
                    Box(
                        modifier = Modifier.fillMaxSize().weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp),
                            )
                            Spacer(Modifier.height(16.dp))
                            Text(
                                stringResource(R.string.loading_applications),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                } else if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize().weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(R.string.no_apps_found),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).padding(horizontal = 20.dp),
                    ) {
                        items(filtered, key = { it.packageName }) { app ->
                            AppRow(app) { select(app.packageName, app.label) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppRow(app: AppDisplayItem, onClick: () -> Unit) {
    val context = LocalContext.current
    var bitmap by remember(app.packageName) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }

    LaunchedEffect(app.packageName) {
        withContext(Dispatchers.IO) {
            try {
                val icon = app.appInfo.loadIcon(context.packageManager)
                val bmp = icon.toBitmap().asImageBitmap()
                withContext(Dispatchers.Main) {
                    bitmap = bmp
                }
            } catch (_: Throwable) {}
        }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (bitmap != null) {
            Image(bitmap = bitmap!!, contentDescription = null, modifier = Modifier.size(36.dp))
        } else {
            Box(
                Modifier.size(36.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Apps,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
