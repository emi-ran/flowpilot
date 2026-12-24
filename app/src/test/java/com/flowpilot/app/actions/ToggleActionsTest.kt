package com.flowpilot.app.actions

import android.app.NotificationManager
import android.provider.Settings
import com.flowpilot.app.data.model.ActionType
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class ToggleActionsTest {

    private val context get() = RuntimeEnvironment.getApplication()

    private class HotspotShell : ShizukuShellCompatible {
        val requests = mutableListOf<Boolean>()
        override fun isShizukuRunning() = true
        override fun hasPermission() = true
        override fun run(command: String) = -1 to "unused"
        override fun runHotspot(enabled: Boolean): Pair<Int, String> {
            requests += enabled
            return 0 to ""
        }
    }

    private fun wifi(shell: FakeShell, state: () -> Boolean?) = WifiExecutor(
        context = context,
        shell = shell,
        enabledStateReader = state,
        waitMillis = {},
        elapsedRealtimeMillis = { 0L },
    )

    @Test
    fun toggle_turns_off_what_is_on() {
        val shell = FakeShell(results = mapOf("svc wifi disable" to (0 to "")))
        val result = wifi(shell) { shell.commands.isEmpty() }.execute(ActionType.WIFI_TOGGLE)

        assertThat(result.success).isTrue()
        assertThat(result.resultCode).isEqualTo(ActionResultCode.STATE_DISABLED)
        assertThat(shell.commands).containsExactly("svc wifi disable")
    }

    @Test
    fun toggle_turns_on_what_is_off() {
        val shell = FakeShell(results = mapOf("svc wifi enable" to (0 to "")))
        val result = wifi(shell) { shell.commands.isNotEmpty() }.execute(ActionType.WIFI_TOGGLE)

        assertThat(result.success).isTrue()
        assertThat(result.resultCode).isEqualTo(ActionResultCode.STATE_ENABLED)
        assertThat(shell.commands).containsExactly("svc wifi enable")
    }

    @Test
    fun unknown_state_changes_nothing() {
        val shell = FakeShell()
        val result = wifi(shell) { null }.execute(ActionType.WIFI_TOGGLE)

        assertThat(result.success).isFalse()
        assertThat(result.diagnostic?.reason).isEqualTo(ActionDiagnosticReason.STATE_UNAVAILABLE)
        assertThat(shell.commands).isEmpty()
    }

    @Test
    fun unreadable_state_changes_nothing() {
        val shell = FakeShell()
        val result = wifi(shell) { throw SecurityException("denied") }.execute(ActionType.WIFI_TOGGLE)

        assertThat(result.success).isFalse()
        assertThat(shell.commands).isEmpty()
    }

    @Test
    fun missing_airplane_setting_is_not_treated_as_off() {
        Settings.Global.putString(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, null)
        val shell = FakeShell()
        val result = AirplaneModeExecutor(context, shell).execute(ActionType.AIRPLANE_MODE_TOGGLE)

        assertThat(result.success).isFalse()
        assertThat(result.diagnostic?.reason).isEqualTo(ActionDiagnosticReason.STATE_UNAVAILABLE)
        assertThat(shell.commands).isEmpty()
    }

    @Test
    fun auto_rotate_toggle_flips_the_stored_setting() {
        var stored = 1
        val executor = AutoRotateExecutor(
            context,
            permissionChecker = { true },
            settingsWriter = { _, _, value -> stored = value; true },
            settingsReader = { _, _, _ -> stored },
        )

        assertThat(executor.execute(ActionType.AUTO_ROTATE_TOGGLE).success).isTrue()
        assertThat(stored).isEqualTo(0)
        assertThat(executor.execute(ActionType.AUTO_ROTATE_TOGGLE).success).isTrue()
        assertThat(stored).isEqualTo(1)
    }

    @Test
    fun dnd_toggle_turns_any_active_filter_off() {
        var filter = NotificationManager.INTERRUPTION_FILTER_PRIORITY
        val executor = DndExecutor(
            context,
            policyAccessChecker = { true },
            interruptionFilterWriter = { _, value -> filter = value },
            interruptionFilterReader = { filter },
        )

        assertThat(executor.execute(ActionType.DND_TOGGLE).success).isTrue()
        assertThat(filter).isEqualTo(NotificationManager.INTERRUPTION_FILTER_ALL)
    }

    @Test
    fun hotspot_toggle_uses_the_read_state() {
        val shell = HotspotShell()
        HotspotExecutor(shell, sdkInt = { 36 }, currentStateReader = { false }).execute(ActionType.HOTSPOT_TOGGLE)
        HotspotExecutor(shell, sdkInt = { 36 }, currentStateReader = { true }).execute(ActionType.HOTSPOT_TOGGLE)
        val unknown = HotspotExecutor(shell, sdkInt = { 36 }, currentStateReader = { null })
            .execute(ActionType.HOTSPOT_TOGGLE)

        assertThat(unknown.success).isFalse()
        assertThat(shell.requests).containsExactly(true, false).inOrder()
    }
}
