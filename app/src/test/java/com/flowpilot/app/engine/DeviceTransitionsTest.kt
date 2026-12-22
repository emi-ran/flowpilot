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

    @Test fun invalidStoredDeviceStateRuleDoesNotCrashOrFireAndPreservesTarget() {
        val badVolume = on.copy(id = "bad-vol", triggerEvent = TriggerEvent.MEDIA_VOLUME, stateValue = 999)
        val badTimeout = on.copy(id = "bad-to", triggerEvent = TriggerEvent.SCREEN_TIMEOUT, stateValue = 45)
        val badMulti = on.copy(
            id = "bad-multi",
            triggerDefinitions = TriggerDefinitions(items = listOf(TriggerDefinition.DeviceState(TriggerEvent.MEDIA_VOLUME, 999))),
        )
        val badEventMulti = on.copy(
            id = "bad-event",
            triggerDefinitions = TriggerDefinitions(items = listOf(TriggerDefinition.DeviceState(TriggerEvent.CHARGER_CONNECTED, 30))),
        )

        // Normalization and views must not throw and must not rewrite the stored target value.
        val volDef = badVolume.normalizedTriggers().single() as TriggerDefinition.DeviceState
        assertEquals(999, volDef.target)
        assertFalse(volDef.isValidTriggerDefinition())

        val toDef = badTimeout.normalizedTriggers().single() as TriggerDefinition.DeviceState
        assertEquals(45, toDef.target)
        assertFalse(toDef.isValidTriggerDefinition())

        assertFalse(badMulti.normalizedTriggers().single().isValidTriggerDefinition())
        assertFalse(badEventMulti.normalizedTriggers().single().isValidTriggerDefinition())

        // Engine must skip invalid rules while valid rules continue to fire.
        val tracker = DeviceTransitions()
        val rules = listOf(badVolume, badTimeout, badMulti, badEventMulti, on).triggerViews()
        val initial = LiveSystemState(
            settings = mapOf(
                "HOTSPOT" to SettingReading(0),
                "MEDIA_VOLUME" to SettingReading(8, 15),
                "SCREEN_TIMEOUT" to SettingReading(60_000),
            ),
        )
        assertTrue(tracker.update(rules, initial).isEmpty())
        val fired = tracker.update(rules, initial.copy(settings = initial.settings + ("HOTSPOT" to SettingReading(1))))
        assertEquals(listOf("id"), fired.map { it.id })

        // Conditions with invalid targets never match and evaluate to unavailable in trees.
        assertFalse(RuleEvaluator.matchesConditions(listOf(RuleCondition(ConditionType.MEDIA_VOLUME, stateValue = 999)), initial))
        assertFalse(RuleEvaluator.matchesConditions(listOf(RuleCondition(ConditionType.SCREEN_TIMEOUT, stateValue = 45)), initial))
        assertNull(RuleEvaluator.evaluateFlowBranch(ConditionNode.Leaf(RuleCondition(ConditionType.MEDIA_VOLUME, stateValue = 999)), initial))
    }
}
