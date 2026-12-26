package com.flowpilot.app.actions

import com.flowpilot.app.data.model.ActionType

/**
 * Force stops an application via Shizuku shell (`am force-stop <package>`).
 */
class ForceStopExecutor(
    private val shizukuShell: ShizukuShellCompatible = ShizukuShell.instance,
) : ActionExecutor {

    override val supportedTypes: Set<ActionType> = setOf(ActionType.FORCE_STOP_APP)

    override fun execute(action: ActionType, parameters: ActionParameters): ActionResult {
        if (action != ActionType.FORCE_STOP_APP) {
            return ActionResult(false, "Unsupported action for ForceStopExecutor", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)
        }

        val pkg = parameters.forceStopPackage.trim()
        if (pkg.isBlank()) {
            return ActionResult(false, "Target application package is not configured", diagnostic = ActionDiagnostic(ActionDiagnosticReason.INVALID_INPUT))
        }

        if (!pkg.matches(Regex("""^[a-zA-Z0-9_]+(\.[a-zA-Z0-9_]+)+$"""))) {
            return ActionResult(false, "Invalid application package name: $pkg", diagnostic = ActionDiagnostic(ActionDiagnosticReason.INVALID_INPUT))
        }

        if (!shizukuShell.isShizukuRunning()) {
            return ActionResult(false, "Force stop requires Shizuku (service not running)", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SHIZUKU_NOT_RUNNING))
        }
        if (!shizukuShell.hasPermission()) {
            return ActionResult(false, "Force stop requires Shizuku permission", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SHIZUKU_PERMISSION_REQUIRED))
        }

        val (exitCode, _) = shizukuShell.run("am force-stop $pkg")
        return if (exitCode == 0) {
            ActionResult(true, "Force stopped $pkg")
        } else {
            ActionResult(false, "Failed to force stop application: system command failed", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SYSTEM_COMMAND_FAILED), detail = "exitCode=$exitCode")
        }
    }
}
