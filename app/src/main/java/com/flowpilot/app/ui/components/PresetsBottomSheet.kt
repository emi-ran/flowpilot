@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flowpilot.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flowpilot.app.R
import com.flowpilot.app.data.model.AutomationPreset
import com.flowpilot.app.data.model.AutomationPresets
import com.flowpilot.app.data.model.PresetCategory
import com.flowpilot.app.ui.util.localizedLabel

/**
 * Muted per-category accent. Used only for the icon tile so
 * cards stay neutral and the single filled action button remains the strongest element.
 */
private val PresetCategory.darkAccent: Color
    get() = when (this) {
        PresetCategory.ROUTINE -> Color(0xFF8FB4EC)
        PresetCategory.BATTERY -> Color(0xFF7FC59A)
        PresetCategory.GESTURES -> Color(0xFFE0B463)
        PresetCategory.CONNECTIVITY -> Color(0xFF6FC3C7)
        PresetCategory.SAFETY_LOCATION -> Color(0xFFE39494)
    }

private val PresetCategory.lightAccent: Color
    get() = when (this) {
        PresetCategory.ROUTINE -> Color(0xFF3F6FB5)
        PresetCategory.BATTERY -> Color(0xFF2E7D52)
        PresetCategory.GESTURES -> Color(0xFF8A6516)
        PresetCategory.CONNECTIVITY -> Color(0xFF1F7378)
        PresetCategory.SAFETY_LOCATION -> Color(0xFFB04A4A)
    }

@Composable
fun PresetsBottomSheet(
    onSelectPreset: (AutomationPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedCategory by remember { mutableStateOf<PresetCategory?>(null) }

    val categories = remember { PresetCategory.entries.filter { cat -> AutomationPresets.all.any { it.category == cat } } }

    val filteredPresets = remember(selectedCategory) {
        if (selectedCategory == null) {
            AutomationPresets.all
        } else {
            AutomationPresets.all.filter { it.category == selectedCategory }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        // Handle all insets here: the drag handle and the header must both clear the status
        // bar and camera cutout, which the default content insets do not cover for the handle.
        contentWindowInsets = { WindowInsets(0) },
        dragHandle = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars),
                contentAlignment = Alignment.Center,
            ) {
                BottomSheetDefaults.DragHandle()
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Top clearance comes from the drag handle above; only the bottom inset applies here.
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.presets_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.btn_close))
                }
            }

            Spacer(Modifier.height(16.dp))

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    PresetFilterPill(
                        label = stringResource(R.string.all_filter),
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                    )
                }
                items(categories) { cat ->
                    PresetFilterPill(
                        label = cat.localizedLabel(),
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(filteredPresets, key = { it.id }) { preset ->
                    PresetCardItem(
                        preset = preset,
                        onUsePreset = {
                            onSelectPreset(preset)
                            onDismiss()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PresetFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = if (selected) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            Color.Transparent
        },
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun PresetCardItem(
    preset: AutomationPreset,
    onUsePreset: () -> Unit,
) {
    val accent = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        preset.category.darkAccent
    } else {
        preset.category.lightAccent
    }
    Surface(
        onClick = onUsePreset,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = presetIcon(preset.iconName),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(preset.titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Button(
                    onClick = onUsePreset,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.btn_use_preset),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(preset.descriptionRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun presetIcon(name: String): ImageVector = when (name) {
    "Bedtime" -> Icons.Default.Bedtime
    "DoNotDisturb" -> Icons.Default.DoNotDisturbOn
    "Headphones" -> Icons.Default.Headphones
    "DirectionsCar" -> Icons.Default.DirectionsCar
    "Work" -> Icons.Default.Work
    "Logout" -> Icons.AutoMirrored.Filled.Logout
    "Home" -> Icons.Default.Home
    "ScreenRotation" -> Icons.Default.ScreenRotation
    "FlashlightOff" -> Icons.Default.FlashlightOff
    "FlashlightOn" -> Icons.Default.FlashlightOn
    "Screenshot" -> Icons.Default.Screenshot
    "BatteryAlert" -> Icons.Default.BatteryAlert
    "BatteryFull" -> Icons.Default.BatteryFull
    "WifiTetheringOff" -> Icons.Default.WifiTetheringOff
    "NotificationsActive" -> Icons.Default.NotificationsActive
    "MyLocation" -> Icons.Default.MyLocation
    "Code" -> Icons.Default.Code
    else -> Icons.Default.AutoAwesome
}
