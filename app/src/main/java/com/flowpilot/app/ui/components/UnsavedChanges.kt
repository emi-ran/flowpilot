package com.flowpilot.app.ui.components

import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.ConditionCombinator
import com.flowpilot.app.data.model.ConditionNode

/** True when the editor [draft] would store something else than [saved]. */
internal fun hasUnsavedChanges(saved: Automation, draft: Automation): Boolean = saved.comparable() != draft.comparable()

/** Drops differences that editing and then reverting leaves behind but that mean the same rule. */
private fun Automation.comparable(): Automation {
    val tree = conditionTree
    val flatTree = tree is ConditionNode.Group && tree.combinator == ConditionCombinator.AND && !tree.negate &&
        tree.children.all { it is ConditionNode.Leaf }
    return copy(
        conditions = if (flatTree) (tree as ConditionNode.Group).children.map { (it as ConditionNode.Leaf).condition } else conditions,
        conditionTree = if (flatTree) null else tree,
        flow = flow?.let { it.copy(holdMinutes = it.holdMinutes.dropLastWhile { minutes -> minutes == 0 }) }
            ?.takeUnless { it == com.flowpilot.app.data.model.RuleFlow() },
    )
}
