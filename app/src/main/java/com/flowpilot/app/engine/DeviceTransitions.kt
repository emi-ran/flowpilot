package com.flowpilot.app.engine

import com.flowpilot.app.data.model.*
import kotlin.math.roundToInt

/** Keep the raw step so percentages match the same quantization as the DO executors. */
data class SettingReading(val value: Int, val maximum: Int = 1, val generation: Long = 0)

internal fun LiveSystemState.matchesDeviceSetting(type: ConditionType, target: Int): Boolean? {
    val name = type.name
    if (!validStateTarget(name, target)) return null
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
    private data class Key(val id: String, val revision: Long, val index: Int, val event: TriggerEvent, val target: Int)
    private val previous = mutableMapOf<Key, Boolean>()
    private val heldSince = mutableMapOf<Key, Long>()
    private val generations = mutableMapOf<Key, Long>()

    fun reset() { previous.clear(); heldSince.clear(); generations.clear() }

    fun update(rules: List<Automation>, state: LiveSystemState, now: Long = System.currentTimeMillis()): List<Automation> {
        val active = mutableSetOf<Key>()
        val matches = linkedMapOf<String, Automation>()
        for (rule in rules) {
            if (!rule.enabled || rule.triggerEvent !in deviceEvents) continue
            val key = Key(rule.id, rule.executionRevision, rule.matchedTriggerIndex, rule.triggerEvent, rule.stateValue)
            val type = ConditionType.valueOf(rule.triggerEvent.name)
            val current = state.matchesDeviceSetting(type, rule.stateValue) ?: continue
            active.add(key)
            val before = previous.put(key, current)
            val generation = state.settings[rule.triggerEvent.name.removeSuffix("_ON").removeSuffix("_OFF")]?.generation ?: 0
            val oldGeneration = generations.put(key, generation)
            val hold = if (rule.triggerEvent in setOf(TriggerEvent.HOTSPOT_ON, TriggerEvent.HOTSPOT_OFF, TriggerEvent.TORCH_ON, TriggerEvent.TORCH_OFF))
                rule.flow?.holdMinutes?.getOrNull(rule.matchedTriggerIndex)?.coerceAtLeast(0) ?: 0 else 0
            if (!current) heldSince.remove(key)
            if (current && heldSince.containsKey(key) && oldGeneration != null && generation != oldGeneration) heldSince[key] = android.os.SystemClock.elapsedRealtime()
            if (before == false && current && hold > 0) heldSince[key] = android.os.SystemClock.elapsedRealtime()
            val matured = heldSince[key]?.let { android.os.SystemClock.elapsedRealtime() - it >= hold * 60_000L } == true
            if ((if (hold > 0) matured else before == false && current) && !rule.isCoolingDown(now) &&
                RuleEvaluator.matchesRuleConditions(rule, state, now)) {
                matches.putIfAbsent(rule.id, rule)
                heldSince.remove(key)
            }
        }
        previous.keys.retainAll(active)
        heldSince.keys.retainAll(active)
        generations.keys.retainAll(active)
        return matches.values.toList()
    }
}
