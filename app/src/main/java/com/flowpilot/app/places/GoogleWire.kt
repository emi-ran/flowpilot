package com.flowpilot.app.places

import java.net.URI
import java.net.URLDecoder
import kotlinx.serialization.json.*

/** Decode each response independently of Android so malformed or ambiguous links can be tested offline. */
internal object GoogleWire {
    private val feature = Regex("""(?i)(?:!1s|[?&]ftid=)(0x[0-9a-f]{1,16}:0x[0-9a-f]{1,16})(?=[!&/?#]|$)""")
    private val preload = Regex("""(?i)\bhref\s*=\s*["']((?:https://www\.google\.com)?/maps/preview/place\?[^"'<>]{1,7200})["']""")

    fun featureId(uri: URI): String? {
        if (uri.path.startsWith("/maps/dir/") || uri.path.startsWith("/maps/search/")) return null
        val decoded = runCatching { URLDecoder.decode(uri.toASCIIString(), "UTF-8") }.getOrElse { return null }
        return feature.findAll(decoded).map { it.groupValues[1].lowercase() }.distinct().singleOrNull()
    }

    fun previewUrl(id: String) = "https://www.google.com/maps/preview/place?authuser=0&pb=!1m1!1s$id"

    fun preloadUrl(html: String, id: String): String? {
        for (match in preload.findAll(html)) {
            val path = match.groupValues[1].replace("&amp;", "&").removePrefix("https://www.google.com")
            val uri = MapsLinks.uri("https://www.google.com$path") ?: continue
            if (uri.path == "/maps/preview/place" && featureId(uri) == id) return uri.toASCIIString()
        }
        return null
    }

    // The Maps page can reference a place record even when the shared URL contains no pin.
    // The preview layout is not a stable API. Reject mismatched IDs and incomplete records.
    fun previewPlace(payload: String, expectedId: String): Place? = runCatching {
        val raw = payload.trimStart().removePrefix(")]}'").trimStart()
        val row = Json.parseToJsonElement(raw).jsonArray[6].jsonArray
        if (!row[10].jsonPrimitive.content.equals(expectedId, true)) return null
        val position = row[9].jsonArray
        val name = MapsLinks.providerName(row[11].jsonPrimitive.contentOrNull).takeIf { it.isNotEmpty() } ?: return null
        val address = (row.getOrNull(18) as? JsonPrimitive)?.contentOrNull.orEmpty()
        Place(position[2].jsonPrimitive.double, position[3].jsonPrimitive.double,
            name.take(160), address.takeIf { it.length in 3..300 }.orEmpty()).takeIf(Place::valid)
    }.getOrNull()
}
