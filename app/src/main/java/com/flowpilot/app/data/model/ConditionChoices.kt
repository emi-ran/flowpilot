package com.flowpilot.app.data.model

/** Only hide choices when adding a leaf. Never delete an existing condition as the user edits WHEN. */
internal fun correspondingConditions(triggers: List<TriggerDefinition>): Set<ConditionType> =
    triggers.mapNotNullTo(mutableSetOf()) { trigger ->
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
