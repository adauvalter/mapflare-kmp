package com.dauvalter.mapflare.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HeatDataTest {
    /** Alpha and red grow with the density from 0 to 255. */
    private val ramp = IntArray(256) { it shl 24 or (it shl 16) }

    private fun IntArray.heat(x: Int, y: Int) = this[y * 256 + x] ushr 24

    private val center = LatLng(0.0, 0.0)

    @Test
    fun onePointIsARoundSpotAcrossTileBorders() {
        val data = HeatData(listOf(center), radius = 20.0)
        // Null Island lies on the corner of four tiles.
        val tile = checkNotNull(data.tile(x = 8, y = 8, zoom = 4, ramp))
        val toTheLeft = checkNotNull(data.tile(x = 7, y = 8, zoom = 4, ramp))
        assertEquals(255, tile.heat(0, 0))
        assertEquals(tile.heat(10, 0), tile.heat(0, 10))
        assertEquals(tile.heat(10, 0).toDouble(), toTheLeft.heat(246, 0).toDouble(), 1.0)
        // Like a bell: exp(-4.5 / 4) at half of the radius.
        assertEquals(0.325 * 255, tile.heat(10, 0).toDouble(), 2.0)
        assertTrue(tile.heat(20, 0) in 1..5)
        assertEquals(0, tile.heat(40, 0))
        assertNull(data.tile(x = 2, y = 2, zoom = 4, ramp))
        // A tile that is shown at half of its size needs spots twice as large.
        val forTheZoomBefore = checkNotNull(data.tile(x = 8, y = 8, zoom = 4, ramp, shownAt = 3.0))
        assertEquals(tile.heat(10, 0).toDouble(), forTheZoomBefore.heat(20, 0).toDouble(), 2.0)
    }

    @Test
    fun theHottestPlaceIsHotAtEveryZoomUntilSinglePointsAreSeen() {
        val random = Random(1)
        val crowd = List(500) { LatLng(52.5 + random.nextDouble() * 0.02, 13.4 + random.nextDouble() * 0.02) }
        val alone = LatLng(52.6, 13.7)
        val data = HeatData(crowd + alone)
        for (zoom in 5..12) {
            val place = LatLng(52.51, 13.41).toWorld((1 shl zoom).toDouble())
            val tile = checkNotNull(data.tile(place.x.toInt(), place.y.toInt(), zoom, ramp))
            assertTrue(tile.maxOf { it ushr 24 } > 200, "zoom $zoom is only ${tile.maxOf { it ushr 24 }}")
        }
        val place = alone.toWorld((1 shl 16).toDouble())
        assertTrue(checkNotNull(data.tile(place.x.toInt(), place.y.toInt(), 16, ramp)).maxOf { it ushr 24 } < 60)
        assertEquals(data.intensity(15.0), data.intensity(22.0))
    }

    @Test
    fun weightsCountAndNothingIsIgnored() {
        val twice = HeatData(listOf(center, center), radius = 20.0)
        val heavy = HeatData(listOf(center, LatLng(1.0, 1.0)), weights = listOf(2.0, 0.0), radius = 20.0)
        assertEquals(1, heavy.points.size)
        assertEquals(twice.intensity(4.0), heavy.intensity(4.0), 1e-9)
        assertFailsWith<IllegalArgumentException> { HeatData(listOf(center), weights = emptyList()) }
        assertNull(HeatData(emptyList()).tile(0, 0, 0, ramp))
    }

    @Test
    fun spotsReachAcrossTheAntimeridian() {
        val data = HeatData(listOf(LatLng(0.0, 179.99)), radius = 20.0)
        assertTrue(checkNotNull(data.tile(x = 0, y = 8, zoom = 4, ramp)).heat(0, 0) > 200)
    }

    @Test
    fun theRampBlendsFromTheFirstColorToTheLast() {
        val ramp = heatRamp(listOf(MapColor(0), MapColor(0xFF00FF00.toInt()), MapColor(0xFFFF0000.toInt())))
        assertEquals(0, ramp.first())
        assertEquals(0xFFFF0000.toInt(), ramp.last())
        // Already green while it is still translucent.
        assertEquals(0xFF, ramp[64] shr 8 and 0xFF)
        assertEquals(128.0, (ramp[64] ushr 24).toDouble(), 2.0)
    }
}
