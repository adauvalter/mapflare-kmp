package com.dauvalter.mapflare.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DistancesTest {
    private val berlin = LatLng(52.5200, 13.4050)

    @Test
    fun distanceBetweenCities() {
        val paris = LatLng(48.8566, 2.3522)
        assertEquals(877_500.0, berlin.distanceTo(paris), 1_500.0)
        assertEquals(0.0, berlin.distanceTo(berlin))
    }

    @Test
    fun distanceCrossesTheAntimeridian() {
        assertEquals(22_239.0, LatLng(0.0, 179.9).distanceTo(LatLng(0.0, -179.9)), 1.0)
    }

    @Test
    fun bearingsTurnClockwiseFromNorth() {
        assertEquals(0.0, berlin.bearingTo(LatLng(53.0, 13.4050)), 1e-9)
        assertEquals(90.0, LatLng(0.0, 179.9).bearingTo(LatLng(0.0, -179.9)), 1e-9)
        assertEquals(180.0, berlin.bearingTo(LatLng(52.0, 13.4050)), 1e-9)
        assertEquals(270.0, LatLng(0.0, 1.0).bearingTo(LatLng(0.0, 0.0)), 1e-9)
    }

    @Test
    fun circleKeepsItsRadius() {
        for (center in listOf(berlin, LatLng(0.0, 180.0), LatLng(-89.9999, 0.0))) {
            val circle = center.circle(radius = 250.0)
            assertEquals(64, circle.size)
            for (point in circle) assertEquals(250.0, center.distanceTo(point), 0.01)
        }
    }

    @Test
    fun circleStartsInTheNorthAndTurnsClockwise() {
        val (north, east, south, west) = berlin.circle(radius = 100.0, pointCount = 4)
        assertTrue(north.latitude > berlin.latitude && south.latitude < berlin.latitude)
        assertTrue(east.longitude > berlin.longitude && west.longitude < berlin.longitude)
    }

    @Test
    fun wrongLocationsAreRefused() {
        assertFailsWith<IllegalArgumentException> { UserLocation(berlin, accuracy = -1.0) }
        assertFailsWith<IllegalArgumentException> { UserLocation(berlin, heading = Double.NaN) }
        assertFailsWith<IllegalArgumentException> { berlin.circle(radius = -1.0) }
    }
}
