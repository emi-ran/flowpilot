package com.flowpilot.app.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.TriggerDefinition
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.data.model.triggerViews
import java.time.Instant
import java.time.ZoneId

/**
 * Wakes the device for the next TIME_SCHEDULE occurrence. The engine's 500 ms coroutine loop
 * cannot run while the CPU sleeps (screen off / Doze), so a single AlarmManager alarm is kept
 * armed for the earliest upcoming fixed-time or interval occurrence. Exact alarms are used when
 * allowed, but not [AlarmManager.setAlarmClock]: that would show every rule as the phone's next
 * alarm. In Doze the system may therefore space frequent alarms several minutes apart.
 * [ScheduleAlarmReceiver] passes the scheduled target timestamp to the engine so
 * cold starts and delayed wakeups do not drop the due minute.
 */
object ScheduleAlarmScheduler {
    private const val TAG = "ScheduleAlarm"
    const val ACTION_FIRE = "com.flowpilot.app.action.SCHEDULE_ALARM"
    const val EXTRA_SCHEDULED_AT_MS = "com.flowpilot.app.extra.SCHEDULED_AT_MS"
    private const val REQUEST_CODE = 7001
    // Fire just after the boundary so ScheduleWindow's minute truncation always sees the new minute.
    private const val BOUNDARY_PAD_MS = 1_000L

    private const val PREFS_NAME = "schedule_alarm"
    // Target of the armed alarm. Persisted because the process can die before a delayed alarm arrives.
    private const val KEY_ARMED_AT_MS = "armed_at_ms"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Hands an armed target that is already due to [ScheduleAlarmHandoff]. The engine can run before a
     * delayed alarm is delivered, also in a new process; without this it would move past the target,
     * arm the next one and drop the due rule.
     */
    @Synchronized
    internal fun handOffOverdue(context: Context, now: Instant): Boolean {
        val prefs = prefs(context)
        val armed = prefs.getLong(KEY_ARMED_AT_MS, -1L)
        if (armed <= 0L || armed > now.toEpochMilli()) return false
        // Written before the rule runs, so a crash in between cannot run it twice.
        prefs.edit().remove(KEY_ARMED_AT_MS).commit()
        ScheduleAlarmHandoff.record(armed)
        return true
    }

    /** Earliest enabled schedule occurrence strictly after [now], or null if there is none. */
    internal fun nextOccurrence(rules: List<Automation>, now: Instant, zone: ZoneId): Instant? {
        val schedules = rules.triggerViews().filter { it.enabled && it.triggerEvent == TriggerEvent.TIME_SCHEDULE }
        var best: Instant? = null
        for (rule in schedules) {
            val candidate = if (rule.intervalMinutes != null) {
                nextIntervalOccurrence(
                    TriggerDefinition.Schedule(
                        rule.scheduledMinute, rule.scheduledDays, rule.intervalMinutes,
                        rule.windowStartMinute, rule.windowEndMinute,
                    ),
                    now, zone,
                )
            } else {
                nextFixedOccurrence(rule.scheduledMinute, rule.scheduledDays, now, zone)
            }
            if (candidate != null && (best == null || candidate < best)) best = candidate
        }
        return best
    }

    internal fun nextFixedOccurrence(minuteOfDay: Int, days: Set<Int>, now: Instant, zone: ZoneId): Instant? {
        if (minuteOfDay !in 0..1439) return null
        val today = now.atZone(zone).toLocalDate()
        for (offset in 0L..8L) {
            val date = today.plusDays(offset)
            if (days.isNotEmpty() && date.dayOfWeek.value !in days) continue
            val local = date.atTime(minuteOfDay / 60, minuteOfDay % 60)
            // A local time skipped by a DST jump never happens; the engine skips it too.
            if (zone.rules.getValidOffsets(local).isEmpty()) continue
            val instant = local.atZone(zone).toInstant()
            if (instant > now) return instant
        }
        return null
    }

    /** Arms (or clears) the alarm for the current rule set. Safe to call as often as needed. */
    @Synchronized
    fun reschedule(context: Context, rules: List<Automation>, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()) {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val next = nextOccurrence(rules, now, zone)
        if (next == null) {
            cancel(app)
            return
        }
        val scheduledAtMs = next.toEpochMilli()
        val triggerAt = scheduledAtMs + BOUNDARY_PAD_MS
        val pi = pendingIntent(app, scheduledAtMs)
        prefs(app).edit().putLong(KEY_ARMED_AT_MS, scheduledAtMs).apply()
        try {
            if (canScheduleExact(am)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                // Exact alarm access not granted: still wakes the device, but the system may delay it.
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm denied, using inexact alarm")
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    @Synchronized
    fun cancel(context: Context) {
        val app = context.applicationContext
        prefs(app).edit().remove(KEY_ARMED_AT_MS).apply()
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(pendingIntent(app))
    }

    fun canScheduleExact(context: Context): Boolean {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return canScheduleExact(am)
    }

    /** Opens "Alarms & reminders" for this app (Android 12+). Null on older versions. */
    fun exactAlarmSettingsIntent(context: Context): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else null

    private fun canScheduleExact(am: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()

    private fun pendingIntent(context: Context, scheduledAtMs: Long? = null): PendingIntent {
        val intent = Intent(context, ScheduleAlarmReceiver::class.java).setAction(ACTION_FIRE)
        if (scheduledAtMs != null) {
            intent.putExtra(EXTRA_SCHEDULED_AT_MS, scheduledAtMs)
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
