package com.flowpilot.app.ui.screens

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import com.flowpilot.app.ui.components.CardIconTile
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.ui.text.font.FontWeight
import com.flowpilot.app.ui.components.DialogSystemBarIcons
import com.flowpilot.app.ui.components.CardRemoveButton
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.flowpilot.app.R
import com.flowpilot.app.data.model.ConditionCombinator
import com.flowpilot.app.data.model.ConditionNode
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.flattenConditions
import com.flowpilot.app.ui.components.AddButton

/** The one condition editor: ONLY IF, If, and the screen a group opens in. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConditionListEditor(
    root: ConditionNode?,
    onChange: (ConditionNode?) -> Unit,
    excluded: Set<ConditionType> = emptySet(),
) {
    var openPath by remember { mutableStateOf<List<Int>?>(null) }
    // A new group has no conditions yet and cannot be stored, so it waits here until it has one.
    var pending by remember { mutableStateOf<ConditionNode?>(null) }
    var justAdded by remember { mutableStateOf<ConditionNode?>(null) }
    val shown = pending ?: root
    val change: (ConditionNode?) -> Unit = { next ->
        if (next.hasEmptyGroup()) {
            pending = next
        } else {
            pending = null
            onChange(next)
        }
    }
    val addGroup: (ConditionNode?, List<Int>) -> Unit = { next, path ->
        pending = next
        justAdded = next
        openPath = path
    }

    ConditionList(shown, emptyList(), change, excluded, onOpen = { openPath = it }, onAddGroup = addGroup)

    val path = openPath ?: return
    val back = {
        if (groupAt(shown, path)?.children?.isEmpty() == true) {
            if (pending != null && pending == justAdded) pending = null else change(removeAtPath(shown, path))
        }
        openPath = path.dropLast(1).ifEmpty { null }
    }
    Dialog(
        onDismissRequest = back,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogSystemBarIcons()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                TopAppBar(
                    title = { Text(stringResource(R.string.condition_group_title), fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.content_desc_back)) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
                key(path) {
                    Column(
                        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 20.dp),
                    ) {
                        ConditionList(shown, path, change, excluded, onOpen = { openPath = it }, onAddGroup = addGroup)
                    }
                }
            }
        }
    }
}

/** The cards of the list at [path] (empty for the top level), with "and"/"or" between them. */
@Composable
private fun ConditionList(
    root: ConditionNode?,
    path: List<Int>,
    onChange: (ConditionNode?) -> Unit,
    excluded: Set<ConditionType>,
    onOpen: (List<Int>) -> Unit,
    onAddGroup: (ConditionNode?, List<Int>) -> Unit,
) {
    val group = if (path.isEmpty()) null else groupAt(root, path) ?: return
    val items = group?.children ?: root.listItems()
    val combinator = group?.combinator ?: root.listCombinator()
    val context = LocalContext.current
    val write: (List<ConditionNode>, ConditionCombinator) -> ConditionNode? = { next, joined ->
        if (path.isEmpty()) {
            withListItems(root, next, joined)
        } else {
            updateGroupAt(root, path) { it.copy(children = next, combinator = joined) }
        }
    }
    var picking by remember { mutableStateOf(false) }
    if (picking) {
        ConditionPickerDialog(
            excluded = excluded,
            onAdd = {
                onChange(write(items + ConditionNode.Leaf(it), combinator))
                picking = false
            },
            onDismiss = { picking = false },
        )
    }

    Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { index, item ->
            if (index > 0) {
                CombinatorConnector(combinator) {
                    val other = if (combinator == ConditionCombinator.AND) ConditionCombinator.OR else ConditionCombinator.AND
                    onChange(write(items, other))
                }
            }
            key(index) {
                val replace: (ConditionNode) -> Unit = { node ->
                    onChange(write(items.mapIndexed { i, old -> if (i == index) node else old }, combinator))
                }
                val remove = { onChange(write(items.filterIndexed { i, _ -> i != index }, combinator)) }
                val card = item.asConditionCard()
                val negated = card?.second ?: (item as ConditionNode.Group).negate
                val menu: @Composable () -> Unit = {
                    val toggled = items.mapIndexed { i, old -> if (i == index) toggleNot(old) else old }
                    val newGroup = ConditionNode.Group()
                    ConditionMenu(
                        negated = negated,
                        canNegate = write(toggled, combinator).groupDepth() <= ConditionNode.MAX_DEPTH,
                        canGroup = (root?.flattenConditions()?.size ?: 0) < ConditionNode.MAX_LEAVES &&
                            write(items + newGroup, combinator).groupDepth() <= ConditionNode.MAX_DEPTH,
                        onNot = { onChange(write(toggled, combinator)) },
                        onAddGroup = { onAddGroup(write(items + newGroup, combinator), path + items.size) },
                    )
                }
                if (card != null) {
                    ConditionEditorCard(
                        condition = card.first,
                        onUpdate = { updated ->
                            val leaf = ConditionNode.Leaf(updated)
                            replace(if (card.second) (item as ConditionNode.Group).copy(children = listOf(leaf)) else leaf)
                        },
                        onRemove = remove,
                        negated = card.second,
                        menu = menu,
                    )
                } else {
                    val words = sentenceWords(context)
                    val inner = (item as ConditionNode.Group).copy(negate = false)
                    Card(
                        onClick = { onOpen(path + index) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            CardIconTile(Icons.Default.AccountTree, MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                if (item.negate) NotLabel()
                                Text(
                                    conditionSentence(inner, words, { conditionText(context, it) }, nested = item.negate),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                            menu()
                            CardRemoveButton(stringResource(R.string.btn_remove_condition_group)) { remove() }
                        }
                    }
                }
            }
        }
        if ((root?.flattenConditions()?.size ?: 0) < ConditionNode.MAX_LEAVES) {
            AddButton(stringResource(R.string.btn_add_condition), { picking = true })
        }
    }
}

@Composable
internal fun NotLabel() {
    Text(
        stringResource(R.string.condition_not),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun ColumnScope.CombinatorConnector(combinator: ConditionCombinator, onSwitch: () -> Unit) {
    TextButton(onSwitch, Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
        Text(stringResource(if (combinator == ConditionCombinator.AND) R.string.condition_and else R.string.condition_or))
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Default.SwapVert, stringResource(R.string.condition_switch_join), Modifier.size(18.dp))
    }
}

@Composable
private fun ConditionMenu(
    negated: Boolean,
    canNegate: Boolean,
    canGroup: Boolean,
    onNot: () -> Unit,
    onAddGroup: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton({ expanded = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.condition_more), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        DropdownMenu(expanded, { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.condition_not)) },
                trailingIcon = if (negated) { { Icon(Icons.Default.Check, null) } } else null,
                enabled = canNegate,
                onClick = { expanded = false; onNot() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.btn_add_condition_group)) },
                enabled = canGroup,
                onClick = { expanded = false; onAddGroup() },
            )
        }
    }
}
