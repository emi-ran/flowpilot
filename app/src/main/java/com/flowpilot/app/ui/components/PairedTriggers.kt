package com.flowpilot.app.ui.components

import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.TriggerDefinition
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.data.model.legacyTriggerDefinition
import com.flowpilot.app.data.model.withTrigger

/** The same configuration (device, network, app, area) on another event. */
private fun TriggerDefinition.onEvent(event: TriggerEvent): TriggerDefinition =
    Automation(id = "", name = "", createdAt = 0).withTrigger(this).copy(triggerEvent = event).legacyTriggerDefinition()

/**
 * Adds both sides of a pair, at the end or in place of the trigger at [replaceAt], and returns the list
 * with the position to select. A replaced trigger from the same pair passes its configuration to both,
 * and a side the rule already has identically is not added again.
 */
internal fun insertTriggerPair(
    items: List<TriggerDefinition>,
    replaceAt: Int?,
    first: TriggerEvent,
    second: TriggerEvent,
): Pair<List<TriggerDefinition>, Int> {
    val replaced = replaceAt?.let { items[it] }?.takeIf { it.event == first || it.event == second }
    val others = items.filterIndexed { index, _ -> index != replaceAt }
    val added = listOf(first, second)
        .map { event ->
            replaced?.onEvent(event)
                ?: Automation(id = "", name = "", createdAt = 0, triggerEvent = event).legacyTriggerDefinition()
        }
        .filter { it !in others }
    val position = replaceAt ?: others.size
    val result = others.toMutableList().apply { addAll(position, added) }
    return result to position.coerceAtMost(result.lastIndex)
}

/**
 * Replaces the trigger at [index]. When it is the first side of [linked] and the second side right
 * after it still has the same configuration, that side follows; editing the second side ends this.
 */
internal fun replaceTrigger(
    items: List<TriggerDefinition>,
    index: Int,
    updated: TriggerDefinition,
    linked: Pair<TriggerEvent, TriggerEvent>?,
): List<TriggerDefinition> {
    val result = items.toMutableList()
    result[index] = updated
    val partner = items.getOrNull(index + 1)
    if (linked != null && items[index].event == linked.first && updated.event == linked.first &&
        partner == items[index].onEvent(linked.second)
    ) {
        result[index + 1] = updated.onEvent(linked.second)
    }
    return result
}
