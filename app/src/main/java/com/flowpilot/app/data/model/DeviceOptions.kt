package com.flowpilot.app.data.model

/** Each watchable setting maps to a condition with the same name. */
internal val deviceEvents = setOf(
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
    TriggerEvent.SCREEN_TIMEOUT,
)
internal val levelSettings = setOf("MEDIA_VOLUME", "NOTIFICATION_VOLUME", "ALARM_VOLUME", "SCREEN_BRIGHTNESS")
internal val timeoutSeconds = listOf(15, 30, 60, 300, 600)
internal fun validStateTarget(name: String, target: Int): Boolean = when (name) {
    "SCREEN_TIMEOUT" -> target in timeoutSeconds
    in levelSettings -> target in 0..100
    else -> true
}
