package com.flowpilot.app.engine

/** The editor's "try your tap strength" state, fed by the same tracker and detector as the engine. */
data class TapTest(
    override val threshold: Float,
    /** Restarted by every pair of taps, strong enough or not; drives the idle timeout. */
    val lastAttemptMs: Long,
    override val status: StrengthTestStatus = StrengthTestStatus.WAITING,
    /** Strength of the last pair. */
    override val level: Float = 0f,
    override val detections: Int = 0,
    private val ignoreUntilNs: Long = Long.MIN_VALUE,
) : StrengthTest {
    override val peak: Float get() = level

    override fun withThreshold(value: Float): TapTest {
        val next = DoubleTapDetector.clampThreshold(value)
        if (next == threshold) return this
        return copy(threshold = next, status = StrengthTestStatus.WAITING, level = 0f)
    }

    fun tap(tap: DoubleTap, nowMs: Long): TapTest {
        // The feedback vibration moves the phone; what it "taps" does not count.
        if (tap.timeNs < ignoreUntilNs) return this
        if (tap.strength < threshold) {
            return copy(status = StrengthTestStatus.TOO_WEAK, level = tap.strength, lastAttemptMs = nowMs)
        }
        return copy(
            status = StrengthTestStatus.DETECTED,
            level = tap.strength,
            detections = detections + 1,
            lastAttemptMs = nowMs,
            ignoreUntilNs = tap.seenNs + (StrengthTest.FEEDBACK_MS + StrengthTest.FEEDBACK_SETTLE_MS) * 1_000_000,
        )
    }

    override fun timedOut(nowMs: Long) = nowMs - lastAttemptMs >= StrengthTest.IDLE_TIMEOUT_MS
}
