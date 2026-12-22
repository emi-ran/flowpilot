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
class ScreenshotExecutorTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun execute_sendsAllowlistedScreenshotKeyevent() {
        val shell = FakeShell(results = mapOf(KEY_EVENT to (0 to "")))

        val result = ScreenshotExecutor(context, shell).execute(ActionType.TAKE_SCREENSHOT)

        assertThat(result.success).isTrue()
        assertThat(shell.commands).containsExactly(KEY_EVENT)
        // The executor and the Shizuku allowlist must agree on the command,
        // otherwise the run fails before it ever reaches the system.
        assertThat(CommandUserService.isCommandAllowed(KEY_EVENT)).isTrue()
    }

    @Test
    fun execute_whenShellCommandFails_returnsFailure() {
        val shell = FakeShell(results = mapOf(KEY_EVENT to (126 to "command not allowed")))

        val result = ScreenshotExecutor(context, shell).execute(ActionType.TAKE_SCREENSHOT)

        assertThat(result.success).isFalse()
        assertThat(result.message).contains("Failed to take screenshot")
    }

    @Test
    fun execute_whenShizukuNotRunning_returnsFailureWithoutRunningCommand() {
        val shell = FakeShell(running = false)

        val result = ScreenshotExecutor(context, shell).execute(ActionType.TAKE_SCREENSHOT)

        assertThat(result.success).isFalse()
        assertThat(result.message).contains("service not running")
        assertThat(shell.commands).isEmpty()
    }

    private companion object {
        const val KEY_EVENT = "input keyevent 120"
    }
}
