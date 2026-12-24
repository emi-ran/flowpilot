package com.flowpilot.app.engine

enum class StrengthTestStatus { WAITING, DETECTED, TOO_WEAK }

/** What the editor shows while a motion trigger's strength is being tried out. */
interface StrengthTest {
    val threshold: Float
    val status: StrengthTestStatus
    /** Current and recent maximum force, on the slider's scale. */
    val level: Float
    val peak: Float
    val detections: Int

    fun withThreshold(value: Float): StrengthTest
    fun timedOut(nowMs: Long): Boolean

    companion object {
        const val FEEDBACK_MS = 120L
        const val FEEDBACK_SETTLE_MS = 300L
        const val IDLE_TIMEOUT_MS = 30_000L
    }
}
