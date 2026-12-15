package com.flowpilot.app.actions

import android.content.Context
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.data.model.ActionType
import kotlinx.coroutines.flow.first

/**
 * Enables or disables another rule by exact (case-insensitive) name, optionally restoring the
 * previous state after a number of minutes. A rule that disables itself revokes its own pending
 * actions, so use it on other rules.
 */
class RuleControlExecutor(
    context: Context,
    private val repository: AutomationRepository = AutomationRepository(context.applicationContext),
    private val reverts: PendingRevertStore = PendingRevertStore(context),
    private val clock: () -> Long = System::currentTimeMillis,
) : ActionExecutor {

    override val supportedTypes: Set<ActionType> = setOf(ActionType.SET_RULE_ENABLED)

    override fun execute(action: ActionType, parameters: ActionParameters): ActionResult =
        ActionResult(false, "Rule control requires asynchronous execution")

    override suspend fun executeAsync(action: ActionType, parameters: ActionParameters): ActionResult {
        if (action != ActionType.SET_RULE_ENABLED) return ActionResult(false, "Unsupported action for rule control")
        val wanted = parameters.targetRuleName.trim()
        if (wanted.isEmpty()) return ActionResult(false, "Missing rule name")
        val matches = repository.automations.first().filter { it.name.trim().equals(wanted, ignoreCase = true) }
        val rule = when (matches.size) {
            0 -> return ActionResult(false, "No rule with that name")
            1 -> matches.single()
            else -> return ActionResult(false, "More than one rule has that name")
        }
        val target = parameters.targetRuleEnabled
        if (rule.enabled != target) {
            repository.setEnabled(rule.id, target)
            val after = repository.automations.first().firstOrNull { it.id == rule.id }
            if (after?.enabled != target) return ActionResult(false, "Rule state readback mismatch")
        }
        val minutes = parameters.revertAfterMinutes
        if (minutes > 0) {
            val scheduled = reverts.schedule(
                PendingRevert(PendingRevert.Kind.RULE_ENABLED, rule.id, rule.enabled.toString(), clock() + minutes * 60_000L),
            )
            if (!scheduled) return ActionResult(false, "Rule changed, but the revert could not be scheduled")
        } else {
            reverts.cancel(PendingRevert.Kind.RULE_ENABLED, rule.id)
        }
        return ActionResult(true, if (target) "Rule enabled" else "Rule disabled")
    }
}
