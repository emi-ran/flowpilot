package com.flowpilot.app.engine

import com.flowpilot.app.data.model.Automation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Two taps that had the shape of a double tap on the back.
 * [timeNs] is the second tap, [seenNs] the newest sample when it was recognised (both sensor time),
 * [strength] the softer of the two taps in m/s^2 and [strongEnough] whether it met the threshold.
 */
data class DoubleTap(val timeNs: Long, val seenNs: Long, val strength: Float, val strongEnough: Boolean)

/**
 * Streaming "double tap on the back" detector over accelerometer and gyroscope samples.
 *
 * A tap on the back is a short positive (screen-outward) z spike in high-passed acceleration. A double
 * tap is two of them 0.12-0.32 s apart, similar in strength and dominating x/y, with quiet before,
 * between and after, while the phone is neither turning nor lying on a table.
 *
 * Samples of both sensors may arrive in separate batches; each stream only has to be in time order.
 * Memory is bounded to a few seconds. Not thread safe except for [threshold].
 */
class DoubleTapDetector(
    threshold: Float = Automation.DEFAULT_TAP_STRENGTH,
    private val onDoubleTap: (DoubleTap) -> Unit,
) {
    @Volatile
    var threshold: Float = threshold

    private class Point(val timeNs: Long, val z: Float, val xy: Float) {
        val envelope = max(abs(z), xy)
    }

    private class Turn(val timeNs: Long, val rate: Float)

    private val points = ArrayDeque<Point>()
    private val turns = ArrayDeque<Turn>()

    /** Absolute sample number of points[0]; peaks are kept by absolute number. */
    private var first = 0
    private var nextCandidate = 0
    private val undecided = ArrayDeque<Int>()
    private val earlier = ArrayDeque<Int>()

    private val previousRaw = FloatArray(3)
    private val filtered = FloatArray(3)
    private var lastStrongNs: Long? = null
    private var lastWeakNs: Long? = null

    fun accelerometer(timeNs: Long, x: Float, y: Float, z: Float) {
        val previous = points.lastOrNull()
        if (previous != null && (timeNs <= previous.timeNs || timeNs - previous.timeNs > MAX_GAP_NS)) reset()
        val last = points.lastOrNull()
        val raw = floatArrayOf(x, y, z)
        // High pass from the real sample interval; the first sample only primes the filter.
        val keep = last?.let { (1.0 / (1.0 + 2 * PI * CUTOFF_HZ * (timeNs - it.timeNs) / 1e9)).toFloat() }
        for (axis in 0..2) {
            filtered[axis] = if (keep == null) 0f else keep * (filtered[axis] + raw[axis] - previousRaw[axis])
            previousRaw[axis] = raw[axis]
        }
        points.addLast(Point(timeNs, filtered[2], max(abs(filtered[0]), abs(filtered[1]))))
        while (timeNs - points.first().timeNs > HISTORY_NS) {
            points.removeFirst()
            first++
        }
        advance()
    }

    fun gyroscope(timeNs: Long, x: Float, y: Float, z: Float) {
        val previous = turns.lastOrNull()
        if (previous != null && timeNs <= previous.timeNs) turns.clear()
        turns.addLast(Turn(timeNs, max(abs(x), max(abs(y), abs(z)))))
        while (timeNs - turns.first().timeNs > HISTORY_NS) turns.removeFirst()
        advance()
    }

    private fun reset() {
        points.clear()
        undecided.clear()
        earlier.clear()
        first = 0
        nextCandidate = 0
    }

    private fun point(index: Int) = points[index - first]

    private fun advance() {
        if (points.size < 2) return
        val interval = (points.last().timeNs - points.first().timeNs) / 1e9 / (points.size - 1)
        val end = first + points.size
        if (interval > MAX_INTERVAL_S) {
            // Too slow to resolve a tap.
            undecided.clear()
            earlier.clear()
            nextCandidate = end
            return
        }
        fun samples(seconds: Double) = max(1, (seconds / interval).roundToInt())

        val half = samples(0.045)
        while (nextCandidate + half < end) {
            val index = nextCandidate++
            if (index - half < first) continue
            val z = point(index).z
            if (z >= FLOOR && (index - half..index + half).all { abs(point(it).z) <= z }) undecided.addLast(index)
        }

        while (undecided.isNotEmpty()) {
            val second = undecided.first()
            if (second < first) {
                undecided.removeFirst()
                continue
            }
            // Wait for the quiet period after the second tap and for the gyroscope to catch up.
            if (second + samples(0.3) >= end) return
            val secondNs = point(second).timeNs
            if ((turns.lastOrNull()?.timeNs ?: Long.MIN_VALUE) < secondNs) return
            undecided.removeFirst()
            while (earlier.isNotEmpty() &&
                (earlier.first() < first || secondNs - point(earlier.first()).timeNs > MAX_PAIR_NS)
            ) {
                earlier.removeFirst()
            }
            earlier.forEach { evaluate(it, second, ::samples) }
            earlier.addLast(second)
        }
    }

    private fun evaluate(a: Int, b: Int, samples: (Double) -> Int) {
        // Not enough history to know the phone was quiet before.
        val preStart = a - samples(0.35)
        if (preStart < first) return
        val one = point(a)
        val two = point(b)
        if (two.timeNs - one.timeNs < MIN_PAIR_NS) return
        val low = min(one.z, two.z)
        if (max(one.z, two.z) / low > MAX_UNEVEN) return
        fun peakOf(range: IntRange, value: (Point) -> Float) = range.maxOfOrNull { value(point(it)) } ?: 0f
        val around = samples(0.015)
        if (peakOf(a - around..a + around) { it.xy } > one.z * AXIS_RATIO) return
        if (peakOf(b - around..b + around) { it.xy } > two.z * AXIS_RATIO) return

        val preEnd = a - samples(0.03)
        if (peakOf(preStart until preEnd) { it.envelope } > low * QUIET_BEFORE) return
        var count = 0
        var sum = 0f
        var fastest = 0f
        val from = point(preStart).timeNs
        val to = point(preEnd).timeNs
        for (turn in turns) {
            if (turn.timeNs < from || turn.timeNs >= to) continue
            count++
            sum += turn.rate
            fastest = max(fastest, turn.rate)
        }
        if (count == 0 || fastest > MAX_TURN || sum / count < TABLE_STILLNESS) return

        if (peakOf(a + samples(0.06) until b - samples(0.035)) { it.envelope } > low * QUIET_AFTER) return
        if (peakOf(b + samples(0.07) until b + samples(0.3)) { it.envelope } > low * QUIET_AFTER) return

        val strong = low >= threshold
        val previous = if (strong) lastStrongNs else lastWeakNs
        if (previous != null && two.timeNs - previous <= REPEAT_NS) return
        if (strong) lastStrongNs = two.timeNs else lastWeakNs = two.timeNs
        onDoubleTap(DoubleTap(two.timeNs, points.last().timeNs, low, strong))
    }

    companion object {
        /** Softest pair still described as "a tap that was too weak". */
        private const val FLOOR = 0.5f
        private const val CUTOFF_HZ = 25.0
        /** 100 Hz, with a little room for timestamp rounding. */
        private const val MAX_INTERVAL_S = 0.01005
        private const val MAX_GAP_NS = 50_000_000L
        private const val HISTORY_NS = 3_000_000_000L
        private const val MIN_PAIR_NS = 120_000_000L
        private const val MAX_PAIR_NS = 320_000_000L
        private const val REPEAT_NS = 600_000_000L
        private const val MAX_UNEVEN = 3.2f
        private const val AXIS_RATIO = 0.7f
        private const val QUIET_BEFORE = 0.45f
        private const val QUIET_AFTER = 0.6f
        /** rad/s: faster means the phone is being turned. */
        private const val MAX_TURN = 0.8f
        /** rad/s: a phone this still is lying on something, not held. */
        private const val TABLE_STILLNESS = 0.012f

        fun clampThreshold(value: Float): Float =
            if (!value.isFinite()) Automation.DEFAULT_TAP_STRENGTH
            else value.coerceIn(Automation.MIN_TAP_STRENGTH, Automation.MAX_TAP_STRENGTH)
    }
}
