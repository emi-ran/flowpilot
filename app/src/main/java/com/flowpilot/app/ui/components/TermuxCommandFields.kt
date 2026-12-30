package com.flowpilot.app.ui.components

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.flowpilot.app.R
import com.flowpilot.app.actions.TemplateRenderer
import com.flowpilot.app.actions.TermuxAccess
import com.flowpilot.app.actions.TermuxPreferences
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.data.model.TermuxCommand
import com.flowpilot.app.data.model.TriggerEvent

internal data class TermuxPermissionState(
    val status: TermuxAccess.Status,
    val denied: Boolean,
    val action: (() -> Unit)?,
) {
    val granted: Boolean get() = status == TermuxAccess.Status.READY

    val descriptionRes: Int
        get() = when (status) {
            TermuxAccess.Status.NOT_INSTALLED -> R.string.termux_not_installed
            TermuxAccess.Status.UNSUPPORTED -> R.string.termux_unsupported
            TermuxAccess.Status.PERMISSION_MISSING ->
                if (denied) R.string.termux_permission_denied else R.string.termux_permission_description
            TermuxAccess.Status.READY -> R.string.termux_permission_description
        }

    val actionRes: Int
        get() = if (denied) R.string.termux_open_app_settings else R.string.termux_grant_permission
}

@Composable
internal fun rememberTermuxPermission(): TermuxPermissionState {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var status by remember(context) { mutableStateOf(TermuxAccess.status(context)) }
    var denied by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        status = TermuxAccess.status(context)
        denied = !granted && status == TermuxAccess.Status.PERMISSION_MISSING
    }
    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = TermuxAccess.status(context)
                if (status != TermuxAccess.Status.PERMISSION_MISSING) denied = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val action: (() -> Unit)? = when {
        status != TermuxAccess.Status.PERMISSION_MISSING -> null
        denied -> ({
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        })
        else -> ({ launcher.launch(TermuxAccess.PERMISSION) })
    }
    return TermuxPermissionState(status, denied, action)
}

@Composable
internal fun TermuxCommandFields(command: TermuxCommand, change: (TermuxCommand) -> Unit, triggers: List<TriggerEvent>) {
    val context = LocalContext.current.applicationContext
    val repository = remember(context) { AutomationRepository(context) }
    val preferences by repository.termuxPreferences.collectAsState(TermuxPreferences())
    val access = rememberTermuxPermission()
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!preferences.enabled) {
            Text(stringResource(R.string.termux_enable_in_settings), style = MaterialTheme.typography.bodySmall)
        }
        if (!access.granted) {
            Text(stringResource(access.descriptionRes), style = MaterialTheme.typography.bodySmall)
            access.action?.let { action ->
                TextButton(onClick = action) { Text(stringResource(access.actionRes)) }
            }
        }
        val advancedLabel = stringResource(R.string.settings_termux_advanced)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(advancedLabel, Modifier.weight(1f))
            FollowSwitch(
                checked = command.usesAdvanced,
                onCheckedChange = { change(command.copy(advanced = it)) },
                modifier = Modifier.semantics { contentDescription = advancedLabel },
            )
        }
        if (command.usesAdvanced) {
            OutlinedTextField(
                value = command.path,
                onValueChange = { change(command.copy(path = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.termux_executable_path)) },
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
            )
            TemplateTextField(
                value = command.arguments,
                onValueChange = { change(command.copy(arguments = it)) },
                triggers = triggers,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.termux_arguments)) },
                shape = RoundedCornerShape(12.dp),
                minLines = 2,
            )
            OutlinedTextField(
                value = command.workingDirectory,
                onValueChange = { change(command.copy(workingDirectory = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.termux_working_directory)) },
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
            )
        } else {
            OutlinedTextField(
                value = command.command,
                onValueChange = { change(command.copy(command = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.termux_command)) },
                placeholder = { Text(stringResource(R.string.termux_command_example)) },
                supportingText = {
                    val message = when {
                        command.command.isNotEmpty() && command.command.isBlank() ->
                            R.string.validation_termux_command_missing
                        command.command.length > TemplateRenderer.MAX_TEMPLATE_LENGTH ||
                            '\u0000' in command.command -> R.string.validation_termux_command_invalid
                        else -> R.string.termux_variables_hint
                    }
                    Text(stringResource(message))
                },
                shape = RoundedCornerShape(12.dp),
                minLines = 2,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.termux_background), Modifier.weight(1f))
            FollowSwitch(command.background, { change(command.copy(background = it)) })
        }
        if (!command.background) {
            Text(stringResource(R.string.termux_foreground_hint), style = MaterialTheme.typography.bodySmall)
        }
    }
}
