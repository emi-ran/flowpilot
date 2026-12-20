package com.flowpilot.app.places

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.net.Uri
import android.os.Build
import com.flowpilot.app.BuildConfig
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

internal object PlaceLookup {
    @Suppress("DEPRECATION")
    suspend fun suggestions(context: Context, query: String, near: Place?): List<Place> =
        withContext(Dispatchers.IO) {
            if (!Geocoder.isPresent()) throw IOException()
            val geocoder = Geocoder(context)
            // Prefer local matches, but keep remote addresses reachable.
            suspend fun find(area: Place?): List<Address> {
                val south = ((area?.lat ?: 0.0) - 0.4).coerceAtLeast(-90.0)
                val west = ((area?.lon ?: 0.0) - 0.4).coerceAtLeast(-180.0)
                val north = ((area?.lat ?: 0.0) + 0.4).coerceAtMost(90.0)
                val east = ((area?.lon ?: 0.0) + 0.4).coerceAtMost(180.0)
                if (Build.VERSION.SDK_INT < 33) {
                    return if (area == null) geocoder.getFromLocationName(query, 5).orEmpty()
                    else geocoder.getFromLocationName(query, 5, south, west, north, east).orEmpty()
                }
                return suspendCancellableCoroutine { cont ->
                    val listener = object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) = cont.resume(addresses)
                        override fun onError(errorMessage: String?) = cont.resumeWithException(IOException())
                    }
                    if (area == null) geocoder.getFromLocationName(query, 5, listener)
                    else geocoder.getFromLocationName(query, 5, south, west, north, east, listener)
                }
            }
            val addresses = withTimeout(8500) {
                val nearby = if (near == null) emptyList() else try { find(near) } catch (_: IOException) { emptyList() }
                ensureActive()
                nearby.ifEmpty { find(null) }
            }
            val places = addresses.filter { it.hasLatitude() && it.hasLongitude() }.map {
                MapsLinks.addressResult(it.latitude, it.longitude, it.featureName, it.getAddressLine(0))
            }
            rank(places, near)
        }

    private fun rank(places: List<Place>, near: Place?): List<Place> {
        val unique = places.filter(Place::valid).distinctBy { it.lat to it.lon }
        if (near == null) return unique
        return unique.sortedBy {
            val meters = FloatArray(1)
            Location.distanceBetween(near.lat, near.lon, it.lat, it.lon, meters)
            meters[0]
        }
    }

    private inline fun <T> request(url: String, read: (HttpsURLConnection) -> T): T {
        val connection = URL(url).openConnection() as HttpsURLConnection
        return try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 3500
            connection.readTimeout = 4500
            connection.setRequestProperty("User-Agent", "FlowPilot/${BuildConfig.VERSION_NAME} (+https://github.com/emi-ran/flowpilot)")
            read(connection)
        } finally {
            connection.disconnect()
        }
    }

    // All unauthenticated Maps lookups run through a strict Google-only destination check.
    private fun get(url: String, max: Int): MapsLinks.Response {
        require(MapsLinks.uri(url) != null)
        return request(url) { connection ->
            connection.setRequestProperty("Accept-Language", java.util.Locale.getDefault().toLanguageTag())
            when (connection.responseCode) {
                301, 302, 303, 307, 308 -> MapsLinks.Response(location = connection.getHeaderField("Location"))
                200 -> {
                    val data = StringBuilder()
                    connection.inputStream.bufferedReader().use { reader ->
                        val buffer = CharArray(4096)
                        while (data.length < max) {
                            val n = reader.read(buffer, 0, minOf(buffer.size, max - data.length))
                            if (n < 0) break
                            data.append(buffer, 0, n)
                        }
                    }
                    MapsLinks.Response(preview = data.toString())
                }
                else -> MapsLinks.Response()
            }
        }
    }

    private fun placeRecord(url: String, id: String): Place? = try {
        get(url, 2 * 1024 * 1024).preview?.let { GoogleWire.previewPlace(it, id) }
    } catch (_: IOException) { null }

    data class LinkResult(val place: Place, val estimated: Boolean = false)

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (cancel: kotlinx.coroutines.CancellationException) {
        throw cancel
    } catch (_: Exception) { null }

    suspend fun resolve(context: Context, link: String): LinkResult? {
        val start = MapsLinks.uri(link) ?: return null
        val parsed = MapsLinks.parse(link)
        if (parsed is MapsInput.Pin) return LinkResult(parsed.place)
        val checked = mutableSetOf<String>()
        var label = ""
        val result = withContext(Dispatchers.IO) {
            MapsLinks.resolve(start) fetch@{ uri ->
                ensureActive()
                val id = GoogleWire.featureId(uri)
                val search = MapsLinks.parse(uri.toString()) as? MapsInput.Search
                val name = search?.query
                if (!name.isNullOrBlank()) label = name
                if (id != null && checked.add(id)) {
                    val exact = placeRecord(GoogleWire.previewUrl(id), id)
                    if (exact != null) return@fetch MapsLinks.Response(verified = exact)
                }
                ensureActive()
                val url = uri.toASCIIString()
                var page = get(url, 512 * 1024)
                if (uri.host.equals("maps.app.goo.gl", ignoreCase = true) && uri.rawQuery != null && page.location == null &&
                    page.preview?.let { MapPreview.parse(it) } !is MapsInput.Pin) {
                    // A mobile share parameter can lead to an app handoff page instead of the place.
                    ensureActive()
                    val plain = attempt { get(url.substringBefore('?'), 512 * 1024) }
                    if (plain?.location != null || plain?.preview != null) page = requireNotNull(plain)
                }
                val html = page.preview
                if (id != null && html != null) {
                    val preload = GoogleWire.preloadUrl(html, id)
                    if (preload != null) {
                        ensureActive()
                        val exact = placeRecord(preload, id)
                        if (exact != null) return@fetch MapsLinks.Response(verified = exact)
                    }
                }
                page
            }
        }
        if (result is MapsInput.Pin) return LinkResult(result.place)
        val search = result as? MapsInput.Search
        val query = search?.query?.ifBlank { label } ?: label
        if (query.isBlank() || query.startsWith("0x") || query.contains("://") || query.startsWith("loc:")) return null
        val hits = suggestions(context, query, null)
        return MapsLinks.namedMatch(query, hits)?.let { LinkResult(it, estimated = true) }
    }

    private fun HttpsURLConnection.json(): JSONObject {
        if (responseCode != 200) throw IOException()
        val text = StringBuilder()
        inputStream.bufferedReader().use { reader ->
            val buffer = CharArray(4096)
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                if (text.length + count > 256 * 1024) throw IOException()
                text.append(buffer, 0, count)
            }
        }
        return JSONObject(text.toString())
    }

    // Never send a nearby fix or a shared link to Photon. Rank results locally.
    suspend fun osm(query: String, near: Place?) = withContext(Dispatchers.IO) {
        val features = request("https://photon.komoot.io/api/?limit=5&q=" + Uri.encode(query)) {
            it.json().getJSONArray("features")
        }
        val results = buildList {
            for (i in 0 until features.length()) {
                val item = features.getJSONObject(i)
                val coords = item.getJSONObject("geometry").getJSONArray("coordinates")
                val properties = item.getJSONObject("properties")
                val address = listOf("housenumber", "street", "district", "city", "state", "country")
                    .map { properties.optString(it) }.filter(String::isNotBlank).distinct().joinToString(", ")
                add(MapsLinks.addressResult(coords.getDouble(1), coords.getDouble(0), properties.optString("name"), address))
            }
        }
        rank(results, near)
    }
}
