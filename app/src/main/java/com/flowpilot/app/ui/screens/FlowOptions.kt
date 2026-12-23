package com.flowpilot.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.flowpilot.app.R
import com.flowpilot.app.data.model.*
import com.flowpilot.app.ui.components.ActionPicker
import com.flowpilot.app.ui.components.FollowSwitch
import com.flowpilot.app.ui.components.SectionHeader
import com.flowpilot.app.ui.util.localizedLabel

internal fun normalizedFlow(flow: RuleFlow, actions: List<ActionType>): RuleFlow? {
    val allowed = actions.toSet() + setOf(ActionType.TORCH_ON, ActionType.TORCH_OFF, ActionType.HOTSPOT_ON, ActionType.HOTSPOT_OFF, ActionType.HOTSPOT_TOGGLE)
    val branch = flow.branch?.takeIf { it.children.isNotEmpty() }
    return flow.copy(branch = branch, elseActions = if (branch == null) emptyList() else flow.elseActions.filter { it in allowed }).takeUnless { it == RuleFlow() }
}

@Composable
internal fun FlowOptions(flow: RuleFlow, onChange: (RuleFlow) -> Unit, excludedConditions: Set<ConditionType> = emptySet(), triggers: List<TriggerDefinition> = emptyList(), configuredActions: List<ActionType> = emptyList()) {
    var expanded by remember { mutableStateOf(false) }
    var conditionPicker by remember { mutableStateOf(false) }
    if (conditionPicker) ConditionPickerDialog(excluded = excludedConditions, onAdd = { condition ->
        val group = flow.branch ?: ConditionNode.Group()
        onChange(flow.copy(branch = group.copy(children = group.children + ConditionNode.Leaf(condition))))
        conditionPicker = false
    }, onDismiss = { conditionPicker = false })
    var waitInput by remember { mutableStateOf(flow.waitMinutes.toString()) }
    val parts = buildList {
        if (flow.waitMinutes > 0) add(stringResource(R.string.flow_summary_wait, flow.waitMinutes))
        if (flow.branch != null) add(stringResource(R.string.flow_summary_branch))
        if (flow.holdMinutes.any { it > 0 }) add(stringResource(R.string.flow_summary_hold))
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.flow_options), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.rotate(if (expanded) 180f else 0f))
        }
        AnimatedVisibility(visible = expanded) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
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
        Row(Modifier.fillMaxWidth().clickable { onChange(flow.copy(restart = !flow.restart)) }, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.flow_restart), modifier = Modifier.weight(1f).padding(end = 12.dp))
            FollowSwitch(flow.restart, { onChange(flow.copy(restart = it)) })
        }
        triggers.forEachIndexed { index, trigger ->
            if (trigger.event in setOf(TriggerEvent.HOTSPOT_ON, TriggerEvent.HOTSPOT_OFF, TriggerEvent.TORCH_ON, TriggerEvent.TORCH_OFF)) {
                val current = flow.holdMinutes.getOrElse(index) { 0 }
                var holdInput by remember(index, trigger.event) { mutableStateOf(current.toString()) }
                OutlinedTextField(value = holdInput, onValueChange = { value ->
                    if (value.isEmpty() || value.toIntOrNull()?.let { it in 0..1440 } == true) {
                        holdInput = value
                        val holds = MutableList(triggers.size) { flow.holdMinutes.getOrElse(it) { 0 } }
                        holds[index] = value.toIntOrNull() ?: 0
                        onChange(flow.copy(holdMinutes = holds))
                    }
                }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), label = { Text(stringResource(R.string.flow_hold_minutes, trigger.event.localizedLabel())) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(stringResource(R.string.flow_branch), style = MaterialTheme.typography.titleSmall)
        flow.branch?.let { branch ->
            ConditionsSection(excludedConditions = excludedConditions, conditions = emptyList(), conditionTree = branch,
                onAddCondition = { conditionPicker = true }, onRemoveCondition = {}, onUpdateCondition = { _, _ -> },
                onTreeChange = { val group = it as? ConditionNode.Group; onChange(flow.copy(branch = group?.takeIf { it.children.isNotEmpty() }, elseActions = if (group?.children.isNullOrEmpty()) emptyList() else flow.elseActions)) })
            TextButton(onClick = { onChange(flow.copy(branch = null, elseActions = emptyList())) }) { Text(stringResource(R.string.flow_remove_branch)) }
        } ?: OutlinedButton(onClick = { conditionPicker = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.flow_add_branch))
        }
        }
        }
    }
}

/** Actions for the false side of the branch; placed after the DO actions so the rule reads top to bottom. */
@Composable
internal fun ElseActions(flow: RuleFlow, onChange: (RuleFlow) -> Unit, configuredActions: List<ActionType> = emptyList()) {
    if (flow.branch == null) return
    var actionPicker by remember { mutableStateOf(false) }
    if (actionPicker) ActionPicker(selected = null, unavailable = ActionType.entries.toSet() - (configuredActions.toSet() + setOf(ActionType.TORCH_ON, ActionType.TORCH_OFF, ActionType.HOTSPOT_ON, ActionType.HOTSPOT_OFF, ActionType.HOTSPOT_TOGGLE)) + flow.elseActions.toSet(), select = { action ->
        onChange(flow.copy(elseActions = flow.elseActions + action)); actionPicker = false
    }, onDismiss = { actionPicker = false })
    SectionHeader(title = stringResource(R.string.flow_else), modifier = Modifier.padding(top = 26.dp, bottom = 10.dp))
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        flow.elseActions.forEachIndexed { index, action ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(action.localizedLabel(), modifier = Modifier.weight(1f))
                    IconButton(onClick = { onChange(flow.copy(elseActions = flow.elseActions.filterIndexed { i, _ -> i != index })) }) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.flow_remove), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        OutlinedButton(onClick = { actionPicker = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.flow_add_else))
        }
        if (flow.elseActions.isNotEmpty()) {
            Text(stringResource(R.string.flow_shared_parameters), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
