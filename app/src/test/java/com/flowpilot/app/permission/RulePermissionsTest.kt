package com.flowpilot.app.permission

import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.RuleCondition
import com.flowpilot.app.data.model.TriggerEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class RulePermissionsTest {
    private fun rule(
        trigger: TriggerEvent,
        actions: List<ActionType>,
        conditions: List<RuleCondition> = emptyList(),
    ) = Automation(id = "1", name = "r", triggerEvent = trigger, actions = actions, conditions = conditions, createdAt = 0L)

    @Test
    fun collectsTriggerConditionAndActionPermissions() {
        val needed = requiredPermissions(
            rule(
                TriggerEvent.SMS_RECEIVED,
                listOf(ActionType.BLUETOOTH_ON, ActionType.SCREEN_TIMEOUT_1M),
                listOf(RuleCondition(ConditionType.APP_IN_FOREGROUND)),
            ),
        )
        assertEquals(
            setOf(
                PermissionKind.RECEIVE_SMS, PermissionKind.SHIZUKU, PermissionKind.BLUETOOTH,
                PermissionKind.WRITE_SETTINGS, PermissionKind.USAGE,
            ),
            needed,
        )
    }

    @Test
    fun ruleWithoutSpecialAccessNeedsNothing() {
        assertEquals(emptySet<PermissionKind>(), requiredPermissions(rule(TriggerEvent.SCREEN_ON, listOf(ActionType.TORCH_ON))))
    }
}
