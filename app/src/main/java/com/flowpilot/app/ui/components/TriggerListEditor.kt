@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)
package com.flowpilot.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.flowpilot.app.R
import com.flowpilot.app.data.model.*
import com.flowpilot.app.engine.NfcTagHandoff
import com.flowpilot.app.ui.util.localizedLabel
import kotlinx.coroutines.flow.first

/** Each selected entry owns its picker state and isolated payload. */
@Composable
fun TriggerListEditor(items: List<TriggerDefinition>, validationRequest: Int = 0, onChange: (List<TriggerDefinition>) -> Unit) {
    var selected by remember { mutableIntStateOf(0) }
    var pickingType by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var pendingRemoval by remember { mutableStateOf<Int?>(null) }
    var showValidation by remember { mutableStateOf(false) }
    var pendingValidation by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // Set after "either" was chosen here, so a device or app picked for one side fills the other.
    var linkedPair by remember { mutableStateOf<Pair<TriggerEvent, TriggerEvent>?>(null) }
    fun addEither(first: TriggerEvent, second: TriggerEvent, replaceAt: Int?) {
        val (updated, position) = insertTriggerPair(items, replaceAt, first, second)
        linkedPair = first to second
        selected = position
        onChange(updated)
        pickingType = false
    }
    LaunchedEffect(validationRequest) {
        if (validationRequest > 0) {
            val invalid = items.indexOfFirst { !it.isValidTriggerDefinition() }
            if (invalid >= 0) {
                selected = invalid
                showValidation = true
                pendingValidation = validationRequest to invalid
            } else {
                pendingValidation = null
            }
        }
    }
    if (items.isEmpty()) {
        if (pickingType) TriggerPicker(
            selected = null,
            select = { event ->
                selected = 0
                onChange(listOf(Automation(id = "", name = "", createdAt = 0, triggerEvent = event).legacyTriggerDefinition()))
                pickingType = false
            },
            freeSlots = TriggerDefinitions.MAX_TRIGGERS,
            selectEither = { first, second -> addEither(first, second, null) },
        ) { pickingType = false }
        val target = remember { BringIntoViewRequester() }
        OutlinedButton(onClick = { pickingType = true }, modifier = Modifier.fillMaxWidth().bringIntoViewRequester(target),
            shape = RoundedCornerShape(16.dp)) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.trigger_add))
        }
        if (validationRequest > 0) {
            val message = stringResource(R.string.trigger_required)
            val view = LocalView.current
            Text(message, color = MaterialTheme.colorScheme.error)
            LaunchedEffect(validationRequest) {
                withFrameNanos { }
                target.bringIntoView()
                view.announceForAccessibility(message)
            }
        }
        return
    }
    val index = selected.coerceIn(items.indices)
    LaunchedEffect(index, items[index].isValidTriggerDefinition(), pendingValidation) {
        val request = pendingValidation
        if (request != null && (request.second != index || items[index].isValidTriggerDefinition())) {
            pendingValidation = null
        }
    }
    val base = Automation(id = "", name = "", createdAt = 0)
    val view = base.withTrigger(items[index])
    fun update(updated: Automation) {
        onChange(replaceTrigger(items, index, updated.legacyTriggerDefinition(), linkedPair))
    }
    if (pickingType) TriggerPicker(
        selected = if (adding) null else view.triggerEvent,
        select = { event ->
            val definition = base.copy(triggerEvent = event).legacyTriggerDefinition()
            if (adding) { onChange(items + definition); selected = items.size }
            else onChange(items.mapIndexed { i, old -> if (i == index) definition else old })
            pickingType = false
        },
        // Replacing also frees the slot of the trigger being replaced.
        freeSlots = TriggerDefinitions.MAX_TRIGGERS - items.size + if (adding) 0 else 1,
        selectEither = { first, second -> addEither(first, second, if (adding) null else index) },
    ) { pickingType = false }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (items.size > 1) {
            Text(stringResource(R.string.triggers_any_summary), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (items.size > 1) items.forEachIndexed { i, definition ->
                TriggerSummaryCard(
                    index = i,
                    definition = definition,
                    selected = i == index,
                    canMoveUp = i > 0,
                    canMoveDown = i < items.lastIndex,
                    canRemove = items.size > 1,
                    onSelect = { selected = i },
                    onMoveUp = {
                        val moved = items.toMutableList(); moved.add(i - 1, moved.removeAt(i)); onChange(moved); selected = i - 1
                    },
                    onMoveDown = {
                        val moved = items.toMutableList(); moved.add(i + 1, moved.removeAt(i)); onChange(moved); selected = i + 1
                    },
                    onRemove = { pendingRemoval = i },
                )
            }
        }
        OutlinedButton(
            enabled = items.size < TriggerDefinitions.MAX_TRIGGERS,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            onClick = { adding = true; pickingType = true },
        ) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.trigger_add))
        }
        if (showValidation && !items[index].isValidTriggerDefinition()) {
            val message = when (items[index].event) {
                TriggerEvent.BLUETOOTH_CONNECTED, TriggerEvent.BLUETOOTH_DISCONNECTED -> R.string.validation_trigger_bluetooth
                TriggerEvent.APP_OPENED, TriggerEvent.APP_CLOSED -> R.string.validation_trigger_app
                TriggerEvent.NFC_TAG_SCANNED -> R.string.validation_trigger_nfc
                TriggerEvent.GEOFENCE_ENTER, TriggerEvent.GEOFENCE_EXIT -> R.string.validation_trigger_geofence
                TriggerEvent.TIME_SCHEDULE -> R.string.validation_trigger_schedule
                else -> R.string.validation_trigger_generic
            }
            val requester = remember { BringIntoViewRequester() }
            val accessibilityView = LocalView.current
            val validationMessage = stringResource(message)
            var positioned by remember(index, message) { mutableStateOf(false) }
            val request = pendingValidation
            LaunchedEffect(request, index, message) {
                if (request != null && request.second == index) {
                    snapshotFlow { positioned }.first { it }
                    withFrameNanos { }
                    accessibilityView.announceForAccessibility(validationMessage)
                    requester.bringIntoView()
                    if (pendingValidation == request) pendingValidation = null
                } else if (request != null) {
                    pendingValidation = null
                }
            }
            Text(
                stringResource(message),
                modifier = Modifier.bringIntoViewRequester(requester)
                    .onGloballyPositioned { positioned = true },
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        key(index) {
            Column(
                modifier = if (showValidation && !items[index].isValidTriggerDefinition()) {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.error, RoundedCornerShape(16.dp)).padding(4.dp)
                } else Modifier,
            ) {
                TriggerDefinitionEditor(view, onChangeType = { adding = false; pickingType = true }, onUpdate = ::update,
                    onRemove = if (items.size == 1) ({ pendingRemoval = 0 }) else null)
            }
        }
    }
    pendingRemoval?.let { removeIndex ->
        if (removeIndex in items.indices) {
            val removedLabel = items[removeIndex].event.localizedLabel()
            AlertDialog(
                onDismissRequest = { pendingRemoval = null },
                title = { Text(stringResource(R.string.trigger_remove)) },
                text = { Text(removedLabel) },
                confirmButton = {
                    TextButton(onClick = {
                        onChange(items.filterIndexed { n, _ -> n != removeIndex })
                        selected = (removeIndex - 1).coerceAtLeast(0)
                        pendingRemoval = null
                    }) { Text(stringResource(R.string.btn_delete)) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingRemoval = null }) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                },
            )
        }
    }
}

