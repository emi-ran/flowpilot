package com.flowpilot.app.engine

import com.flowpilot.app.data.model.*
import org.junit.Assert.*
import org.junit.Test

class DeviceTransitionsTest {
    private val on = Automation(id = "id", createdAt = 1, name = "rule", enabled = true, triggerEvent = TriggerEvent.HOTSPOT_ON)
    private fun hotspot(value: Int) = LiveSystemState(settings = mapOf("HOTSPOT" to SettingReading(value)))

    @Test fun startupMissingStatesRepeatsAndDisabledRulesDoNotFire() {
        val tracker = DeviceTransitions()
        val both = listOf(on, on.copy(id = "off", triggerEvent = TriggerEvent.HOTSPOT_OFF))
        assertTrue(tracker.update(both, hotspot(1)).isEmpty())
        assertTrue(tracker.update(both, hotspot(1)).isEmpty())
        assertEquals("off", tracker.update(both, hotspot(0)).single().id)
        assertEquals(on, tracker.update(both, hotspot(1)).single())
        assertTrue(tracker.update(both, LiveSystemState()).isEmpty())
        assertTrue(tracker.update(both, hotspot(0)).isEmpty())
        assertTrue(tracker.update(listOf(on.copy(enabled = false)), hotspot(1)).isEmpty())
        assertTrue(tracker.update(both, hotspot(1)).isEmpty())
    }

    @Test fun allSettingTriggersHaveMatchingConditionsAndExcludeTheSelectedState() {
        for (event in deviceEvents) {
            val definition = on.copy(triggerEvent = event).legacyTriggerDefinition()
            val type = ConditionType.valueOf(event.name)
            assertEquals(setOf(type), correspondingConditions(listOf(definition)))
            assertFalse(RuleEvaluator.matchesConditions(listOf(RuleCondition(type)), LiveSystemState()))
        }
        val demand = ConditionStateDemand.from(listOf(on))
        assertEquals(setOf("HOTSPOT"), demand.settings)
        assertTrue(demand.hasSettingTriggers)
        assertEquals(ConditionStateDemand(), ConditionStateDemand.from(listOf(on.copy(enabled = false))))
    }

    @Test fun matchingUsesStreamStepsAndRealTimeoutUnits() {
        val state = LiveSystemState(settings = mapOf("MEDIA_VOLUME" to SettingReading(8, 15),
            "SCREEN_TIMEOUT" to SettingReading(60000), "SCREEN_BRIGHTNESS" to SettingReading(127)))
        assertTrue(RuleEvaluator.matchesConditions(listOf(
            RuleCondition(ConditionType.SCREEN_BRIGHTNESS, stateValue = 50),
            RuleCondition(ConditionType.SCREEN_TIMEOUT, stateValue = 60),
            RuleCondition(ConditionType.MEDIA_VOLUME, stateValue = 50)), state))
        assertFalse(validStateTarget("SCREEN_TIMEOUT", 27))
        assertFalse(validStateTarget("ALARM_VOLUME", 125))
    }

    @Test fun multiTriggerRespectsConditionsAndOrList() {
        val rule = on.copy(conditions = listOf(RuleCondition(ConditionType.WIFI_DISABLED)),
            triggerDefinitions = TriggerDefinitions(items = listOf(TriggerDefinition.WifiEnabled,
                TriggerDefinition.DeviceState(TriggerEvent.HOTSPOT_ON), TriggerDefinition.DeviceState(TriggerEvent.HOTSPOT_ON))))
        val views = listOf(rule).triggerViews()
        val tracker = DeviceTransitions()
        tracker.update(views, hotspot(0))
        assertTrue(tracker.update(views, hotspot(1).copy(isWifiEnabled = true)).isEmpty())
        tracker.update(views, hotspot(0))
        assertEquals(1, tracker.update(views, hotspot(1).copy(isWifiEnabled = false)).single().matchedTriggerIndex)
    }
}
