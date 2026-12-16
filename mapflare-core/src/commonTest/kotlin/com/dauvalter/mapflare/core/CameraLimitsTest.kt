package com.dauvalter.mapflare.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CameraLimitsTest {
    private val germany = LatLngBounds(LatLng(47.0, 6.0), LatLng(55.0, 15.0))

    private fun CameraLimits.target(latitude: Double, longitude: Double) =
        coerce(CameraPosition(LatLng(latitude, longitude))).target

    @Test
    fun theTargetGoesToTheClosestEdge() {
        val limits = CameraLimits(bounds = germany)
        assertEquals(LatLng(50.0, 10.0), limits.target(50.0, 10.0))
        assertEquals(LatLng(55.0, 10.0), limits.target(60.0, 10.0))
        assertEquals(LatLng(47.0, 15.0), limits.target(-30.0, 120.0))
        assertEquals(LatLng(50.0, 6.0), limits.target(50.0, -100.0))
    }

    @Test
    fun boundsMayCrossTheAntimeridian() {
        val fiji = CameraLimits(bounds = LatLngBounds(LatLng(-20.0, 176.0), LatLng(-14.0, -178.0)))
        assertEquals(LatLng(-16.0, 179.0), fiji.target(-16.0, 179.0))
        assertEquals(LatLng(-16.0, -178.0), fiji.target(-16.0, -170.0))
        assertEquals(LatLng(-16.0, 176.0), fiji.target(-16.0, 170.0))
    }

    @Test
    fun zoomStaysBetweenTheLimits() {
        val limits = CameraLimits(minZoom = 5.0, maxZoom = 15.0)
        for ((wanted, actual) in listOf(2.0 to 5.0, 9.0 to 9.0, 20.0 to 15.0)) {
            assertEquals(actual, limits.coerce(CameraPosition(germany.center, wanted)).zoom)
        }
        assertFailsWith<IllegalArgumentException> { CameraLimits(minZoom = 10.0, maxZoom = 9.0) }
    }
}
