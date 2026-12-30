package com.flowpilot.app.ui.screens

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.Timer
import com.flowpilot.app.ui.components.CardRemoveButton
import com.flowpilot.app.ui.components.CardIconTile
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.flowpilot.app.R
import com.flowpilot.app.data.model.*
import com.flowpilot.app.ui.components.FollowSwitch

internal fun normalizedFlow(flow: RuleFlow): RuleFlow? {
    // An If without conditions is kept while Otherwise has actions, so leaving still warns; Save refuses it.
    val branch = flow.branch?.takeIf { it.children.isNotEmpty() || flow.elseActions.isNotEmpty() }
    // The card accepts any number of seconds; stored rules keep 0..59 so whole minutes stay in waitMinutes.
    val wait = flow.totalWaitSeconds.coerceAtMost(RuleFlow.MAX_WAIT_SECONDS)
    return flow.copy(
        waitMinutes = (wait / 60).toInt(),
        waitSeconds = (wait % 60).toInt(),
        branch = branch,
        elseActions = if (branch == null) emptyList() else flow.elseActions.distinct(),
    )
        .takeUnless { it == RuleFlow() }
}

internal fun RuleFlow.withoutBranch() = copy(branch = null, elseActions = emptyList())

internal fun RuleFlow.withoutWait() = copy(waitMinutes = 0, waitSeconds = 0, restart = false)

/** "If" added but left without a condition. */
internal fun RuleFlow.hasEmptyBranch() = branch?.children?.isEmpty() == true

/** Then actions, then the ones only Otherwise has: everything the rule may run. */
internal fun ruleActions(actions: List<ActionType>, flow: RuleFlow): List<ActionType> =
    if (flow.branch == null) actions else (actions + flow.elseActions).distinct()

/** Actions that show settings on their card. */
internal fun ActionType.hasSettingsCard(): Boolean = when (this) {
    ActionType.SHOW_NOTIFICATION, ActionType.VIBRATE, ActionType.PLAY_SOUND, ActionType.SET_MEDIA_VOLUME,
    ActionType.SET_NOTIFICATION_VOLUME, ActionType.SET_ALARM_VOLUME, ActionType.MEDIA_PLAY, ActionType.MEDIA_PAUSE,
    ActionType.MEDIA_TOGGLE, ActionType.MEDIA_NEXT, ActionType.MEDIA_PREVIOUS, ActionType.MUSIC_SEARCH,
    ActionType.MUSIC_PLAY_LINK, ActionType.LAUNCH_APP, ActionType.OPEN_URL, ActionType.COPY_TO_CLIPBOARD,
    ActionType.RUN_TERMUX_COMMAND,
    ActionType.CREATE_CALENDAR_EVENT, ActionType.CREATE_ALARM, ActionType.START_TIMER, ActionType.EXECUTE_JSON_COMMAND,
    ActionType.HTTP_WEBHOOK, ActionType.SPEAK_TEXT, ActionType.DIAL_NUMBER, ActionType.CALL_NUMBER,
    ActionType.SEND_SMS, ActionType.DRAFT_SMS, ActionType.SET_SCREEN_BRIGHTNESS, ActionType.DISMISS_NOTIFICATION,
    ActionType.FORCE_STOP_APP, ActionType.TAKE_PHOTO -> true
    else -> false
}

private val Ease = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Composable
private fun Reveal(visible: Boolean, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(tween(250, easing = Ease)) + fadeIn(tween(150)),
        exit = shrinkVertically(tween(200, easing = Ease)) + fadeOut(tween(100)),
    ) {
        Column(content = content)
    }
}

/**
 * The DO section, read top to bottom in the order the engine runs it: wait, If, Then, Otherwise.
 * [thenContent] is the main action list; [otherwiseContent] the list for the false side.
 */
