package com.flowpilot.app.places

import org.junit.Assert.*
import org.junit.Test

class NamedLinksTest {
    private val start = MapsLinks.uri("https://maps.app.goo.gl/shortExample")!!
    private fun preview(html: String): MapsInput = MapsLinks.resolve(start) {
        if (it == start) MapsLinks.Response(location = "https://www.google.com/maps/place/River+Hall/data=!4m2!3m1!1s0x11:0x22")
        else MapsLinks.Response(preview = html)
    }

    @Test fun namedPageWithRawPipesAndEscapedPunctuation() {
        val point = preview("""<meta itemprop="name" content="River&#39;s Hall · North Road">
            <meta itemprop="image" content="https://maps.google.com/maps/api/staticmap?center=1,2&amp;markers=color:red|size:mid|10.12345%2C20.54321">""")
        assertEquals(MapsInput.Pin(Place(10.12345, 20.54321, "River's Hall", "North Road")), point)
    }

    @Test fun keepsRedirectNameForMarkerAndStructuredPlace() {
        val expected = MapsInput.Pin(Place(10.12345, 20.54321, "River Hall"))
        assertEquals(expected, preview("""<script>{"@type":"GeoCoordinates","latitude":10.12345,"longitude":20.54321}</script>"""))
        assertEquals(expected, preview("""<script>"data=%213d10.12345%214d20.54321"</script>"""))
        assertEquals(expected, MapsLinks.resolve(start) {
            if (it == start) MapsLinks.Response(location = "https://www.google.com/maps/place/River Hall")
            else MapsLinks.Response(location = "/maps?q=10.12345%2C20.54321")
        })
    }

    @Test fun noGuessFromMultipleMarkersOrViewportAndNoWrongStreet() {
        assertEquals(MapsInput.Search("River Hall"), preview("!3d1.23!4d4.56 !3d7.89!4d12.345"))
        assertEquals(MapsInput.Search("River Hall"), preview("""<meta property="og:image" content="https://maps.google.com/?center=1,2">"""))
        val a = Place(10.0, 20.0, "River Hall")
        assertNull(MapsLinks.namedMatch("River Hall", listOf(a, a.copy(lat = 11.0))))
        assertNull(MapsLinks.namedMatch("River Hall", listOf(a.copy(label = "Main Road"))))
        assertEquals(a, MapsLinks.namedMatch("River Hall", listOf(a)))
        val address = "42 Main Road, Central, 12345"
        val street = a.copy(label = "42", address = address)
        assertNull(MapsLinks.namedMatch("River Hall, $address", listOf(street)))
        assertNull(MapsLinks.namedMatch("River Hall, 43 Main Road, Central, 12345", listOf(street)))
    }
}
