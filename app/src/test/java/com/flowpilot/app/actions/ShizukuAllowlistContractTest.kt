package com.flowpilot.app.actions

import android.Manifest
import android.content.Context
import com.flowpilot.app.data.model.ActionType
import com.google.common.truth.Truth.assertWithMessage
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Contract test ensuring every Shizuku shell command emitted by every shell-using
 * [ActionExecutor] (across all supported action types and fallback branches) is
 * accepted by [CommandUserService.isCommandAllowed].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShizukuAllowlistContractTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun runAndAssertAllowed(
        label: String,
        executor: ActionExecutor,
        action: ActionType,
        shell: FakeShell,
        parameters: ActionParameters = ActionParameters(),
    ) {
        val before = shell.commands.size
        executor.execute(action, parameters)
        val emitted = shell.commands.subList(before, shell.commands.size).toList()
        assertWithMessage("$label ($action) must emit at least one shell command")
            .that(emitted)
            .isNotEmpty()
        emitted.forEach { command ->
            assertWithMessage("$label ($action) emitted command not allowed by CommandUserService: '$command'")
                .that(CommandUserService.isCommandAllowed(command))
                .isTrue()
        }
    }

    @Test
    fun allShellExecutorCommandsAreAllowlisted() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)

        val cases: List<Triple<String, (FakeShell) -> ActionExecutor, List<Pair<ActionType, ActionParameters>>>> = listOf(
            Triple(
                "AirplaneModeExecutor",
                { shell -> AirplaneModeExecutor(context, shell, airplaneStateReader = { null }, currentStateReader = { false }, waitMillis = {}, elapsedRealtimeMillis = { 10_000L }) },
                listOf(ActionType.AIRPLANE_MODE_ON to ActionParameters(), ActionType.AIRPLANE_MODE_OFF to ActionParameters(), ActionType.AIRPLANE_MODE_TOGGLE to ActionParameters()),
            ),
            Triple(
                "BluetoothExecutor",
                { shell -> BluetoothExecutor(context, shell, enabledStateReader = { false }, waitMillis = {}, elapsedRealtimeMillis = { 10_000L }) },
                listOf(ActionType.BLUETOOTH_ON to ActionParameters(), ActionType.BLUETOOTH_OFF to ActionParameters(), ActionType.BLUETOOTH_TOGGLE to ActionParameters()),
            ),
            Triple(
                "DarkThemeExecutor",
                { shell -> DarkThemeExecutor(context, shell, settingsReader = { _, _, _ -> -1 }) },
                listOf(ActionType.DARK_THEME_ON to ActionParameters(), ActionType.DARK_THEME_OFF to ActionParameters(), ActionType.DARK_THEME_TOGGLE to ActionParameters()),
            ),
            Triple(
                "ForceStopExecutor",
                { shell -> ForceStopExecutor(shell) },
                listOf(ActionType.FORCE_STOP_APP to ActionParameters(forceStopPackage = "com.example.app")),
            ),
            Triple(
                "LocationExecutor",
                { shell -> LocationExecutor(context, shell, enabledStateReader = { false }, waitMillis = {}, elapsedRealtimeMillis = { 10_000L }) },
                listOf(ActionType.LOCATION_ON to ActionParameters(), ActionType.LOCATION_OFF to ActionParameters(), ActionType.LOCATION_TOGGLE to ActionParameters()),
            ),
            Triple(
                "LockScreenExecutor",
                { shell -> LockScreenExecutor(context, shell, screenInteractiveProvider = { null }, waitMillis = {}, statePollAttempts = 1) },
                listOf(ActionType.LOCK_SCREEN to ActionParameters()),
            ),
            Triple(
                "MobileDataExecutor",
                { shell -> MobileDataExecutor(context, shell, enabledStateReader = { false }, waitMillis = {}, elapsedRealtimeMillis = { 10_000L }) },
                listOf(ActionType.MOBILE_DATA_ON to ActionParameters(), ActionType.MOBILE_DATA_OFF to ActionParameters(), ActionType.MOBILE_DATA_TOGGLE to ActionParameters()),
            ),
            Triple(
                "NfcExecutor",
                { shell -> NfcExecutor(context, shell, nfcEnabledProvider = { false }, waitMillis = {}, statePollAttempts = 1) },
                listOf(ActionType.NFC_ON to ActionParameters(), ActionType.NFC_OFF to ActionParameters(), ActionType.NFC_TOGGLE to ActionParameters()),
            ),
            Triple(
                "PowerSaverExecutor",
                { shell ->
                    PowerSaverExecutor(
                        context = context,
                        shell = shell,
                        // Force Shizuku fallback branch so all three commands are exercised.
                        permissionChecker = { false },
                        settingsReader = { null },
                        waitMillis = {},
                        statePollAttempts = 1,
                    )
                },
                listOf(ActionType.BATTERY_SAVER_ON to ActionParameters(), ActionType.BATTERY_SAVER_OFF to ActionParameters(), ActionType.BATTERY_SAVER_TOGGLE to ActionParameters()),
            ),
            Triple(
                "PhotoExecutor",
                // Key and Home commands are covered by PhotoExecutorTest, which scripts a camera in front.
                { shell ->
                    PhotoExecutor(
                        context, shell,
                        ownCamera = { _, _ -> null },
                        device = object : PhotoDevice {
                            override fun hasCamera(camera: com.flowpilot.app.data.model.PhotoCamera) = true
                            override fun isLocked() = false
                            override fun cameraPackage() = "com.android.camera"
                        },
                        pause = {},
                    )
                },
                listOf(ActionType.TAKE_PHOTO to ActionParameters()),
            ),
            Triple(
                "ScreenshotExecutor",
                { shell -> ScreenshotExecutor(context, shell) },
                listOf(ActionType.TAKE_SCREENSHOT to ActionParameters()),
            ),
            Triple(
                "WifiExecutor",
                { shell -> WifiExecutor(context, shell, enabledStateReader = { false }, waitMillis = {}, elapsedRealtimeMillis = { 10_000L }) },
                listOf(ActionType.WIFI_ON to ActionParameters(), ActionType.WIFI_OFF to ActionParameters(), ActionType.WIFI_TOGGLE to ActionParameters()),
            ),
        )

        val totalCommands = mutableListOf<String>()
        cases.forEach { (name, factory, actions) ->
            val shell = FakeShell()
            val executor = factory(shell)
            assertWithMessage("$name must test all of its supportedTypes")
                .that(actions.map { it.first }.toSet())
                .isEqualTo(executor.supportedTypes)
            actions.forEach { (action, params) ->
                runAndAssertAllowed(name, executor, action, shell, params)
            }
            totalCommands += shell.commands
        }

        // PowerSaverExecutor emits 3 commands for ON and 3 for OFF.
        assertThat(totalCommands).containsAtLeast(
            "cmd power set-mode 1",
            "settings put system POWER_SAVE_MODE_OPEN 1",
            "settings put global low_power 1",
            "cmd power set-mode 0",
            "settings put system POWER_SAVE_MODE_OPEN 0",
            "settings put global low_power 0",
            "input keyevent 120",
            "input keyevent 26",
            "am force-stop com.example.app",
        )
    }

    @Test
    fun everyShellUsingExecutorSourceIsCoveredByContractTest() {
        val actionsDir = File("src/main/java/com/flowpilot/app/actions")
        assertWithMessage("Expected actions source directory at ${actionsDir.absolutePath}")
            .that(actionsDir.isDirectory)
            .isTrue()

        val discovered = actionsDir.listFiles { file ->
            file.isFile && file.name.endsWith("Executor.kt")
        }.orEmpty()
            .filter { it.readText().contains("ShizukuShellCompatible") }
            .map { it.name.removeSuffix(".kt") }
            .toSet()

        val coveredRunExecutors = setOf(
            "AirplaneModeExecutor",
            "BluetoothExecutor",
            "DarkThemeExecutor",
            "ForceStopExecutor",
            "LocationExecutor",
            "LockScreenExecutor",
            "MobileDataExecutor",
            "NfcExecutor",
            "PhotoExecutor",
            "PowerSaverExecutor",
            "ScreenshotExecutor",
            "WifiExecutor",
        )
        // HotspotExecutor uses shell.runHotspot(...) which intentionally bypasses the command allowlist.
        val exemptedExecutors = setOf("HotspotExecutor")

        assertWithMessage(
            "A shell-using executor was added or removed. Update ShizukuAllowlistContractTest " +
                "to cover every command it emits.",
        ).that(discovered).isEqualTo(coveredRunExecutors + exemptedExecutors)
    }
}
