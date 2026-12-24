package com.flowpilot.app.ui.screens

import android.content.Context
import com.flowpilot.app.R
import com.flowpilot.app.data.model.ChargerTypeCondition
import com.flowpilot.app.data.model.ConditionCombinator
import com.flowpilot.app.data.model.ConditionNode
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.RingerModeCondition
import com.flowpilot.app.data.model.RuleCondition
import com.flowpilot.app.data.model.flattenConditions
import com.flowpilot.app.data.model.levelSettings
import com.flowpilot.app.data.model.timeoutSeconds
import com.flowpilot.app.ui.util.labelRes
import java.time.DayOfWeek
import java.time.format.TextStyle

/*
 * The editor shows a condition tree as flat lists. A plain (not negated) group is shown as its
 * children; anything else is one card. A path addresses a group by list index, level by level.
 * Stored structure is only changed where the user edits it.
 */

internal fun ConditionNode?.listItems(): List<ConditionNode> = when {
    this == null -> emptyList()
    this is ConditionNode.Group && !negate -> children
    else -> listOf(this)
}

internal fun ConditionNode?.listCombinator(): ConditionCombinator =
    (this as? ConditionNode.Group)?.takeIf { !it.negate }?.combinator ?: ConditionCombinator.AND

internal fun withListItems(
    root: ConditionNode?,
    items: List<ConditionNode>,
    combinator: ConditionCombinator = root.listCombinator(),
): ConditionNode? = when {
    items.isEmpty() -> null
    root is ConditionNode.Group && !root.negate -> root.copy(combinator = combinator, children = items)
    items.size == 1 -> items.single()
    else -> ConditionNode.Group(combinator = combinator, children = items)
}

internal fun groupAt(root: ConditionNode?, path: List<Int>): ConditionNode.Group? {
    var node = root.listItems().getOrNull(path.firstOrNull() ?: return null)
    path.drop(1).forEach { node = (node as? ConditionNode.Group)?.children?.getOrNull(it) }
    return node as? ConditionNode.Group
}

private fun updateChild(
    group: ConditionNode.Group,
    path: List<Int>,
    transform: (ConditionNode.Group) -> ConditionNode.Group,
): ConditionNode.Group = if (path.isEmpty()) {
    transform(group)
} else {
    group.copy(
        children = group.children.mapIndexed { index, child ->
            if (index == path.first() && child is ConditionNode.Group) updateChild(child, path.drop(1), transform) else child
        },
    )
}

internal fun updateGroupAt(
    root: ConditionNode?,
    path: List<Int>,
    transform: (ConditionNode.Group) -> ConditionNode.Group,
): ConditionNode? {
    val items = root.listItems()
    val index = path.firstOrNull() ?: return root
    val group = items.getOrNull(index) as? ConditionNode.Group ?: return root
    return withListItems(root, items.mapIndexed { i, item -> if (i == index) updateChild(group, path.drop(1), transform) else item })
}

internal fun removeAtPath(root: ConditionNode?, path: List<Int>): ConditionNode? =
    if (path.size == 1) {
        withListItems(root, root.listItems().filterIndexed { i, _ -> i != path.single() })
    } else {
        updateGroupAt(root, path.dropLast(1)) { it.copy(children = it.children.filterIndexed { i, _ -> i != path.last() }) }
    }

/** Adds or removes "Not". A negated single condition is shown as that condition, not as a group. */
internal fun toggleNot(node: ConditionNode): ConditionNode = when {
    node is ConditionNode.Leaf -> ConditionNode.Group(negate = true, children = listOf(node))
    node is ConditionNode.Group && node.negate && node.children.singleOrNull() is ConditionNode.Leaf -> node.children.single()
    else -> (node as ConditionNode.Group).copy(negate = !node.negate)
}

/** The condition a node is shown as, with whether it is negated; null for a group card. */
internal fun ConditionNode.asConditionCard(): Pair<RuleCondition, Boolean>? = when (this) {
    is ConditionNode.Leaf -> condition to false
    is ConditionNode.Group -> (children.singleOrNull() as? ConditionNode.Leaf)?.takeIf { negate }?.let { it.condition to true }
}

/** Group nesting as the import validator counts it. */
internal fun ConditionNode?.groupDepth(): Int = when (this) {
    is ConditionNode.Group -> 1 + (children.maxOfOrNull { it.groupDepth() } ?: 0)
    else -> 0
}

internal fun ConditionNode?.hasEmptyGroup(): Boolean =
    this is ConditionNode.Group && (children.isEmpty() || children.any { it.hasEmptyGroup() })

/** ONLY IF is stored as a flat AND list unless it needs a tree. */
internal fun conditionRoot(conditions: List<RuleCondition>, tree: ConditionNode?): ConditionNode? =
    tree ?: conditions.takeIf { it.isNotEmpty() }?.let { list -> ConditionNode.Group(children = list.map { ConditionNode.Leaf(it) }) }

