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
fun TriggerListEditor(
    items: List<TriggerDefinition>,
    validationRequest: Int = 0,
    holdMinutes: List<Int> = emptyList(),
    onHoldChange: (Int, Int) -> Unit = { _, _ -> },
    /** A value an applied preset still needs, on top of the trigger's own validation. */
    isMissing: (TriggerDefinition) -> Boolean = { false },
    onChange: (List<TriggerDefinition>) -> Unit,
) {
    var selected by remember { mutableIntStateOf(0) }
    // Only the selected card can show its settings, so at most one is open.
    var open by remember { mutableStateOf(false) }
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
        open = true
        onChange(updated)
        pickingType = false
    }
    fun incomplete(definition: TriggerDefinition) = !definition.isValidTriggerDefinition() || isMissing(definition)
    LaunchedEffect(validationRequest) {
        if (validationRequest > 0) {
            val invalid = items.indexOfFirst(::incomplete)
            if (invalid >= 0) {
                selected = invalid
                open = true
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
                open = true
                onChange(listOf(Automation(id = "", name = "", createdAt = 0, triggerEvent = event).legacyTriggerDefinition()))
                pickingType = false
            },
            freeSlots = TriggerDefinitions.MAX_TRIGGERS,
            selectEither = { first, second -> addEither(first, second, null) },
        ) { pickingType = false }
        val target = remember { BringIntoViewRequester() }
        AddButton(stringResource(R.string.trigger_add), { pickingType = true }, Modifier.bringIntoViewRequester(target))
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
    LaunchedEffect(index, incomplete(items[index]), pendingValidation) {
        val request = pendingValidation
        if (request != null && (request.second != index || !incomplete(items[index]))) {
            pendingValidation = null
        }
    }
    val base = Automation(id = "", name = "", createdAt = 0)
    if (pickingType) TriggerPicker(
        selected = if (adding) null else items[index].event,
        select = { event ->
            val definition = base.copy(triggerEvent = event).legacyTriggerDefinition()
            if (adding) { onChange(items + definition); selected = items.size }
            else onChange(items.mapIndexed { i, old -> if (i == index) definition else old })
            open = true
            pickingType = false
        },
        // Replacing also frees the slot of the trigger being replaced.
        freeSlots = TriggerDefinitions.MAX_TRIGGERS - items.size + if (adding) 0 else 1,
        selectEither = { first, second -> addEither(first, second, if (adding) null else index) },
    ) { pickingType = false }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, definition ->
            if (i > 0) {
                Text(
                    stringResource(R.string.trigger_or),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val invalid = showValidation && i == index && incomplete(definition)
            key(i, definition.event) {
                Column(
                    modifier = if (invalid) {
                        Modifier.border(1.dp, MaterialTheme.colorScheme.error, RoundedCornerShape(20.dp)).padding(4.dp)
                    } else Modifier,
                ) {
                    TriggerDefinitionEditor(
                        view = base.withTrigger(definition),
                        expanded = open && i == index,
                        onExpandedChange = { selected = i; open = it },
                        onChangeType = { selected = i; adding = false; pickingType = true },
                        onUpdate = { updated ->
                            onChange(replaceTrigger(items, i, updated.legacyTriggerDefinition(), linkedPair))
                        },
                        onRemove = { pendingRemoval = i },
                        holdMinutes = holdMinutes.getOrElse(i) { 0 },
                        onHoldMinutesChange = { onHoldChange(i, it) },
                    )
                }
            }
            if (invalid) {
                TriggerValidationMessage(definition.event, isMissing(definition), index, pendingValidation) { pendingValidation = null }
            }
        }
        if (items.size < TriggerDefinitions.MAX_TRIGGERS) {
            AddButton(stringResource(R.string.trigger_add), { adding = true; pickingType = true })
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
                        open = false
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

/** Why [event] cannot be saved yet; scrolls to itself once per requested validation. */
@Composable
private fun TriggerValidationMessage(
    event: TriggerEvent,
    missingChoice: Boolean,
    index: Int,
    request: Pair<Int, Int>?,
    onShown: () -> Unit,
) {
    val message = stringResource(when (event) {
        TriggerEvent.BLUETOOTH_CONNECTED, TriggerEvent.BLUETOOTH_DISCONNECTED -> R.string.validation_trigger_bluetooth
        TriggerEvent.APP_OPENED, TriggerEvent.APP_CLOSED -> R.string.validation_trigger_app
        TriggerEvent.NFC_TAG_SCANNED -> R.string.validation_trigger_nfc
        TriggerEvent.GEOFENCE_ENTER, TriggerEvent.GEOFENCE_EXIT -> R.string.validation_trigger_geofence
        TriggerEvent.TIME_SCHEDULE -> R.string.validation_trigger_schedule
        TriggerEvent.WIFI_CONNECTED, TriggerEvent.WIFI_DISCONNECTED ->
            if (missingChoice) R.string.validation_trigger_wifi else R.string.validation_trigger_generic
        TriggerEvent.SMS_RECEIVED ->
            if (missingChoice) R.string.validation_trigger_sender else R.string.validation_trigger_generic
        else -> R.string.validation_trigger_generic
    })
    val requester = remember { BringIntoViewRequester() }
    val accessibilityView = LocalView.current
    var positioned by remember(index, message) { mutableStateOf(false) }
    LaunchedEffect(request, index, message) {
        if (request != null && request.second == index) {
            snapshotFlow { positioned }.first { it }
            withFrameNanos { }
            accessibilityView.announceForAccessibility(message)
            requester.bringIntoView()
            onShown()
        } else if (request != null) {
            onShown()
        }
    }
    Text(
        message,
        modifier = Modifier.bringIntoViewRequester(requester).onGloballyPositioned { positioned = true },
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
    )
}

private enum class ScheduleTimeTarget { FIXED, WINDOW_START, WINDOW_END }

@Composable
private fun TriggerDefinitionEditor(
    view: Automation,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onChangeType: () -> Unit,
    onUpdate: (Automation) -> Unit,
    onRemove: () -> Unit,
    holdMinutes: Int = 0,
    onHoldMinutesChange: (Int) -> Unit = {},
) {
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
    val latestUpdate by rememberUpdatedState(onUpdate)
    val latestView by rememberUpdatedState(view)
    // Only the open NFC card captures tags; other cards must not touch the shared handoff.
    if (expanded && view.triggerEvent == TriggerEvent.NFC_TAG_SCANNED) {
        DisposableEffect(Unit) {
            NfcTagHandoff.clearLatestScannedTagId()
            NfcTagHandoff.requestCapture(true)
            onDispose {
                NfcTagHandoff.clearLatestScannedTagId()
                NfcTagHandoff.requestCapture(false)
            }
        }
        LaunchedEffect(Unit) {
            NfcTagHandoff.latestScannedTagId.collect { id -> id?.let { latestUpdate(latestView.copy(nfcTagId = it)) } }
        }
    }
    TriggerCardItem(
        event = view.triggerEvent, onChangeTrigger = onChangeType, onRemove = onRemove,
        holdMinutes = holdMinutes, onHoldMinutesChange = onHoldMinutesChange,
        expanded = expanded, onExpandedChange = onExpandedChange,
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
        tapStrength = view.tapStrength, onTapStrengthChange = { onUpdate(view.copy(tapStrength = it)) },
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
