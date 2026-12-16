package com.dauvalter.mapflare.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AreaTest {
    private fun square(south: Double, west: Double, north: Double, east: Double) =
        listOf(LatLng(south, west), LatLng(south, east), LatLng(north, east), LatLng(north, west))

    @Test
    fun holesDoNotBelongToIt() {
        val area = Area(square(50.0, 10.0, 54.0, 16.0), holes = listOf(square(51.0, 12.0, 52.0, 13.0)))
        assertTrue(LatLng(53.0, 11.0) in area)
        assertFalse(LatLng(51.5, 12.5) in area)
        assertFalse(LatLng(49.0, 12.0) in area)
        assertFalse(LatLng(53.0, 17.0) in area)
    }

    @Test
    fun itMayBeClosedAndTurnEitherWay() {
        val ring = square(50.0, 10.0, 54.0, 16.0)
        for (outline in listOf(ring, ring + ring.first(), ring.reversed())) {
            assertTrue(LatLng(52.0, 11.0) in Area(outline))
            assertFalse(LatLng(52.0, 9.0) in Area(outline))
        }
    }

    @Test
    fun itMayCrossTheAntimeridian() {
        val fiji = Area(square(-20.0, 176.0, -14.0, -178.0))
        assertTrue(LatLng(-17.0, 179.0) in fiji)
        assertTrue(LatLng(-17.0, -179.0) in fiji)
        assertFalse(LatLng(-17.0, 175.0) in fiji)
        assertFalse(LatLng(-17.0, -177.0) in fiji)
        assertFalse(LatLng(-17.0, 0.0) in fiji)
        val startingInTheEast = Area(fiji.outline.drop(1) + fiji.outline.first())
        assertTrue(LatLng(-17.0, 179.0) in startingInTheEast)
        assertTrue(LatLng(-17.0, -179.0) in startingInTheEast)
    }

    @Test
    fun lessThanATriangleIsEmpty() {
        assertFalse(LatLng(0.0, 0.0) in Area(listOf(LatLng(-1.0, -1.0), LatLng(1.0, 1.0))))
    }
}
