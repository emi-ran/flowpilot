package com.flowpilot.app.actions

/**
 * Shared path of the *_TOGGLE actions: read the current state, then run the existing on or off path.
 * An unreadable state fails without changing anything; it is never assumed to be "off".
 */
internal fun toggleState(
    subject: String,
    currentState: () -> Boolean?,
    apply: (enable: Boolean) -> ActionResult,
): ActionResult {
    val current = try { currentState() } catch (_: Throwable) { null }
        ?: return ActionResult(
            false,
            "$subject state is unavailable; nothing was changed",
            diagnostic = ActionDiagnostic(ActionDiagnosticReason.STATE_UNAVAILABLE),
        )
    val result = apply(!current)
    if (!result.success) return result
    // The toggle action type does not say which way it went, so the result has to.
    return result.copy(
        resultCode = if (current) ActionResultCode.STATE_DISABLED else ActionResultCode.STATE_ENABLED,
        reasonCode = result.reasonCode.takeUnless { it == com.flowpilot.app.diagnostics.ReasonCode.ALREADY_IN_STATE },
    )
}
