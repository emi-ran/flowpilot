package com.flowpilot.app.actions

import android.content.ContentResolver
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.flowpilot.app.data.model.ActionType

/**
 * Toggles Android system auto-rotation (ACCELEROMETER_ROTATION).
 *
 * Requirements:
 * Requires user-grantable WRITE_SETTINGS special access (Settings.System.canWrite(context)).
 *
 * System behavior:
 * - 1: Auto-rotate enabled (screen rotates freely with accelerometer)
 * - 0: Auto-rotate disabled (portrait lock / automatic rotation disabled; does not claim arbitrary orientation lock)
 */
class AutoRotateExecutor(
    private val context: Context,
    private val permissionChecker: (Context) -> Boolean = { ctx ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.System.canWrite(ctx)
        } else {
            true
        }
    },
    private val settingsWriter: (ContentResolver, String, Int) -> Boolean = { cr, name, value ->
        Settings.System.putInt(cr, name, value)
    },
    private val settingsReader: (ContentResolver, String, Int) -> Int = { cr, name, defaultVal ->
        Settings.System.getInt(cr, name, defaultVal)
    },
) : ActionExecutor {

    override val supportedTypes: Set<ActionType> =
        setOf(ActionType.AUTO_ROTATE_ON, ActionType.AUTO_ROTATE_OFF, ActionType.AUTO_ROTATE_TOGGLE)

    private fun isAutoRotateOn(): Boolean? =
        when (settingsReader(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, -1)) {
            1 -> true
            0 -> false
            else -> null
        }

    override fun execute(action: ActionType, parameters: ActionParameters): ActionResult {
        if (action == ActionType.AUTO_ROTATE_TOGGLE) {
            return toggleState("Auto-rotate", ::isAutoRotateOn) { enable ->
                execute(if (enable) ActionType.AUTO_ROTATE_ON else ActionType.AUTO_ROTATE_OFF, parameters)
            }
        }
        val target = when (action) {
            ActionType.AUTO_ROTATE_ON -> 1
            ActionType.AUTO_ROTATE_OFF -> 0
            else -> return ActionResult(false, "Unsupported action for auto-rotate", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)
        }

        if (!permissionChecker(context)) {
            return ActionResult(
                false,
                "Auto-rotate requires Modify system settings (WRITE_SETTINGS) permission",
                diagnostic = ActionDiagnostic(ActionDiagnosticReason.SETTINGS_PERMISSION_REQUIRED),
            )
        }

        return try {
            val initial = try { settingsReader(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, -1) } catch (_: Throwable) { -1 }
            val alreadyInState = initial == target
            val written = settingsWriter(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, target)
            if (!written) {
                return ActionResult(false, "Failed to write auto-rotate setting", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "target=$target")
            }

            val readBack = settingsReader(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, -1)
            if (readBack != target) {
                return ActionResult(
                    false,
                    "Auto-rotate state mismatch: wrote $target but read $readBack",
                    diagnostic = ActionDiagnostic(
                        if (readBack == -1) ActionDiagnosticReason.STATE_UNAVAILABLE
                        else ActionDiagnosticReason.STATE_MISMATCH,
                    ),
                    detail = "expected=$target, observed=$readBack",
                )
            }

            if (alreadyInState) {
                ActionResult(
                    true,
                    if (target == 1) "Auto-rotate was already on" else "Auto-rotate was already off (portrait lock)",
                    resultCode = ActionResultCode.ALREADY_IN_STATE,
                    reasonCode = com.flowpilot.app.diagnostics.ReasonCode.ALREADY_IN_STATE,
                    detail = "expected=$target, observed=$readBack",
                )
            } else {
                val message = if (target == 1) {
                    "Auto-rotate on"
                } else {
                    "Auto-rotate off (portrait lock)"
                }
                ActionResult(true, message, detail = "expected=$target, observed=$readBack")
            }
        } catch (t: Throwable) {
            ActionResult(false, "Failed to change auto-rotate setting", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "exception=${t.javaClass.simpleName}")
        }
    }
}
