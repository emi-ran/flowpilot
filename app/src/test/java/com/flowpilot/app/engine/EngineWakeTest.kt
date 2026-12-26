package com.flowpilot.app.engine

import com.flowpilot.app.actions.PendingRevert
import com.flowpilot.app.actions.PendingRevertStore
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.RuleCondition
import com.flowpilot.app.data.model.TriggerEvent
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class EngineWakeTest {

    private fun rule(trigger: TriggerEvent, vararg conditions: RuleCondition, enabled: Boolean = true) = Automation(
        id = trigger.name, name = trigger.name, triggerEvent = trigger, action = ActionType.TORCH_ON,
        conditions = conditions.toList(), enabled = enabled, createdAt = 1L,
    )

    private fun idle(
        vararg rules: Automation,
        screenOn: Boolean? = false,
        deadline: Boolean = false,
        listener: Boolean = true,
    ) = engineMayIdle(screenOn, rules.toList(), deadline, listener)

    @Test fun onlyReportedEventsAllowTheSlowWait() {
        assertThat(idle()).isTrue()
        assertThat(
            idle(
                rule(TriggerEvent.CHARGER_CONNECTED), rule(TriggerEvent.SCREEN_OFF), rule(TriggerEvent.SMS_RECEIVED),
                rule(TriggerEvent.WIFI_DISCONNECTED), rule(TriggerEvent.BLUETOOTH_CONNECTED),
                rule(TriggerEvent.CALL_RINGING), rule(TriggerEvent.NFC_TAG_SCANNED), rule(TriggerEvent.GEOFENCE_EXIT),
                rule(TriggerEvent.BATTERY_BELOW),
            ),
        ).isTrue()
        assertThat(idle(rule(TriggerEvent.TIME_SCHEDULE, enabled = false))).isTrue()
    }

    @Test fun clockAndPolledRulesKeepTodaysSpeed() {
        for (trigger in listOf(
            TriggerEvent.TIME_SCHEDULE, TriggerEvent.APP_OPENED, TriggerEvent.APP_CLOSED,
            TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED, TriggerEvent.AIRPLANE_MODE_ON,
        )) {
            assertThat(idle(rule(trigger))).isFalse()
        }
        assertThat(idle(deadline = true)).isFalse()
        assertThat(idle(screenOn = true)).isFalse()
        assertThat(idle(screenOn = null)).isFalse()
        assertThat(idle(rule(TriggerEvent.NOTIFICATION_RECEIVED), listener = false)).isFalse()
        assertThat(idle(rule(TriggerEvent.NOTIFICATION_RECEIVED))).isTrue()
    }

    private fun TestScope.roundEndsAt(idle: Boolean, seen: Long = EngineWake.mark()): () -> Long? {
        var ended: Long? = null
        launch {
            EngineWake.awaitNextRound(seen, idle, 500L)
            ended = currentTime
        }
        runCurrent()
        return { ended }
    }

    @Test fun activeRoundsIgnoreWakesAndKeepTheirInterval() = runTest {
        val ended = roundEndsAt(idle = false)
        EngineWake.wake()
        advanceTimeBy(501L)
        assertThat(ended()).isEqualTo(500L)
    }

    @Test fun idleRoundEndsShortlyAfterAnEventOrAtTheBackstop() = runTest {
        val quiet = roundEndsAt(idle = true)
        advanceTimeBy(EngineWake.IDLE_INTERVAL_MS + 1)
        assertThat(quiet()).isEqualTo(EngineWake.IDLE_INTERVAL_MS)

        val start = currentTime
        val woken = roundEndsAt(idle = true)
        advanceTimeBy(1_000L)
        SmsEventTracker.enqueueIfEnabled(true, "+15550100", "hi")
        advanceTimeBy(EngineWake.SETTLE_MS + 1)
        assertThat(woken()).isEqualTo(start + 1_000L + EngineWake.SETTLE_MS)
        SmsEventTracker.drainEvents()
    }

    @Test fun aWakeDuringTheRoundIsNotLost() = runTest {
        val seen = EngineWake.mark()
        NfcTagHandoff.emitTagScanned(byteArrayOf(4, 1))
        val ended = roundEndsAt(idle = true, seen = seen)
        advanceTimeBy(EngineWake.SETTLE_MS + 1)
        assertThat(ended()).isEqualTo(EngineWake.SETTLE_MS)
        NfcTagHandoff.clear()
    }

    @Test fun aNewRevertDeadlineWakesTheEngine() {
        val store = PendingRevertStore(RuntimeEnvironment.getApplication())
        val seen = EngineWake.mark()
        store.schedule(PendingRevert(PendingRevert.Kind.VARIABLE, "x", null, 1L))
        assertThat(EngineWake.mark()).isNotEqualTo(seen)
        store.cancel(PendingRevert.Kind.VARIABLE, "x")
    }

    @Test fun ssidIsReadOnlyForRulesThatUseIt() {
        val plain = rule(TriggerEvent.CHARGER_CONNECTED)
        assertThat(needsWifiSsid(listOf(plain))).isFalse()
        assertThat(needsWifiSsid(listOf(rule(TriggerEvent.WIFI_CONNECTED)))).isTrue()
        assertThat(needsWifiSsid(listOf(rule(TriggerEvent.SCREEN_ON, RuleCondition(ConditionType.WIFI_CONNECTED))))).isTrue()
        for (text in listOf("On \${wifiSsid}", "On \${wifi.ssid|default:\"x\"}")) {
            assertThat(needsWifiSsid(listOf(plain.copy(notificationBody = text)))).isTrue()
        }
    }

    @Test fun locationForegroundServiceTypeRequiresFineOrCoarsePermission() {
        val specialOnly = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        val withLocation = specialOnly or android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION

        assertThat(AutomationService.foregroundServiceTypes(hasBackgroundLocation = true, hasFineLocation = false, hasCoarseLocation = false))
            .isEqualTo(specialOnly)
        assertThat(AutomationService.foregroundServiceTypes(hasBackgroundLocation = true, hasFineLocation = true, hasCoarseLocation = false))
            .isEqualTo(withLocation)
        assertThat(AutomationService.foregroundServiceTypes(hasBackgroundLocation = true, hasFineLocation = false, hasCoarseLocation = true))
            .isEqualTo(withLocation)
        assertThat(AutomationService.foregroundServiceTypes(hasBackgroundLocation = false, hasFineLocation = true, hasCoarseLocation = true))
            .isEqualTo(specialOnly)
    }
}
