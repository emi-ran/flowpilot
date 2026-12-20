package com.flowpilot.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.flowpilot.app.R
import com.flowpilot.app.data.model.*
import com.flowpilot.app.ui.components.ActionPicker
import com.flowpilot.app.ui.util.localizedLabel

internal fun normalizedFlow(flow: RuleFlow, actions: List<ActionType>): RuleFlow? {
    val allowed = actions.toSet() + setOf(ActionType.TORCH_ON, ActionType.TORCH_OFF, ActionType.HOTSPOT_ON, ActionType.HOTSPOT_OFF)
    val branch = flow.branch?.takeIf { it.children.isNotEmpty() }
    return flow.copy(branch = branch, elseActions = if (branch == null) emptyList() else flow.elseActions.filter { it in allowed }).takeUnless { it == RuleFlow() }
}

@Composable
internal fun FlowOptions(flow: RuleFlow, onChange: (RuleFlow) -> Unit, excludedConditions: Set<ConditionType> = emptySet(), triggers: List<TriggerDefinition> = emptyList(), configuredActions: List<ActionType> = emptyList()) {
    var expanded by remember { mutableStateOf(false) }
    var conditionPicker by remember { mutableStateOf(false) }
    var actionPicker by remember { mutableStateOf(false) }
    if (conditionPicker) ConditionPickerDialog(excluded = excludedConditions, onAdd = { condition ->
        val group = flow.branch ?: ConditionNode.Group()
        onChange(flow.copy(branch = group.copy(children = group.children + ConditionNode.Leaf(condition))))
        conditionPicker = false
    }, onDismiss = { conditionPicker = false })
    if (actionPicker) ActionPicker(selected = null, unavailable = ActionType.entries.toSet() - (configuredActions.toSet() + setOf(ActionType.TORCH_ON, ActionType.TORCH_OFF, ActionType.HOTSPOT_ON, ActionType.HOTSPOT_OFF)) + flow.elseActions.toSet(), select = { action ->
        onChange(flow.copy(elseActions = flow.elseActions + action)); actionPicker = false
    }, onDismiss = { actionPicker = false })
    var waitInput by remember { mutableStateOf(flow.waitMinutes.toString()) }
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        TextButton(onClick = { expanded = !expanded }) { Text(stringResource(R.string.flow_options)) }
        if (!expanded) {
            val parts = buildList {
                if (flow.waitMinutes > 0) add(stringResource(R.string.flow_summary_wait, flow.waitMinutes))
                if (flow.branch != null) add(stringResource(R.string.flow_summary_branch))
                if (flow.holdMinutes.any { it > 0 }) add(stringResource(R.string.flow_summary_hold))
            }
            if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        }
        if (expanded) {
        OutlinedTextField(
            value = waitInput,
            onValueChange = { value ->
                if (value.isEmpty() || value.toIntOrNull()?.let { it in 0..1440 } == true) {
                    waitInput = value
                    onChange(flow.copy(waitMinutes = value.toIntOrNull() ?: 0))
                }
            },
            label = { Text(stringResource(R.string.flow_wait_minutes)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.flow_restart))
            Switch(checked = flow.restart, onCheckedChange = { onChange(flow.copy(restart = it)) })
        }
        triggers.forEachIndexed { index, trigger ->
            if (trigger.event in setOf(TriggerEvent.HOTSPOT_ON, TriggerEvent.HOTSPOT_OFF, TriggerEvent.TORCH_ON, TriggerEvent.TORCH_OFF)) {
                val current = flow.holdMinutes.getOrElse(index) { 0 }
                var holdInput by remember(index) { mutableStateOf(current.toString()) }
                OutlinedTextField(value = holdInput, onValueChange = { value ->
                    if (value.isEmpty() || value.toIntOrNull()?.let { it in 0..1440 } == true) {
                        holdInput = value
                        val holds = MutableList(triggers.size) { flow.holdMinutes.getOrElse(it) { 0 } }
                        holds[index] = value.toIntOrNull() ?: 0
                        onChange(flow.copy(holdMinutes = holds))
                    }
                }, label = { Text(stringResource(R.string.flow_hold_minutes, trigger.event.localizedLabel())) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
        }
        Text(stringResource(R.string.flow_branch), style = MaterialTheme.typography.titleSmall)
        flow.branch?.let { branch ->
            ConditionsSection(excludedConditions = excludedConditions, conditions = emptyList(), conditionTree = branch,
                onAddCondition = { conditionPicker = true }, onRemoveCondition = {}, onUpdateCondition = { _, _ -> },
                onTreeChange = { val group = it as? ConditionNode.Group; onChange(flow.copy(branch = group?.takeIf { it.children.isNotEmpty() }, elseActions = if (group?.children.isNullOrEmpty()) emptyList() else flow.elseActions)) })
        } ?: TextButton(onClick = { conditionPicker = true }) { Text(stringResource(R.string.flow_add_branch)) }
        if (flow.branch != null) {
            TextButton(onClick = { onChange(flow.copy(branch = null, elseActions = emptyList())) }) { Text(stringResource(R.string.flow_remove_branch)) }
            Text(stringResource(R.string.flow_true_actions), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.flow_else))
            flow.elseActions.forEachIndexed { index, action ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(action.localizedLabel())
                    TextButton(onClick = { onChange(flow.copy(elseActions = flow.elseActions.filterIndexed { i, _ -> i != index })) }) { Text(stringResource(R.string.flow_remove)) }
                }
            }
            TextButton(onClick = { actionPicker = true }) { Text(stringResource(R.string.flow_add_else)) }
            Text(stringResource(R.string.flow_shared_parameters), style = MaterialTheme.typography.bodySmall)
        }
        }
    }
}
