package com.dauvalter.mapflare.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RouteTest {
    private val south = LatLng(52.50, 13.40)
    private val corner = LatLng(52.51, 13.40)
    private val east = LatLng(52.51, 13.42)
    private val route = Route(listOf(south, corner, corner, east))
    private val toCorner = south.distanceTo(corner)

    @Test
    fun measuresFromTheStart() {
        assertEquals(toCorner + corner.distanceTo(east), route.length, 1e-6)
        assertEquals(south, route.positionAt(0.0))
        assertEquals(corner, route.positionAt(toCorner))
        assertEquals(east, route.positionAt(route.length))
        assertEquals(300.0, south.distanceTo(route.positionAt(300.0)), 0.1)
        assertEquals(south, route.positionAt(-5.0))
        assertEquals(east, route.positionAt(1e9))
    }

    @Test
    fun knowsTheDirection() {
        assertEquals(0.0, route.bearingAt(10.0), 0.01)
        assertEquals(90.0, route.bearingAt(toCorner), 0.01)
        assertEquals(90.0, route.bearingAt(route.length), 0.01)
    }

    @Test
    fun cutsParts() {
        assertEquals(listOf(south, corner, east), route.part())
        val middle = route.part(from = 100.0, to = toCorner + 100)
        assertEquals(3, middle.size)
        assertEquals(toCorner, Route(middle).length, 0.1)
        // A part that ends at a corner does not repeat it.
        assertEquals(listOf(south, corner), route.part(to = toCorner))
        assertEquals(listOf(corner, east), route.part(from = toCorner))
        assertEquals(listOf(south, south), route.part(to = 0.0))
        assertFailsWith<IllegalArgumentException> { route.part(from = 2.0, to = 1.0) }
    }

    @Test
    fun findsTheNearestPlace() {
        val aside = LatLng(52.505, 13.401)
        val place = route.nearest(aside)
        assertEquals(toCorner / 2, place.distance, 0.1)
        assertEquals(place.position.distanceTo(aside), place.deviation)
        assertEquals(67.7, place.deviation, 0.5)
        assertEquals(RoutePlace(east, route.length, 0.0), route.nearest(east))
        assertEquals(0.0, route.nearest(LatLng(52.40, 13.40)).distance)
    }

    @Test
    fun theSearchCanBeLimitedOnAWayBack() {
        val thereAndBack = Route(listOf(south, corner, south))
        val place = LatLng(52.503, 13.4001)
        val there = thereAndBack.nearest(place).distance
        val back = thereAndBack.nearest(place, from = toCorner).distance
        assertEquals(thereAndBack.length, there + back, 0.1)
        assertTrue(there < toCorner && back > toCorner)
        assertEquals(50.0, thereAndBack.nearest(place, from = 10.0, to = 50.0).distance, 1e-6)
    }

    @Test
    fun crossesTheAntimeridian() {
        val pacific = Route(listOf(LatLng(0.0, 179.0), LatLng(0.0, -179.0)))
        assertEquals(222_390.0, pacific.length, 10.0)
        assertEquals(-179.5, pacific.positionAt(pacific.length * 0.75).longitude, 1e-6)
        val place = pacific.nearest(LatLng(0.1, -179.5))
        assertEquals(0.75, place.distance / pacific.length, 1e-6)
        assertEquals(0.25, pacific.nearest(LatLng(0.1, 179.5)).distance / pacific.length, 1e-6)
    }

    @Test
    fun aSinglePointIsARouteWithoutLength() {
        val here = Route(listOf(south, south))
        assertEquals(0.0, here.length)
        assertEquals(south, here.positionAt(5.0))
        assertEquals(listOf(south, south), here.part())
        assertEquals(0.0, here.nearest(corner).distance)
        assertFailsWith<IllegalArgumentException> { Route(emptyList()) }
    }
}
