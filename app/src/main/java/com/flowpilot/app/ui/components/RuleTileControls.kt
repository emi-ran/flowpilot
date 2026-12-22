package com.flowpilot.app.ui.components

import android.app.StatusBarManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flowpilot.app.R
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.quicksettings.RuleTileIcons
import com.flowpilot.app.quicksettings.RuleTileSlots

/**
 * Assigns the rule to [slot] and, on Android 13+, asks the system to add the tile. Anything other
 * than a confirmed add leaves the tile available in the Quick Settings editor.
 */
fun addRuleTile(context: Context, slot: Int, ruleId: String, ruleName: String, icon: String) {
    val app = context.applicationContext
    RuleTileSlots.assign(app, slot, ruleId, icon)
    val manualHint = {
        Toast.makeText(context, context.getString(R.string.rule_tile_manual, slot + 1), Toast.LENGTH_LONG).show()
    }
    val statusBar = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.getSystemService(StatusBarManager::class.java)
    } else {
        null
    }
    if (statusBar == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        manualHint()
        return
    }
    runCatching {
        statusBar.requestAddTileService(
            RuleTileSlots.component(app, slot),
            ruleName,
            RuleTileIcons.platformIcon(icon),
            context.mainExecutor,
        ) { result ->
            if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
            ) {
                Toast.makeText(context, R.string.rule_tile_added, Toast.LENGTH_SHORT).show()
            } else {
                manualHint()
            }
        }
    }.onFailure { manualHint() }
}

/** Add/remove button for an already saved rule. */
@Composable
fun RuleTileButton(ruleId: String, ruleName: String, rules: List<Automation>) {
    val context = LocalContext.current
    var slot by remember(ruleId) { mutableStateOf(RuleTileSlots.slotOf(context, ruleId)) }
    var picking by remember { mutableStateOf(false) }
    var icon by remember(ruleId) {
        mutableStateOf(slot?.let { RuleTileSlots.icon(context, it) } ?: RuleTileIcons.DEFAULT)
    }

    fun add(target: Int) {
        addRuleTile(context, target, ruleId, ruleName, icon)
        slot = target
    }

    RuleTileIconPicker(icon) { chosen ->
        icon = chosen
        slot?.let { RuleTileSlots.setIcon(context, it, chosen) }
    }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(
        onClick = {
            if (slot != null) {
                RuleTileSlots.release(context, ruleId)
                slot = null
                Toast.makeText(context, R.string.rule_tile_removed, Toast.LENGTH_SHORT).show()
            } else {
                val free = RuleTileSlots.freeSlot(context)
                if (free != null) add(free) else picking = true
            }
        },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(stringResource(if (slot != null) R.string.rule_tile_remove else R.string.rule_tile_add))
    }
    if (picking) {
        RuleTileReplaceDialog(rules, onPick = { picking = false; add(it) }, onDismiss = { picking = false })
    }
}

/** Switch for a rule that is not saved yet; [slot] is assigned by the caller after saving. */
@Composable
fun RuleTileSwitch(
    slot: Int?,
    icon: String,
    rules: List<Automation>,
    onIconChange: (String) -> Unit,
    onSlotChange: (Int?) -> Unit,
) {
    val context = LocalContext.current
    var picking by remember { mutableStateOf(false) }
    fun toggle(on: Boolean) {
        if (!on) {
            onSlotChange(null)
            return
        }
        val free = RuleTileSlots.freeSlot(context)
        if (free != null) onSlotChange(free) else picking = true
    }
    Row(
        modifier = Modifier.fillMaxWidth().clickable { toggle(slot == null) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.rule_tile_add), modifier = Modifier.weight(1f))
        Switch(checked = slot != null, onCheckedChange = ::toggle)
    }
    if (slot != null) RuleTileIconPicker(icon, onIconChange)
    if (picking) {
        RuleTileReplaceDialog(rules, onPick = { picking = false; onSlotChange(it) }, onDismiss = { picking = false })
    }
}

@Composable
private fun RuleTileIconPicker(selected: String, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        RuleTileIcons.all.entries.chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { (key, vector) ->
                    val active = key == selected
                    IconButton(
                        onClick = { onSelect(key) },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .semantics { this.selected = active },
                    ) {
                        Icon(
                            vector,
                            contentDescription = key,
                            tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleTileReplaceDialog(rules: List<Automation>, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rule_tile_full_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (slot in 0 until RuleTileSlots.COUNT) {
                    val owner = RuleTileSlots.ruleId(context, slot)
                    Text(
                        "${slot + 1}. ${rules.firstOrNull { it.id == owner }?.normalizedName.orEmpty()}",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(slot) }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) } },
    )
}
