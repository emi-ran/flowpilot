package com.flowpilot.app.ui.components

import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.ConditionCombinator
import com.flowpilot.app.data.model.ConditionNode
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.RuleCondition
import com.flowpilot.app.data.model.RuleFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnsavedChangesTest {
    private val saved = Automation(id = "1", name = "Rule", createdAt = 0)
    private val condition = RuleCondition(type = ConditionType.BATTERY_SAVER_ON)

    @Test fun untouchedAndRevertedDraftsHaveNoChanges() {
        assertFalse(hasUnsavedChanges(saved, saved.copy()))
        val edited = saved.copy(name = "Other")
        assertTrue(hasUnsavedChanges(saved, edited))
        assertFalse(hasUnsavedChanges(saved, edited.copy(name = "Rule")))
    }

    @Test fun editedActionsAndFlowAreChanges() {
        assertTrue(hasUnsavedChanges(saved, saved.copy(actions = listOf(ActionType.TORCH_ON))))
        assertTrue(hasUnsavedChanges(saved, saved.copy(flow = RuleFlow(waitMinutes = 5))))
    }

    @Test fun leftoversWithTheSameMeaningAreNotChanges() {
        assertFalse(hasUnsavedChanges(saved, saved.copy(flow = RuleFlow(holdMinutes = listOf(0, 0)))))
        val flat = saved.copy(conditions = listOf(condition))
        val tree = ConditionNode.Group(combinator = ConditionCombinator.AND, children = listOf(ConditionNode.Leaf(condition)))
        assertFalse(hasUnsavedChanges(flat, flat.copy(conditionTree = tree)))
        assertTrue(hasUnsavedChanges(flat, flat.copy(conditionTree = tree.copy(combinator = ConditionCombinator.OR))))
    }
}
