package com.flowpilot.app.engine

import com.flowpilot.app.data.model.ChargerTypeCondition
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.RuleCondition
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ExtraStateConditionsTest {
    private fun matches(c: RuleCondition, s: LiveSystemState) = RuleEvaluator.matchesConditions(listOf(c), s)

    @Test fun mobileDataWifiLocation_trueFalseAndMissing() {
        val cases = listOf(
            ConditionType.MOBILE_DATA_ON to { v: Boolean? -> LiveSystemState(isMobileDataOn = v) },
            ConditionType.WIFI_ENABLED to { v: Boolean? -> LiveSystemState(isWifiEnabled = v) },
            ConditionType.LOCATION_ON to { v: Boolean? -> LiveSystemState(isLocationOn = v) },
        )
        for ((type, state) in cases) {
            assertThat(matches(RuleCondition(type), state(true))).isTrue()
            assertThat(matches(RuleCondition(type), state(false))).isFalse()
            assertThat(matches(RuleCondition(type), state(null))).isFalse()
        }
    }

    @Test fun chargerType_matchesPlugBits() {
        val ac = RuleCondition(ConditionType.CHARGER_TYPE, chargerType = ChargerTypeCondition.AC)
        val usb = RuleCondition(ConditionType.CHARGER_TYPE, chargerType = ChargerTypeCondition.USB)
        val wireless = RuleCondition(ConditionType.CHARGER_TYPE, chargerType = ChargerTypeCondition.WIRELESS)
        assertThat(matches(ac, LiveSystemState(chargerPlugged = 1))).isTrue()
        assertThat(matches(usb, LiveSystemState(chargerPlugged = 1))).isFalse()
        assertThat(matches(usb, LiveSystemState(chargerPlugged = 2))).isTrue()
        assertThat(matches(wireless, LiveSystemState(chargerPlugged = 4))).isTrue()
        assertThat(matches(ac, LiveSystemState(chargerPlugged = 0))).isFalse()
        assertThat(matches(ac, LiveSystemState())).isFalse()
    }

    @Test fun batteryTemperature_atOrAboveThreshold() {
        val c = RuleCondition(ConditionType.BATTERY_TEMPERATURE_ABOVE, temperatureC = 40)
        assertThat(matches(c, LiveSystemState(batteryTemperatureC = 40f))).isTrue()
        assertThat(matches(c, LiveSystemState(batteryTemperatureC = 39.9f))).isFalse()
        assertThat(matches(c, LiveSystemState())).isFalse()
    }

    @Test fun demand_requestsOnlyNeededFields() {
        val rule = com.flowpilot.app.data.model.Automation(
            id = "x", name = "n", createdAt = 1L,
            triggerEvent = com.flowpilot.app.data.model.TriggerEvent.SCREEN_ON,
            conditions = listOf(RuleCondition(ConditionType.CHARGER_TYPE)),
        )
        val demand = ConditionStateDemand.from(listOf(rule))
        assertThat(demand.battery).isTrue()
        assertThat(demand.mobileData).isFalse()
    }
}
