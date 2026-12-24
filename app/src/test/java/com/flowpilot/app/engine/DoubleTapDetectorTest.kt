package com.flowpilot.app.engine

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DoubleTapDetectorTest {

    private val step = 5_000_000L

    /** Two seconds of a held phone: each tap is a three-sample z bump at the given time. */
    private fun run(
        vararg tapsMs: Int,
        force: Float = 4f,
        threshold: Float = 1f,
        intervalNs: Long = step,
        turn: Float = 0.05f,
        sideways: Float = 0f,
        gyroLag: Int = 0,
    ): List<DoubleTap> {
        val found = mutableListOf<DoubleTap>()
        val detector = DoubleTapDetector(threshold) { found += it }
        val count = (2_000_000_000L / intervalNs).toInt()
        fun bump(timeNs: Long) = tapsMs.sumOf {
            val distance = kotlin.math.abs(timeNs - it * 1_000_000L)
            if (distance < intervalNs / 2) force.toDouble() else 0.0
        }.toFloat()
        for (i in 0 until count) {
            val timeNs = i * intervalNs
            detector.accelerometer(timeNs, sideways * bump(timeNs), 0f, 9.81f + bump(timeNs))
            // The gyroscope may arrive in a later batch than the accelerometer.
            if (i >= gyroLag) detector.gyroscope((i - gyroLag) * intervalNs, turn, 0f, 0f)
        }
        return found
    }

    @Test
    fun `two quick taps on the back are one detection`() {
        val found = run(1000, 1200)
        assertThat(found).hasSize(1)
        assertThat(found.single().strongEnough).isTrue()
        assertThat(found.single().timeNs).isEqualTo(1_200_000_000L)
        assertThat(run(1000, 1200, gyroLag = 30)).hasSize(1)
    }

    @Test
    fun `single, slow, triple and rushed taps are not detected`() {
        assertThat(run(1000)).isEmpty()
        assertThat(run(1000, 1600)).isEmpty()
        assertThat(run(1000, 1200, 1400)).isEmpty()
        assertThat(run(1000, 1070)).isEmpty()
    }

    @Test
    fun `a weak pair is reported as not strong enough`() {
        val found = run(1000, 1200, force = 2f, threshold = 3f)
        assertThat(found.map { it.strongEnough }).containsExactly(false)
        assertThat(found.single().strength).isLessThan(3f)
    }

    @Test
    fun `a turning phone, a phone lying still, sideways hits and slow sensors do not count`() {
        assertThat(run(1000, 1200, turn = 1.5f)).isEmpty()
        assertThat(run(1000, 1200, turn = 0.001f)).isEmpty()
        assertThat(run(1000, 1200, sideways = 1f)).isEmpty()
        assertThat(run(1000, 1200, intervalNs = 20_000_000L)).isEmpty()
    }

    @Test
    fun `the editor test ignores what its own vibration does`() {
        val tap = DoubleTap(timeNs = 1_000_000_000L, seenNs = 1_300_000_000L, strength = 2f, strongEnough = true)
        val detected = TapTest(1f, lastAttemptMs = 0).tap(tap, 10)
        assertThat(detected.status).isEqualTo(StrengthTestStatus.DETECTED)
        val echo = detected.tap(tap.copy(timeNs = 1_500_000_000L), 20)
        assertThat(echo.detections).isEqualTo(1)
        val weak = detected.withThreshold(3f).let { (it as TapTest).tap(tap.copy(timeNs = 3_000_000_000L), 30) }
        assertThat(weak.status).isEqualTo(StrengthTestStatus.TOO_WEAK)
        assertThat(weak.timedOut(30 + StrengthTest.IDLE_TIMEOUT_MS)).isTrue()
    }
}
