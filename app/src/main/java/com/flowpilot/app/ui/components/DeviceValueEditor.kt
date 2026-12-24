package com.flowpilot.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flowpilot.app.R
import com.flowpilot.app.data.model.levelSettings
import com.flowpilot.app.data.model.timeoutSeconds
import kotlin.math.roundToInt

@Composable
internal fun DeviceValueEditor(name: String, value: Int, change: (Int) -> Unit) {
    if (name in levelSettings) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$value%", modifier = Modifier.width(54.dp))
            Slider(value.toFloat(), { change(it.roundToInt()) }, Modifier.weight(1f), valueRange = 0f..100f)
        }
    } else if (name == "SCREEN_TIMEOUT") {
        timeoutSeconds.forEach { seconds ->
            FilterChip(selected = seconds == value, onClick = { change(seconds) },
                label = { Text(timeoutLabel(seconds).orEmpty()) })
        }
    }
}

@Composable
internal fun timeoutLabel(seconds: Int): String? {
    val labels = listOf(R.string.action_screen_timeout_15s, R.string.action_screen_timeout_30s,
        R.string.action_screen_timeout_1m, R.string.action_screen_timeout_5m, R.string.action_screen_timeout_10m)
    return labels.getOrNull(timeoutSeconds.indexOf(seconds))?.let { stringResource(it) }
}
