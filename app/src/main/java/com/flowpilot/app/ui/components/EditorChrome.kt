package com.flowpilot.app.ui.components

import androidx.core.view.WindowCompat
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.SideEffect
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import android.view.Window
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flowpilot.app.R

private val EditorRowShape = RoundedCornerShape(16.dp)
private val EditorRowHeight = 52.dp

@Composable
private fun editorRowBorder() = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

/** The icon square at the start of every trigger, condition, action and wait card. */
@Composable
internal fun CardIconTile(icon: ImageVector, accent: Color, appPackage: String = "") {
    Box(
        Modifier.size(42.dp).background(accent.copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (appPackage.isNotEmpty()) {
            AppIconImage(packageName = appPackage, modifier = Modifier.size(28.dp), fallbackIcon = icon)
        } else {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
        }
    }
}

/** The one remove button of editor cards. Red is kept for deleting whole rules. */
@Composable
internal fun CardRemoveButton(description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Default.Close, description, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Dark or light status and navigation bar icons to match the app theme, not the system one. */
@Composable
internal fun SystemBarIcons(window: Window?) {
    val lightBackground = MaterialTheme.colorScheme.background.luminance() > 0.5f
    SideEffect {
        if (window != null) WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = lightBackground
            isAppearanceLightNavigationBars = lightBackground
        }
    }
}

/** [SystemBarIcons] for a full-screen dialog, which has a window of its own. */
@Composable
internal fun DialogSystemBarIcons() = SystemBarIcons((LocalView.current.parent as? DialogWindowProvider)?.window)

/** The one "Add ..." button of the rule editor. */
@Composable
fun AddButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = EditorRowHeight),
        shape = EditorRowShape,
        border = editorRowBorder(),
    ) {
        Icon(Icons.Default.Add, null)
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}

/** A tappable field inside an editor card: filled, so cards are never boxed inside boxes. */
@Composable
internal fun InsetCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = shape,
        border = border,
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerHigh),
        content = content,
    )
}

/** Collapsible editor row with the same shape, border, background and height as [AddButton]. */
@Composable
fun CollapsibleSection(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = EditorRowShape,
        border = editorRowBorder(),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onToggle).heightIn(min = EditorRowHeight).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (summary.isNotEmpty()) {
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(if (expanded) 180f else 0f),
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

/** Keeps Save at the bottom edge, above the navigation bar or the keyboard. */
@Composable
fun EditorBottomBar(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) { content() }
    }
}

/**
 * Returns the action for every way of leaving an editor without saving: it leaves at once when
 * nothing changed and asks first otherwise.
 */
@Composable
fun rememberLeaveGuard(hasChanges: () -> Boolean, leave: () -> Unit): () -> Unit {
    var asking by remember { mutableStateOf(false) }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.discard_changes_title)) },
            confirmButton = {
                TextButton(onClick = { asking = false; leave() }) {
                    Text(stringResource(R.string.btn_discard), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { asking = false }) { Text(stringResource(R.string.btn_keep_editing)) }
            },
        )
    }
    return { if (hasChanges()) asking = true else leave() }
}

/** Draws the settings over the bottom [by] of the header's press area, so the highlight gets room without adding space. */
internal fun Modifier.pullUp(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val offset = by.roundToPx()
    layout(placeable.width, (placeable.height - offset).coerceAtLeast(0)) { placeable.place(0, -offset) }
}
