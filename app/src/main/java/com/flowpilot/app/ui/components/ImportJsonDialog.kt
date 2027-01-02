package com.flowpilot.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.flowpilot.app.R
import com.flowpilot.app.actions.JsonImportFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var readingFile by remember { mutableStateOf(false) }
    var fileError by rememberSaveable { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val shownError = fileError?.let { stringResource(it) } ?: errorMessage

    // The picked text only fills the field; the user reviews it and imports it like pasted input.
    fun readFile(uri: Uri?) {
        if (uri == null) return
        readingFile = true
        fileError = null
        onErrorDismissed()
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.use { JsonImportFile.read(it) }
                        ?: JsonImportFile.Result.Unreadable
                } catch (_: Exception) {
                    JsonImportFile.Result.Unreadable
                }
            }
            when (result) {
                is JsonImportFile.Result.Text -> rawJson = result.content
                JsonImportFile.Result.TooLarge -> fileError = R.string.import_json_error_too_large
                JsonImportFile.Result.Unreadable -> fileError = R.string.import_json_error_file_unreadable
            }
            readingFile = false
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), ::readFile)
    val legacyFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent(), ::readFile)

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
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.import_json_dialog_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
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
                OutlinedButton(
                    onClick = {
                        // Any type: many file managers do not report .json files as application/json.
                        try {
                            filePicker.launch(arrayOf("*/*"))
                        } catch (_: android.content.ActivityNotFoundException) {
                            try {
                                legacyFilePicker.launch("*/*")
                            } catch (_: Exception) {
                                fileError = R.string.backup_picker_missing
                            }
                        } catch (_: Exception) {
                            fileError = R.string.backup_picker_missing
                        }
                    },
                    enabled = !isSubmitting && !readingFile,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.import_json_choose_file_btn))
                }
                OutlinedTextField(
                    value = rawJson,
                    onValueChange = {
                        rawJson = it
                        fileError = null
                        if (!errorMessage.isNullOrBlank()) onErrorDismissed()
                    },
                    label = { Text(stringResource(R.string.import_json_field_label)) },
                    placeholder = { Text(stringResource(R.string.import_json_field_placeholder)) },
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    isError = !shownError.isNullOrBlank(),
                    enabled = !isSubmitting && !readingFile,
                    minLines = 6,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!shownError.isNullOrBlank()) {
                    Text(
                        text = shownError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(rawJson) },
                enabled = rawJson.isNotBlank() && !isSubmitting && !readingFile,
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
