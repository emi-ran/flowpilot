package com.flowpilot.app.ui.screens

import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.ConditionNode
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.RuleCondition
import com.flowpilot.app.data.model.RuleFlow
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.data.model.normalizeTriggerStorage
import com.flowpilot.app.engine.requiresLocation
import com.flowpilot.app.ui.components.applyEditedRuleJson
import com.flowpilot.app.ui.components.exportForEditing
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DoSectionTest {
    private val branch = ConditionNode.Group(children = listOf(ConditionNode.Leaf(RuleCondition(ConditionType.SCREEN_ON))))
    private val rule = Automation(
        id = "rule-1",
        name = "Rule",
        createdAt = 123L,
        triggerEvent = TriggerEvent.SCREEN_ON,
        actions = listOf(ActionType.TORCH_ON),
    )

    @Test fun normalizedFlowDropsAnEmptyFlow() {
        assertThat(normalizedFlow(RuleFlow())).isNull()
        assertThat(normalizedFlow(RuleFlow(branch = ConditionNode.Group()))).isNull()
        assertThat(normalizedFlow(RuleFlow(elseActions = listOf(ActionType.TORCH_OFF)))).isNull()
    }

    @Test fun normalizedFlowKeepsAnyElseActionAndRestartWithoutWait() {
        val flow = RuleFlow(branch = branch, elseActions = listOf(ActionType.HTTP_WEBHOOK, ActionType.SHOW_NOTIFICATION))
        assertThat(normalizedFlow(flow)).isEqualTo(flow)
        assertThat(normalizedFlow(RuleFlow(restart = true))).isEqualTo(RuleFlow(restart = true))
    }

    @Test fun emptyIfWithElseActionsStaysSoLeavingWarnsAndSaveRefuses() {
        val flow = RuleFlow(branch = ConditionNode.Group(), elseActions = listOf(ActionType.TORCH_OFF))
        assertThat(normalizedFlow(flow)).isEqualTo(flow)
        assertThat(flow.hasEmptyBranch()).isTrue()
    }

    @Test fun removingIfElseKeepsWaitAndRemovingWaitKeepsIf() {
        val flow = RuleFlow(waitMinutes = 5, restart = true, branch = branch, elseActions = listOf(ActionType.TORCH_OFF))
        assertThat(flow.withoutBranch()).isEqualTo(RuleFlow(waitMinutes = 5, restart = true))
        assertThat(flow.withoutWait()).isEqualTo(RuleFlow(branch = branch, elseActions = listOf(ActionType.TORCH_OFF)))
    }

    @Test fun ruleActionsIncludesOtherwiseOnlyWithAnIf() {
        val then = listOf(ActionType.TORCH_ON)
        val otherwise = listOf(ActionType.TORCH_ON, ActionType.OPEN_URL)
        assertThat(ruleActions(then, RuleFlow(branch = branch, elseActions = otherwise)))
            .containsExactly(ActionType.TORCH_ON, ActionType.OPEN_URL).inOrder()
        assertThat(ruleActions(then, RuleFlow(elseActions = otherwise))).containsExactlyElementsIn(then)
    }

    @Test fun elseOnlyActionKeepsItsSettingsThroughSaveAndLoad() {
        val draft = rule.copy(
            url = "https://example.com",
            webhookUrl = "https://example.com/hook",
            webhookBody = "at \${location.coords}",
            flow = RuleFlow(branch = branch, elseActions = listOf(ActionType.OPEN_URL, ActionType.HTTP_WEBHOOK)),
        ).normalizeTriggerStorage()
        assertThat(applyEditedRuleJson(draft, exportForEditing(draft))).isEqualTo(draft)
        assertThat(draft.requiresLocation()).isTrue()
    }
}
