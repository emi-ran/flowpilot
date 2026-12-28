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
    private class Entry(val scheduledAtMs: Long, val wakeLock: ScheduleWakeLock?)

    private val pending = ArrayDeque<Entry>()

    /** Takes ownership of [wakeLock]: it is released when the entry is drained or dropped. */
    @Synchronized
    fun record(scheduledAtMs: Long, wakeLock: ScheduleWakeLock? = null) {
        if (scheduledAtMs <= 0L) {
            wakeLock?.release()
            return
        }
        pending.addLast(Entry(scheduledAtMs, wakeLock))
        while (pending.size > MAX_PENDING) pending.removeFirst().wakeLock?.release()
    }

    @Synchronized
    fun hasPending(): Boolean = pending.isNotEmpty()

    /** Pending targets plus the wake locks the caller must release once their rules have started. */
    @Synchronized
    fun drainAll(): Drained {
        val drained = Drained(pending.map { it.scheduledAtMs }.distinct(), pending.mapNotNull { it.wakeLock })
        pending.clear()
        return drained
    }

    @Synchronized
    fun clear() {
        drainAll().release()
    }

    class Drained(val scheduledAtMs: List<Long>, private val wakeLocks: List<ScheduleWakeLock>) {
        fun release() = wakeLocks.forEach { it.release() }
    }

    private const val MAX_PENDING = 16
}

/**
 * Keeps the CPU awake for one piece of schedule work. Each holder has its own lock, so a rule that
 * finishes early never cuts off another one. [MAX_HOLD_MS] is only a limit for work that never reports back.
 */
internal class ScheduleWakeLock private constructor(private val lock: PowerManager.WakeLock) {
    fun release() {
        // The timeout may release the lock between the check and the call.
        runCatching { if (lock.isHeld) lock.release() }
    }

    companion object {
        const val MAX_HOLD_MS = 60_000L

        fun acquire(context: Context): ScheduleWakeLock? = runCatching {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FlowPilot:ScheduleAlarm")?.let {
                it.setReferenceCounted(false)
                it.acquire(MAX_HOLD_MS)
                ScheduleWakeLock(it)
            }
        }.getOrNull()
    }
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

        // Covers the gap until the engine picks the alarm up; rules then hold their own lock.
        val wakeLock = if (isAlarmFire) ScheduleWakeLock.acquire(app) else null

        val scheduledAtMs = if (isAlarmFire) {
            val extra = intent.getLongExtra(ScheduleAlarmScheduler.EXTRA_SCHEDULED_AT_MS, -1L)
            if (extra > 0L) extra else Instant.now().truncatedTo(ChronoUnit.MINUTES).toEpochMilli()
        } else {
            -1L
        }

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            var handedOff = false
            try {
                val repository = AutomationRepository(app)
                if (repository.isEngineEnabled.first()) {
                    if (isAlarmFire) {
                        val outcome = AutomationService.handleScheduleAlarm(app, scheduledAtMs, wakeLock)
                        handedOff = outcome != AutomationService.ScheduleAlarmOutcome.DISABLED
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
                        // Rescheduling below would otherwise replace a target that is still undelivered.
                        ScheduleAlarmScheduler.handOffOverdue(app, Instant.now())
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
                if (!handedOff) wakeLock?.release()
                try { pending.finish() } catch (_: Throwable) {}
            }
        }
    }

    private companion object {
        const val TAG = "ScheduleAlarmReceiver"
        // Alarm broadcasts run in the background queue, which allows 60 s before an ANR.
        const val FALLBACK_EXECUTION_TIMEOUT_MS = 45_000L
    }
}
