package com.flowpilot.app.ui.components

import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.TriggerDefinition
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.data.model.correspondingConditions
import org.junit.Assert.assertEquals
import org.junit.Test

class PairedTriggersTest {
    private val plugged = TriggerDefinition.ChargerConnected
    private val unplugged = TriggerDefinition.ChargerDisconnected
    private fun connected(ssid: String = "") = TriggerDefinition.WifiConnected(ssid)
    private fun disconnected(ssid: String = "") = TriggerDefinition.WifiDisconnected(ssid)
    private val wifi = TriggerEvent.WIFI_CONNECTED to TriggerEvent.WIFI_DISCONNECTED

    private fun insert(items: List<TriggerDefinition>, replaceAt: Int?) =
        insertTriggerPair(items, replaceAt, TriggerEvent.CHARGER_CONNECTED, TriggerEvent.CHARGER_DISCONNECTED)

    @Test
    fun addsBothSidesAtTheEnd() {
        assertEquals(listOf(plugged, unplugged) to 0, insert(emptyList(), null))
        assertEquals(listOf(TriggerDefinition.ScreenOn, plugged, unplugged) to 1, insert(listOf(TriggerDefinition.ScreenOn), null))
    }

    @Test
    fun replacesTheTriggerInPlace() {
        val items = listOf(TriggerDefinition.ScreenOn, unplugged, TriggerDefinition.ScreenOff)
        assertEquals(listOf(TriggerDefinition.ScreenOn, plugged, unplugged, TriggerDefinition.ScreenOff) to 1, insert(items, 1))
    }

    @Test
    fun doesNotRepeatASideTheRuleAlreadyHas() {
        assertEquals(listOf(plugged, unplugged) to 1, insert(listOf(plugged), null))
    }

    @Test
    fun replacingOneSideKeepsItsNetworkOnBoth() {
        val (items, _) = insertTriggerPair(listOf(disconnected("Home")), 0, wifi.first, wifi.second)
        assertEquals(listOf(connected("Home"), disconnected("Home")), items)
    }

    @Test
    fun secondSideFollowsTheFirstUntilEditedItself() {
        var items = listOf(connected(), disconnected())
        items = replaceTrigger(items, 0, connected("Home"), wifi)
        assertEquals(listOf(connected("Home"), disconnected("Home")), items)
        items = replaceTrigger(items, 1, disconnected("Office"), wifi)
        assertEquals(listOf(connected("Home"), disconnected("Office")), items)
        items = replaceTrigger(items, 0, connected("Cafe"), wifi)
        assertEquals(listOf(connected("Cafe"), disconnected("Office")), items)
    }

    @Test
    fun unlinkedTriggersStayIndependent() {
        val items = listOf(connected(), disconnected())
        assertEquals(listOf(connected("Home"), disconnected()), replaceTrigger(items, 0, connected("Home"), null))
    }

    @Test
    fun conditionsStayAvailableWhenTriggersCoverBothSides() {
        assertEquals(emptySet<ConditionType>(), correspondingConditions(listOf(plugged, unplugged)))
        assertEquals(setOf(ConditionType.CHARGER_CONNECTED), correspondingConditions(listOf(plugged)))
    }
}
