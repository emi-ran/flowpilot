package com.flowpilot.app.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.flowpilot.app.R
import com.flowpilot.app.engine.LocationFetcher
import com.flowpilot.app.places.*
import kotlinx.coroutines.*

internal val LocalSharedMap = compositionLocalOf<MutableState<String?>?> { null }

@Composable
internal fun PlacePicker(enabled: Boolean, onPick: (Place) -> Unit) {
    val shared = LocalSharedMap.current
    var open by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    OutlinedButton(
        onClick = {
            text = shared?.value.orEmpty()
            shared?.value = null
            open = true
        },
        enabled = enabled, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)
    ) {
        Icon(Icons.Default.Search, null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (shared?.value == null) R.string.place_find else R.string.place_shared))
    }
    if (!open) return
    Dialog(onDismissRequest = { open = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogSystemBarIcons()
        val context = LocalContext.current
        var near by remember { mutableStateOf<Place?>(null) }
        var locating by remember { mutableStateOf(false) }
        var noLocation by remember { mutableStateOf(false) }
        LaunchedEffect(locating) {
            if (locating) {
                near = LocationFetcher.getCoordinates(context)?.let { Place(it.first, it.second) }
                noLocation = near == null
                locating = false
            }
        }
        val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            if (granted.values.any { it }) locating = true else noLocation = true
        }
        val trimmed = text.trim()
        val link = remember(trimmed) { MapsLinks.sharedLink(trimmed) }
        val input = remember(trimmed) { MapsLinks.parse(trimmed) }
        val typed = link == null && (input is MapsInput.Search && input.placeId == null || trimmed.isEmpty())
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 18.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { open = false }) { Icon(Icons.Default.Close, stringResource(R.string.btn_cancel)) }
                    Text(stringResource(R.string.place_find), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
                OutlinedTextField(
                    value = text, onValueChange = { text = it.take(8192) },
                    label = { Text(stringResource(R.string.place_hint)) },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (text.isNotEmpty()) IconButton(onClick = { text = "" }) {
                            Icon(Icons.Default.Clear, stringResource(R.string.btn_clear_search))
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)
                )
                Spacer(Modifier.height(10.dp))
                shared?.value?.let { url ->
                    TextButton(onClick = { text = url; shared.value = null }) { Text(stringResource(R.string.place_shared)) }
                }
                if (typed) {
                    FilterChip(selected = near != null, enabled = !locating,
                        onClick = {
                            val permissions = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                            noLocation = false
                            when {
                                near != null -> near = null
                                permissions.any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } -> locating = true
                                else -> askLocation.launch(permissions)
                            }
                        },
                        label = { Text(stringResource(if (locating) R.string.geofence_getting_location else R.string.place_near)) },
                        leadingIcon = { Icon(Icons.Default.NearMe, null, Modifier.size(18.dp)) })
                    if (noLocation) Text(stringResource(R.string.place_location_error),
                        modifier = Modifier.padding(bottom = 8.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (trimmed.isEmpty()) {
                    Text(stringResource(R.string.place_privacy),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    key(trimmed, near) {
                        PlaceResults(input, link, near, { text = "" }) {
                            onPick(it)
                            open = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceResults(
    input: MapsInput, link: String?, near: Place?, clear: () -> Unit, onPick: (Place) -> Unit,
) {
    val context = LocalContext.current
    var results by remember { mutableStateOf(emptyList<Place>()) }
    var osm by remember { mutableStateOf(emptyList<Place>()) }
    var estimated by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }
    var more by remember { mutableStateOf(false) }
    val search = input as? MapsInput.Search
    val typed = link == null && search != null && search.placeId == null
    val canSearch = typed && search != null && search.query.length >= 3

    LaunchedEffect(retry, more) {
        busy = true
        notice = 0
        estimated = false
        results = emptyList()
        osm = emptyList()
        try {
            when {
                input is MapsInput.Pin -> results = listOf(input.place)
                link != null -> {
                    delay(240)
                    val resolved = withTimeout(24000) { PlaceLookup.resolve(context, link) }
                    if (resolved == null) notice = R.string.place_link_unverified
                    else {
                        results = listOf(resolved.place)
                        estimated = resolved.estimated
                    }
                }
                search == null || search.placeId != null -> notice = R.string.place_invalid
                else -> {
                    if (search.query.length < 2) return@LaunchedEffect
                    delay(400)
                    val android = runCatching { PlaceLookup.suggestions(context, search.query, near) }
                    ensureActive()
                    val hits = android.getOrDefault(emptyList())
                    val named = MapsLinks.namedHits(search.query, hits)
                    results = named.ifEmpty { hits.map { it.copy(label = "") } }
                    if (canSearch && (more || named.isEmpty())) {
                        delay(350)
                        val photon = runCatching { PlaceLookup.osm(search.query, near) }
                        ensureActive()
                        osm = MapsLinks.namedHits(search.query, photon.getOrDefault(emptyList()))
                            .filterNot { p -> named.any { it.lat == p.lat && it.lon == p.lon } }
                        if (photon.isFailure && results.isEmpty()) notice = R.string.place_failed
                    } else if (android.isFailure) notice = R.string.place_failed
                }
            }
            if (results.isEmpty() && osm.isEmpty() && notice == 0) notice = R.string.place_empty
        } catch (_: TimeoutCancellationException) {
            notice = R.string.place_failed
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            notice = R.string.place_failed
        } finally {
            busy = false
        }
    }
    if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (notice != 0) {
            Text(stringResource(notice), style = MaterialTheme.typography.bodyMedium)
            Row {
                TextButton(onClick = { retry++ }) { Text(stringResource(R.string.places_retry)) }
                if (link != null) TextButton(onClick = clear) { Text(stringResource(R.string.places_by_name)) }
            }
        }
        if (estimated) Text(stringResource(R.string.place_estimated), style = MaterialTheme.typography.bodySmall)
        if (osm.isNotEmpty()) {
            Text(stringResource(R.string.place_credit), style = MaterialTheme.typography.bodySmall)
            osm.forEach { point ->
                ResultRow(point.label, point.address, point.displayCoordinates()) { onPick(point) }
            }
        }
        if (typed && results.isNotEmpty()) {
            Text(stringResource(R.string.places_android_source), style = MaterialTheme.typography.labelLarge)
        }
        results.forEach { point ->
            val title = point.label.ifBlank {
                stringResource(if (point.address.isBlank()) R.string.place_use else R.string.place_address_only)
            }
            ResultRow(title, point.address, point.displayCoordinates()) { onPick(point) }
        }
        if (typed && !busy && osm.isEmpty() && results.isNotEmpty() && results.none { it.label.isNotBlank() }) {
            Text(stringResource(R.string.place_name_help), style = MaterialTheme.typography.bodySmall)
        }
        if (canSearch && !busy && !more && results.any { it.label.isNotBlank() }) {
            TextButton(onClick = { more = true }) { Text(stringResource(R.string.place_osm)) }
        }
    }
}

@Composable
private fun ResultRow(name: String, address: String, coordinates: String?, select: () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().clickable(onClick = select).padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Place, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (address.isNotBlank()) Text(address, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (coordinates != null) Text(coordinates, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
