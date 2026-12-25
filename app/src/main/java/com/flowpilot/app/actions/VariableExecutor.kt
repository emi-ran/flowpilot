package com.flowpilot.app.actions

import android.content.Context
import com.flowpilot.app.data.model.ActionType

/** Sets or clears a persistent rule variable, optionally restoring the previous value later. */
class VariableExecutor(
    context: Context,
    private val store: VariableStore = VariableStore(context),
    private val reverts: PendingRevertStore = PendingRevertStore(context),
    private val clock: () -> Long = System::currentTimeMillis,
) : ActionExecutor {

    override val supportedTypes: Set<ActionType> = setOf(ActionType.SET_VARIABLE)

    override fun execute(action: ActionType, parameters: ActionParameters): ActionResult {
        if (action != ActionType.SET_VARIABLE) return ActionResult(false, "Unsupported action for variables", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)
        val name = parameters.variableName
        if (!VariableStore.isValidName(name) || parameters.variableValue.length > VariableStore.MAX_VALUE_LENGTH) {
            return ActionResult(false, "Invalid variable name or value", diagnostic = ActionDiagnostic(ActionDiagnosticReason.INVALID_INPUT))
        }
        val previous = store.get(name)
        if (!store.set(name, parameters.variableValue)) {
            return ActionResult(false, "Could not store variable (limit reached or write failed)", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED)
        }
        if (store.get(name) != parameters.variableValue) return ActionResult(false, "Variable readback mismatch", diagnostic = ActionDiagnostic(ActionDiagnosticReason.STATE_MISMATCH))
        val minutes = parameters.revertAfterMinutes
        if (minutes > 0) {
            val scheduled = reverts.schedule(
                PendingRevert(PendingRevert.Kind.VARIABLE, name, previous, clock() + minutes * 60_000L),
            )
            if (!scheduled) return ActionResult(false, "Variable set, but the revert could not be scheduled", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED)
        } else {
            reverts.cancel(PendingRevert.Kind.VARIABLE, name)
        }
        return ActionResult(true, "Variable set")
    }
}
