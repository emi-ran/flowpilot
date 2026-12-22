package com.flowpilot.app.actions

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CommandUserServiceTest {

    @Test
    fun screenshotKeyeventIsAllowed() {
        // ScreenshotExecutor sends exactly this command; without an allowlist
        // entry every TAKE_SCREENSHOT run fails with "command not allowed".
        assertThat(CommandUserService.isCommandAllowed("input keyevent 120")).isTrue()
    }

    @Test
    fun backgroundOptimizationCommandsAreAllowedForThisAppOnly() {
        CommandUserService.backgroundOptimizationCommands.forEach {
            assertThat(CommandUserService.isCommandAllowed(it)).isTrue()
        }
        assertThat(CommandUserService.isCommandAllowed("cmd deviceidle whitelist +com.other.app")).isFalse()
        assertThat(CommandUserService.isCommandAllowed("cmd appops set com.other.app 10008 allow")).isFalse()
    }

    @Test
    fun lockScreenKeyeventStaysAllowed() {
        assertThat(CommandUserService.isCommandAllowed("input keyevent 26")).isTrue()
    }

    @Test
    fun keyeventAllowlistRejectsVariantsAndInjection() {
        assertThat(CommandUserService.isCommandAllowed("input keyevent 120; reboot")).isFalse()
        assertThat(CommandUserService.isCommandAllowed("input keyevent 120 ")).isFalse()
        assertThat(CommandUserService.isCommandAllowed("input keyevent 121")).isFalse()
        assertThat(CommandUserService.isCommandAllowed("reboot")).isFalse()
    }
}
