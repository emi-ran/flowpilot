package com.flowpilot.app.actions

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import com.flowpilot.app.data.model.ActionType

/**
 * Executes Alarm and Timer actions (CREATE_ALARM, START_TIMER).
 *
 * Uses standard Android intents:
 * - AlarmClock.ACTION_SET_ALARM (EXTRA_HOUR, EXTRA_MINUTES, EXTRA_MESSAGE, EXTRA_DAYS, EXTRA_SKIP_UI)
 * - AlarmClock.ACTION_SET_TIMER (EXTRA_LENGTH, EXTRA_MESSAGE, EXTRA_SKIP_UI)
 * Both carry FLAG_ACTIVITY_NEW_TASK and request background execution via EXTRA_SKIP_UI.
 * The Clock app may still display UI or handle the request differently.
 * Result accurately reports that the request was dispatched to the system Clock app.
 */
class ClockExecutor(
    private val context: Context,
    private val intentResolver: (Context, Intent) -> ComponentName? = { ctx, intent ->
        intent.resolveActivity(ctx.packageManager)
    },
    private val activityStarter: (Context, Intent) -> Unit = { ctx, intent ->
        ctx.startActivity(intent)
    },
) : ActionExecutor {

    override val supportedTypes: Set<ActionType> = setOf(ActionType.CREATE_ALARM, ActionType.START_TIMER)

    override fun execute(action: ActionType, parameters: ActionParameters): ActionResult {
        return when (action) {
            ActionType.CREATE_ALARM -> createAlarm(parameters)
            ActionType.START_TIMER -> startTimer(parameters)
            else -> ActionResult(false, "Unsupported action for Clock", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)
        }
    }

    private fun createAlarm(parameters: ActionParameters): ActionResult {
        val hour = parameters.alarmHour
        val minute = parameters.alarmMinute
        if (hour !in 0..23 || minute !in 0..59 || parameters.alarmDays.any { it !in 1..7 }) {
            return ActionResult(false, "Invalid alarm time", diagnostic = ActionDiagnostic(ActionDiagnosticReason.INVALID_INPUT))
        }

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            if (parameters.alarmDays.isNotEmpty()) {
                putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, ArrayList(parameters.alarmDays))
            }
            if (parameters.alarmMessage.isNotBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, parameters.alarmMessage.trim())
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        if (intentResolver(context, intent) == null) {
            return ActionResult(false, "No Clock application available to handle alarm creation", diagnostic = ActionDiagnostic(ActionDiagnosticReason.HANDLER_UNAVAILABLE))
        }

        return try {
            activityStarter(context, intent)
            ActionResult(true, "Alarm request sent; scheduling not verified", ActionResultCode.REQUEST_UNVERIFIED)
        } catch (_: ActivityNotFoundException) {
            ActionResult(false, "No Clock application available to handle alarm creation", diagnostic = ActionDiagnostic(ActionDiagnosticReason.HANDLER_UNAVAILABLE))
        } catch (t: Throwable) {
            ActionResult(false, "Unable to send alarm request", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "exception=${t.javaClass.simpleName}")
        }
    }

    private fun startTimer(parameters: ActionParameters): ActionResult {
        val durationSeconds = parameters.timerDurationSeconds
        // Bounded duration: 1 second up to 24 hours (86400 seconds)
        if (durationSeconds < 1 || durationSeconds > 86400) {
            return ActionResult(false, "Invalid timer duration (must be 1s to 24h)", diagnostic = ActionDiagnostic(ActionDiagnosticReason.INVALID_INPUT))
        }

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, durationSeconds)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            if (parameters.timerMessage.isNotBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, parameters.timerMessage.trim())
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        if (intentResolver(context, intent) == null) {
            return ActionResult(false, "No Clock application available to handle timer start", diagnostic = ActionDiagnostic(ActionDiagnosticReason.HANDLER_UNAVAILABLE))
        }

        return try {
            activityStarter(context, intent)
            ActionResult(true, "Timer request sent; scheduling not verified", ActionResultCode.REQUEST_UNVERIFIED)
        } catch (_: ActivityNotFoundException) {
            ActionResult(false, "No Clock application available to handle timer start", diagnostic = ActionDiagnostic(ActionDiagnosticReason.HANDLER_UNAVAILABLE))
        } catch (t: Throwable) {
            ActionResult(false, "Unable to send timer request", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "exception=${t.javaClass.simpleName}")
        }
    }
}
