package com.flowpilot.app.actions

import android.content.Context
import com.flowpilot.app.data.model.ActionType
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenTimeoutExecutorTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test fun writesTimeoutAndReadsBack() {
        var written = -1
        val executor = ScreenTimeoutExecutor(context, { true }, { _, _, v -> written = v; true }, { _, _, _ -> written })
        val result = executor.execute(ActionType.SCREEN_TIMEOUT_1M, ActionParameters())
        assertThat(result.success).isTrue()
        assertThat(written).isEqualTo(60_000)
    }

    @Test fun deniedPermissionDoesNotWrite() {
        var wrote = false
        val executor = ScreenTimeoutExecutor(context, { false }, { _, _, _ -> wrote = true; true }, { _, _, _ -> 0 })
        assertThat(executor.execute(ActionType.SCREEN_TIMEOUT_30S, ActionParameters()).success).isFalse()
        assertThat(wrote).isFalse()
    }

    @Test fun alreadyAtTimeoutMarksAlreadyInStateAndStillWrites() {
        var wrote = false
        val executor = ScreenTimeoutExecutor(context, { true }, { _, _, _ -> wrote = true; true }, { _, _, _ -> 60_000 })
        val result = executor.execute(ActionType.SCREEN_TIMEOUT_1M, ActionParameters())
        assertThat(result.success).isTrue()
        assertThat(wrote).isTrue()
        assertThat(result.message).isEqualTo("Screen timeout was already 60s")
        assertThat(result.resultCode).isEqualTo(ActionResultCode.ALREADY_IN_STATE)
        assertThat(result.reasonCode).isEqualTo(com.flowpilot.app.diagnostics.ReasonCode.ALREADY_IN_STATE)
    }

    @Test fun mismatchFails() {
        val executor = ScreenTimeoutExecutor(context, { true }, { _, _, _ -> true }, { _, _, _ -> 15_000 })
        assertThat(executor.execute(ActionType.SCREEN_TIMEOUT_5M, ActionParameters()).success).isFalse()
    }

    @Test fun supportsAllFiveTypes() {
        assertThat(ScreenTimeoutExecutor(context).supportedTypes).hasSize(5)
    }
}
