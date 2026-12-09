package com.flowpilot.app.engine

import com.flowpilot.app.data.model.TriggerDefinition.Schedule
import com.flowpilot.app.data.model.isValidTriggerDefinition
import com.google.common.truth.Truth.assertThat
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Test

class IntervalScheduleTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private fun next(c: Schedule, time: String) = nextIntervalOccurrence(c, Instant.parse(time), zone)

    @Test fun inclusiveEndAndOvernightDays() {
        val daily = Schedule(intervalMinutes = 30, windowStartMinute = 360, windowEndMinute = 450)
        assertThat(next(daily, "2027-03-29T05:00:00Z")).isEqualTo(Instant.parse("2027-03-29T05:30:00Z"))
        val overnight = Schedule(scheduledDays = setOf(1), intervalMinutes = 60, windowStartMinute = 1380, windowEndMinute = 60)
        assertThat(next(overnight, "2027-03-29T22:00:00Z")).isEqualTo(Instant.parse("2027-03-29T23:00:00Z"))
        assertThat(next(overnight, "2027-03-29T23:00:00Z")).isEqualTo(Instant.parse("2027-04-05T21:00:00Z"))
    }
    @Test fun dstForwardAndBackwardUseElapsedTime() {
        val c = Schedule(intervalMinutes = 1)
        assertThat(next(c, "2027-03-28T00:59:00Z")).isEqualTo(Instant.parse("2027-03-28T01:00:00Z"))
        assertThat(next(c, "2027-10-31T00:59:00Z")).isEqualTo(Instant.parse("2027-10-31T01:00:00Z"))
    }
    @Test fun windowStartInsideDstGapBeginsAtFirstRealMinute() {
        val c = Schedule(scheduledDays = setOf(7), intervalMinutes = 5, windowStartMinute = 150, windowEndMinute = 195)
        // 2027-03-28: 02:00 -> 03:00 local (Sunday). Real window minutes are 03:00-03:15 (01:00Z-01:15Z).
        assertThat(next(c, "2027-03-27T12:00:00Z")).isEqualTo(Instant.parse("2027-03-28T01:00:00Z"))
        assertThat(next(c, "2027-03-28T01:00:00Z")).isEqualTo(Instant.parse("2027-03-28T01:05:00Z"))
        assertThat(next(c, "2027-03-28T01:15:00Z")).isEqualTo(Instant.parse("2027-04-04T00:30:00Z"))
    }
    @Test fun windowEntirelyInsideDstGapHasNoOccurrence() {
        val c = Schedule(scheduledDays = setOf(7), intervalMinutes = 5, windowStartMinute = 130, windowEndMinute = 160)
        assertThat(next(c, "2027-03-27T12:00:00Z")).isEqualTo(Instant.parse("2027-04-04T00:10:00Z"))
    }
    @Test fun claimsOnlyLatestRecentAndSuppressesRollback() {
        val w = IntervalScheduleWindow(); val c = listOf(Schedule(intervalMinutes = 1))
        val start = Instant.parse("2027-03-28T00:59:00Z")
        w.reset(start, zone)
        assertThat(w.advance(start.plusSeconds(600), zone, c).single().second).isEqualTo(start.plusSeconds(600))
        assertThat(w.advance(start.plusSeconds(300), zone, c)).isEmpty()
        assertThat(w.advance(start.plusSeconds(600), zone, c)).isEmpty()
    }
    @Test fun occurrenceOlderThanFiveMinutesIsNotReplayed() {
        val w = IntervalScheduleWindow()
        val atMidnight = Instant.parse("2027-03-27T23:00:00Z")
        w.reset(atMidnight.minusSeconds(1), zone)
        assertThat(w.advance(atMidnight.plusSeconds(301), zone, listOf(Schedule(intervalMinutes = 60)))).isEmpty()
    }
    @Test fun validationAndRoundTrip() {
        val c = Schedule(scheduledDays = setOf(1, 7), intervalMinutes = 5, windowStartMinute = 60, windowEndMinute = 120)
        assertThat(c.isValidTriggerDefinition()).isTrue()
        assertThat(c.copy(intervalMinutes = 0).isValidTriggerDefinition()).isFalse()
        assertThat(c.copy(windowEndMinute = 60).isValidTriggerDefinition()).isFalse()
        assertThat(Json.decodeFromString<Schedule>(Json.encodeToString(c))).isEqualTo(c)
    }
}
