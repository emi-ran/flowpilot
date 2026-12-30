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
        ActionResult(false, "Rule control requires asynchronous execution", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)

    override suspend fun executeAsync(action: ActionType, parameters: ActionParameters): ActionResult {
        if (action != ActionType.SET_RULE_ENABLED) return ActionResult(false, "Unsupported action for rule control", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)
        val wanted = parameters.targetRuleName.trim()
        if (wanted.isEmpty()) return ActionResult(false, "Missing rule name", diagnostic = ActionDiagnostic(ActionDiagnosticReason.INVALID_INPUT))
        val matches = repository.automations.first().filter { it.name.trim().equals(wanted, ignoreCase = true) }
        val rule = when (matches.size) {
            0 -> return ActionResult(false, "No rule with that name", diagnostic = ActionDiagnostic(ActionDiagnosticReason.INVALID_INPUT), detail = "matches=0")
            1 -> matches.single()
            else -> return ActionResult(false, "More than one rule has that name", diagnostic = ActionDiagnostic(ActionDiagnosticReason.INVALID_INPUT), detail = "matches=${matches.size}")
        }
        val target = parameters.targetRuleEnabled
        val remote = parameters.termuxRemoteTokenMatched
        val minutes = parameters.revertAfterMinutes
        val alreadyInState = rule.enabled == target
        if (remote != null && !target && minutes > 0) {
            val prior = reverts.all().firstOrNull { it.kind == PendingRevert.Kind.RULE_ENABLED && it.target == rule.id }
            val willRestoreEnabled = prior?.previous?.let { it == "true" } ?: rule.enabled
            if (willRestoreEnabled && repository.termuxPreferences.first().rejectsRuleEnable(rule, remote)) {
                return termuxDenied()
            }
        }
        if (!alreadyInState || (target && remote != null)) {
            if (!repository.setEnabledChecked(rule.id, target, remote)) return termuxDenied()
            if (!alreadyInState) {
                val after = repository.automations.first().firstOrNull { it.id == rule.id }
                if (after?.enabled != target) return ActionResult(false, "Rule state readback mismatch", diagnostic = ActionDiagnostic(ActionDiagnosticReason.STATE_MISMATCH), detail = "expected=$target, observed=${after?.enabled}")
            }
        }
        if (minutes > 0) {
            val scheduled = reverts.schedule(
                PendingRevert(
                    PendingRevert.Kind.RULE_ENABLED, rule.id, rule.enabled.toString(), clock() + minutes * 60_000L,
                    termuxRemoteTokenMatched = remote,
                ),
            )
            if (!scheduled) {
                val msg = if (alreadyInState) {
                    "Rule was already in that state, but the revert could not be scheduled"
                } else {
                    "Rule changed, but the revert could not be scheduled"
                }
                return ActionResult(false, msg, reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED)
            }
        } else {
            reverts.cancel(PendingRevert.Kind.RULE_ENABLED, rule.id)
        }
        return if (alreadyInState) {
            ActionResult(
                true,
                if (target) "Rule was already enabled" else "Rule was already disabled",
                resultCode = ActionResultCode.ALREADY_IN_STATE,
                reasonCode = com.flowpilot.app.diagnostics.ReasonCode.ALREADY_IN_STATE,
                detail = "wasEnabled=${rule.enabled}, targetEnabled=$target",
            )
        } else {
            ActionResult(true, if (target) "Rule enabled" else "Rule disabled", detail = "wasEnabled=${rule.enabled}, targetEnabled=$target")
        }
    }

    private fun termuxDenied() = ActionResult(
        false, "Not authorized to enable a rule that can run Termux",
        reasonCode = com.flowpilot.app.diagnostics.ReasonCode.TERMUX_REMOTE_DENIED,
    )
}
