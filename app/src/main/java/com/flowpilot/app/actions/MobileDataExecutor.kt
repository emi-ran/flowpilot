package com.flowpilot.app.actions

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.telephony.TelephonyManager
import com.flowpilot.app.data.model.ActionType

/**
 * Toggles Mobile Data through shell-owned `svc data enable|disable` via Shizuku.
 * Third-party Android apps cannot toggle cellular data directly without system permissions.
 * State is verified via TelephonyManager / Settings.Global; honest error returned if state mismatches.
 */
class MobileDataExecutor(
    private val context: Context,
    private val shell: ShizukuShellCompatible,
    private val telephonyManagerProvider: (Context) -> TelephonyManager? = { appContext ->
        appContext.applicationContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    },
    private val enabledStateReader: () -> Boolean? = {
        try {
            // First check Settings.Global "mobile_data"
            val globalVal = Settings.Global.getInt(context.contentResolver, "mobile_data", -1)
            if (globalVal != -1) {
                globalVal == 1
            } else {
                // Fallback to TelephonyManager if accessible
                val tm = telephonyManagerProvider(context)
                tm?.isDataEnabled
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Throwable) {
            null
        }
    },
    private val waitMillis: (Long) -> Unit = { Thread.sleep(it) },
    private val elapsedRealtimeMillis: () -> Long = { SystemClock.elapsedRealtime() },
) : ActionExecutor {

    override val supportedTypes = setOf(ActionType.MOBILE_DATA_ON, ActionType.MOBILE_DATA_OFF, ActionType.MOBILE_DATA_TOGGLE)

    override fun execute(action: ActionType, parameters: ActionParameters): ActionResult {
        if (action == ActionType.MOBILE_DATA_TOGGLE) {
            return toggleState("Mobile Data", enabledStateReader) { enable ->
                execute(if (enable) ActionType.MOBILE_DATA_ON else ActionType.MOBILE_DATA_OFF, parameters)
            }
        }
        val (command, expectedEnabled, label) = when (action) {
            ActionType.MOBILE_DATA_ON -> Triple("svc data enable", true, "on")
            ActionType.MOBILE_DATA_OFF -> Triple("svc data disable", false, "off")
            else -> return ActionResult(false, "Unsupported action for Mobile Data", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)
        }

        if (!shell.isShizukuRunning()) {
            return ActionResult(false, "Shizuku not running — Mobile Data can't be toggled", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SHIZUKU_NOT_RUNNING))
        }
        if (!shell.hasPermission()) {
            return ActionResult(false, "Shizuku permission not granted to FlowPilot", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SHIZUKU_PERMISSION_REQUIRED))
        }

        return try {
            val alreadyInState = try { enabledStateReader() } catch (_: Throwable) { null } == expectedEnabled
            val (code, _) = shell.run(command)
            if (code != 0) {
                return ActionResult(false, "Mobile Data toggle failed", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SYSTEM_COMMAND_FAILED), detail = "exitCode=$code")
            }

            val enabled = awaitExpectedState(expectedEnabled)
            if (enabled == null) {
                return ActionResult(false, "Mobile Data state became unavailable", diagnostic = ActionDiagnostic(ActionDiagnosticReason.STATE_UNAVAILABLE))
            }
            if (enabled != expectedEnabled) {
                return ActionResult(false, "Mobile Data state mismatch: expected ${if (expectedEnabled) "on" else "off"} but read ${if (enabled) "on" else "off"}", diagnostic = ActionDiagnostic(ActionDiagnosticReason.STATE_MISMATCH), detail = "expected=$expectedEnabled, observed=$enabled")
            }
            if (alreadyInState) {
                ActionResult(
                    true,
                    "Mobile Data was already $label",
                    resultCode = ActionResultCode.ALREADY_IN_STATE,
                    reasonCode = com.flowpilot.app.diagnostics.ReasonCode.ALREADY_IN_STATE,
                    detail = "expected=$expectedEnabled, observed=$enabled",
                )
            } else {
                ActionResult(true, "Mobile Data turned $label", detail = "expected=$expectedEnabled, observed=$enabled")
            }
        } catch (t: Throwable) {
            ActionResult(false, "Mobile Data toggle error", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "exception=${t.javaClass.simpleName}")
        }
    }

    private fun awaitExpectedState(expected: Boolean, timeoutMs: Long = 4_000L): Boolean? {
        val deadline = elapsedRealtimeMillis() + timeoutMs
        var latest: Boolean? = null
        while (elapsedRealtimeMillis() <= deadline) {
            latest = enabledStateReader()
            if (latest == expected) return latest
            waitMillis(100L)
        }
        return latest
    }
}
