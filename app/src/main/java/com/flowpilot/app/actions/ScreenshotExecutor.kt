package com.flowpilot.app.actions

import android.content.Context
import com.flowpilot.app.data.model.ActionType

/**
 * Takes a screenshot through Shizuku shell keyevent 120 (KEYCODE_SYSRQ).
 * The system gives no readback, so success means the command was accepted.
 */
class ScreenshotExecutor(
    @Suppress("UNUSED_PARAMETER") context: Context,
    private val shizukuShell: ShizukuShellCompatible = ShizukuShell.instance,
) : ActionExecutor {

    override val supportedTypes: Set<ActionType> = setOf(ActionType.TAKE_SCREENSHOT)

    override fun execute(action: ActionType, parameters: ActionParameters): ActionResult {
        if (action != ActionType.TAKE_SCREENSHOT) return ActionResult(false, "Unsupported action for ScreenshotExecutor", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)
        if (!shizukuShell.isShizukuRunning()) {
            return ActionResult(false, "Screenshot requires Shizuku (service not running)", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SHIZUKU_NOT_RUNNING))
        }
        if (!shizukuShell.hasPermission()) {
            return ActionResult(false, "Screenshot requires Shizuku permission", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SHIZUKU_PERMISSION_REQUIRED))
        }
        val (exitCode, _) = shizukuShell.run("input keyevent 120")
        if (exitCode != 0) {
            return ActionResult(false, "Failed to take screenshot: system command failed", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SYSTEM_COMMAND_FAILED), detail = "exitCode=$exitCode")
        }
        return ActionResult(true, "Screenshot command accepted (completion not verified)")
    }
}
