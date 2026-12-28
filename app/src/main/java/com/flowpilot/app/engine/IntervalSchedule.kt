package com.flowpilot.app.engine

import com.flowpilot.app.data.model.TriggerDefinition
import com.flowpilot.app.data.model.validIntervalConfig
import java.time.Instant
import java.time.ZoneId

/** The first occurrence strictly after [after], or null for an invalid configuration. */
fun nextIntervalOccurrence(config: TriggerDefinition.Schedule, after: Instant, zone: ZoneId): Instant? {
    val interval = config.intervalMinutes ?: return null
    if (!validIntervalConfig(interval, config.windowStartMinute, config.windowEndMinute) ||
        config.scheduledDays.any { it !in 1..7 }) return null
    val localDate = after.atZone(zone).toLocalDate()
    var best: Instant? = null
    for (offset in -1L..8L) {
        val date = localDate.plusDays(offset)
        if (config.scheduledDays.isNotEmpty() && date.dayOfWeek.value !in config.scheduledDays) continue
        val startMinute = config.windowStartMinute ?: 0
        val endMinute = config.windowEndMinute
        val anchorLocal = date.atStartOfDay().plusMinutes(startMinute.toLong())
        // A window start inside a DST gap begins at the first real instant after the gap. atZone would shift
        // it by the whole gap length (02:30 -> 03:30) and could skip real minutes still inside the window.
        val gap = zone.rules.getTransition(anchorLocal)?.takeIf { it.isGap }
        val anchor = (gap?.instant ?: anchorLocal.atZone(zone).toInstant())
        val endDate = if (endMinute != null && startMinute > endMinute) date.plusDays(1) else date
        val endLocal = if (endMinute == null) date.plusDays(1).atStartOfDay() else endDate.atStartOfDay().plusMinutes(endMinute.toLong())
        val step = interval * 60L
        var n = maxOf(0L, java.time.Duration.between(anchor, after).seconds / step)
        // Division truncates toward zero; start one step back so fractional seconds are handled.
        n = maxOf(0L, n - 1)
        while (true) {
            val candidate = anchor.plusSeconds(n * step)
            if (best != null && candidate >= best) break
            val local = candidate.atZone(zone).toLocalDateTime()
            if (local.toLocalDate().isAfter(endDate.plusDays(1)) || candidate.isAfter(endLocal.atZone(zone).toInstant().plusSeconds(7200))) break
            val inside = local >= anchorLocal && if (endMinute == null) local < endLocal else local <= endLocal
            if (inside && candidate > after) {
                best = candidate
                break
            }
            n++
        }
    }
    return best
}

/** Claims at most one recent occurrence per poll. The watermark survives clock rollback. */
internal class IntervalScheduleWindow {
    private var watermark: Instant? = null
    private var zone: ZoneId? = null

    fun reset(now: Instant, currentZone: ZoneId) { watermark = now; zone = currentZone }

    fun advance(now: Instant, currentZone: ZoneId, configs: List<TriggerDefinition.Schedule>): List<Pair<Int, Instant>> {
        val previous = watermark
        if (previous == null || zone != currentZone) {
            watermark = if (previous != null && previous > now) previous else now
            zone = currentZone
            return emptyList()
        }
        if (now <= previous) return emptyList()
        watermark = now
        val since = maxOf(previous, now.minusSeconds(300).minusNanos(1))
        return configs.mapIndexedNotNull { index, config ->
            var next = nextIntervalOccurrence(config, since, currentZone)
            var latest: Instant? = null
            while (next != null && next <= now) {
                latest = next
                next = nextIntervalOccurrence(config, next, currentZone)
            }
            latest?.let { index to it }
        }
    }

    /**
     * Claims due interval occurrences for an explicit AlarmManager wakeup targeting [scheduledAt].
     * Preserves watermark monotonicity while allowing a cold start or Doze-delayed alarm to fire
     * its target occurrence without replaying already-claimed ones.
     */
    fun claimAlarm(
        scheduledAt: Instant,
        now: Instant,
        currentZone: ZoneId,
        configs: List<TriggerDefinition.Schedule>,
        maxCatchUpSeconds: Long = MAX_ALARM_CATCH_UP_SECONDS,
    ): List<Pair<Int, Instant>> {
        val previous = watermark
        val previousZone = zone
        if (now < scheduledAt) {
            if (previous == null) {
                watermark = now
                zone = currentZone
            }
            return emptyList()
        }
        val earliestAllowed = now.minusSeconds(maxCatchUpSeconds.coerceAtLeast(0L))
        val targetFloor = maxOf(scheduledAt, earliestAllowed).minusNanos(1)
        val since = if (previous != null && previousZone == currentZone) {
            maxOf(previous, targetFloor)
        } else {
            targetFloor
        }
        watermark = if (previous != null && previous > now) previous else now
        zone = currentZone
        if (now <= since) return emptyList()
        return configs.mapIndexedNotNull { index, config ->
            var next = nextIntervalOccurrence(config, since, currentZone)
            var latest: Instant? = null
            while (next != null && next <= now) {
                latest = next
                next = nextIntervalOccurrence(config, next, currentZone)
            }
            latest?.let { index to it }
        }
    }

    companion object {
        const val MAX_ALARM_CATCH_UP_SECONDS = 3_600L
    }
}