/** Selectable summary of one trigger; destructive removal asks for confirmation. */
@Composable
private fun TriggerSummaryCard(
    index: Int,
    definition: TriggerDefinition,
    selected: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canRemove: Boolean,
    onSelect: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val accent = triggerAccent(definition.event)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (selected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            },
        ),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        triggerIcon(definition.event),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.trigger_source_index, index + 1),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // The selected trigger's title is shown once, by the editor card below.
                    if (!selected) {
                        Text(
                            definition.event.localizedLabel(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (selected) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            AnimatedVisibility(
                visible = selected,
                enter = expandVertically(
                    animationSpec = tween(durationMillis = 220, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
                ) + fadeIn(animationSpec = tween(140)),
                exit = shrinkVertically(
                    animationSpec = tween(durationMillis = 180, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
                ) + fadeOut(animationSpec = tween(100)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TriggerSummaryAction(Icons.Default.ArrowUpward, stringResource(R.string.trigger_move_up), canMoveUp, onMoveUp)
                    TriggerSummaryAction(Icons.Default.ArrowDownward, stringResource(R.string.trigger_move_down), canMoveDown, onMoveDown)
                    TriggerSummaryAction(
                        Icons.Default.Delete,
                        stringResource(R.string.trigger_remove),
                        canRemove,
                        onRemove,
                        isDestructive = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun TriggerSummaryAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    isDestructive: Boolean = false,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (!enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                else if (isDestructive) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
        )
    }
}

private enum class ScheduleTimeTarget { FIXED, WINDOW_START, WINDOW_END }

@Composable
private fun TriggerDefinitionEditor(view: Automation, onChangeType: () -> Unit, onUpdate: (Automation) -> Unit, onRemove: (() -> Unit)?) {
    val context = LocalContext.current
    var appPicker by remember { mutableStateOf(false) }
    var notificationPicker by remember { mutableStateOf(false) }
    var mediaPicker by remember { mutableStateOf(false) }
    var activeTimePicker by remember { mutableStateOf<ScheduleTimeTarget?>(null) }
    if (appPicker) AppPicker(select = { p, n -> onUpdate(view.copy(appPackage = p, appName = n)); appPicker = false },
        selectedPackage = view.appPackage, onDismiss = { appPicker = false })
    if (notificationPicker) AppPicker(select = { p, n -> onUpdate(view.copy(notificationAppPackage = p, notificationAppName = n)); notificationPicker = false },
        selectedPackage = view.notificationAppPackage, onDismiss = { notificationPicker = false })
    if (mediaPicker) AppPicker(select = { p, _ -> onUpdate(view.copy(mediaTriggerPackage = p)); mediaPicker = false },
        selectedPackage = view.mediaTriggerPackage, onDismiss = { mediaPicker = false })
    activeTimePicker?.let { target ->
        DisposableEffect(target) {
            val initialMinute = when (target) {
                ScheduleTimeTarget.FIXED -> view.scheduledMinute
                ScheduleTimeTarget.WINDOW_START -> view.windowStartMinute ?: (8 * 60)
                ScheduleTimeTarget.WINDOW_END -> view.windowEndMinute ?: (22 * 60)
            }
            val dialog = android.app.TimePickerDialog(context, { _, h, m ->
                val minutes = h * 60 + m
                val updated = when (target) {
                    ScheduleTimeTarget.FIXED -> view.copy(scheduledMinute = minutes)
                    ScheduleTimeTarget.WINDOW_START -> view.copy(windowStartMinute = minutes)
                    ScheduleTimeTarget.WINDOW_END -> view.copy(windowEndMinute = minutes)
                }
                onUpdate(updated)
                activeTimePicker = null
            }, initialMinute / 60, initialMinute % 60, true)
            dialog.setOnCancelListener { activeTimePicker = null }; dialog.show()
            onDispose { dialog.dismiss() }
        }
    }
    DisposableEffect(view.triggerEvent) {
        if (view.triggerEvent == TriggerEvent.NFC_TAG_SCANNED) NfcTagHandoff.clearLatestScannedTagId()
        NfcTagHandoff.requestCapture(view.triggerEvent == TriggerEvent.NFC_TAG_SCANNED)
        onDispose {
            NfcTagHandoff.clearLatestScannedTagId()
            NfcTagHandoff.requestCapture(false)
        }
    }
    val latestUpdate by rememberUpdatedState(onUpdate)
    val latestView by rememberUpdatedState(view)
    LaunchedEffect(view.triggerEvent) {
        if (view.triggerEvent == TriggerEvent.NFC_TAG_SCANNED) {
            NfcTagHandoff.latestScannedTagId.collect { id -> id?.let { latestUpdate(latestView.copy(nfcTagId = it)) } }
        }
    }
    TriggerCardItem(
        event = view.triggerEvent, onChangeTrigger = onChangeType, onRemove = onRemove,
        stateValue = view.stateValue, onStateValue = { onUpdate(view.copy(stateValue = it)) },
        pkg = view.appPackage, appName = view.appName, onOpenAppPicker = { appPicker = true },
        scheduledMinute = view.scheduledMinute, scheduledDays = view.scheduledDays,
        onOpenTimePicker = { activeTimePicker = ScheduleTimeTarget.FIXED }, onDaysChange = { onUpdate(view.copy(scheduledDays = it)) },
        intervalMinutes = view.intervalMinutes, windowStartMinute = view.windowStartMinute, windowEndMinute = view.windowEndMinute,
        onIntervalConfigChange = { interval, start, end -> onUpdate(view.copy(intervalMinutes = interval, windowStartMinute = start, windowEndMinute = end)) },
        onOpenWindowStartPicker = { activeTimePicker = ScheduleTimeTarget.WINDOW_START },
        onOpenWindowEndPicker = { activeTimePicker = ScheduleTimeTarget.WINDOW_END },
        batteryLevel = view.batteryLevel, onBatteryLevelChange = { onUpdate(view.copy(batteryLevel = it)) },
        mobileNetworkFrom = view.mobileNetworkFrom, mobileNetworkTo = view.mobileNetworkTo,
        onMobileNetworkFromChange = { onUpdate(view.copy(mobileNetworkFrom = it)) },
        onMobileNetworkToChange = { onUpdate(view.copy(mobileNetworkTo = it)) },
        wifiSsid = view.wifiSsid, onWifiSsidChange = { onUpdate(view.copy(wifiSsid = it)) },
        bluetoothAddress = view.bluetoothDeviceAddress, bluetoothName = view.bluetoothDeviceName,
        onBluetoothChange = { a, n -> onUpdate(view.copy(bluetoothDeviceAddress = a, bluetoothDeviceName = n)) },
        nfcTagId = view.nfcTagId, onNfcTagChange = { onUpdate(view.copy(nfcTagId = it)) },
        notificationAppPackage = view.notificationAppPackage, notificationAppName = view.notificationAppName,
        notificationKeyword = view.notificationKeyword, onOpenNotificationAppPicker = { notificationPicker = true },
        onClearNotificationApp = { onUpdate(view.copy(notificationAppPackage = "", notificationAppName = "")) },
        onNotificationKeywordChange = { onUpdate(view.copy(notificationKeyword = it)) },
        notificationTitleFilter = view.notificationTitleFilter, notificationTitleMatchMode = view.notificationTitleMatchMode,
        notificationMessageFilter = view.notificationMessageFilter, notificationMessageMatchMode = view.notificationMessageMatchMode,
        onNotificationTitleFilterChange = { onUpdate(view.copy(notificationTitleFilter = it)) },
        onNotificationTitleMatchModeChange = { onUpdate(view.copy(notificationTitleMatchMode = it)) },
        onNotificationMessageFilterChange = { onUpdate(view.copy(notificationMessageFilter = it)) },
        onNotificationMessageMatchModeChange = { onUpdate(view.copy(notificationMessageMatchMode = it)) },
        mediaTriggerPackage = view.mediaTriggerPackage,
        onOpenMediaAppPicker = { mediaPicker = true },
        onClearMediaTriggerPackage = { onUpdate(view.copy(mediaTriggerPackage = "")) },
        flipScreenOffDetection = view.flipScreenOffDetection, onFlipScreenOffChange = { onUpdate(view.copy(flipScreenOffDetection = it)) },
        lightLux = view.lightLux, onLightLuxChange = { onUpdate(view.copy(lightLux = it)) },
        shakeThreshold = view.shakeThreshold, onShakeThresholdChange = { onUpdate(view.copy(shakeThreshold = it)) },
        smsSenderFilter = view.smsSenderFilter, onSmsSenderFilterChange = { onUpdate(view.copy(smsSenderFilter = it)) },
        smsMatchMode = view.smsMatchMode, onSmsMatchModeChange = { onUpdate(view.copy(smsMatchMode = it)) },
        smsKeyword = view.smsKeyword, onSmsKeywordChange = { onUpdate(view.copy(smsKeyword = it)) },
        geofenceName = view.geofenceName, onGeofenceNameChange = { onUpdate(view.copy(geofenceName = it)) },
        geofenceLatitude = view.geofenceLatitude, onGeofenceLatitudeChange = { onUpdate(view.copy(geofenceLatitude = it)) },
        geofenceLongitude = view.geofenceLongitude, onGeofenceLongitudeChange = { onUpdate(view.copy(geofenceLongitude = it)) },
        onGeofencePointChange = { lat, lon, label ->
            latestUpdate(latestView.copy(
                geofenceName = label,
                geofenceLatitude = lat,
                geofenceLongitude = lon,
            ))
        },
        geofenceRadiusMeters = view.geofenceRadiusMeters, onGeofenceRadiusChange = { onUpdate(view.copy(geofenceRadiusMeters = it)) },
    )
}
