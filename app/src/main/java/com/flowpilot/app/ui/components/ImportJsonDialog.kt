package com.flowpilot.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.flowpilot.app.R
import kotlinx.coroutines.delay

const val FLOWPILOT_JSON_GUIDE_URL =
    "https://raw.githubusercontent.com/emi-ran/flowpilot/main/skills/flowpilot-json-command/references/json-commands.md"

fun buildFlowPilotAiPrompt(taskPlaceholder: String): String =
    "Based on this guide, return only a valid FlowPilot CREATE_RULE JSON (no extra text):\n" +
        "$FLOWPILOT_JSON_GUIDE_URL\n\n" +
        "Do: $taskPlaceholder"

@Composable
fun ImportJsonDialog(
    isSubmitting: Boolean = false,
    errorMessage: String? = null,
    onErrorDismissed: () -> Unit = {},
    onImport: (rawJson: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val taskPlaceholder = stringResource(R.string.import_json_ai_prompt_placeholder)
    var rawJson by rememberSaveable { mutableStateOf("") }
    var promptCopied by remember { mutableStateOf(false) }

    LaunchedEffect(promptCopied) {
        if (promptCopied) {
            delay(2500L)
            promptCopied = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(stringResource(R.string.import_json_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.import_json_dialog_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilledTonalButton(
                    onClick = {
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        if (clipboard != null) {
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText(
                                    "FlowPilot AI prompt",
                                    buildFlowPilotAiPrompt(taskPlaceholder),
                                ),
                            )
                            promptCopied = true
                        }
                    },
                    enabled = !isSubmitting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = if (promptCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(
                            if (promptCopied) {
                                R.string.import_json_prompt_copied
                            } else {
                                R.string.import_json_copy_prompt_btn
                            },
                        ),
                    )
                }
                OutlinedTextField(
                    value = rawJson,
                    onValueChange = {
                        rawJson = it
                        if (!errorMessage.isNullOrBlank()) onErrorDismissed()
                    },
                    label = { Text(stringResource(R.string.import_json_field_label)) },
                    placeholder = { Text(stringResource(R.string.import_json_field_placeholder)) },
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    isError = !errorMessage.isNullOrBlank(),
                    enabled = !isSubmitting,
                    minLines = 6,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(rawJson) },
                enabled = rawJson.isNotBlank() && !isSubmitting,
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(stringResource(R.string.import_json_create_btn))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
            ) {
                Text(stringResource(R.string.btn_cancel))
            }
        },
    )
}