@Composable
internal fun DoSection(
    flow: RuleFlow,
    onFlowChange: (RuleFlow) -> Unit,
    excludedConditions: Set<ConditionType>,
    thenContent: @Composable () -> Unit,
    otherwiseContent: @Composable () -> Unit,
) {
    var waitAdded by remember { mutableStateOf(false) }
    var confirmRemoveBranch by remember { mutableStateOf(false) }
    val waiting = waitAdded || flow.totalWaitSeconds > 0
    val branched = flow.branch != null
    val line = MaterialTheme.colorScheme.outlineVariant

    Reveal(waiting) {
        WaitCard(flow, onFlowChange) {
            waitAdded = false
            onFlowChange(flow.withoutWait())
        }
        Spacer(Modifier.height(12.dp))
    }

    Column(
        if (branched) {
            Modifier.drawBehind {
                val x = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) 1.dp.toPx() else size.width - 1.dp.toPx()
                drawLine(line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
            }.padding(start = 12.dp)
        } else {
            Modifier
        },
    ) {
        Reveal(branched) {
            BlockLabel(stringResource(R.string.flow_if)) {
                CardRemoveButton(stringResource(R.string.flow_remove_if)) {
                    if (flow.elseActions.isEmpty()) onFlowChange(flow.withoutBranch()) else confirmRemoveBranch = true
                }
            }
            flow.branch?.let { branch ->
                ConditionListEditor(
                    root = branch,
                    excluded = excludedConditions,
                    onChange = { root ->
                        val group = when (root) {
                            is ConditionNode.Group -> root
                            is ConditionNode.Leaf -> ConditionNode.Group(children = listOf(root))
                            null -> ConditionNode.Group()
                        }
                        onFlowChange(flow.copy(branch = group))
                    },
                )
            }
        }
        if (branched) BlockLabel(stringResource(R.string.flow_then))
        thenContent()
        Reveal(branched) {
            BlockLabel(stringResource(R.string.flow_else))
            otherwiseContent()
        }
    }

    if (!branched || !waiting) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!branched) {
                AddOptionButton(stringResource(R.string.flow_branch)) { onFlowChange(flow.copy(branch = ConditionNode.Group())) }
            }
            if (!waiting) AddOptionButton(stringResource(R.string.flow_wait)) { waitAdded = true }
        }
    }

    if (confirmRemoveBranch) {
        AlertDialog(
            onDismissRequest = { confirmRemoveBranch = false },
            title = { Text(stringResource(R.string.flow_remove_if)) },
            text = { Text(stringResource(R.string.flow_remove_if_message)) },
            confirmButton = {
                TextButton({
                    confirmRemoveBranch = false
                    onFlowChange(flow.withoutBranch())
                }) { Text(stringResource(R.string.flow_remove)) }
            },
            dismissButton = { TextButton({ confirmRemoveBranch = false }) { Text(stringResource(R.string.btn_cancel)) } },
        )
    }
}

@Composable
private fun BlockLabel(text: String, trailing: @Composable () -> Unit = {}) {
    // The end padding puts the remove button in line with the ones inside the cards below.
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).semantics { heading() })
        trailing()
    }
}

/** A quieter sibling of "Add action". */
@Composable
private fun AddOptionButton(text: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
        contentPadding = PaddingValues(start = 12.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Icon(Icons.Default.Add, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text)
    }
}

/** "10 min 30 sec", leaving out zero parts; empty when there is no wait. */
internal fun waitDuration(totalSeconds: Long, minutes: String, seconds: String): String = listOfNotNull(
    (totalSeconds / 60).takeIf { it > 0 }?.let { minutes.format(it) },
    (totalSeconds % 60).takeIf { it > 0 }?.let { seconds.format(it) },
).joinToString(" ")

@Composable
private fun WaitField(value: Int, label: String, max: Long, onChange: (Int) -> Unit, modifier: Modifier) {
    var input by remember { mutableStateOf(value.takeIf { it > 0 }?.toString().orEmpty()) }
    LaunchedEffect(value) {
        if ((input.toIntOrNull() ?: 0) != value) input = value.toString()
    }
    OutlinedTextField(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        value = input,
        onValueChange = { raw ->
            if (raw.isEmpty() || raw.toLongOrNull()?.let { it in 0..max } == true) {
                input = raw
                onChange(raw.toIntOrNull() ?: 0)
            }
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun WaitCard(flow: RuleFlow, onChange: (RuleFlow) -> Unit, onRemove: () -> Unit) {
    val duration = waitDuration(flow.totalWaitSeconds, stringResource(R.string.flow_part_minutes), stringResource(R.string.flow_part_seconds))
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column {
            Row(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CardIconTile(Icons.Default.Timer, Color(0xFFCE93D8))
                Spacer(Modifier.width(12.dp))
                Text(
                    if (duration.isEmpty()) stringResource(R.string.flow_wait) else stringResource(R.string.flow_wait_title, duration),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                CardRemoveButton(stringResource(R.string.flow_remove_wait), onRemove)
            }
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WaitField(flow.waitMinutes, stringResource(R.string.flow_minutes_label),
                    (RuleFlow.MAX_WAIT_SECONDS - flow.waitSeconds) / 60,
                    { onChange(flow.copy(waitMinutes = it)) }, Modifier.weight(1f))
                WaitField(flow.waitSeconds, stringResource(R.string.flow_seconds_label),
                    RuleFlow.MAX_WAIT_SECONDS - flow.waitMinutes * 60L,
                    { onChange(flow.copy(waitSeconds = it)) }, Modifier.weight(1f))
            }
            Row(
                Modifier.fillMaxWidth().clickable { onChange(flow.copy(restart = !flow.restart)) }
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.flow_restart), modifier = Modifier.weight(1f).padding(end = 12.dp))
                FollowSwitch(flow.restart, { onChange(flow.copy(restart = it)) })
            }
        }
    }
}

/** Subtitle of the collapsed Advanced section: only what differs from the defaults. */
@Composable
internal fun advancedSummary(cooldownMinutes: Int, label: String, quickTile: Boolean = false): String {
    val parts = buildList {
        if (cooldownMinutes > 0) add(stringResource(R.string.cooldown_prefix, cooldownLabel(cooldownMinutes)))
        if (label.isNotBlank()) add(label.trim())
        if (quickTile) add(stringResource(R.string.rule_tile_add))
    }
    return parts.joinToString(" · ")
}
