package com.flowpilot.app.engine

import com.flowpilot.app.data.model.*
import kotlin.math.roundToInt

/** Keep the raw step so percentages match the same quantization as the DO executors. */
data class SettingReading(val value: Int, val maximum: Int = 1)

internal fun LiveSystemState.matchesDeviceSetting(type: ConditionType, target: Int): Boolean? {
    val name = type.name
    return when (type) {
        ConditionType.AIRPLANE_MODE_ON -> isAirplaneModeOn
        ConditionType.AIRPLANE_MODE_OFF -> isAirplaneModeOn?.not()
        ConditionType.MOBILE_DATA_ON -> isMobileDataOn
        ConditionType.MOBILE_DATA_OFF -> isMobileDataOn?.not()
        ConditionType.LOCATION_ON -> isLocationOn
        ConditionType.LOCATION_OFF -> isLocationOn?.not()
        ConditionType.DEVICE_LOCKED -> locked
        else -> {
            val key = name.removeSuffix("_ON").removeSuffix("_OFF")
            val reading = settings[key] ?: return null
            when (name) {
                "SCREEN_TIMEOUT" -> reading.value == target * 1000
                "SCREEN_BRIGHTNESS" -> reading.value == target * 255 / 100
                in levelSettings -> reading.value == (reading.maximum * target / 100f).roundToInt()
                else -> reading.value == (if (name.endsWith("_ON")) 1 else 0)
            }
        }
    }
}

/** Establish a fresh baseline for each rule and target, including after permission loss. */
internal class DeviceTransitions {
    private data class Key(val id: String, val index: Int, val event: TriggerEvent, val target: Int)
    private val previous = mutableMapOf<Key, Boolean>()

    fun reset() = previous.clear()

    fun update(rules: List<Automation>, state: LiveSystemState, now: Long = System.currentTimeMillis()): List<Automation> {
        val active = mutableSetOf<Key>()
        val matches = linkedMapOf<String, Automation>()
        for (rule in rules) {
            if (!rule.enabled || rule.triggerEvent !in deviceEvents) continue
            val key = Key(rule.id, rule.matchedTriggerIndex, rule.triggerEvent, rule.stateValue)
            val type = ConditionType.valueOf(rule.triggerEvent.name)
            val current = state.matchesDeviceSetting(type, rule.stateValue) ?: continue
            active.add(key)
            val before = previous.put(key, current)
            if (before == false && current && !rule.isCoolingDown(now) &&
                RuleEvaluator.matchesRuleConditions(rule, state, now)) {
                matches.putIfAbsent(rule.id, rule)
            }
        }
        previous.keys.retainAll(active)
        return matches.values.toList()
    }
}
