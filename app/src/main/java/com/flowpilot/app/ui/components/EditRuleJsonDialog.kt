package com.flowpilot.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flowpilot.app.R
import com.flowpilot.app.data.backup.BackupManager
import com.flowpilot.app.data.backup.ImportValidator
import com.flowpilot.app.data.model.Automation
import kotlinx.serialization.json.*

private val editJson = Json { encodeDefaults = true; prettyPrint = true }

// Check before the recursive JSON parser runs. Brackets inside strings are not nesting.
private fun validateEditDocument(content: String) {
    require(content.length <= ImportValidator.MAX_DOCUMENT_BYTES)
    require(content.toByteArray(Charsets.UTF_8).size <= ImportValidator.MAX_DOCUMENT_BYTES)
    var depth = 0
    var quoted = false
    var escaped = false
    for (char in content) {
        if (quoted) {
            if (escaped) escaped = false
            else if (char == '\\') escaped = true
            else if (char == '"') quoted = false
        } else {
            when (char) {
                '"' -> quoted = true
                '{', '[' -> { depth++; require(depth <= 64) }
                '}', ']' -> { depth--; require(depth >= 0) }
            }
        }
    }
    require(!quoted && depth == 0)
}

private fun requireSmsFilterFields(element: JsonElement) {
    when (element) {
        is JsonObject -> {
            if ((element["type"] as? JsonPrimitive)?.content == "SMS_RECEIVED") {
                require("smsSenderFilter" in element)
            }
            element.values.forEach(::requireSmsFilterFields)
        }
        is JsonArray -> element.forEach(::requireSmsFilterFields)
        else -> Unit
    }
}

private val protectedKeys = listOf(
    "id", "enabled", "executionRevision", "createdAt", "lastTriggeredAt",
    "executionLeaseToken", "executionLeaseExpiresAt", "webhookUrl", "webhookHeaders",
    "webhookBody", "jsonCommandSource", "termux", "calendarAccountName", "calendarAccountType",
    "calendarName", "phoneNumber", "smsRecipient", "smsSenderFilter",
)

// Restore redacted values only at the exact original location. Arrays containing redactions
// must stay unchanged, because moving an element could attach a secret to another trigger.
private fun restoreRedactions(full: JsonElement, safe: JsonElement, edited: JsonElement): JsonElement {
    if (full == safe) return edited
    if (full is JsonObject && safe is JsonObject && edited is JsonObject) {
        return JsonObject(edited.mapValues { (key, value) ->
            if (key in full && key in safe) restoreRedactions(full.getValue(key), safe.getValue(key), value) else value
        }.also { result ->
            require(safe.keys.filter { full[it] != safe[it] }.all { it in result })
        })
    }
    if (full is JsonArray && safe is JsonArray) {
        require(edited == safe)
        return full
    }
    require(edited == safe)
    return full
}

/** The redacted JSON the dialog copies out. */
internal fun exportForEditing(draft: Automation): String =
    BackupManager.exportSingleToString(draft.copy(executionLeaseToken = "", executionLeaseExpiresAt = 0L))

/** Turns pasted JSON back into [draft]'s rule; throws when it is invalid or touches protected values. */
internal fun applyEditedRuleJson(draft: Automation, input: String): Automation {
    validateEditDocument(input)
    val full = editJson.encodeToJsonElement(Automation.serializer(), draft)
    val safeTree = editJson.parseToJsonElement(exportForEditing(draft))
    val edited = editJson.parseToJsonElement(input)
    require(edited is JsonObject && safeTree is JsonObject)
    require(protectedKeys.all { it in edited && edited[it] == safeTree[it] })
    requireSmsFilterFields(edited)
    val candidate = editJson.decodeFromJsonElement(Automation.serializer(), edited)
    require(BackupManager.sanitizeForPlainExport(candidate) == candidate)
    require(candidate.executionLeaseToken.isEmpty() && candidate.executionLeaseExpiresAt == 0L)
    val merged = restoreRedactions(full, safeTree, edited)
    val parsed = editJson.decodeFromJsonElement(Automation.serializer(), merged).copy(
        id = draft.id, enabled = draft.enabled, executionRevision = draft.executionRevision,
        createdAt = draft.createdAt, lastTriggeredAt = draft.lastTriggeredAt,
        executionLeaseToken = draft.executionLeaseToken, executionLeaseExpiresAt = draft.executionLeaseExpiresAt,
    )
    ImportValidator.validate(listOf(parsed))
    return parsed
}

@Composable
fun EditRuleJsonDialog(draft: Automation, onApply: (Automation) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val safe = remember(draft) { exportForEditing(draft) }
    val placeholder = stringResource(R.string.import_json_ai_prompt_placeholder)
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    fun copy(text: String) {
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
            ?.setPrimaryClip(ClipData.newPlainText("FlowPilot", text))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_json_title)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.edit_json_warning))
                OutlinedButton(onClick = { copy(safe) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.edit_json_copy)) }
                OutlinedButton(onClick = {
                    copy("Use this guide: $FLOWPILOT_JSON_GUIDE_URL\nReturn only the edited automation JSON. Keep redacted fields unchanged.\nTask: $placeholder\n\n$safe")
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_json_copy_prompt_btn)) }
                OutlinedTextField(value = input, onValueChange = { if (it.length <= ImportValidator.MAX_DOCUMENT_BYTES) { input = it; error = false } else { error = true } }, modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.edit_json_paste)) }, isError = error)
                if (error) Text(stringResource(R.string.edit_json_error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val result = runCatching { applyEditedRuleJson(draft, input) }
                result.onSuccess(onApply).onFailure { error = true }
            }, enabled = input.isNotBlank()) { Text(stringResource(R.string.edit_json_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) } },
    )
}
