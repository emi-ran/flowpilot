package com.flowpilot.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** One cell of [OptionSegments]. An [action] cell does something at once and is never "selected". */
internal data class OptionCell(
    val label: String,
    val selected: Boolean = false,
    val enabled: Boolean = true,
    val action: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Cells per row. Two or three options share a row, four form a 2x2 square and six a 3x2 grid (2x3 when
 * narrow); other counts share one row. When a word would break inside a cell, the options stack instead, so no row is left
 * with a single orphan cell.
 */
internal fun optionColumns(count: Int, fits: (columns: Int) -> Boolean): Int {
    val candidates = when (count) {
        4 -> listOf(2)
        6 -> listOf(3, 2)
        else -> listOf(count)
    }
    return candidates.firstOrNull(fits) ?: 1
}

private val CellPadding = 6.dp

/** A connected segmented control of equal-width cells; cells grow in height with their text. */
@Composable
internal fun OptionSegments(cells: List<OptionCell>, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val outline = MaterialTheme.colorScheme.outlineVariant
    val shape = RoundedCornerShape(12.dp)
    Surface(modifier = modifier.fillMaxWidth(), shape = shape, color = Color.Transparent, border = BorderStroke(1.dp, outline)) {
        BoxWithConstraints {
            val density = LocalDensity.current
            val longestWord = cells.flatMap { it.label.split(' ') }.maxOf {
                measurer.measure(it, style.copy(fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false).size.width
            }
            val columns = optionColumns(cells.size) { columns ->
                longestWord <= with(density) { (maxWidth / columns - CellPadding * 2).toPx() }
            }
            Column {
                cells.chunked(columns).forEachIndexed { rowIndex, row ->
                    if (rowIndex > 0) HorizontalDivider(color = outline)
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        row.forEachIndexed { index, cell ->
                            if (index > 0) VerticalDivider(color = outline)
                            Segment(cell, Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Segment(cell: OptionCell, modifier: Modifier) {
    val color = when {
        !cell.enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        cell.selected -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Box(
        modifier
            .background(if (cell.selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .then(
                if (cell.action) {
                    Modifier.clickable(enabled = cell.enabled, role = Role.Button, onClick = cell.onClick)
                } else {
                    Modifier.selectable(selected = cell.selected, enabled = cell.enabled, role = Role.RadioButton, onClick = cell.onClick)
                },
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = CellPadding, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            cell.label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (cell.selected) FontWeight.Bold else FontWeight.Medium,
            color = color,
            textAlign = TextAlign.Center,
        )
    }
}
