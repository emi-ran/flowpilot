package com.flowpilot.app.ui.components

import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.ConditionNode
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.RuleCondition
import com.flowpilot.app.data.model.RuleFlow
import com.flowpilot.app.data.model.TriggerDefinition
import com.flowpilot.app.data.model.TriggerDefinitions
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.data.model.normalizeTriggerStorage
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

/** Copy JSON, paste it unchanged, Apply. */
class EditRuleJsonTest {
    private val base = Automation(
        id = "rule-1",
        name = "Rule",
        createdAt = 123L,
        lastTriggeredAt = 456L,
        executionRevision = 3L,
        triggerEvent = TriggerEvent.SCREEN_ON,
        actions = listOf(ActionType.TORCH_ON),
    )

    private fun assertRoundTrips(rule: Automation) {
        val draft = rule.normalizeTriggerStorage()
        assertThat(applyEditedRuleJson(draft, exportForEditing(draft))).isEqualTo(draft)
    }

    @Test fun plainRule() = assertRoundTrips(base)

    @Test fun legacySmsTrigger() = assertRoundTrips(
        base.copy(triggerEvent = TriggerEvent.SMS_RECEIVED, smsSenderFilter = "+905551112233", smsKeyword = "code"),
    )

    @Test fun triggerDefinitionsWithSms() = assertRoundTrips(
        base.copy(
            triggerEvent = TriggerEvent.SMS_RECEIVED,
            smsSenderFilter = "BANK",
            triggerDefinitions = TriggerDefinitions(
                items = listOf(
                    TriggerDefinition.Sms(smsSenderFilter = "BANK"),
                    TriggerDefinition.AppOpened("com.example", "Example"),
                ),
            ),
        ),
    )

    @Test fun webhookAndPhoneFields() = assertRoundTrips(
        base.copy(
            actions = listOf(ActionType.HTTP_WEBHOOK, ActionType.CALL_NUMBER, ActionType.SEND_SMS),
            action = ActionType.HTTP_WEBHOOK,
            actionDelays = listOf(0, 5, 0),
            webhookUrl = "https://example.com/hook",
            webhookHeaders = "Authorization: Bearer x",
            webhookBody = "{\"a\":1}",
            phoneNumber = "+905551112233",
            smsRecipient = "+905551112233",
            smsMessage = "hi",
        ),
    )

    @Test fun flowOptionsWithBranchAndElse() = assertRoundTrips(
        base.copy(
            triggerEvent = TriggerEvent.TORCH_ON,
            actions = listOf(ActionType.VIBRATE),
            action = ActionType.VIBRATE,
            cooldownMinutes = 2,
            flow = RuleFlow(
                waitMinutes = 1,
                holdMinutes = listOf(5),
                restart = true,
                branch = ConditionNode.Group(
                    children = listOf(
                        ConditionNode.Leaf(
                            RuleCondition(ConditionType.VARIABLE_EQUALS, variableName = "mode", variableValue = "home"),
                        ),
                    ),
                ),
                elseActions = listOf(ActionType.TORCH_OFF),
            ),
        ),
    )

    @Test fun changingAProtectedFieldStillFails() {
        val draft = base.copy(phoneNumber = "+905551112233")
        val edited = exportForEditing(draft).replace("[REDACTED]", "+900000000000")
        assertThrows(IllegalArgumentException::class.java) { applyEditedRuleJson(draft, edited) }
    }
}
