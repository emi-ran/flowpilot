package com.flowpilot.app.engine

import android.net.wifi.WifiManager
import com.flowpilot.app.data.model.*
import org.junit.Assert.*
import org.junit.Test

class RadioAndConditionTest {
    @Test fun radioOnlyEmitsRealChangesAndNeverReplaysOnStartup() {
        val radio = WifiRadioReducer()
        assertNull(radio.update(WifiManager.WIFI_STATE_DISABLED))
        assertNull(radio.update(WifiManager.WIFI_STATE_ENABLING))
        assertEquals(true, radio.update(WifiManager.WIFI_STATE_ENABLED))
        assertNull(radio.update(WifiManager.WIFI_STATE_ENABLED))
        assertNull(radio.update(WifiManager.WIFI_STATE_UNKNOWN))
        assertNull(radio.update(WifiManager.WIFI_STATE_DISABLING))
        assertEquals(false, radio.update(WifiManager.WIFI_STATE_DISABLED))
    }

    @Test fun radioAndNetworkAreIndependentAndMultiTriggerMatchesOnce() {
        val rule = Automation(id = "test", name = "radio", enabled = true, createdAt = 1,
            triggerEvent = TriggerEvent.WIFI_CONNECTED,
            triggerDefinitions = TriggerDefinitions(items = listOf(TriggerDefinition.WifiConnected(),
                TriggerDefinition.WifiEnabled, TriggerDefinition.WifiEnabled)))
        val state = LiveSystemState(isWifiEnabled = true, connectedWifiSsid = null)
        val on = RuleEvaluator.evaluateWifiRadio(listOf(rule), true, state).single()
        assertEquals(1, on.matchedTriggerIndex)
        assertTrue(RuleEvaluator.evaluateWifiRadio(listOf(rule), false, state).isEmpty())
        assertTrue(RuleEvaluator.evaluateWifiRadio(listOf(rule.copy(enabled = false)), true, state).isEmpty())
        assertTrue(RuleEvaluator.evaluateWifiRadio(listOf(rule.copy(
            conditions = listOf(RuleCondition(ConditionType.WIFI_CONNECTED)))), true, state).isEmpty())
        val off = rule.copy(triggerDefinitions = null, triggerEvent = TriggerEvent.WIFI_DISABLED)
        assertFalse(TriggerListenerDemand.from(listOf(off)).needsWifi)
        assertEquals(1, RuleEvaluator.evaluateWifiRadio(listOf(off), false, LiveSystemState(isWifiEnabled = false)).size)
    }

    @Test fun unknownSensorStateCannotSatisfyNegativeConditions() {
        for (type in listOf(ConditionType.WIFI_DISABLED, ConditionType.HEADSET_DISCONNECTED,
            ConditionType.BLUETOOTH_DEVICE_DISCONNECTED, ConditionType.OUTSIDE_AREA, ConditionType.MEDIA_PAUSED,
            ConditionType.DEVICE_UNLOCKED, ConditionType.DND_OFF, ConditionType.LOCATION_OFF)) {
            assertFalse(type.name, RuleEvaluator.matchesConditions(listOf(RuleCondition(type)), LiveSystemState()))
        }
        val off = RuleCondition(ConditionType.WIFI_DISABLED)
        assertTrue(RuleEvaluator.matchesConditions(listOf(off), LiveSystemState(isWifiEnabled = false)))
        assertFalse(RuleEvaluator.matchesConditions(listOf(off), LiveSystemState(isWifiEnabled = true)))
        assertTrue(RuleEvaluator.matchesConditions(listOf(RuleCondition(ConditionType.LIGHT_BELOW, lightLux = 100)),
            LiveSystemState(lux = 42f)))
    }

    @Test fun filterHidesOnlyCorrespondingChoices() {
        val excluded = correspondingConditions(listOf(TriggerDefinition.WifiEnabled, TriggerDefinition.ScreenOff))
        assertEquals(setOf(ConditionType.WIFI_ENABLED, ConditionType.SCREEN_OFF), excluded)
        assertTrue(correspondingConditions(emptyList()).isEmpty())
    }
}
