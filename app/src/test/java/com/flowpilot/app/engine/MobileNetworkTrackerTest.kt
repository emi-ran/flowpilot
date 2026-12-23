package com.flowpilot.app.engine

import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import com.flowpilot.app.data.backup.ImportValidator
import com.flowpilot.app.data.model.*
import com.flowpilot.app.data.model.MobileNetworkType.*
import com.flowpilot.app.permission.PermissionKind
import com.flowpilot.app.permission.requiredPermissions
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class MobileNetworkTrackerTest {
    @Test fun classifiesRadioAndCarrierOverrides() {
        val none = TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NONE
        val lte = TelephonyManager.NETWORK_TYPE_LTE
        assertEquals(TWO_G, classifyMobileNetwork(TelephonyManager.NETWORK_TYPE_EDGE, none))
        assertEquals(THREE_G, classifyMobileNetwork(TelephonyManager.NETWORK_TYPE_HSPAP, none))
        assertEquals(FOUR_G, classifyMobileNetwork(lte, none))
        assertEquals(FOUR_G, classifyMobileNetwork(lte, TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_CA))
        assertEquals(FIVE_G_NSA, classifyMobileNetwork(lte, TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA))
        assertEquals(FIVE_G_NSA, classifyMobileNetwork(lte, TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED))
        assertEquals(FIVE_G_SA, classifyMobileNetwork(TelephonyManager.NETWORK_TYPE_NR, TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED))
        assertNull(classifyMobileNetwork(TelephonyManager.NETWORK_TYPE_UNKNOWN, none))
        assertNull(classifyMobileNetwork(TelephonyManager.NETWORK_TYPE_IWLAN, none))
    }

    @Test fun seedsOnceAndSuppressesFlappingWithoutDelayingDuplicateSamples() {
        val reducer = MobileNetworkReducer()
        val sim = reducer.reset()
        reducer.offer(sim, FIVE_G_NSA, 0)
        assertNull(reducer.settle(2_000))
        reducer.offer(sim, FOUR_G, 3_000)
        assertNull(reducer.settle(4_999))
        reducer.offer(sim, FIVE_G_NSA, 4_999)
        assertNull(reducer.settle(7_000))
        reducer.offer(sim, FOUR_G, 8_000)
        reducer.offer(sim, FOUR_G, 9_900)
        assertEquals(MobileNetworkTransition(FIVE_G_NSA, FOUR_G), reducer.settle(10_000))
        reducer.offer(sim, FOUR_G, 11_000)
        assertNull(reducer.settle(13_000))
        reducer.offer(sim, FIVE_G_SA, 14_000)
        assertEquals(MobileNetworkTransition(FOUR_G, FIVE_G_SA), reducer.settle(16_000))
        assertNull(reducer.settle(18_000))
    }

    @Test fun switchingDataSimsDropsPendingChangesAndLateCallbacksEvenAfterSwitchingBack() {
        val reducer = MobileNetworkReducer()
        val first = reducer.reset()
        reducer.offer(first, FIVE_G_SA, 0)
        assertNull(reducer.settle(2_000))
        reducer.offer(first, FOUR_G, 2_100)
        val second = reducer.reset()
        assertNull(reducer.settle(5_000))
        reducer.offer(second, FOUR_G, 6_000)
        assertNull(reducer.settle(8_000))
        val again = reducer.reset()
        reducer.offer(again, FIVE_G_SA, 9_000)
        assertNull(reducer.settle(11_000))
        reducer.offer(second, FOUR_G, 11_100)
        reducer.offer(first, FOUR_G, 11_200)
        assertNull(reducer.settle(15_000))
    }

    @Test fun unknownReadingsNeverHideAHandoff() {
        val reducer = MobileNetworkReducer()
        val sim = reducer.reset()
        reducer.offer(sim, FIVE_G_SA, 0)
        assertNull(reducer.settle(2_000))
        reducer.offer(sim, null, 3_000)
        reducer.offer(sim, FOUR_G, 3_500)
        assertEquals(MobileNetworkTransition(FIVE_G_SA, FOUR_G), reducer.settle(5_500))
        reducer.offer(sim, null, 6_000)
        assertNull(reducer.settle(8_000))
        reducer.offer(sim, FIVE_G_SA, 9_000)
        assertEquals(MobileNetworkTransition(FOUR_G, FIVE_G_SA), reducer.settle(11_000))
    }

    private fun rule(from: MobileNetworkType, to: MobileNetworkType, actionType: ActionType) =
        Automation(id = actionType.name, name = "Mobile network", createdAt = 1,
            triggerDefinitions = TriggerDefinitions(items = listOf(TriggerDefinition.MobileNetworkChanged(from, to))),
            action = actionType, actions = listOf(actionType)).normalizeTriggerStorage()

    @Test fun matchesBoth5gModesAndOnlyCorrectDirection() {
        val off = rule(FIVE_G, FOUR_G, ActionType.HOTSPOT_OFF)
        val on = rule(FOUR_G, FIVE_G, ActionType.HOTSPOT_ON)
        val rules = listOf(off, on)
        for (fiveG in listOf(FIVE_G_NSA, FIVE_G_SA)) {
            assertEquals(off.id, RuleEvaluator.evaluateMobileNetwork(rules, MobileNetworkTransition(fiveG, FOUR_G)).single().id)
            assertEquals(on.id, RuleEvaluator.evaluateMobileNetwork(rules, MobileNetworkTransition(FOUR_G, fiveG)).single().id)
        }
        assertTrue(RuleEvaluator.evaluateMobileNetwork(rules, MobileNetworkTransition(FIVE_G_NSA, FIVE_G_SA)).isEmpty())
        assertTrue(RuleEvaluator.evaluateMobileNetwork(listOf(off.copy(enabled = false)), MobileNetworkTransition(FIVE_G_NSA, FOUR_G)).isEmpty())
        assertTrue(RuleEvaluator.evaluateMobileNetwork(listOf(off.copy(conditions = listOf(RuleCondition(ConditionType.SCREEN_ON)))), MobileNetworkTransition(FIVE_G_NSA, FOUR_G), LiveSystemState(isScreenOn = false)).isEmpty())
    }

    @Test fun multipleDefinitionsDedupeAndRoundTripWithPermissions() {
        val off = rule(FIVE_G, FOUR_G, ActionType.HOTSPOT_OFF)
        val duplicate = off.copy(triggerDefinitions = TriggerDefinitions(items = listOf(
            TriggerDefinition.MobileNetworkChanged(FIVE_G, FOUR_G),
            TriggerDefinition.MobileNetworkChanged(FIVE_G_NSA, FOUR_G))))
        assertEquals(0, RuleEvaluator.evaluateMobileNetwork(listOf(duplicate), MobileNetworkTransition(FIVE_G_NSA, FOUR_G)).single().matchedTriggerIndex)
        val serialized = Json.encodeToString(Automation.serializer(), duplicate)
        assertEquals(duplicate.normalizedTriggers(), Json.decodeFromString(Automation.serializer(), serialized).normalizedTriggers())
        assertTrue(TriggerListenerDemand.from(listOf(duplicate)).needs(TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED))
        assertFalse(TriggerListenerDemand.from(listOf(duplicate.copy(enabled = false))).needs(TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED))
        assertTrue(requiredPermissions(off).containsAll(setOf(PermissionKind.PHONE_STATE, PermissionKind.SHIZUKU)))
        ImportValidator.validate(listOf(off))
        assertThrows(IllegalArgumentException::class.java) { ImportValidator.validate(listOf(rule(FOUR_G, FOUR_G, ActionType.HOTSPOT_OFF))) }
        assertFalse(mobileNetworkTransitionsOverlap(FIVE_G, FOUR_G, FOUR_G, FIVE_G))
        assertTrue(mobileNetworkTransitionsOverlap(FIVE_G, FOUR_G, FIVE_G_SA, FOUR_G))
    }
}
