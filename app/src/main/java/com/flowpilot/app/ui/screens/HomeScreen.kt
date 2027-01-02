@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.flowpilot.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.flowpilot.app.data.model.AutomationPreset
import com.flowpilot.app.ui.components.PresetsBottomSheet
import com.flowpilot.app.engine.AutomationService
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flowpilot.app.R
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.TriggerDefinition
import com.flowpilot.app.data.model.TriggerEvent
import com.flowpilot.app.data.model.normalizedTriggers
import com.flowpilot.app.ui.AppViewModel
import com.flowpilot.app.ui.AutomationUI
import com.flowpilot.app.ui.components.CapabilityPill
import com.flowpilot.app.ui.components.FollowSwitch
import com.flowpilot.app.ui.components.triggerAccent
import com.flowpilot.app.ui.components.triggerIcon
import com.flowpilot.app.ui.components.successAccent
import com.flowpilot.app.ui.components.AppIconImage
import com.flowpilot.app.ui.util.formatIntervalScheduleSummary
import com.flowpilot.app.ui.util.localizedActionSummary
import com.flowpilot.app.ui.util.localizedLabel
import com.flowpilot.app.engine.GeofenceDiagnosticStatus
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.analysis.AutomationConflict
import com.flowpilot.app.analysis.AutomationConflictAnalyzer
import com.flowpilot.app.ui.components.ConflictWarningDialog
import com.flowpilot.app.ui.components.UpdateBanner
import com.flowpilot.app.ui.tutorial.tutorialAnchor

