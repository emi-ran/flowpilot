package com.flowpilot.app.engine

import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.datastore.preferences.core.edit
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.TriggerDefinition
import com.flowpilot.app.data.model.TriggerEvent
import com.google.common.truth.Truth.assertThat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScheduleAlarmTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @After
    fun clean() = runTest {
        ScheduleAlarmHandoff.clear()
        ScheduleAlarmScheduler.cancel(context)
        AutomationService.setEnabled(context, false)
        AutomationRepository(context).rawDataStore.edit { it.clear() }
    }

    @Test
    fun scheduleWindow_claimAlarm_runsTargetMinuteOnColdStartWithoutReplay() {
        val window = ScheduleWindow()
        val zone = ZoneId.of("Europe/Istanbul")
        val target = LocalDateTime.of(2026, 12, 22, 7, 0, 0)
        val now = LocalDateTime.of(2026, 12, 22, 7, 0, 1)

        val claimed = window.claimAlarm(target, now, zone)
        assertThat(claimed).containsExactly(LocalDateTime.of(2026, 12, 22, 7, 0))
        // Subsequent poll ticks in the same minute must not replay 07:00.
        assertThat(window.advance(now.plusSeconds(1), zone)).isEmpty()
        assertThat(window.claimAlarm(target, now.plusSeconds(2), zone)).isEmpty()
    }

    @Test
    fun scheduleWindow_claimAlarm_catchesUpDozeDelayBeyondFiveMinutePollCap() {
        val window = ScheduleWindow()
        val zone = ZoneId.of("Europe/Istanbul")
        window.advance(LocalDateTime.of(2026, 12, 22, 2, 15), zone)

        val target = LocalDateTime.of(2026, 12, 22, 7, 0, 0)
        val delayedNow = LocalDateTime.of(2026, 12, 22, 7, 12, 3)

        val claimed = window.claimAlarm(target, delayedNow, zone)
        assertThat(claimed.first()).isEqualTo(LocalDateTime.of(2026, 12, 22, 7, 0))
        assertThat(claimed.last()).isEqualTo(LocalDateTime.of(2026, 12, 22, 7, 12))
        assertThat(claimed).hasSize(13)
    }

    @Test
    fun scheduleWindow_claimAlarm_neverReplaysAlreadyClaimedMinuteOrEarlyWake() {
        val zone = ZoneId.of("Europe/Istanbul")
        val target = LocalDateTime.of(2026, 12, 22, 7, 0, 0)

        // Already claimed by regular poll loop before alarm arrived.
        val warm = ScheduleWindow()
        warm.advance(LocalDateTime.of(2026, 12, 22, 6, 59), zone)
        assertThat(warm.advance(LocalDateTime.of(2026, 12, 22, 7, 0), zone))
            .containsExactly(LocalDateTime.of(2026, 12, 22, 7, 0))
        assertThat(warm.claimAlarm(target, LocalDateTime.of(2026, 12, 22, 7, 0, 1), zone)).isEmpty()

        // Early wakeup before the target minute must not fire early.
        val early = ScheduleWindow()
        assertThat(early.claimAlarm(target, LocalDateTime.of(2026, 12, 22, 6, 59, 59), zone)).isEmpty()
    }

    @Test
    fun scheduleWindow_claimAlarm_capsVeryStaleAlarmReplay() {
        val window = ScheduleWindow()
        val zone = ZoneId.of("Europe/Istanbul")
        val target = LocalDateTime.of(2026, 12, 22, 7, 0, 0)
        val muchLater = LocalDateTime.of(2026, 12, 22, 10, 0, 0)

        val claimed = window.claimAlarm(target, muchLater, zone)
        assertThat(claimed).doesNotContain(LocalDateTime.of(2026, 12, 22, 7, 0))
        assertThat(claimed.first()).isEqualTo(LocalDateTime.of(2026, 12, 22, 9, 0))
    }

    @Test
    fun intervalScheduleWindow_claimAlarm_runsDueOccurrenceOnColdStartWithoutReplay() {
        val zone = ZoneId.of("Europe/Istanbul")
        val config = TriggerDefinition.Schedule(intervalMinutes = 30)
        val target = ZonedDateTime.of(2026, 12, 22, 7, 0, 0, 0, zone).toInstant()
        val now = target.plusSeconds(1)

        val window = IntervalScheduleWindow()
        val claimed = window.claimAlarm(target, now, zone, listOf(config))
        assertThat(claimed).containsExactly(0 to target)
        assertThat(window.advance(now.plusSeconds(1), zone, listOf(config))).isEmpty()
    }

    @Test
    fun scheduler_armsAlarmClockWithTargetTimestampAndCancelsWhenDisabled() {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAm = shadowOf(am)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)

        val zone = ZoneId.of("Europe/Istanbul")
        val now = ZonedDateTime.of(2026, 12, 22, 6, 30, 0, 0, zone).toInstant()
        val expected = ZonedDateTime.of(2026, 12, 22, 7, 0, 0, 0, zone).toInstant()
        val rule = Automation(
            id = "morning-silent",
            name = "Morning Silent",
            triggerEvent = TriggerEvent.TIME_SCHEDULE,
            scheduledMinute = 7 * 60,
            action = ActionType.SOUND_PROFILE_SILENT,
            enabled = true,
            createdAt = 1L,
        )

        ScheduleAlarmScheduler.reschedule(context, listOf(rule), now = now, zone = zone)

        val alarmClock = am.nextAlarmClock
        assertThat(alarmClock).isNotNull()
        assertThat(alarmClock!!.triggerTime).isEqualTo(expected.toEpochMilli() + 1_000L)
        val scheduled = shadowAm.nextScheduledAlarm
        assertThat(scheduled).isNotNull()
        val intent = shadowOf(scheduled!!.operation).savedIntent
        assertThat(intent.action).isEqualTo(ScheduleAlarmScheduler.ACTION_FIRE)
        assertThat(intent.getLongExtra(ScheduleAlarmScheduler.EXTRA_SCHEDULED_AT_MS, -1L))
            .isEqualTo(expected.toEpochMilli())

        ScheduleAlarmScheduler.cancel(context)
        assertThat(shadowAm.nextScheduledAlarm).isNull()
    }

    @Test
    fun scheduler_fallsBackToInexactWhenExactAlarmPermissionDenied() {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAm = shadowOf(am)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(false)

        val zone = ZoneId.of("Europe/Istanbul")
        val now = ZonedDateTime.of(2026, 12, 22, 6, 30, 0, 0, zone).toInstant()
        val rule = Automation(
            id = "morning-silent",
            name = "Morning Silent",
            triggerEvent = TriggerEvent.TIME_SCHEDULE,
            scheduledMinute = 7 * 60,
            action = ActionType.SOUND_PROFILE_SILENT,
            enabled = true,
            createdAt = 1L,
        )

        ScheduleAlarmScheduler.reschedule(context, listOf(rule), now = now, zone = zone)

        assertThat(am.nextAlarmClock).isNull()
        assertThat(shadowAm.nextScheduledAlarm).isNotNull()
        assertThat(ScheduleAlarmScheduler.canScheduleExact(context)).isFalse()
    }

    @Test
    fun handleScheduleAlarm_reportsBlockedServiceStartAndDisabledCancelsAlarm() = runTest {
        val repository = AutomationRepository(context)
        repository.setEngineEnabled(true)
        val rejecting = object : ContextWrapper(context) {
            override fun startForegroundService(service: Intent): ComponentName? {
                throw SecurityException("Background FGS blocked")
            }
            override fun getSystemService(name: String): Any? =
                if (name == Context.NOTIFICATION_SERVICE) null else super.getSystemService(name)
        }

        val targetMs = Instant.now().toEpochMilli()
        val blocked = AutomationService.handleScheduleAlarm(rejecting, targetMs)
        assertThat(blocked).isEqualTo(AutomationService.ScheduleAlarmOutcome.SERVICE_START_BLOCKED)
        assertThat(ScheduleAlarmHandoff.hasPending()).isTrue()

        AutomationService.setEnabled(context, false)
        assertThat(ScheduleAlarmHandoff.hasPending()).isFalse()
        val disabled = AutomationService.handleScheduleAlarm(rejecting, targetMs)
        assertThat(disabled).isEqualTo(AutomationService.ScheduleAlarmOutcome.DISABLED)
    }

    @Test
    fun executeScheduledAlarmFallback_runsDueFixedScheduleRuleAndRecordsHistory() = runTest {
        val repository = AutomationRepository(context)
        repository.setEngineEnabled(true)
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        val minuteOfDay = now.hour * 60 + now.minute
        val targetMs = now.withSecond(0).withNano(0).atZone(zone).toInstant().toEpochMilli()

        val rule = Automation(
            id = "fallback-silent",
            name = "Fallback Silent",
            triggerEvent = TriggerEvent.TIME_SCHEDULE,
            scheduledMinute = minuteOfDay,
            action = ActionType.SOUND_PROFILE_SILENT,
            enabled = true,
            createdAt = 1L,
        )
        repository.replaceAll(listOf(rule))

        ScheduleAlarmHandoff.record(targetMs)
        val auth = AutomationService.authorizeEventExecution(context)!!
        AutomationEngine(context).executeScheduledAlarmFallback(auth)

        val history = repository.executionHistory.first()
        assertThat(history).hasSize(1)
        assertThat(history.first().ruleId).isEqualTo("fallback-silent")
        assertThat(history.first().trigger).isEqualTo(TriggerEvent.TIME_SCHEDULE.name)
        assertThat(ScheduleAlarmHandoff.hasPending()).isFalse()
    }
}
