@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flowpilot.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.flowpilot.app.BuildConfig
import com.flowpilot.app.R
import com.flowpilot.app.data.backup.BackupManager
import com.flowpilot.app.data.backup.ImportStrategy
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.ui.AppViewModel
import com.flowpilot.app.ui.UpdateCheckStatus
import com.flowpilot.app.ui.components.FollowSwitch
import com.flowpilot.app.ui.util.labelRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PendingExportType {
    EXPORT_FILE,
    SHARE_ALL,
}

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    permissions: () -> Unit,
    history: () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine by vm.engineEnabled.collectAsState()
    val repository = remember(context) { com.flowpilot.app.data.AutomationRepository(context.applicationContext) }
    val termux by repository.termuxPreferences.collectAsState(com.flowpilot.app.actions.TermuxPreferences())
    var confirmRemoteTermux by remember { mutableStateOf(false) }
    if (confirmRemoteTermux) {
        AlertDialog(
            onDismissRequest = { confirmRemoteTermux = false },
            title = { Text(stringResource(R.string.settings_termux_remote)) },
            text = { Text(stringResource(R.string.settings_termux_remote_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemoteTermux = false
                    scope.launch { repository.setTermuxRemoteEnabled(true) }
                }) { Text(stringResource(R.string.btn_enable_termux_remote)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoteTermux = false }) { Text(stringResource(R.string.btn_cancel)) }
            },
        )
    }
    val appLanguage by vm.appLanguage.collectAsState()
    var showLanguagePicker by remember { mutableStateOf(false) }
    val appTheme by vm.appTheme.collectAsState()
    var showThemePicker by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    val updateAutoCheck by vm.updateAutoCheck.collectAsState()
    val updateChecking by vm.updateChecking.collectAsState()
    val updateAvailable by vm.updateAvailable.collectAsState()
    val updateStatus by vm.updateStatus.collectAsState()
    val availableUpdate = updateAvailable
    val updateSubtitle = when {
        updateChecking -> stringResource(R.string.settings_update_checking)
        availableUpdate != null -> stringResource(
            R.string.settings_update_available,
            availableUpdate.versionLabel,
        )
        updateStatus == UpdateCheckStatus.UP_TO_DATE -> stringResource(R.string.settings_update_up_to_date)
        updateStatus == UpdateCheckStatus.FAILED -> stringResource(R.string.settings_update_check_failed)
        else -> null
    }

    // Backup & Restore states
    var pendingImportContent by remember { mutableStateOf<String?>(null) }
    var pendingImportRules by remember { mutableStateOf<List<Automation>>(emptyList()) }
    var pendingImportIsEncrypted by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var decryptError by remember { mutableStateOf<String?>(null) }
    var missingTtsCount by remember { mutableIntStateOf(0) }
    var pendingExportType by remember { mutableStateOf<PendingExportType?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun notice(id: Int) = Toast.makeText(context, id, Toast.LENGTH_LONG).show()
    val shareLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val document = vm.pendingDocument
        vm.pendingDocument = null
        uri ?: return@rememberLauncherForActivityResult
        if (document == null) {
            notice(R.string.backup_export_failed)
            return@rememberLauncherForActivityResult
        }
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val resolver = context.contentResolver
                    val output = try {
                        resolver.openOutputStream(uri, "wt")
                    } catch (_: java.io.FileNotFoundException) {
                        resolver.openOutputStream(uri, "w")
                    }
                    BackupManager.writeDocument(output, document.content)
                }
                Toast.makeText(context, context.getString(R.string.backup_export_success, document.count), Toast.LENGTH_SHORT).show()
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                notice(R.string.backup_export_failed)
            } finally {
                busy = false
            }
        }
    }

    fun readBackup(uri: Uri?) {
        if (uri == null) return
        busy = true
        scope.launch(Dispatchers.IO) {
            try {
                val content = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BackupManager.readImportDocument(stream)
                } ?: throw java.io.IOException()
                val trimmed = content.removePrefix("\uFEFF").trim()
                val encrypted = BackupManager.isEncryptedBackup(trimmed)
                val parsed = if (encrypted) null else BackupManager.parseImport(trimmed)
                withContext(Dispatchers.Main) {
                    if (trimmed.isEmpty()) {
                        Toast.makeText(context, context.getString(R.string.backup_import_empty), Toast.LENGTH_SHORT).show()
                        return@withContext
                    }
                    if (encrypted) {
                        pendingImportContent = trimmed
                        pendingImportIsEncrypted = true
                        decryptError = null
                        showPasswordDialog = true
                    } else {
                        val parseResult = requireNotNull(parsed)
                        if (parseResult.isSuccess) {
                            val rules = parseResult.getOrNull() ?: emptyList()
                            if (rules.isNotEmpty()) {
                                pendingImportContent = trimmed
                                pendingImportRules = rules
                                pendingImportIsEncrypted = false
                                showImportDialog = true
                            } else {
                                Toast.makeText(context, context.getString(R.string.backup_import_empty), Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            Toast.makeText(context, context.getString(R.string.backup_import_error, context.getString(R.string.backup_import_invalid_format)), Toast.LENGTH_LONG).show()
                        }
                    }
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                withContext(Dispatchers.Main) { notice(R.string.backup_import_failed) }
            } finally {
                withContext(Dispatchers.Main) { busy = false }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), ::readBackup)
    val legacyImport = rememberLauncherForActivityResult(ActivityResultContracts.GetContent(), ::readBackup)


    val currentLanguageLabel = when (appLanguage.lowercase()) {
        "tr" -> stringResource(R.string.settings_language_tr)
        "en" -> stringResource(R.string.settings_language_en)
        else -> stringResource(R.string.settings_language_system)
    }

    val isDarkTheme = when (appTheme.lowercase()) {
        "light" -> false
        "dark" -> true
        else -> androidx.compose.foundation.isSystemInDarkTheme()
    }

    val currentThemeLabel = when (appTheme.lowercase()) {
        "light" -> stringResource(R.string.settings_theme_light)
        "dark" -> stringResource(R.string.settings_theme_dark)
        else -> stringResource(R.string.settings_theme_system)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.settings_title),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = bottomBar,
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.settings_subtitle),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            // General Settings Card
            Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
                SettingRowWithSubtitle(
                    label = stringResource(R.string.settings_language),
                    subtitle = currentLanguageLabel,
                    icon = Icons.Default.Language,
                    onClick = { showLanguagePicker = true },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                SettingRowWithSubtitle(
                    label = stringResource(R.string.settings_theme),
                    subtitle = currentThemeLabel,
                    icon = if (isDarkTheme) Icons.Default.DarkMode else Icons.Default.LightMode,
                    onClick = { showThemePicker = true },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                SettingRow(stringResource(R.string.settings_startup), Icons.Default.RocketLaunch, engine) {
                    if (it) vm.startEngine() else vm.stopEngine()
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                SettingRow(stringResource(R.string.settings_permissions), Icons.Default.AdminPanelSettings, null) { permissions() }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                SettingRow(stringResource(R.string.settings_history), Icons.Default.History, null) { history() }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                SettingRow(
                    label = stringResource(R.string.settings_tts_cache_clear),
                    icon = Icons.Default.Delete,
                    checked = null,
                ) {
                    scope.launch(Dispatchers.IO) {
                        val deleted = com.flowpilot.app.actions.TtsManager(context).clearCache()
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.settings_tts_cache_cleared, deleted),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                SettingRow(stringResource(R.string.settings_about), Icons.Default.Info, null) {
                    showAboutDialog = true
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                SettingRowWithSubtitle(
                    label = stringResource(R.string.tutorial_settings_replay),
                    subtitle = stringResource(R.string.tutorial_settings_replay_desc),
                    icon = Icons.Default.TouchApp,
                    onClick = { vm.startTutorial() },
                )
            }

            Spacer(Modifier.height(20.dp))
            Text(
                stringResource(R.string.settings_termux_advanced),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
                SettingRow(stringResource(R.string.settings_termux_commands), Icons.Default.Code, termux.enabled) {
                    scope.launch { repository.setTermuxEnabled(it) }
                }
                if (termux.enabled) {
                    Text(
                        stringResource(R.string.settings_termux_setup),
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                SettingRow(
                    stringResource(R.string.settings_termux_remote),
                    Icons.Default.Lock,
                    termux.enabled && termux.remote,
                    enabled = termux.enabled,
                ) { enabled ->
                    if (enabled) confirmRemoteTermux = true
                    else scope.launch { repository.setTermuxRemoteEnabled(false) }
                }
            }

            // Updates Card (release builds only: debug APKs cannot replace a signed release)
            if (!BuildConfig.DEBUG) {
                Spacer(Modifier.height(20.dp))
                Text(
                    stringResource(R.string.settings_updates_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                Text(
                    stringResource(R.string.settings_updates_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
                    SettingRow(
                        label = stringResource(R.string.settings_auto_update_check),
                        icon = Icons.Default.Update,
                        checked = updateAutoCheck,
                    ) { vm.setUpdateAutoCheck(it) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                    SettingRowWithSubtitle(
                        label = stringResource(R.string.settings_check_updates),
                        subtitle = updateSubtitle,
                        icon = Icons.Default.Refresh,
                        onClick = { vm.checkForUpdates() },
                    )
                }
            }

            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            // Backup, Restore & Sharing Card
            Spacer(Modifier.height(20.dp))
            Text(
                stringResource(R.string.settings_backup_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            Text(
                stringResource(R.string.settings_backup_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
                SettingRow(
                    label = stringResource(R.string.backup_btn_export),
                    icon = Icons.Default.FileDownload,
                    checked = null,
                ) {
                    if (!busy) pendingExportType = PendingExportType.EXPORT_FILE
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                SettingRow(
                    label = stringResource(R.string.backup_btn_import),
                    icon = Icons.Default.FileUpload,
                    checked = null,
                ) {
                    if (!busy) try {
                        importLauncher.launch(arrayOf("*/*"))
                    } catch (_: android.content.ActivityNotFoundException) {
                        try { legacyImport.launch("*/*") } catch (_: Exception) { notice(R.string.backup_picker_missing) }
                    } catch (_: Exception) { notice(R.string.backup_picker_missing) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                SettingRow(
                    label = stringResource(R.string.backup_btn_share_all),
                    icon = Icons.Default.Share,
                    checked = null,
                ) {
                    if (!busy) pendingExportType = PendingExportType.SHARE_ALL
                }
            }
        }
    }

    pendingExportType?.let { exportType ->
        BackupDisclosureDialog(
            onDismiss = { pendingExportType = null },
            onConfirmWithPassword = { password ->
                pendingExportType = null
                busy = true
                scope.launch {
                    try {
                        val document = vm.createDocument(password)
                        when {
                            document == null -> notice(R.string.backup_no_rules)
                            exportType == PendingExportType.EXPORT_FILE -> {
                                vm.pendingDocument = document
                                exportLauncher.launch(document.name)
                            }
                            else -> shareLauncher.launch(vm.backupChooser(document))
                        }
                    } catch (cancel: kotlinx.coroutines.CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        vm.pendingDocument = null
                        notice(if (exportType == PendingExportType.SHARE_ALL) R.string.backup_share_failed else R.string.backup_export_failed)
                    } finally {
                        busy = false
                    }
                }
            },
        )
    }

    if (showPasswordDialog && pendingImportContent != null) {
        DecryptBackupDialog(
            errorMessage = decryptError,
            onDismiss = {
                showPasswordDialog = false
                pendingImportContent = null
                decryptError = null
            },
            onDecrypt = { password ->
                val content = pendingImportContent ?: return@DecryptBackupDialog
                if (busy) return@DecryptBackupDialog
                busy = true
                scope.launch {
                val decryptResult = withContext(Dispatchers.Default) { vm.decryptEncryptedBackup(content, password) }
                busy = false
                if (!showPasswordDialog || pendingImportContent != content) return@launch
                if (decryptResult.isSuccess) {
                    val rules = decryptResult.getOrNull() ?: emptyList()
                    if (rules.isNotEmpty()) {
                        pendingImportRules = rules
                        showPasswordDialog = false
                        decryptError = null
                        showImportDialog = true
                    } else {
                        decryptError = context.getString(R.string.backup_import_empty)
                    }
                } else {
                    decryptError = context.getString(R.string.backup_decrypt_failed)
                }
                }
            },
        )
    }

    if (showImportDialog && pendingImportRules.isNotEmpty()) {
        ImportStrategyDialog(
            count = pendingImportRules.size,
            isEncrypted = pendingImportIsEncrypted,
            onConfirm = { strategy ->
                vm.importAutomations(pendingImportRules, strategy) { result ->
                    if (result.isSuccess) {
                        val imported = result.getOrThrow()
                        if (imported.missingTtsCount > 0) {
                            missingTtsCount = imported.missingTtsCount
                        } else {
                            Toast.makeText(context, context.getString(R.string.backup_import_success, imported.count), Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(context, context.getString(R.string.backup_import_failed), Toast.LENGTH_LONG).show()
                    }
                }
                showImportDialog = false
                pendingImportContent = null
                pendingImportRules = emptyList()
                pendingImportIsEncrypted = false
            },
            onDismiss = {
                showImportDialog = false
                pendingImportContent = null
                pendingImportRules = emptyList()
                pendingImportIsEncrypted = false
            },
        )
    }

    if (missingTtsCount > 0) {
        AlertDialog(
            onDismissRequest = { missingTtsCount = 0 },
            title = { Text(stringResource(R.string.backup_import_tts_missing_title)) },
            text = { Text(stringResource(R.string.backup_import_tts_missing_message, missingTtsCount)) },
            confirmButton = {
                TextButton(onClick = { missingTtsCount = 0 }) { Text(stringResource(android.R.string.ok)) }
            },
        )
    }

    if (showLanguagePicker) {
        LanguagePickerDialog(
            currentLanguage = appLanguage,
            onSelectLanguage = { selected ->
                vm.setAppLanguage(selected)
                showLanguagePicker = false
            },
            onDismiss = { showLanguagePicker = false },
        )
    }

    if (showThemePicker) {
        ThemePickerDialog(
            currentTheme = appTheme,
            onSelectTheme = { selected ->
                vm.setAppTheme(selected)
                showThemePicker = false
            },
            onDismiss = { showThemePicker = false },
        )
    }

    if (showAboutDialog) {
        AboutDialog(onDismiss = { showAboutDialog = false })
    }
}

@Composable
private fun LanguagePickerDialog(
    currentLanguage: String,
    onSelectLanguage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val languages = listOf(
        "system" to stringResource(R.string.settings_language_system),
        "en" to stringResource(R.string.settings_language_en),
        "tr" to stringResource(R.string.settings_language_tr),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_select_language), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                languages.forEach { (code, label) ->
                    val isSelected = currentLanguage.equals(code, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectLanguage(code) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { onSelectLanguage(code) },
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.btn_cancel))
            }
        },
    )
}

@Composable
private fun ThemePickerDialog(
    currentTheme: String,
    onSelectTheme: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val themes = listOf(
        "system" to stringResource(R.string.settings_theme_system),
        "dark" to stringResource(R.string.settings_theme_dark),
        "light" to stringResource(R.string.settings_theme_light),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_select_theme), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                themes.forEach { (code, label) ->
                    val isSelected = (currentTheme.isBlank() && code == "system") ||
                        currentTheme.equals(code, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectTheme(code) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { onSelectTheme(code) },
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.btn_cancel))
            }
        },
    )
}


@Composable
private fun SettingRowWithSubtitle(
    label: String,
    subtitle: String?,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(
            Modifier
                .weight(1f)
                .padding(start = 16.dp)
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SettingRow(label: String, icon: ImageVector, checked: Boolean?, enabled: Boolean = true, action: (Boolean) -> Unit = {}) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { action(!checked.orFalse()) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, Modifier.weight(1f).padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
        when {
            checked == null -> Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            enabled -> FollowSwitch(checked, action)
            else -> Switch(checked = checked, onCheckedChange = null, enabled = false)
        }
    }
}

private fun Boolean?.orFalse() = this ?: false

@Composable
private fun ImportStrategyDialog(
    count: Int,
    isEncrypted: Boolean = false,
    onConfirm: (ImportStrategy) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedStrategy by remember { mutableStateOf(ImportStrategy.MERGE) }
    var replaceAcknowledged by remember(selectedStrategy) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(R.string.backup_import_dialog_title),
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (isEncrypted) {
                    Text(stringResource(R.string.backup_import_encrypted_notice))
                } else {
                    Text(stringResource(R.string.backup_import_omissions))
                }
                Text(
                    stringResource(R.string.backup_import_dialog_desc, count),
                    style = MaterialTheme.typography.bodyMedium,
                )

                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (selectedStrategy == ImportStrategy.MERGE) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedStrategy = ImportStrategy.MERGE },
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedStrategy == ImportStrategy.MERGE,
                            onClick = { selectedStrategy = ImportStrategy.MERGE },
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                stringResource(R.string.backup_import_strategy_merge),
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                stringResource(R.string.backup_import_strategy_merge_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (selectedStrategy == ImportStrategy.REPLACE_ALL) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedStrategy = ImportStrategy.REPLACE_ALL },
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedStrategy == ImportStrategy.REPLACE_ALL,
                            onClick = { selectedStrategy = ImportStrategy.REPLACE_ALL },
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                stringResource(R.string.backup_import_strategy_replace),
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (selectedStrategy == ImportStrategy.REPLACE_ALL) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                stringResource(R.string.backup_import_strategy_replace_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (selectedStrategy == ImportStrategy.REPLACE_ALL) {
                    val warningText = if (isEncrypted) {
                        stringResource(R.string.backup_replace_encrypted_warning)
                    } else {
                        stringResource(R.string.backup_replace_warning)
                    }
                    Text(warningText, color = MaterialTheme.colorScheme.error)
                    Row(
                        modifier = Modifier.toggleable(
                            value = replaceAcknowledged,
                            role = androidx.compose.ui.semantics.Role.Checkbox,
                            onValueChange = { replaceAcknowledged = it },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = replaceAcknowledged, onCheckedChange = null)
                        Text(stringResource(R.string.backup_replace_acknowledge))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedStrategy != ImportStrategy.REPLACE_ALL || replaceAcknowledged,
                onClick = {
                    if (selectedStrategy != ImportStrategy.REPLACE_ALL || replaceAcknowledged) {
                        onConfirm(selectedStrategy)
                    }
                },
                colors = if (selectedStrategy == ImportStrategy.REPLACE_ALL) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Text(stringResource(R.string.backup_btn_import))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.btn_cancel))
            }
        },
    )
}

@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = null,
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Hub,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.about_badge_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.about_badge_license),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.about_app_motto),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                Spacer(Modifier.height(12.dp))

                AboutHighlightCard(
                    icon = Icons.Default.Security,
                    title = stringResource(R.string.about_feat_offline_title),
                    desc = stringResource(R.string.about_feat_offline_desc),
                )
                Spacer(Modifier.height(6.dp))
                AboutHighlightCard(
                    icon = Icons.Default.ElectricBolt,
                    title = stringResource(R.string.about_feat_battery_title),
                    desc = stringResource(R.string.about_feat_battery_desc),
                )
                Spacer(Modifier.height(6.dp))
                AboutHighlightCard(
                    icon = Icons.Default.AdminPanelSettings,
                    title = stringResource(R.string.about_feat_shizuku_title),
                    desc = stringResource(R.string.about_feat_shizuku_desc),
                )
                Spacer(Modifier.height(6.dp))
                AboutHighlightCard(
                    icon = Icons.Default.Widgets,
                    title = stringResource(R.string.about_feat_extensible_title),
                    desc = stringResource(R.string.about_feat_extensible_desc),
                )

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/emi-ran/flowpilot"))
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            try {
                                context.startActivity(intent)
                            } catch (_: Exception) {}
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Icon(Icons.Default.Code, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.about_btn_github),
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/emi-ran/flowpilot/issues"))
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            try {
                                context.startActivity(intent)
                            } catch (_: Exception) {}
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Icon(Icons.Default.BugReport, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.about_btn_issues),
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.btn_close))
            }
        },
    )
}

@Composable
private fun AboutHighlightCard(icon: ImageVector, title: String, desc: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