internal fun storedConditions(previousTree: ConditionNode?, root: ConditionNode?): Pair<List<RuleCondition>, ConditionNode?> {
    val flat = previousTree == null && root.listCombinator() == ConditionCombinator.AND &&
        root.listItems().all { it is ConditionNode.Leaf }
    return root?.flattenConditions().orEmpty() to if (flat) null else root
}

internal data class SentenceWords(val and: String, val or: String, val not: String, val empty: String)

internal fun sentenceWords(context: Context) = SentenceWords(
    and = context.getString(R.string.condition_and),
    or = context.getString(R.string.condition_or),
    not = context.getString(R.string.condition_not_sentence),
    empty = context.getString(R.string.condition_group_empty),
)

/** A group as one readable line; [nested] groups get parentheses. */
internal fun conditionSentence(
    node: ConditionNode,
    words: SentenceWords,
    leaf: (RuleCondition) -> String,
    nested: Boolean = false,
): String = when (node) {
    is ConditionNode.Leaf -> leaf(node.condition)
    is ConditionNode.Group -> when {
        node.negate -> words.not.format(conditionSentence(node.copy(negate = false), words, leaf, true))
        node.children.isEmpty() -> words.empty
        node.children.size == 1 -> conditionSentence(node.children.single(), words, leaf, nested)
        else -> {
            val joiner = " ${if (node.combinator == ConditionCombinator.AND) words.and else words.or} "
            val text = node.children.joinToString(joiner) { conditionSentence(it, words, leaf, true) }
            if (nested) "($text)" else text
        }
    }
}

private fun clock(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

/** A condition with its setting, so a sentence keeps the whole meaning. */
internal fun conditionText(context: Context, condition: RuleCondition): String {
    val label = context.getString(condition.type.labelRes)
    val locale = context.resources.configuration.locales[0]
    val detail = when (condition.type) {
        ConditionType.BATTERY_BELOW, ConditionType.BATTERY_ABOVE -> "${condition.batteryLevel}%"
        ConditionType.BATTERY_TEMPERATURE_ABOVE -> "${condition.temperatureC}°C"
        ConditionType.LIGHT_BELOW, ConditionType.LIGHT_ABOVE -> "${condition.lightLux} lux"
        ConditionType.TIME_BETWEEN -> "${clock(condition.startMinute)}–${clock(condition.endMinute)}"
        ConditionType.DAYS_OF_WEEK ->
            if (condition.days.isEmpty()) context.getString(R.string.schedule_daily)
            else condition.days.sorted().joinToString(", ") { DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, locale) }
        ConditionType.WIFI_CONNECTED, ConditionType.WIFI_DISCONNECTED -> condition.wifiSsid
        ConditionType.BLUETOOTH_DEVICE_CONNECTED, ConditionType.BLUETOOTH_DEVICE_DISCONNECTED ->
            condition.bluetoothDeviceName.ifBlank { condition.bluetoothDeviceAddress }
        ConditionType.RINGER_MODE -> context.getString(
            when (condition.ringerMode) {
                RingerModeCondition.NORMAL -> R.string.cond_ringer_normal
                RingerModeCondition.VIBRATE -> R.string.cond_ringer_vibrate
                RingerModeCondition.SILENT -> R.string.cond_ringer_silent
            },
        )
        ConditionType.CHARGER_TYPE -> context.getString(
            when (condition.chargerType) {
                ChargerTypeCondition.AC -> R.string.cond_charger_ac
                ChargerTypeCondition.USB -> R.string.cond_charger_usb
                ChargerTypeCondition.WIRELESS -> R.string.cond_charger_wireless
            },
        )
        ConditionType.VARIABLE_EQUALS -> "${condition.variableName} = ${condition.variableValue}"
        ConditionType.APP_IN_FOREGROUND, ConditionType.APP_NOT_IN_FOREGROUND ->
            condition.appName.ifBlank { condition.appPackage }
        ConditionType.INSIDE_AREA, ConditionType.OUTSIDE_AREA ->
            condition.areaName.ifBlank { "${condition.areaLatitude}, ${condition.areaLongitude}" } + " (${condition.areaRadius} m)"
        ConditionType.SCREEN_TIMEOUT -> timeoutSeconds.indexOf(condition.stateValue).let { index ->
            listOf(
                R.string.action_screen_timeout_15s, R.string.action_screen_timeout_30s, R.string.action_screen_timeout_1m,
                R.string.action_screen_timeout_5m, R.string.action_screen_timeout_10m,
            ).getOrNull(index)?.let { context.getString(it) }.orEmpty()
        }
        else -> if (condition.type.name in levelSettings) "${condition.stateValue}%" else ""
    }
    return if (detail.isBlank()) label else "$label: $detail"
}
