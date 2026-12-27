package com.flowpilot.app.engine

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** In-memory, at-most-once local minutes; startup skips replay, rollback keeps high-water mark. */
internal class ScheduleWindow {
    private var lastMinute: LocalDateTime? = null

    fun advance(now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): List<LocalDateTime> {
        val minute = now.truncatedTo(ChronoUnit.MINUTES)
        val previous = lastMinute
        if (previous != null && minute <= previous) return emptyList()
        lastMinute = minute // Claim before actions: failures/cancellation must not replay side effects.
        if (previous == null) return emptyList()
        // ponytail: catch up only last five minutes; durable/offline schedules need persisted claims.
        val first = maxOf(previous.plusMinutes(1), minute.minusMinutes(4))
        return generateSequence(first) { it.plusMinutes(1) }
            .takeWhile { it <= minute }
            // A forward clock change (DST) skips local times; those were never missed.
            .filter { zone.rules.getValidOffsets(it).isNotEmpty() }
            .toList()
    }

    /**
     * Claims due minutes for an AlarmManager wakeup targeting [scheduledAt] through [now].
     * Unlike passive startup priming, an explicit alarm must run its target minute even on a
     * cold service start or when Doze/inexact delivery delayed the wakeup past the 5-minute
     * poll catch-up cap. Minutes already claimed in this window are never replayed.
     */
    fun claimAlarm(
        scheduledAt: LocalDateTime,
        now: LocalDateTime,
        zone: ZoneId = ZoneId.systemDefault(),
        maxCatchUpMinutes: Long = MAX_ALARM_CATCH_UP_MINUTES,
    ): List<LocalDateTime> {
        val targetMinute = scheduledAt.truncatedTo(ChronoUnit.MINUTES)
        val nowMinute = now.truncatedTo(ChronoUnit.MINUTES)
        val previous = lastMinute
        if (nowMinute < targetMinute) {
            if (previous == null) lastMinute = nowMinute
            return emptyList()
        }
        val earliestAllowed = nowMinute.minusMinutes(maxCatchUpMinutes.coerceAtLeast(0L))
        val lowerBound = maxOf(targetMinute, earliestAllowed)
        val first = if (previous != null) maxOf(previous.plusMinutes(1), lowerBound) else lowerBound
        lastMinute = if (previous != null && previous > nowMinute) previous else nowMinute
        if (first > nowMinute) return emptyList()
        return generateSequence(first) { it.plusMinutes(1) }
            .takeWhile { it <= nowMinute }
            .filter { zone.rules.getValidOffsets(it).isNotEmpty() }
            .toList()
    }

    companion object {
        const val MAX_ALARM_CATCH_UP_MINUTES = 60L
    }
}
