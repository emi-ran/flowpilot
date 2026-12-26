package com.flowpilot.app.actions

import android.os.Build
import com.flowpilot.app.data.model.ActionType

/**
 * Turns the Wi-Fi hotspot on or off through [HotspotBridge], executed by Shizuku as the shell UID.
 *
 * Neither a normal app nor a Shizuku UserService can start Wi-Fi tethering as its own package,
 * and `cmd wifi` is rejected with SecurityException, so the bridge runs under app_process and
 * identifies itself as com.android.shell. Success is reported only when the bridge exits 0.
 */
class HotspotExecutor(
    private val shell: ShizukuShellCompatible = ShizukuShell.instance,
    private val sdkInt: () -> Int = { Build.VERSION.SDK_INT },
    private val currentStateReader: () -> Boolean? = { null },
) : ActionExecutor {

    override val supportedTypes: Set<ActionType> = setOf(ActionType.HOTSPOT_ON, ActionType.HOTSPOT_OFF, ActionType.HOTSPOT_TOGGLE)

    override fun execute(action: ActionType, parameters: ActionParameters): ActionResult {
        // Below Android 16 there is nothing to read; report that instead of an unknown state.
        if (action == ActionType.HOTSPOT_TOGGLE) {
            if (sdkInt() < Build.VERSION_CODES.BAKLAVA) return execute(ActionType.HOTSPOT_ON, parameters)
            return toggleState("Hotspot", currentStateReader) { enable ->
                execute(if (enable) ActionType.HOTSPOT_ON else ActionType.HOTSPOT_OFF, parameters)
            }
        }
        val enabled = when (action) {
            ActionType.HOTSPOT_ON -> true
            ActionType.HOTSPOT_OFF -> false
            else -> return ActionResult(false, "Unsupported action for Hotspot", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)
        }
        val label = if (enabled) "on" else "off"

        if (sdkInt() < Build.VERSION_CODES.BAKLAVA) {
            return ActionResult(false, "Hotspot control requires Android 16 or newer", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION, detail = "sdk=${sdkInt()}, minSdk=36")
        }
        if (!shell.isShizukuRunning()) {
            return ActionResult(false, "Shizuku not running — Hotspot can't be toggled", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SHIZUKU_NOT_RUNNING))
        }
        if (!shell.hasPermission()) {
            return ActionResult(false, "Shizuku permission not granted to FlowPilot", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SHIZUKU_PERMISSION_REQUIRED))
        }

        return try {
            val alreadyInState = try { currentStateReader() } catch (_: Throwable) { null } == enabled
            val (code, _) = shell.runHotspot(enabled)
            if (code != 0) {
                return ActionResult(false, "Hotspot $label failed", diagnostic = ActionDiagnostic(ActionDiagnosticReason.SYSTEM_COMMAND_FAILED), detail = "exitCode=$code")
            }
            if (alreadyInState) {
                ActionResult(
                    true,
                    "Hotspot was already $label",
                    resultCode = ActionResultCode.ALREADY_IN_STATE,
                    reasonCode = com.flowpilot.app.diagnostics.ReasonCode.ALREADY_IN_STATE,
                )
            } else {
                ActionResult(
                    true,
                    "Hotspot turned $label",
                    if (enabled) ActionResultCode.STATE_ENABLED else ActionResultCode.STATE_DISABLED,
                )
            }
        } catch (t: Throwable) {
            ActionResult(false, "Hotspot toggle error", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "exception=${t.javaClass.simpleName}")
        }
    }
}
