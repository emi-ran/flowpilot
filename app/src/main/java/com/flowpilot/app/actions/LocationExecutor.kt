package com.flowpilot.app.actions

import android.content.Context
import android.location.LocationManager
import android.os.SystemClock
import androidx.core.location.LocationManagerCompat
import com.flowpilot.app.data.model.ActionType

/**
 * Toggles Android location services via `cmd location set-location-enabled true|false` through Shizuku.
 * Verifies final state via LocationManager.isLocationEnabled.
 */
class LocationExecutor(
    private val context: Context,
    private val shell: ShizukuShellCompatible = ShizukuShell.instance,
    private val locationManagerProvider: (Context) -> LocationManager? = { ctx ->
        ctx.applicationContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    },
    private val enabledReader: (LocationManager) -> Boolean = { LocationManagerCompat.isLocationEnabled(it) },
    private val enabledStateReader: () -> Boolean? = {
        try { locationManagerProvider(context)?.let(enabledReader) } catch (_: Throwable) { null }
    },
    private val waitMillis: (Long) -> Unit = { Thread.sleep(it) },
    private val elapsedRealtimeMillis: () -> Long = { SystemClock.elapsedRealtime() },
) : ActionExecutor {

    override val supportedTypes: Set<ActionType> = setOf(ActionType.LOCATION_ON, ActionType.LOCATION_OFF, ActionType.LOCATION_TOGGLE)

    override fun execute(action: ActionType, parameters: ActionParameters): ActionResult {
        if (action == ActionType.LOCATION_TOGGLE) {
            return toggleState("Location", enabledStateReader) { enable ->
                execute(if (enable) ActionType.LOCATION_ON else ActionType.LOCATION_OFF, parameters)
            }
        }
        val (command, expectedEnabled, label) = when (action) {
            ActionType.LOCATION_ON -> Triple("cmd location set-location-enabled true", true, "on")
            ActionType.LOCATION_OFF -> Triple("cmd location set-location-enabled false", false, "off")
            else -> return ActionResult(false, "Unsupported action for Location", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)
        }

        val initialState = enabledStateReader()
        if (initialState == null) {
            return ActionResult(false, "Location is unsupported on this device", diagnostic = ActionDiagnostic(ActionDiagnosticReason.STATE_UNAVAILABLE))
        }
        val alreadyInState = initialState == expectedEnabled
        if (!shell.isShizukuRunning()) {
            return ActionResult(false, "Shizuku not running — Location can't be toggled", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SHIZUKU_NOT_RUNNING))
        }
        if (!shell.hasPermission()) {
            return ActionResult(false, "Shizuku permission not granted to FlowPilot", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SHIZUKU_PERMISSION_REQUIRED))
        }

        return try {
            val (code, _) = shell.run(command)
            if (code != 0) {
                return ActionResult(false, "Location toggle failed", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SYSTEM_COMMAND_FAILED), detail = "exitCode=$code")
            }

            val enabled = awaitExpectedState(expectedEnabled)
                ?: return ActionResult(false, "Location state became unavailable", diagnostic = ActionDiagnostic(ActionDiagnosticReason.STATE_UNAVAILABLE))
            if (enabled != expectedEnabled) {
                return ActionResult(false, "Location state mismatch: expected ${if (expectedEnabled) "on" else "off"} but read ${if (enabled) "on" else "off"}", diagnostic = ActionDiagnostic(ActionDiagnosticReason.STATE_MISMATCH), detail = "expected=$expectedEnabled, observed=$enabled")
            }
            if (alreadyInState) {
                ActionResult(
                    true,
                    "Location was already $label",
                    resultCode = ActionResultCode.ALREADY_IN_STATE,
                    reasonCode = com.flowpilot.app.diagnostics.ReasonCode.ALREADY_IN_STATE,
                    detail = "expected=$expectedEnabled, observed=$enabled",
                )
            } else {
                ActionResult(
                    true,
                    "Location turned $label",
                    if (expectedEnabled) ActionResultCode.STATE_ENABLED else ActionResultCode.STATE_DISABLED,
                    detail = "expected=$expectedEnabled, observed=$enabled",
                )
            }
        } catch (t: Throwable) {
            ActionResult(false, "Location toggle error", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "exception=${t.javaClass.simpleName}")
        }
    }

    private fun awaitExpectedState(expected: Boolean, timeoutMs: Long = 1_500L): Boolean? {
        val deadline = elapsedRealtimeMillis() + timeoutMs
        var latest: Boolean? = null
        while (elapsedRealtimeMillis() <= deadline) {
            latest = enabledStateReader()
            if (latest == expected) return latest
            waitMillis(100L)
        }
        return latest ?: enabledStateReader()
    }
}
