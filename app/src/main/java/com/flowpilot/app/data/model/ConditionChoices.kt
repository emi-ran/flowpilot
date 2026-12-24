package com.flowpilot.app.data.model

/** Two-sided states. When triggers cover both sides, neither check is redundant: it tells them apart. */
private val oppositeConditions: List<Set<ConditionType>> = listOf(
    "BLUETOOTH", "NFC", "BATTERY_SAVER", "DARK_THEME", "AUTO_ROTATE", "AUTO_BRIGHTNESS", "TORCH", "HOTSPOT",
    "AIRPLANE_MODE", "MOBILE_DATA", "LOCATION", "DND", "SCREEN",
).map { setOf(ConditionType.valueOf("${it}_ON"), ConditionType.valueOf("${it}_OFF")) } + listOf(
    setOf(ConditionType.WIFI_ENABLED, ConditionType.WIFI_DISABLED),
    setOf(ConditionType.WIFI_CONNECTED, ConditionType.WIFI_DISCONNECTED),
    setOf(ConditionType.BLUETOOTH_DEVICE_CONNECTED, ConditionType.BLUETOOTH_DEVICE_DISCONNECTED),
    setOf(ConditionType.CHARGER_CONNECTED, ConditionType.CHARGER_DISCONNECTED),
    setOf(ConditionType.HEADSET_CONNECTED, ConditionType.HEADSET_DISCONNECTED),
    setOf(ConditionType.APP_IN_FOREGROUND, ConditionType.APP_NOT_IN_FOREGROUND),
    setOf(ConditionType.DEVICE_LOCKED, ConditionType.DEVICE_UNLOCKED),
    setOf(ConditionType.FACE_UP, ConditionType.FACE_DOWN),
    setOf(ConditionType.INSIDE_AREA, ConditionType.OUTSIDE_AREA),
)

/** Only hide choices when adding a leaf. Never delete an existing condition as the user edits WHEN. */
internal fun correspondingConditions(triggers: List<TriggerDefinition>): Set<ConditionType> {
    val matching = triggers.mapNotNullTo(mutableSetOf()) { trigger ->
        when (trigger.event) {
            TriggerEvent.APP_OPENED -> ConditionType.APP_IN_FOREGROUND
            TriggerEvent.APP_CLOSED -> ConditionType.APP_NOT_IN_FOREGROUND
            TriggerEvent.BLUETOOTH_CONNECTED -> ConditionType.BLUETOOTH_DEVICE_CONNECTED
            TriggerEvent.BLUETOOTH_DISCONNECTED -> ConditionType.BLUETOOTH_DEVICE_DISCONNECTED
            TriggerEvent.GEOFENCE_ENTER -> ConditionType.INSIDE_AREA
            TriggerEvent.GEOFENCE_EXIT -> ConditionType.OUTSIDE_AREA
            TriggerEvent.DND_ENABLED -> ConditionType.DND_ON
            TriggerEvent.DND_DISABLED -> ConditionType.DND_OFF
            TriggerEvent.DEVICE_FLIPPED_DOWN -> ConditionType.FACE_DOWN
            TriggerEvent.DEVICE_FLIPPED_UP -> ConditionType.FACE_UP
            TriggerEvent.CALL_ANSWERED, TriggerEvent.CALL_OUTGOING -> ConditionType.CALL_ACTIVE
            TriggerEvent.CALL_ENDED -> ConditionType.CALL_IDLE
            TriggerEvent.RINGER_NORMAL, TriggerEvent.RINGER_VIBRATE, TriggerEvent.RINGER_SILENT -> ConditionType.RINGER_MODE
            else -> ConditionType.entries.firstOrNull { it.name == trigger.event.name }
        }
    }
    return matching - oppositeConditions.filter { matching.containsAll(it) }.flatten().toSet()
}
