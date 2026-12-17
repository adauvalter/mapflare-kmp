package com.dauvalter.mapflare.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class EncodedPolylineTest {
    // The example from Google's documentation of the format.
    private val line = listOf(LatLng(38.5, -120.2), LatLng(40.7, -120.95), LatLng(43.252, -126.453))
    private val encoded = "_p~iF~ps|U_ulLnnqC_mqNvxq`@"

    @Test
    fun readsAndWritesTheFormat() {
        assertEquals(line, decodePolyline(encoded))
        assertEquals(encoded, encodePolyline(line))
        assertEquals(emptyList(), decodePolyline(""))
    }

    @Test
    fun keepsMorePlaces() {
        val precise = listOf(LatLng(-89.999999, 179.999999), LatLng(52.520008, -179.123456), LatLng(0.0, 0.0))
        assertEquals(precise, decodePolyline(encodePolyline(precise, precision = 6), precision = 6))
    }

    @Test
    fun refusesOtherText() {
        assertFailsWith<IllegalArgumentException> { decodePolyline("_p~iF~ps|") }
        assertFailsWith<IllegalArgumentException> { decodePolyline("_p~iF") }
        assertFailsWith<IllegalArgumentException> { decodePolyline("not a line") }
        assertFailsWith<IllegalArgumentException> { decodePolyline("~".repeat(40)) }
        // Six places read as five are ten times too far.
        assertFailsWith<IllegalArgumentException> { decodePolyline(encodePolyline(line, 6), precision = 5) }
        assertFailsWith<IllegalArgumentException> { decodePolyline(encoded, precision = 0) }
    }
}
