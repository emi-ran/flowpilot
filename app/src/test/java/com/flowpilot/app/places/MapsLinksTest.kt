package com.flowpilot.app.places

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapsLinksTest {
    @Test fun markerBeatsCameraAndPreservesPrecision() {
        val url = "https://www.google.com/maps/place/City+Mall/@11.20,22.30,17z/data=!3m1!4b1!8m2!3d11.223344!4d22.3344556!16s%2Fg?entry=ttu"
        assertEquals(MapsInput.Pin(Place(11.223344, 22.3344556, "City Mall")), MapsLinks.parse(url))
    }

    @Test fun pinsAndCoordinateFormsIncludeZeroAxesAndNegativeSigns() {
        for (input in listOf("-12.75, 0", "https://maps.google.com/?q=-12.75%2C0",
            "https://google.co.in/maps/place/-12.75,0/@-12,45,7z",
            "https://www.google.com/maps/search/?api=1&query=-12.75%2C0",
            "https://www.google.com/maps/dir/?api=1&destination=-12.75%2C0",
            "https://maps.google.com/maps?data=%213d-12.75%214d0")) {
            assertEquals(input, MapsInput.Pin(Place(-12.75, 0.0)), MapsLinks.parse(input))
        }
    }

    @Test fun cameraIsNeverSubstitutedForThePlace() {
        assertEquals(MapsInput.Invalid, MapsLinks.parse("https://www.google.com/maps/@1,2,3z"))
        assertEquals(MapsInput.Search("City Mall"), MapsLinks.parse("https://www.google.com/maps/place/City+Mall/@1,2,3z"))
        assertEquals(MapsInput.Invalid, MapsLinks.parse("https://maps.google.com/?ll=1,2"))
    }

    @Test fun queryAndIdentifiersStaySeparate() {
        val id = "ChIJabcd_1234"
        assertEquals(MapsInput.Search("Market Road", id),
            MapsLinks.parse("https://www.google.com/maps/search/?api=1&query=Market%20Road&query_place_id=$id"))
        assertEquals(MapsInput.Search("", id), MapsLinks.parse("https://maps.google.com/?q=place_id:$id"))
        assertEquals(MapsInput.Search("", id), MapsLinks.parse(id))
        assertEquals(MapsInput.Search("Example Town"), MapsLinks.parse("Example Town"))
    }

    @Test fun rangeErrorsAndUnsetCoordinatesAreRejected() {
        for (value in listOf("0,0", "90.1,1", "4,-181", "-91,34", "https://google.com/maps/?q=100,12")) {
            assertEquals(value, MapsInput.Invalid, MapsLinks.parse(value))
        }
    }

    @Test fun sharedTextAndShortRedirects() {
        val url = "https://maps.app.goo.gl/demo?g_st=ac"
        assertEquals(url, MapsLinks.sharedLink("Shared address\n$url\n"))
        val short = MapsLinks.parse(url) as MapsInput.Short
        val redirects = listOf("https://goo.gl/maps/demo", "https://www.google.com/maps/place/1,2").iterator()
        assertEquals(MapsInput.Pin(Place(1.0, 2.0)), MapsLinks.expand(short) { redirects.next() })
    }

    @Test fun refusesUnexpectedDestinationsAndRedirectCycles() {
        val short = MapsLinks.parse("https://maps.app.goo.gl/demo") as MapsInput.Short
        for (url in listOf("http://maps.app.goo.gl/test", "https://maps.app.goo.gl.evil.test/test",
            "https://www.google.com/url?q=1,2", "https://evil.test@maps.app.goo.gl/test",
            "https://maps.app.goo.gl:1234/test", "https://127.0.0.1/maps", "https://goo.gl/other")) {
            assertNull(MapsLinks.sharedLink(url))
            var hops = 0
            assertEquals(MapsInput.Invalid, MapsLinks.expand(short) { hops++; url })
            assertEquals(1, hops)
        }
        var count = 0
        assertEquals(MapsInput.Invalid, MapsLinks.expand(short) { count++; it.toString() })
        assertEquals(1, count)
        assertEquals(MapsInput.Invalid, MapsLinks.expand(short) { "https://maps.app.goo.gl/" + count++ })
        assertEquals(6, count)
    }

    @Test fun uniqueResultFromPreviewAndNoCameraGuess() {
        val start = MapsLinks.uri("https://maps.app.goo.gl/short123")!!
        val metadata = """<meta property="og:title" content="Bakery &amp; Cafe · High Street">
            <meta content="https://maps.example/static?center=1,2&amp;markers=color:red%7C12.3456789%2C23.4567891" property="og:image">"""
        assertEquals(MapsInput.Pin(Place(12.3456789, 23.4567891, "Bakery & Cafe", "High Street")),
            MapsLinks.resolve(start) { MapsLinks.Response(preview = metadata) })
        assertEquals(MapsInput.Invalid, MapsLinks.resolve(start) {
            MapsLinks.Response(preview = metadata.substringBefore("&amp;markers") + "\" property=\"og:image\">")
        })
    }

    @Test fun namedSearchAndDisplayPrecision() {
        val point = MapsLinks.addressResult(12.3456789, 23.45678909999999, "2345+GHJ", "2345+GHJ, Road")
        assertEquals("", point.label)
        assertEquals("2345+GHJ, Road", point.address)
        assertEquals("12.3456789, 23.4567891", point.displayCoordinates())
        assertEquals(23.45678909999999, point.lon, 0.0)
    }

    @Test fun unitNumberIsNeverPromotedToTheRequestedBusiness() {
        val line = "Shop No 6,7,8, Example Arcade, West End"
        val street = MapsLinks.addressResult(12.0, 23.0, "Shop No 6,7,8", line)
        assertEquals("", street.label)
        assertEquals(line, street.address)
        assertEquals("", MapsLinks.providerName("Flat No. 17"))
        assertEquals("", MapsLinks.providerName("Plot #45"))
        assertEquals("Shop Around", MapsLinks.providerName("Shop Around"))
        assertEquals("24 Seven Cafe", MapsLinks.providerName("24 Seven Cafe"))
        assertEquals(emptyList<Place>(), MapsLinks.namedHits("Teal Cafe", listOf(street)))
        assertNull(MapsLinks.namedMatch("Teal Cafe, $line", listOf(street)))
    }

    @Test fun preferTheNamedRecordWithItsOwnPointAndOriginalCase() {
        val street = Place(13.0, 23.0, "", "North Road")
        val cafe = Place(14.0, 24.0, "Teal Café", "North Road")
        val other = Place(15.0, 25.0, "Blue Café", "South Road")
        assertEquals(listOf(cafe), MapsLinks.namedHits("TEAL café", listOf(street, other, cafe)))
        assertEquals(listOf(cafe), MapsLinks.namedHits("teal north", listOf(street, other, cafe)))
        assertEquals(cafe, MapsLinks.namedMatch("teal café", listOf(cafe)))
    }
}
