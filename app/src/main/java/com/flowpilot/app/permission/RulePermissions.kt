package com.flowpilot.app.permission

import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.CapabilityRequirement
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.PhotoMethod
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.data.model.flattenConditions
import com.flowpilot.app.data.model.hasTrigger

/** One entry per grantable item on the permissions screen. */
enum class PermissionKind {
    USAGE, NOTIFICATIONS, PHONE_STATE, CALL_PHONE, RECEIVE_SMS, SEND_SMS, CALENDAR, NOTIFICATION_LISTENER,
    BLUETOOTH, NFC, WIFI_LOCATION, BACKGROUND_LOCATION, DND, WRITE_SETTINGS, SECURE_SETTINGS, SHIZUKU,
    CAMERA, OVERLAY, TERMUX,
}

/** Permissions this rule's triggers, conditions and actions depend on, whether or not already granted. */
fun requiredPermissions(rule: Automation): Set<PermissionKind> = buildSet {
    (rule.effectiveActions + rule.flow?.elseActions.orEmpty()).forEach { action ->
        when (action.requirement) {
            CapabilityRequirement.WRITE_SETTINGS -> add(PermissionKind.WRITE_SETTINGS)
            CapabilityRequirement.WRITE_SECURE_SETTINGS -> add(PermissionKind.SECURE_SETTINGS)
            CapabilityRequirement.SHIZUKU -> add(PermissionKind.SHIZUKU)
            CapabilityRequirement.NOTIFICATIONS -> add(PermissionKind.NOTIFICATIONS)
            CapabilityRequirement.NOTIFICATION_POLICY -> add(PermissionKind.DND)
            CapabilityRequirement.NOTIFICATION_LISTENER -> add(PermissionKind.NOTIFICATION_LISTENER)
            CapabilityRequirement.CALL_PHONE -> add(PermissionKind.CALL_PHONE)
            CapabilityRequirement.CALENDAR -> add(PermissionKind.CALENDAR)
            CapabilityRequirement.SEND_SMS -> add(PermissionKind.SEND_SMS)
            CapabilityRequirement.NONE, CapabilityRequirement.VIBRATION, CapabilityRequirement.UNSUPPORTED -> Unit
        }
        if (action in setOf(ActionType.BLUETOOTH_ON, ActionType.BLUETOOTH_OFF, ActionType.BLUETOOTH_TOGGLE)) add(PermissionKind.BLUETOOTH)
        if (action == ActionType.RUN_TERMUX_COMMAND) add(PermissionKind.TERMUX)
        if (action == ActionType.TAKE_PHOTO) {
            // Each method needs only its own access; Automatic can use either.
            if (rule.photoMethod != PhotoMethod.FLOWPILOT) add(PermissionKind.SHIZUKU)
            if (rule.photoMethod != PhotoMethod.PHONE_CAMERA) {
                add(PermissionKind.CAMERA)
                add(PermissionKind.OVERLAY)
            }
        }
    }

    fun on(vararg events: TriggerEvent) = rule.hasTrigger(*events)
    if (on(TriggerEvent.APP_OPENED, TriggerEvent.APP_CLOSED)) add(PermissionKind.USAGE)
    if (on(TriggerEvent.WIFI_CONNECTED, TriggerEvent.WIFI_DISCONNECTED)) add(PermissionKind.WIFI_LOCATION)
    if (on(TriggerEvent.BLUETOOTH_ON, TriggerEvent.BLUETOOTH_OFF, TriggerEvent.BLUETOOTH_CONNECTED, TriggerEvent.BLUETOOTH_DISCONNECTED)) add(PermissionKind.BLUETOOTH)
    if (on(TriggerEvent.NFC_TAG_SCANNED)) add(PermissionKind.NFC)
    if (on(
            TriggerEvent.NOTIFICATION_RECEIVED, TriggerEvent.MEDIA_PLAYING,
            TriggerEvent.MEDIA_PAUSED, TriggerEvent.MEDIA_TRACK_CHANGED,
        )
    ) add(PermissionKind.NOTIFICATION_LISTENER)
    if (on(TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED)) add(PermissionKind.PHONE_STATE)
    if (on(TriggerEvent.CALL_RINGING, TriggerEvent.CALL_ANSWERED, TriggerEvent.CALL_OUTGOING, TriggerEvent.CALL_ENDED)) {
        add(PermissionKind.PHONE_STATE)
    }
    if (on(TriggerEvent.SMS_RECEIVED)) add(PermissionKind.RECEIVE_SMS)
    if (on(TriggerEvent.GEOFENCE_ENTER, TriggerEvent.GEOFENCE_EXIT)) add(PermissionKind.BACKGROUND_LOCATION)

    ((rule.conditionTree?.flattenConditions() ?: rule.conditions) + rule.flow?.branch?.flattenConditions().orEmpty()).forEach { condition ->
        when (condition.type) {
            ConditionType.APP_IN_FOREGROUND, ConditionType.APP_NOT_IN_FOREGROUND -> add(PermissionKind.USAGE)
            ConditionType.WIFI_CONNECTED, ConditionType.WIFI_DISCONNECTED -> add(PermissionKind.WIFI_LOCATION)
            ConditionType.INSIDE_AREA, ConditionType.OUTSIDE_AREA -> add(PermissionKind.BACKGROUND_LOCATION)
            ConditionType.CALL_ACTIVE, ConditionType.CALL_IDLE, ConditionType.CALL_RINGING -> add(PermissionKind.PHONE_STATE)
            ConditionType.MEDIA_PLAYING, ConditionType.MEDIA_PAUSED -> add(PermissionKind.NOTIFICATION_LISTENER)
            ConditionType.BLUETOOTH_ON, ConditionType.BLUETOOTH_OFF,
            ConditionType.BLUETOOTH_DEVICE_CONNECTED, ConditionType.BLUETOOTH_DEVICE_DISCONNECTED -> add(PermissionKind.BLUETOOTH)
            else -> Unit
        }
    }
}
