package com.flowpilot.app.actions

import android.content.ContentResolver
import android.content.Context
import android.provider.Settings
import com.flowpilot.app.data.model.ActionType

/**
 * Sets the system screen-off timeout (Settings.System.SCREEN_OFF_TIMEOUT).
 * Requires the user-grantable WRITE_SETTINGS special access; the value is read back afterwards.
 */
class ScreenTimeoutExecutor(
    private val context: Context,
    private val permissionChecker: (Context) -> Boolean = { ctx -> Settings.System.canWrite(ctx) },
    private val settingsWriter: (ContentResolver, String, Int) -> Boolean = { cr, name, value ->
        Settings.System.putInt(cr, name, value)
    },
    private val settingsReader: (ContentResolver, String, Int) -> Int = { cr, name, defaultVal ->
        Settings.System.getInt(cr, name, defaultVal)
    },
) : ActionExecutor {

    override val supportedTypes: Set<ActionType> = timeouts.keys

    override fun execute(action: ActionType, parameters: ActionParameters): ActionResult {
        val target = timeouts[action] ?: return ActionResult(false, "Unsupported action for screen timeout", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)

        if (!permissionChecker(context)) {
            return ActionResult(
                false,
                "Screen timeout requires Modify system settings (WRITE_SETTINGS) permission",
                diagnostic = ActionDiagnostic(ActionDiagnosticReason.SETTINGS_PERMISSION_REQUIRED),
            )
        }

        return try {
            val initial = try { settingsReader(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, -1) } catch (_: Throwable) { -1 }
            val alreadyInState = initial == target
            if (!settingsWriter(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, target)) {
                return ActionResult(false, "Failed to write screen timeout", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "targetMs=$target")
            }
            val readBack = settingsReader(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, -1)
            if (readBack != target) {
                return ActionResult(
                    false,
                    "Screen timeout mismatch: wrote $target but read $readBack",
                    diagnostic = ActionDiagnostic(
                        if (readBack == -1) ActionDiagnosticReason.STATE_UNAVAILABLE
                        else ActionDiagnosticReason.STATE_MISMATCH,
                    ),
                    detail = "targetMs=$target, observedMs=$readBack",
                )
            }
            if (alreadyInState) {
                ActionResult(
                    true,
                    "Screen timeout was already ${target / 1000}s",
                    resultCode = ActionResultCode.ALREADY_IN_STATE,
                    reasonCode = com.flowpilot.app.diagnostics.ReasonCode.ALREADY_IN_STATE,
                    detail = "targetMs=$target, observedMs=$readBack",
                )
            } else {
                ActionResult(true, "Screen timeout set to ${target / 1000}s", detail = "targetMs=$target, observedMs=$readBack")
            }
        } catch (t: Throwable) {
            ActionResult(false, "Failed to change screen timeout", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "exception=${t.javaClass.simpleName}")
        }
    }

    companion object {
        val timeouts: Map<ActionType, Int> = mapOf(
            ActionType.SCREEN_TIMEOUT_15S to 15_000,
            ActionType.SCREEN_TIMEOUT_30S to 30_000,
            ActionType.SCREEN_TIMEOUT_1M to 60_000,
            ActionType.SCREEN_TIMEOUT_5M to 300_000,
            ActionType.SCREEN_TIMEOUT_10M to 600_000,
        )
    }
}
