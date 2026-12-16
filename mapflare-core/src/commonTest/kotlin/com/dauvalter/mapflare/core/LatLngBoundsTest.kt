package com.dauvalter.mapflare.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LatLngBoundsTest {
    @Test
    fun ofPointsSpansAllOfThem() {
        val bounds = LatLngBounds.of(listOf(LatLng(52.5, 13.4), LatLng(48.1, 11.6), LatLng(50.1, 8.7)))
        assertEquals(LatLngBounds(LatLng(48.1, 8.7), LatLng(52.5, 13.4)), bounds)
    }

    @Test
    fun ofPointsTakesTheShortWayAcrossTheAntimeridian() {
        val bounds = LatLngBounds.of(listOf(LatLng(-18.0, 178.0), LatLng(-14.0, -172.0)))
        assertTrue(bounds.crossesAntimeridian)
        assertEquals(LatLng(-16.0, -177.0), bounds.center)
        assertTrue(LatLng(-15.0, 179.5) in bounds)
        assertFalse(LatLng(-15.0, 0.0) in bounds)
    }

    @Test
    fun singlePointGivesEmptyArea() {
        val point = LatLng(1.0, 2.0)
        assertEquals(LatLngBounds(point, point), LatLngBounds.of(listOf(point)))
    }

    @Test
    fun rejectsInvalidCoordinates() {
        assertFailsWith<IllegalArgumentException> { LatLng(91.0, 0.0) }
        assertFailsWith<IllegalArgumentException> { LatLng(Double.NaN, 0.0) }
        assertFailsWith<IllegalArgumentException> { LatLng(0.0, 181.0) }
    }
}
