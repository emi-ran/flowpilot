package com.flowpilot.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.flowpilot.app.R
import com.flowpilot.app.ui.components.OptionCell
import com.flowpilot.app.ui.components.OptionSegments

internal val cooldownPresets = listOf(0, 1, 5, 15, 60)
internal const val MAX_COOLDOWN_MINUTES = 1440

/** Editor-only value for an empty or zero Custom field. Save refuses it. */
internal const val INVALID_COOLDOWN = -1

/** The preset to show as selected, or null for Custom. */
internal fun selectedCooldownPreset(minutes: Int, customChosen: Boolean): Int? =
    minutes.takeIf { !customChosen && it in cooldownPresets }

/** What the Custom field's text means; null when the edit is not accepted at all. */
internal fun parseCustomCooldown(raw: String): Int? {
    if (raw.isEmpty()) return INVALID_COOLDOWN
    if (!raw.all { it in '0'..'9' }) return null
    val minutes = raw.toIntOrNull()?.takeIf { it <= MAX_COOLDOWN_MINUTES } ?: return null
    return if (minutes == 0) INVALID_COOLDOWN else minutes
}

/** "None", "5 min", "1 hour". */
@Composable
internal fun cooldownLabel(minutes: Int): String = when (minutes) {
    0 -> stringResource(R.string.cooldown_none)
    60 -> stringResource(R.string.cooldown_60m)
    else -> stringResource(R.string.create_cooldown_minutes, minutes)
}

@Composable
fun RuleCooldownSettings(
    cooldownMinutes: Int,
    onCooldownChange: (Int) -> Unit,
) {
    var customChosen by remember { mutableStateOf(false) }
    var focusWanted by remember { mutableStateOf(false) }
    val selected = selectedCooldownPreset(cooldownMinutes, customChosen)
    Text(
        stringResource(R.string.create_cooldown),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    val presetCells = cooldownPresets.map { minutes ->
        OptionCell(cooldownLabel(minutes), selected = selected == minutes, onClick = {
            customChosen = false
            onCooldownChange(minutes)
        })
    }
    OptionSegments(presetCells + OptionCell(stringResource(R.string.cooldown_custom), selected = selected == null, onClick = {
        if (selected != null) {
            customChosen = true
            focusWanted = true
            if (cooldownMinutes == 0) onCooldownChange(INVALID_COOLDOWN)
        }
    }))
    if (selected == null) {
        val focus = remember { FocusRequester() }
        var input by remember { mutableStateOf(cooldownMinutes.takeIf { it > 0 }?.toString().orEmpty()) }
        LaunchedEffect(cooldownMinutes) {
            if (parseCustomCooldown(input) != cooldownMinutes) input = cooldownMinutes.takeIf { it > 0 }?.toString().orEmpty()
        }
        LaunchedEffect(focusWanted) {
            if (focusWanted) {
                focus.requestFocus()
                focusWanted = false
            }
        }
        OutlinedTextField(
            value = input,
            onValueChange = { raw ->
                parseCustomCooldown(raw)?.let {
                    input = raw
                    customChosen = true
                    onCooldownChange(it)
                }
            },
            modifier = Modifier.padding(top = 8.dp).fillMaxWidth().focusRequester(focus),
            label = { Text(stringResource(R.string.cooldown_custom_label)) },
            supportingText = { Text(stringResource(R.string.cooldown_custom_limit)) },
            isError = cooldownMinutes < 0,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
}
