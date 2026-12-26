package com.flowpilot.app.actions

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.engine.OwnSoundChangeGuard

/**
 * Executes Do Not Disturb actions (DND_ON, DND_OFF).
 *
 * Uses NotificationManager.setInterruptionFilter:
 * - DND_ON: NotificationManager.INTERRUPTION_FILTER_NONE (total silence / Do Not Disturb on)
 * - DND_OFF: NotificationManager.INTERRUPTION_FILTER_ALL (all interruptions / Do Not Disturb off)
 *
 * Requires Notification Policy Access (android.permission.ACCESS_NOTIFICATION_POLICY),
 * checked via NotificationManager.isNotificationPolicyAccessGranted.
 * Reads back currentInterruptionFilter to verify the setting changed honestly.
 */
class DndExecutor(
    private val context: Context,
    private val policyAccessChecker: (Context) -> Boolean = { ctx ->
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.isNotificationPolicyAccessGranted == true
    },
    private val interruptionFilterWriter: (Context, Int) -> Unit = { ctx, filter ->
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.setInterruptionFilter(filter)
    },
    private val interruptionFilterReader: (Context) -> Int = { ctx ->
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.currentInterruptionFilter
    },
) : ActionExecutor {

    override val supportedTypes: Set<ActionType> = setOf(ActionType.DND_ON, ActionType.DND_OFF, ActionType.DND_TOGGLE)

    private fun isDndOn(): Boolean? = when (interruptionFilterReader(context)) {
        NotificationManager.INTERRUPTION_FILTER_ALL -> false
        NotificationManager.INTERRUPTION_FILTER_NONE,
        NotificationManager.INTERRUPTION_FILTER_PRIORITY,
        NotificationManager.INTERRUPTION_FILTER_ALARMS,
        -> true
        else -> null
    }

    override fun execute(action: ActionType, parameters: ActionParameters): ActionResult {
        if (action == ActionType.DND_TOGGLE) {
            return toggleState("Do Not Disturb", ::isDndOn) { enable ->
                execute(if (enable) ActionType.DND_ON else ActionType.DND_OFF, parameters)
            }
        }
        val targetFilter = when (action) {
            ActionType.DND_ON -> NotificationManager.INTERRUPTION_FILTER_NONE
            ActionType.DND_OFF -> NotificationManager.INTERRUPTION_FILTER_ALL
            else -> return ActionResult(false, "Unsupported action for Do Not Disturb", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)
        }

        if (!policyAccessChecker(context)) {
            return ActionResult(
                false,
                "Do Not Disturb requires Notification Policy Access permission",
                diagnostic = ActionDiagnostic(ActionDiagnosticReason.DND_PERMISSION_REQUIRED),
            )
        }

        return try {
            val initialFilter = try { interruptionFilterReader(context) } catch (_: Throwable) { NotificationManager.INTERRUPTION_FILTER_UNKNOWN }
            val alreadyInState = initialFilter == targetFilter
            // Loop guard: sound-state triggers ignore the broadcasts this write causes.
            OwnSoundChangeGuard.markOwnChange()
            try { interruptionFilterWriter(context, targetFilter) } finally { OwnSoundChangeGuard.markOwnChange() }
            val readBack = interruptionFilterReader(context)
            if (readBack != targetFilter) {
                return ActionResult(
                    false,
                    "Do Not Disturb state mismatch: requested $targetFilter but read back $readBack",
                    diagnostic = ActionDiagnostic(
                        if (readBack == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) ActionDiagnosticReason.STATE_UNAVAILABLE
                        else ActionDiagnosticReason.STATE_MISMATCH,
                    ),
                    detail = "expected=$targetFilter, observed=$readBack",
                )
            }

            if (alreadyInState) {
                ActionResult(
                    true,
                    if (targetFilter == NotificationManager.INTERRUPTION_FILTER_NONE) {
                        "Do Not Disturb was already on"
                    } else {
                        "Do Not Disturb was already off"
                    },
                    resultCode = ActionResultCode.ALREADY_IN_STATE,
                    reasonCode = com.flowpilot.app.diagnostics.ReasonCode.ALREADY_IN_STATE,
                    detail = "expected=$targetFilter, observed=$readBack",
                )
            } else {
                val message = if (targetFilter == NotificationManager.INTERRUPTION_FILTER_NONE) {
                    "Do Not Disturb turned on"
                } else {
                    "Do Not Disturb turned off"
                }
                ActionResult(true, message, detail = "expected=$targetFilter, observed=$readBack")
            }
        } catch (t: Throwable) {
            ActionResult(false, "Failed to change Do Not Disturb setting", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "exception=${t.javaClass.simpleName}")
        }
    }
}
