package com.flowpilot.app.places

import java.net.URLDecoder
import java.util.Locale

/** Only accept selected markers. A viewport center or an @camera is never a place. */
internal object MapPreview {
    private val tag = Regex("""<(?:meta|link)\s+[^>]{1,8192}>""", RegexOption.IGNORE_CASE)
    private val attribute = Regex("""(?i)\b(property|name|rel|itemprop|content|href)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
    private val marker = Regex("""(?:^|[|:])(-?\d{1,3}(?:\.\d+)?),\s*(-?\d{1,3}(?:\.\d+)?)$""")
    private val titleTag = Regex("""(?is)<title[^>]*>([^<]{1,500})</title>""")
    private val embeddedPin = Regex("""!3d(-?\d{1,2}\.\d+)!4d(-?\d{1,3}\.\d+)(?![\d.])""")
    private val geo = Regex("""(?is)"@type"\s*:\s*"GeoCoordinates"([^{}]{1,512})""")
    private val lat = Regex(""""latitude"\s*:\s*"?(-?\d+(?:\.\d+)?)""")
    private val lon = Regex(""""longitude"\s*:\s*"?(-?\d+(?:\.\d+)?)""")
    private val numericEntity = Regex("""&#(x[0-9a-fA-F]{1,6}|\d{1,7});""")

    private fun unescape(value: String): String = numericEntity.replace(value) {
        val token = it.groupValues[1]
        val code = if (token.startsWith("x")) token.drop(1).toInt(16) else token.toInt()
        if (Character.isValidCodePoint(code)) String(Character.toChars(code)) else ""
    }.replace("&amp;", "&").replace("&quot;", "\"").replace("&apos;", "'").replace("&middot;", "·")

    private fun fromImage(image: String): Place? {
        // Static Maps URLs can contain literal pipes, which java.net.URI rejects.
        val markers = image.substringAfter('?', "").split('&').filter { it.startsWith("markers=") }.singleOrNull() ?: return null
        val spec = runCatching { URLDecoder.decode(markers.substringAfter('='), "UTF-8") }.getOrNull() ?: return null
        val coordinates = marker.find(spec) ?: return null
        if (spec.substringBeforeLast('|', "").contains(',')) return null
        return Place(coordinates.groupValues[1].toDouble(), coordinates.groupValues[2].toDouble())
    }

    private fun structuredMarker(html: String): Place? {
        val schema = geo.findAll(html).mapNotNull {
            val obj = it.groupValues[1]
            val x = lat.find(obj)?.groupValues?.get(1)?.toDoubleOrNull() ?: return@mapNotNull null
            val y = lon.find(obj)?.groupValues?.get(1)?.toDoubleOrNull() ?: return@mapNotNull null
            Place(x, y)
        }
        val selected = embeddedPin.findAll(html.replace("\\u0021", "!").replace("%21", "!")).map {
            Place(it.groupValues[1].toDouble(), it.groupValues[2].toDouble())
        }
        return (schema + selected).distinct().singleOrNull()
    }

    fun parse(html: String, hint: String = ""): MapsInput? {
        val fields = mutableMapOf<String, String>()
        for (match in tag.findAll(html)) {
            val attrs = attribute.findAll(match.value).associate {
                it.groupValues[1].lowercase(Locale.ROOT) to unescape(it.groupValues[2].ifEmpty { it.groupValues[3] })
            }
            val key = attrs["property"] ?: attrs["name"] ?: attrs["rel"] ?: attrs["itemprop"] ?: continue
            fields[key.lowercase(Locale.ROOT)] = attrs["content"] ?: attrs["href"] ?: continue
        }
        val title = (fields["og:title"] ?: fields["twitter:title"] ?: fields["name"]
            ?: titleTag.find(html)?.groupValues?.get(1)?.let(::unescape)).orEmpty().trim().removeSuffix(" - Google Maps")
        val name = MapsLinks.providerName(title.substringBefore(" · "))
        val address = title.substringAfter(" · ", "").trim()
        val canonical = listOfNotNull(fields["og:url"], fields["canonical"])
            .firstNotNullOfOrNull { (MapsLinks.parse(it) as? MapsInput.Pin)?.place }
        val point = canonical ?: listOfNotNull(fields["og:image"], fields["twitter:image"], fields["image"])
            .firstNotNullOfOrNull(::fromImage) ?: structuredMarker(html)
        if (point == null) {
            // A name by itself is ambiguous. Retain a place path or a full address for lookup.
            val query = when {
                name.isNotBlank() && address.isNotBlank() -> "$name, $address"
                hint.isNotBlank() -> hint
                else -> name
            }
            return query.takeIf { it.isNotBlank() && it.length <= 256 }?.let { MapsInput.Search(it) }
        }
        if (!point.valid()) return null
        return MapsInput.Pin(point.copy(label = name.ifBlank { point.label.ifBlank { hint } }.take(160), address = address.take(300)))
    }
}
