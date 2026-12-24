package com.flowpilot.app.engine

/**
 * The editor's "try your shake strength" state. Detection is [ShakeReducer] fed the way
 * [DeviceShakeTracker] feeds it, including the reset when the strength changes; everything else
 * here only describes what happened.
 */
data class ShakeTest(
    override val threshold: Float,
    /** Restarted by every shake, strong enough or not; drives the idle timeout. */
    val lastShakeMs: Long,
    override val status: StrengthTestStatus = StrengthTestStatus.WAITING,
    /** Net acceleration of the latest sample and its recent maximum, in m/s^2 above gravity. */
    override val level: Float = 0f,
    override val peak: Float = 0f,
    override val detections: Int = 0,
    private val detector: ShakeState = ShakeState(),
    private val peakAtMs: Long = 0L,
    private val ignoreUntilMs: Long = 0L,
    /** The movement in progress: null while the phone is at rest. */
    private val burst: Burst? = null,
) : StrengthTest {
    data class Burst(val peak: Float, val detected: Boolean, val lastMoveMs: Long)

    override fun withThreshold(value: Float): ShakeTest {
        val next = ShakeReducer.clampThreshold(value)
        if (next == threshold) return this
        return copy(threshold = next, detector = ShakeState(), status = StrengthTestStatus.WAITING, burst = null)
    }

    fun sample(netAccel: Float, nowMs: Long): ShakeTest {
        // The feedback vibration moves the phone; it is neither a shake nor something to show.
        if (nowMs < ignoreUntilMs) return copy(level = 0f)
        val (nextDetector, triggered) = ShakeReducer.evaluateNet(detector, netAccel, nowMs, threshold)
        val holdPeak = netAccel < peak && nowMs - peakAtMs < PEAK_HOLD_MS
        var next = copy(
            detector = nextDetector,
            level = netAccel,
            peak = if (holdPeak) peak else netAccel,
            peakAtMs = if (holdPeak) peakAtMs else nowMs,
        )
        if (netAccel >= MOVEMENT_FLOOR) {
            next = next.copy(burst = Burst(maxOf(netAccel, burst?.peak ?: 0f), burst?.detected == true, nowMs))
        }
        if (triggered) {
            return next.copy(
                status = StrengthTestStatus.DETECTED,
                detections = detections + 1,
                lastShakeMs = nowMs,
                ignoreUntilMs = nowMs + StrengthTest.FEEDBACK_MS + StrengthTest.FEEDBACK_SETTLE_MS,
                burst = Burst(netAccel, true, nowMs),
            )
        }
        val ended = next.burst?.takeIf { nowMs - it.lastMoveMs >= BURST_END_MS } ?: return next
        // A strong movement the detector did not count belongs to the shake it already reported.
        val tooWeak = !ended.detected && ended.peak < threshold
        return next.copy(
            status = if (tooWeak) StrengthTestStatus.TOO_WEAK else status,
            lastShakeMs = nowMs,
            burst = null,
        )
    }

    override fun timedOut(nowMs: Long) = nowMs - lastShakeMs >= StrengthTest.IDLE_TIMEOUT_MS

    companion object {
        /** Below this, handling the phone is not counted as an attempt to shake it. */
        const val MOVEMENT_FLOOR = 4f
        const val BURST_END_MS = 500L
        const val PEAK_HOLD_MS = 1_000L
    }
}
