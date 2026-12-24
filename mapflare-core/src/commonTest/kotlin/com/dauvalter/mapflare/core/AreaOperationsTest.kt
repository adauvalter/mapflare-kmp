package com.dauvalter.mapflare.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AreaOperationsTest {
    /** A square [size] degrees wide with its south-west corner at [lat], [lng], counterclockwise like a map. */
    private fun square(lat: Double, lng: Double, size: Double = 1.0) =
        listOf(LatLng(lat, lng), LatLng(lat, lng + size), LatLng(lat + size, lng + size), LatLng(lat + size, lng))

    private fun circle(lat: Double, lng: Double, radius: Double, corners: Int = 48) = Area(
        List(corners) { i ->
            val angle = 2 * PI * i / corners
            LatLng(lat + radius * sin(angle), lng + radius * cos(angle))
        },
    )

    private fun List<Area>.covers(point: LatLng) = any { point in it }

    @Test
    fun overlappingAreasBecomeOne() {
        val union = Area(square(0.0, 0.0)).union(Area(square(0.5, 0.5)))
        assertEquals(1, union.size)
        assertEquals(8, union.single().outline.size)
        assertTrue(union.covers(LatLng(0.2, 0.2)))
        assertTrue(union.covers(LatLng(1.3, 1.3)))
        assertFalse(union.covers(LatLng(0.2, 1.3)))
    }

    @Test
    fun areasApartStayApart() {
        val union = Area(square(0.0, 0.0)).union(Area(square(5.0, 5.0)))
        assertEquals(2, union.size)
        assertTrue(union.all { it.outline.size == 4 })
    }

    @Test
    fun areasSharingAnEdgeBecomeOne() {
        val union = Area(square(0.0, 0.0)).union(Area(square(0.0, 1.0)))
        assertEquals(1, union.size)
        // A rectangle: the shared edge and its corners are gone.
        assertEquals(4, union.single().outline.size)
        assertTrue(union.covers(LatLng(0.5, 1.0)))
    }

    @Test
    fun areasTouchingAtACornerStayApart() {
        val union = Area(square(0.0, 0.0)).union(Area(square(1.0, 1.0)))
        assertEquals(2, union.size)
    }

    @Test
    fun anAreaInsideAnotherDisappears() {
        val union = Area(square(0.0, 0.0, 4.0)).union(Area(square(1.0, 1.0)))
        assertEquals(listOf(Area(square(0.0, 0.0, 4.0)).outline.toSet()), union.map { it.outline.rounded().toSet() })
    }

    @Test
    fun anAreaFillsTheHoleOfAnother() {
        val ring = Area(square(0.0, 0.0, 4.0), holes = listOf(square(1.0, 1.0, 2.0)))
        val union = ring.union(Area(square(0.5, 0.5, 3.0)))
        assertEquals(1, union.size)
        assertTrue(union.single().holes.isEmpty())
        assertTrue(union.covers(LatLng(2.0, 2.0)))
    }

    @Test
    fun aHoleStaysWhereNoAreaReaches() {
        val ring = Area(square(0.0, 0.0, 4.0), holes = listOf(square(1.0, 1.0, 2.0)))
        val union = ring.union(Area(square(3.5, 3.5, 2.0)))
        assertEquals(1, union.size)
        assertEquals(1, union.single().holes.size)
        assertFalse(union.covers(LatLng(2.0, 2.0)))
        assertTrue(union.covers(LatLng(5.0, 5.0)))
    }

    @Test
    fun overlappingAreasShareTheirMiddle() {
        val shared = Area(square(0.0, 0.0)).intersect(Area(square(0.5, 0.5)))
        assertEquals(1, shared.size)
        assertEquals(
            setOf(LatLng(0.5, 0.5), LatLng(0.5, 1.0), LatLng(1.0, 1.0), LatLng(1.0, 0.5)),
            shared.single().outline.rounded().toSet(),
        )
    }

    @Test
    fun areasApartShareNothing() {
        assertTrue(Area(square(0.0, 0.0)).intersect(Area(square(5.0, 5.0))).isEmpty())
    }

    @Test
    fun cuttingOutTheMiddleLeavesAHole() {
        val rest = Area(square(0.0, 0.0, 4.0)) - Area(square(1.0, 1.0))
        assertEquals(1, rest.size)
        assertEquals(1, rest.single().holes.size)
        assertFalse(rest.covers(LatLng(1.5, 1.5)))
        assertTrue(rest.covers(LatLng(0.5, 0.5)))
    }

    @Test
    fun cuttingThroughLeavesTwoAreas() {
        val rest =
            Area(square(0.0, 0.0, 3.0)) -
                Area(square(-1.0, 1.0, 1.0).let { listOf(it[0], it[1], LatLng(4.0, 2.0), LatLng(4.0, 1.0)) })
        assertEquals(2, rest.size)
        assertTrue(rest.covers(LatLng(1.5, 0.5)))
        assertTrue(rest.covers(LatLng(1.5, 2.5)))
        assertFalse(rest.covers(LatLng(1.5, 1.5)))
    }

    @Test
    fun cuttingAwayEverythingLeavesNothing() {
        assertTrue((Area(square(1.0, 1.0)) - Area(square(0.0, 0.0, 4.0))).isEmpty())
    }

    @Test
    fun areasMeetAcrossTheAntimeridian() {
        val west = Area(square(0.0, 179.0, 1.0))
        val east = Area(listOf(LatLng(0.0, -180.0), LatLng(0.0, -179.0), LatLng(1.0, -179.0), LatLng(1.0, -180.0)))
        val union = west.union(east)
        assertEquals(1, union.size)
        assertTrue(union.covers(LatLng(0.5, 179.5)))
        assertTrue(union.covers(LatLng(0.5, -179.5)))
        assertFalse(union.covers(LatLng(0.5, 0.0)))
    }

    @Test
    fun manyCirclesInARowBecomeOne() {
        val circles = List(10) { circle(52.5, 13.0 + it * 0.015, radius = 0.01) }
        val union = circles.union()
        assertEquals(1, union.size)
        assertTrue(union.single().holes.isEmpty())
        circles.forEach { assertTrue(union.covers(LatLng(52.5, it.outline[0].longitude - 0.01))) }
        assertFalse(union.covers(LatLng(52.52, 13.0)))
    }

    @Test
    fun aRingOfCirclesLeavesAHoleInTheMiddle() {
        val circles = List(12) { i ->
            val angle = 2 * PI * i / 12
            circle(52.5 + 0.05 * sin(angle), 13.4 + 0.05 * cos(angle), radius = 0.02)
        }
        val union = circles.union()
        assertEquals(1, union.size)
        assertEquals(1, union.single().holes.size)
        assertFalse(union.covers(LatLng(52.5, 13.4)))
    }

    @Test
    fun theSameAreaTwiceIsItself() {
        val area = circle(52.5, 13.4, 0.01)
        val union = area.union(area)
        assertEquals(1, union.size)
        assertEquals(area.outline.size, union.single().outline.size)
    }

    private fun List<LatLng>.rounded() = map {
        LatLng(kotlin.math.round(it.latitude * 1e6) / 1e6 + 0.0, kotlin.math.round(it.longitude * 1e6) / 1e6 + 0.0)
    }
}
