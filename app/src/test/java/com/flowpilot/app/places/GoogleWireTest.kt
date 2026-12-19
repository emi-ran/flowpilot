package com.flowpilot.app.places

import org.junit.Assert.*
import org.junit.Test

class GoogleWireTest {
    private val id = "0xabc:0x123"
    private val url = "https://www.google.com/maps/place//data=!4m2!3m1!1s$id?entry=s"
    private val start = MapsLinks.uri("https://maps.app.goo.gl/example?g_st=ac")!!

    @Test fun emptyPlacePathAndEncodedFtidAreBothValid() {
        for (link in listOf(url, "https://maps.google.com?q=The+Hall%2C+Main+Road&ftid=0xABC%3A0x123",
            "https://www.google.co.in/maps/place/River+Hall/data=%214m2%213m1%211s0xabc%3A0x123")) {
            assertEquals(id, GoogleWire.featureId(MapsLinks.uri(link)!!))
        }
        assertNull(MapsLinks.uri("https://www.google.com/maps/%2e%2e/admin"))
        assertNull(GoogleWire.featureId(MapsLinks.uri("https://www.google.com/maps/dir/a/b/data=!1s$id")!!))
        assertNull(GoogleWire.featureId(MapsLinks.uri("https://www.google.com/maps/place/A/data=!1s$id!1s0x123:0xabc")!!))
    }

    @Test fun namedPlaceRequiresAnExactIdAndValidCoordinates() {
        val payload = ")]}'\n" + """[null,null,null,null,null,null,[null,null,null,null,null,null,null,null,null,[null,null,12.34567,23.45678],"0xABC:0x123","River Hall"]]"""
        val pin = Place(12.34567, 23.45678, "River Hall")
        assertEquals(pin, GoogleWire.previewPlace(payload, id))
        assertNull(GoogleWire.previewPlace(payload, "0x111:0x222"))
        assertNull(GoogleWire.previewPlace(payload.replace("12.34567","170.0"), id))
        assertNull(GoogleWire.previewPlace("<html></html>", id))
        val resolved = MapsLinks.resolve(start) { uri ->
            if (uri == start) MapsLinks.Response(location = url)
            else MapsLinks.Response(verified = GoogleWire.previewPlace(payload, GoogleWire.featureId(uri)!!))
        }
        assertEquals(MapsInput.Pin(pin), resolved)
    }

    @Test fun preloadOnlyGoesToAnAllowedPathAndSameFeature() {
        val path = "/maps/preview/place?pb=!1m1!1s$id&amp;hl=en"
        assertEquals("https://www.google.com"+path.replace("&amp;", "&"),
            GoogleWire.preloadUrl("""<link rel="preload" href="$path">""", id))
        assertNull(GoogleWire.preloadUrl("""<link href="https://other.test$path">""", id))
        assertNull(GoogleWire.preloadUrl("""<link href="$path">""", "0xaa:0x22"))
    }
}
