package com.flowpilot.app.engine

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import com.flowpilot.app.data.AutomationRepository
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * In-process handoff of AlarmManager schedule wakeups to [AutomationEngine].
 * Keeps the alarm's target timestamp across a cold service start so [ScheduleWindow] and
 * [IntervalScheduleWindow] claim the due occurrence instead of silently discarding it as startup replay.
 */
internal object ScheduleAlarmHandoff {
    private val pendingScheduledAtMs = ArrayDeque<Long>()

    @Synchronized
    fun record(scheduledAtMs: Long) {
        if (scheduledAtMs <= 0L) return
        if (pendingScheduledAtMs.lastOrNull() == scheduledAtMs) return
        pendingScheduledAtMs.addLast(scheduledAtMs)
        while (pendingScheduledAtMs.size > MAX_PENDING) pendingScheduledAtMs.removeFirst()
    }

    @Synchronized
    fun hasPending(): Boolean = pendingScheduledAtMs.isNotEmpty()

    @Synchronized
    fun drainAll(): List<Long> {
        if (pendingScheduledAtMs.isEmpty()) return emptyList()
        val drained = pendingScheduledAtMs.toList()
        pendingScheduledAtMs.clear()
        return drained
    }

    @Synchronized
    fun clear() {
        pendingScheduledAtMs.clear()
    }

    private const val MAX_PENDING = 16
}

/**
 * Receives the schedule alarm (and clock / timezone / exact-alarm-permission changes), keeps the
 * CPU awake long enough for the engine to run due rules, notifies or starts the engine service
 * (with a bounded one-shot fallback if the OS blocks background FGS start), and arms the next alarm.
 */
class ScheduleAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val action = intent.action ?: return
        val isAlarmFire = action == ScheduleAlarmScheduler.ACTION_FIRE
        if (!isAlarmFire &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED &&
            action != AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        ) return

        val wakeLock = if (isAlarmFire) {
            // Keeps the CPU awake while the engine wakes, evaluates rules, and dispatches actions.
            val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FlowPilot:ScheduleAlarm")?.apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_MS)
            }
        } else {
            null
        }

        val scheduledAtMs = if (isAlarmFire) {
            val extra = intent.getLongExtra(ScheduleAlarmScheduler.EXTRA_SCHEDULED_AT_MS, -1L)
            if (extra > 0L) extra else Instant.now().truncatedTo(ChronoUnit.MINUTES).toEpochMilli()
        } else {
            -1L
        }

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = AutomationRepository(app)
                if (repository.isEngineEnabled.first()) {
                    if (isAlarmFire) {
                        val outcome = AutomationService.handleScheduleAlarm(app, scheduledAtMs)
                        if (outcome == AutomationService.ScheduleAlarmOutcome.SERVICE_START_BLOCKED) {
                            Log.w(TAG, "Background service start blocked on schedule alarm; running bounded fallback")
                            val authorization = AutomationService.authorizeEventExecution(app)
                            if (authorization != null) {
                                withTimeoutOrNull(FALLBACK_EXECUTION_TIMEOUT_MS) {
                                    AutomationEngine(app).executeScheduledAlarmFallback(authorization)
                                }
                            }
                            // Ensure fallback never leaves stale pending timestamps if timed out early.
                            ScheduleAlarmHandoff.clear()
                        }
                    } else {
                        AutomationService.reconcileEnabledIfStopped(app)
                    }
                    ScheduleAlarmScheduler.reschedule(app, repository.automations.first())
                } else {
                    ScheduleAlarmHandoff.clear()
                    ScheduleAlarmScheduler.cancel(app)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Schedule alarm handling failed (${t.javaClass.simpleName})")
            } finally {
                if (!isAlarmFire && wakeLock?.isHeld == true) {
                    try { wakeLock.release() } catch (_: Throwable) {}
                }
                try { pending.finish() } catch (_: Throwable) {}
            }
        }
    }

    private companion object {
        const val TAG = "ScheduleAlarmReceiver"
        const val WAKE_LOCK_MS = 60_000L
        const val FALLBACK_EXECUTION_TIMEOUT_MS = 8_000L
    }
}
