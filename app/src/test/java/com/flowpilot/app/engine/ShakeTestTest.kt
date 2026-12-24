package com.flowpilot.app.engine

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ShakeTestTest {

    private val start = 10_000L

    private fun test(threshold: Float = 20f) = ShakeTest(threshold, lastShakeMs = start)

    /** Samples 60 ms apart, followed by enough rest to end the movement. */
    private fun ShakeTest.shake(vararg values: Float, from: Long = start): ShakeTest =
        (values.toList() + List(12) { 0f }).foldIndexed(this) { index, state, value ->
            state.sample(value, from + index * 60L)
        }

    @Test
    fun `a strong shake is detected once and a weak one is not`() {
        val strong = test().shake(8f, 25f, 12f, 26f)
        assertThat(strong.status).isEqualTo(StrengthTestStatus.DETECTED)
        assertThat(strong.detections).isEqualTo(1)

        val weak = test().shake(8f, 15f, 12f)
        assertThat(weak.status).isEqualTo(StrengthTestStatus.TOO_WEAK)
        assertThat(weak.detections).isEqualTo(0)

        assertThat(test().shake(1f, 3f).status).isEqualTo(StrengthTestStatus.WAITING)
    }

    @Test
    fun `changing the strength applies to the next shake`() {
        val weak = test().shake(15f)
        val softer = weak.withThreshold(12f)
        assertThat(softer.status).isEqualTo(StrengthTestStatus.WAITING)
        assertThat(softer.shake(15f, from = start + 5_000).status).isEqualTo(StrengthTestStatus.DETECTED)
    }

    @Test
    fun `samples during the feedback vibration are ignored`() {
        val detected = test().sample(25f, start)
        val during = detected.sample(0f, start + 100).sample(30f, start + 200)
        assertThat(during.detections).isEqualTo(1)
        assertThat(during.level).isEqualTo(0f)
    }

    @Test
    fun `detections match the engine reducer on the same samples`() {
        // Spaced beyond the feedback window, so no sample is ignored.
        val samples = listOf(5f, 21f, 30f, 11f, 22f, 9f, 24f, 2f, 19f, 20f, 0f, 33f)
        var engine = ShakeState()
        var engineCount = 0
        var state = test()
        samples.forEachIndexed { index, value ->
            val now = start + index * 450L
            val (next, triggered) = ShakeReducer.evaluateNet(engine, value, now, 20f)
            engine = next
            if (triggered) engineCount++
            state = state.sample(value, now)
            assertThat(state.detections).isEqualTo(engineCount)
        }
        assertThat(engineCount).isGreaterThan(1)
    }

    @Test
    fun `the test ends after 30 seconds without a shake`() {
        assertThat(test().timedOut(start + 29_999)).isFalse()
        assertThat(test().timedOut(start + 30_000)).isTrue()
        assertThat(test().shake(15f, from = start + 20_000).timedOut(start + 30_000)).isFalse()
    }
}