@Composable
fun HomeScreen(
    vm: AppViewModel,
    detail: (Automation) -> Unit,
    inspectRule: (Automation) -> Unit,
    showConflictWarning: Boolean = true,
    create: () -> Unit,
    createWithPreset: (AutomationPreset) -> Unit = {},
    permissions: (Automation) -> Unit,
    settings: () -> Unit,
    bottomBar: @Composable () -> Unit,
) {
    val rules by vm.automations.collectAsState()
    val rulesLoadFailed by vm.rulesLoadFailed.collectAsState()
    val engine by vm.engineRunning.collectAsState()
    val engineEnabled by vm.engineEnabled.collectAsState()
    val engineFailure by vm.engineFailure.collectAsState()
    val engineFailureState by vm.engineFailureState.collectAsState()
    val geofenceDiagnostics by vm.geofenceDiagnostics.collectAsState()
    val updateAvailable by vm.updateAvailable.collectAsState()
    val updateBannerDismissed by vm.updateBannerDismissed.collectAsState()
    val geofenceReceiverError = geofenceDiagnostics[AutomationRepository.GEOFENCE_RECEIVER_DIAGNOSTIC_ID]
    val context = LocalContext.current
    val siblingInstalled = remember { com.flowpilot.app.ui.util.SiblingBuild.isInstalled(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selectedRuleIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var labelFilter by remember { mutableStateOf<String?>(null) }
    var showPresetsSheet by remember { mutableStateOf(false) }
    var pendingShare by remember { mutableStateOf<List<Automation>?>(null) }
    var pendingEnable by remember { mutableStateOf<Automation?>(null) }
    var pendingEnableConflicts by remember { mutableStateOf<List<AutomationConflict>>(emptyList()) }
    LaunchedEffect(Unit) {
        vm.tutorialPresetsRequested.collect { showPresetsSheet = true }
    }
    pendingShare?.let { selected ->
        BackupDisclosureDialog(
            onConfirm = { pendingShare = null; vm.shareBackup(selected) },
            onDismiss = { pendingShare = null },
        )
    }
    if (showConflictWarning && pendingEnableConflicts.isNotEmpty()) {
        ConflictWarningDialog(
            conflicts = pendingEnableConflicts,
            onInspect = { id -> rules.firstOrNull { it.rule.id == id }?.rule?.let(inspectRule) },
            onOverride = {
                pendingEnable?.let { candidate ->
                    val current = AutomationConflictAnalyzer.analyze(candidate, rules.map { it.rule })
                    if (current != pendingEnableConflicts) {
                        pendingEnableConflicts = current
                        if (current.isEmpty()) {
                            vm.setEnabled(candidate.id, true)
                            pendingEnable = null
                        }
                    } else {
                        vm.setEnabled(candidate.id, true)
                        pendingEnable = null
                        pendingEnableConflicts = emptyList()
                    }
                }
            },
            onDismiss = { pendingEnable = null; pendingEnableConflicts = emptyList() },
            overrideLabel = R.string.conflict_enable_anyway,
        )
    }
    val isSelectionMode = selectedRuleIds.isNotEmpty()

    BackHandler(enabled = isSelectionMode) {
        selectedRuleIds = emptySet()
    }

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = { Text(stringResource(R.string.dialog_delete_title)) },
            text = { Text(stringResource(R.string.dialog_delete_selected_confirm, selectedRuleIds.size)) },
            confirmButton = {
                TextButton({
                    vm.deleteMany(selectedRuleIds)
                    selectedRuleIds = emptySet()
                    showDeleteConfirmDialog = false
                }) {
                    Text(stringResource(R.string.btn_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton({ showDeleteConfirmDialog = false }) { Text(stringResource(R.string.btn_cancel)) }
            },
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (isSelectionMode) stringResource(R.string.selected_count, selectedRuleIds.size) else stringResource(R.string.nav_home),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (isSelectionMode) {
                        IconButton({ selectedRuleIds = emptySet() }) {
                            Icon(Icons.Default.Close, stringResource(R.string.content_desc_cancel_selection))
                        }
                    } else {
                        Icon(Icons.Default.Hub, null, modifier = Modifier.padding(start = 16.dp))
                    }
                },
                actions = {
                    if (isSelectionMode) {
                        val allSelected = selectedRuleIds.size == rules.size
                        IconButton({
                            selectedRuleIds = if (allSelected) emptySet() else rules.map { it.rule.id }.toSet()
                        }) {
                            Icon(
                                if (allSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                                stringResource(if (allSelected) R.string.btn_deselect_all else R.string.btn_select_all),
                            )
                        }
                        IconButton({
                            val ids = selectedRuleIds
                            ids.forEach { vm.setEnabled(it, false) }
                            selectedRuleIds = emptySet()
                        }) {
                            Icon(Icons.Default.Pause, stringResource(R.string.btn_disable_selected))
                        }
                        IconButton({
                            val all = rules.map { it.rule }
                            val targets = all.filter { it.id in selectedRuleIds && !it.enabled }
                            var enabledCount = 0
                            var skipped = 0
                            targets.forEach { rule ->
                                if (AutomationConflictAnalyzer.analyze(rule.copy(enabled = true), all).isEmpty()) {
                                    vm.setEnabled(rule.id, true)
                                    enabledCount++
                                } else {
                                    skipped++
                                }
                            }
                            selectedRuleIds = emptySet()
                            if (skipped > 0) {
                                scope.launch {
                                    snackbarHostState.showSnackbar(context.getString(R.string.bulk_enable_skipped, enabledCount, skipped))
                                }
                            }
                        }) {
                            Icon(Icons.Default.PlayArrow, stringResource(R.string.btn_enable_selected))
                        }
                        IconButton({
                            val selected = rules.filter { it.rule.id in selectedRuleIds }.map { it.rule }
                            pendingShare = selected
                        }) {
                            Icon(Icons.Default.Share, stringResource(R.string.btn_share))
                        }
                        IconButton({ showDeleteConfirmDialog = true }) {
                            Icon(Icons.Default.Delete, stringResource(R.string.btn_delete_selected), tint = MaterialTheme.colorScheme.error)
                        }
                    } else if (rules.isNotEmpty()) {
                        IconButton(
                            modifier = Modifier.tutorialAnchor("home_presets"),
                            onClick = { showPresetsSheet = true },
                        ) {
                            Icon(
                                Icons.Default.GridView,
                                contentDescription = stringResource(R.string.home_explore_presets),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = bottomBar,
        floatingActionButton = {
            // Only show FAB when there are rules in the list and not in multi-selection mode
            if (!isSelectionMode && rules.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    modifier = Modifier.tutorialAnchor("home_empty_create"),
                    onClick = create,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.btn_new_automation), fontWeight = FontWeight.SemiBold) },
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp)
        ) {
            // Hero Status Card for Automation Engine
            if (rulesLoadFailed) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            stringResource(R.string.home_rules_load_error_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            stringResource(R.string.home_rules_load_error_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
            val availableUpdate = updateAvailable
            if (availableUpdate != null && !updateBannerDismissed) {
                UpdateBanner(
                    update = availableUpdate,
                    onUpdate = vm::openUpdateDialog,
                    onDismiss = vm::dismissUpdateBanner,
                )
            }
            val heroAccent = if (engine) successAccent() else MaterialTheme.colorScheme.onSurfaceVariant

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .tutorialAnchor("home_status_card")
                    .padding(bottom = 16.dp),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .background(heroAccent.copy(alpha = 0.16f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.Bolt,
                            contentDescription = null,
                            tint = heroAccent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        val pollFailure = engineFailureState as? AutomationService.EngineFailure.Poll
                        Text(
                            stringResource(when {
                                pollFailure != null -> R.string.notif_engine_poll_failure_title
                                engineFailure -> R.string.notif_engine_failure_title
                                engine -> R.string.home_engine_active
                                engineEnabled -> R.string.engine_not_running
                                else -> R.string.home_engine_paused
                            }),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val activeCount = rules.count { it.rule.enabled }
                        val subtitleText = when {
                            pollFailure != null -> stringResource(R.string.notif_engine_poll_failure_text, pollFailure.pollName, pollFailure.errorClass)
                            engineFailure -> stringResource(R.string.notif_engine_failure_text)
                            engineEnabled && !engine -> stringResource(R.string.engine_not_running)
                            !engine -> stringResource(R.string.home_engine_paused_desc)
                            rules.isEmpty() -> stringResource(R.string.home_no_rules_yet)
                            else -> stringResource(R.string.home_engine_active_count, activeCount, rules.size)
                        }
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (geofenceReceiverError?.status == GeofenceDiagnosticStatus.RECEIVER_ERROR) {
                            Text(
                                text = stringResource(R.string.geofence_status_error, geofenceReceiverError.error),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                    FollowSwitch(engineEnabled, { if (it) vm.startEngine() else vm.stopEngine() })
                }
            }
            if (siblingInstalled && engineEnabled) {
                Text(
                    text = stringResource(R.string.home_sibling_build_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp),
                )
            }

            if (rules.isEmpty()) {
                EmptyState(
                    create = create,
                    onExplorePresets = { showPresetsSheet = true },
                )
            } else {
                if (rules.size >= 4 && !isSelectionMode) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        placeholder = { Text(stringResource(R.string.home_search_hint)) },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton({ searchQuery = "" }) {
                                    Icon(Icons.Default.Close, stringResource(R.string.btn_clear_search))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                    )
                }
                val labels = rules.map { it.rule.label }.filter { it.isNotBlank() }.distinct().sorted()
                val activeLabel = labelFilter?.takeIf { it in labels }
                if (labels.isNotEmpty() && !isSelectionMode) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 12.dp),
                    ) {
                        item {
                            FilterChip(selected = activeLabel == null, onClick = { labelFilter = null }, label = { Text(stringResource(R.string.home_filter_all)) })
                        }
                        items(labels) { l ->
                            FilterChip(selected = activeLabel == l, onClick = { labelFilter = if (activeLabel == l) null else l }, label = { Text(l) })
                        }
                    }
                }
                val labelRules = if (activeLabel == null) rules else rules.filter { it.rule.label == activeLabel }
                val visibleRules = if (searchQuery.isBlank() || rules.size < 4) labelRules
                else labelRules.filter { it.rule.name.contains(searchQuery.trim(), ignoreCase = true) }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 112.dp),
                ) {
                    items(visibleRules, key = { it.rule.id }) { item ->
                        val isSelected = item.rule.id in selectedRuleIds
                        val copyName = stringResource(R.string.rule_copy_name, item.rule.name)
                        RuleCard(
                            item = item,
                            engineEnabled = engineEnabled,
                            isSelected = isSelected,
                            isSelectionMode = isSelectionMode,
                            onClick = {
                                if (isSelectionMode) {
                                    selectedRuleIds = if (isSelected) selectedRuleIds - item.rule.id else selectedRuleIds + item.rule.id
                                } else {
                                    detail(item.rule)
                                }
                            },
                            onLongClick = {
                                selectedRuleIds = if (isSelected) selectedRuleIds - item.rule.id else selectedRuleIds + item.rule.id
                            },
                            enabled = { enable ->
                                if (!enable) {
                                    vm.setEnabled(item.rule.id, false)
                                } else {
                                    val candidate = item.rule.copy(enabled = true)
                                    val conflicts = AutomationConflictAnalyzer.analyze(candidate, rules.map { it.rule })
                                    if (conflicts.isEmpty()) vm.setEnabled(item.rule.id, true)
                                    else {
                                        pendingEnable = candidate
                                        pendingEnableConflicts = conflicts
                                    }
                                }
                            },
                            onDuplicate = {
                                vm.duplicateRule(item.rule, copyName) { result ->
                                    result.onSuccess(detail).onFailure {
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.duplicate_rule_failed),
                                            )
                                        }
                                    }
                                }
                            },
                            onPermission = { permissions(item.rule) },
                        )
                    }
                }
            }
        }
    }

    if (showPresetsSheet) {
        PresetsBottomSheet(
            onSelectPreset = { preset ->
                showPresetsSheet = false
                createWithPreset(preset)
            },
            onDismiss = { showPresetsSheet = false },
        )
    }
}

@Composable
private fun EmptyState(
    create: () -> Unit,
    onExplorePresets: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.Bolt,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            stringResource(R.string.home_empty_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 18.dp),
        )
        Text(
            stringResource(R.string.home_empty_desc),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = create,
            modifier = Modifier.tutorialAnchor("home_empty_create"),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        ) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.home_create_first_rule), fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onExplorePresets,
            modifier = Modifier.tutorialAnchor("home_presets"),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Icon(Icons.Default.GridView, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.home_explore_presets), fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleCard(
    item: AutomationUI,
    engineEnabled: Boolean,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    enabled: (Boolean) -> Unit,
    onDuplicate: () -> Unit,
    onPermission: () -> Unit,
) {
    val context = LocalContext.current
    val isRuleEnabled = item.rule.enabled
    // A paused engine runs nothing, so its rules look off; the switch keeps showing each rule's own state.
    val looksActive = isRuleEnabled && engineEnabled
    val switchAlpha by animateFloatAsState(if (engineEnabled) 1f else 0.5f, tween(150), label = "switchAlpha")
    val accent = triggerAccent(item.rule.triggerEvent)
    var showOverflow by remember { mutableStateOf(false) }
    val containerColor by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.surfaceContainerHigh
            looksActive -> MaterialTheme.colorScheme.surfaceContainer
            else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f)
        },
        animationSpec = tween(150),
        label = "cardColor",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
            looksActive -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            else -> Color.Transparent
        },
        animationSpec = tween(150),
        label = "cardBorder",
    )

    val titleColor by animateColorAsState(
        targetValue = if (looksActive) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        animationSpec = tween(150),
        label = "cardTitle",
    )
    val iconColor by animateColorAsState(
        targetValue = if (looksActive) accent
        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        animationSpec = tween(150),
        label = "cardIcon",
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(20.dp),
            )
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() },
                    modifier = Modifier.padding(end = 8.dp),
                )
            }

            // Contextual Tinted Trigger Icon Badge
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        color = accent.copy(alpha = if (looksActive) 0.16f else 0.08f),
                        shape = RoundedCornerShape(14.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if ((item.rule.triggerEvent == TriggerEvent.APP_OPENED || item.rule.triggerEvent == TriggerEvent.APP_CLOSED) && item.rule.appPackage.isNotEmpty()) {
                    AppIconImage(
                        packageName = item.rule.appPackage,
                        modifier = Modifier.size(28.dp),
                        fallbackIcon = triggerIcon(item.rule.triggerEvent),
                    )
                } else if (item.rule.triggerEvent == TriggerEvent.NOTIFICATION_RECEIVED && item.rule.notificationAppPackage.isNotEmpty()) {
                    AppIconImage(
                        packageName = item.rule.notificationAppPackage,
                        modifier = Modifier.size(28.dp),
                        fallbackIcon = triggerIcon(item.rule.triggerEvent),
                    )
                } else {
                    Icon(
                        imageVector = triggerIcon(item.rule.triggerEvent),
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    text = item.rule.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.rule.normalizedTriggers().map { it.event.localizedLabel() }.joinToString(" / ") + " → " + item.rule.localizedActionSummary(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                val detail = when (item.rule.triggerEvent) {
                    TriggerEvent.TIME_SCHEDULE -> {
                        val schedule = item.rule.normalizedTriggers().firstOrNull() as? TriggerDefinition.Schedule
                        val interval = schedule?.intervalMinutes ?: item.rule.intervalMinutes
                        val start = schedule?.windowStartMinute ?: item.rule.windowStartMinute
                        val end = schedule?.windowEndMinute ?: item.rule.windowEndMinute
                        if (interval != null && interval > 0) {
                            formatIntervalScheduleSummary(context, interval, start, end)
                        } else {
                            ""
                        }
                    }
                    TriggerEvent.BATTERY_BELOW,
                    TriggerEvent.BATTERY_ABOVE -> stringResource(R.string.detail_threshold_battery, item.rule.batteryLevel)
                    TriggerEvent.MOBILE_NETWORK_TYPE_CHANGED -> {
                        val definition = item.rule.normalizedTriggers().firstOrNull() as? TriggerDefinition.MobileNetworkChanged
                        com.flowpilot.app.ui.components.mobileNetworkSummary(definition?.from ?: item.rule.mobileNetworkFrom, definition?.to ?: item.rule.mobileNetworkTo)
                    }
                    TriggerEvent.WIFI_CONNECTED,
                    TriggerEvent.WIFI_DISCONNECTED -> if (item.rule.wifiSsid.isNotBlank()) stringResource(R.string.detail_ssid, item.rule.wifiSsid) else stringResource(R.string.detail_any_wifi)
                    TriggerEvent.BLUETOOTH_CONNECTED,
                    TriggerEvent.BLUETOOTH_DISCONNECTED -> item.rule.bluetoothDeviceName.ifBlank { item.rule.bluetoothDeviceAddress }
                    TriggerEvent.NFC_TAG_SCANNED -> stringResource(R.string.detail_tag_id, item.rule.nfcTagId)
                    TriggerEvent.NOTIFICATION_RECEIVED -> {
                        val app = item.rule.notificationAppName.ifBlank { item.rule.notificationAppPackage }
                        if (item.rule.notificationKeyword.isNotBlank()) "$app · \"${item.rule.notificationKeyword}\"" else app
                    }
                    TriggerEvent.CALL_RINGING,
                    TriggerEvent.CALL_ANSWERED,
                    TriggerEvent.CALL_OUTGOING,
                    TriggerEvent.CALL_ENDED -> stringResource(R.string.detail_any_call)
                    TriggerEvent.DEVICE_FLIPPED_DOWN,
                    TriggerEvent.DEVICE_FLIPPED_UP -> if (item.rule.flipScreenOffDetection) stringResource(R.string.detail_screen_on_off) else stringResource(R.string.detail_screen_on_only)
                    TriggerEvent.DEVICE_SHAKE -> stringResource(R.string.detail_shake_device)
                    TriggerEvent.BACK_DOUBLE_TAP -> stringResource(R.string.detail_back_tap)
                    TriggerEvent.DEVICE_UNLOCKED -> stringResource(R.string.detail_unlock_screen)
                    TriggerEvent.LIGHT_BELOW,
                    TriggerEvent.LIGHT_ABOVE -> stringResource(R.string.detail_threshold_light, item.rule.lightLux)
                    TriggerEvent.SMS_RECEIVED -> {
                        if (item.rule.smsKeyword.isNotBlank()) "\"${item.rule.smsKeyword}\"" else ""
                    }
                    TriggerEvent.GEOFENCE_ENTER,
                    TriggerEvent.GEOFENCE_EXIT -> {
                        val name = item.rule.geofenceName.ifBlank {
                            if (item.rule.geofenceLatitude != 0.0 || item.rule.geofenceLongitude != 0.0) {
                                "${item.rule.geofenceLatitude}, ${item.rule.geofenceLongitude}"
                            } else ""
                        }
                        if (name.isNotBlank()) stringResource(R.string.detail_geofence_area, name, item.rule.geofenceRadiusMeters) else ""
                    }
                    else -> item.rule.appName.ifBlank { item.rule.appPackage }
                }

                if (detail.isNotBlank()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                item.geofenceDiagnostic?.let { diagnostic ->
                    val statusText = when (diagnostic.status) {
                        GeofenceDiagnosticStatus.REGISTERED -> stringResource(R.string.geofence_status_registered)
                        GeofenceDiagnosticStatus.UNREGISTERED -> stringResource(R.string.geofence_status_unregistered)
                        GeofenceDiagnosticStatus.TRANSITION_ENTER -> stringResource(R.string.geofence_status_transition_enter)
                        GeofenceDiagnosticStatus.TRANSITION_EXIT -> stringResource(R.string.geofence_status_transition_exit)
                        GeofenceDiagnosticStatus.REGISTRATION_FAILED -> stringResource(R.string.geofence_status_error, diagnostic.error)
                        GeofenceDiagnosticStatus.RECEIVER_ERROR -> stringResource(R.string.geofence_status_error, diagnostic.error)
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (diagnostic.status == GeofenceDiagnosticStatus.REGISTRATION_FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CapabilityPill(
                        item.capability,
                        modifier = Modifier.align(Alignment.CenterVertically),
                        onClick = onPermission,
                    )
                    if (item.rule.effectiveCooldownMinutes > 0) {
                        Surface(
                            modifier = Modifier.align(Alignment.CenterVertically),
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        ) {
                            Text(
                                text = stringResource(R.string.detail_cooldown_badge, item.rule.effectiveCooldownMinutes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            if (!isSelectionMode) {
                Spacer(Modifier.width(6.dp))
                Box {
                    IconButton(onClick = { showOverflow = true }) {
                        Icon(Icons.Default.MoreVert, stringResource(R.string.rule_more_actions))
                    }
                    DropdownMenu(
                        expanded = showOverflow,
                        onDismissRequest = { showOverflow = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.btn_duplicate)) },
                            leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                            onClick = {
                                showOverflow = false
                                onDuplicate()
                            },
                        )
                    }
                }
                FollowSwitch(
                    checked = isRuleEnabled,
                    onCheckedChange = enabled,
                    modifier = Modifier.alpha(switchAlpha).testTag("rule-enabled-${item.rule.id}"),
                )
            }
        }
    }
}
