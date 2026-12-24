package com.dauvalter.mapflare.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PointDataTest {
    private val red = MapColor(0xFFFF0000.toInt())
    private val blue = MapColor(0xFF0000FF.toInt())
    private val white = MapColor(0xFFFFFFFF.toInt())

    /** At zoom 0 the only tile shows the world 256 dp wide, so the middle of the world is pixel 128. */
    private fun tileOf(data: PointData, density: Float = 1f, strokeWidth: Double = 1.0) =
        data.tile(0, 0, 0, density, red, radius = 5.0, strokeColor = white, strokeWidth = strokeWidth)

    private fun IntArray.at(column: Int, row: Int, size: Int = 256) = this[row * size + column]

    @Test
    fun aPointIsADiscWithARim() {
        val tile = assertNotNull(tileOf(PointData(listOf(LatLng(0.0, 0.0)))))
        assertEquals(red.argb, tile.at(128, 128))
        // The rim is the outermost dp, white but for the smoothing.
        val rim = MapColor(tile.at(132, 128))
        assertTrue(rim.alpha > 230 && rim.green > 230, "rim ${rim.argb.toUInt().toString(16)}")
        assertEquals(0, tile.at(135, 128))
        assertEquals(0, tile.at(0, 0))
    }

    @Test
    fun theTileHasThePixelsOfTheScreen() {
        val tile = assertNotNull(tileOf(PointData(listOf(LatLng(0.0, 0.0))), density = 3f))
        assertEquals(768 * 768, tile.size)
        assertEquals(red.argb, tile.at(384, 384, size = 768))
        val rim = MapColor(tile.at(384 + 13, 384, size = 768))
        assertTrue(rim.alpha > 230 && rim.green > 230, "rim ${rim.argb.toUInt().toString(16)}")
    }

    @Test
    fun anEmptyTileIsNull() {
        val data = PointData(listOf(LatLng(0.0, 0.0)))
        assertNull(data.tile(0, 0, 4, 1f, red, 5.0, white, 1.0))
        assertNotNull(data.tile(8, 8, 4, 1f, red, 5.0, white, 1.0))
    }

    @Test
    fun eachPointMayHaveItsColorAndLaterOnesLieOnTop() {
        val data = PointData(listOf(LatLng(0.0, 0.0), LatLng(0.0, 0.0)), colors = listOf(red, blue))
        val tile = assertNotNull(tileOf(data, strokeWidth = 0.0))
        assertEquals(blue.argb, tile.at(128, 128))
    }

    @Test
    fun theEdgeIsSmooth() {
        val tile = assertNotNull(tileOf(PointData(listOf(LatLng(0.0, 0.0))), strokeWidth = 0.0))
        assertTrue(tile.any { (it ushr 24) in 1..254 })
    }

    @Test
    fun pointsAtTheAntimeridianReachTheOtherSide() {
        val data = PointData(listOf(LatLng(0.0, 180.0)))
        val tile = assertNotNull(tileOf(data))
        assertEquals(red.argb, tile.at(1, 128))
        assertEquals(red.argb, tile.at(254, 128))
    }

    @Test
    fun theNearestPointWithinReachIsFound() {
        val data = PointData(listOf(LatLng(52.52, 13.40), LatLng(52.53, 13.40), LatLng(52.52, 13.41)))
        assertEquals(1, data.nearest(LatLng(52.529, 13.40), zoom = 14.0, distance = 20.0))
        assertEquals(0, data.nearest(LatLng(52.5201, 13.4001), zoom = 14.0, distance = 20.0))
        // Far away at this zoom, near when zoomed out.
        assertNull(data.nearest(LatLng(52.525, 13.405), zoom = 16.0, distance = 20.0))
        assertNotNull(data.nearest(LatLng(52.525, 13.405), zoom = 10.0, distance = 20.0))
    }

    @Test
    fun manyPointsAreQuick() {
        val points = List(50_000) { LatLng(52.3 + (it % 250) * 0.002, 13.1 + (it / 250) * 0.003) }
        val data = PointData(points)
        assertNotNull(data.nearest(points[12_345], zoom = 15.0, distance = 10.0))
        // The tile over Berlin at zoom 10.
        assertNotNull(data.tile(550, 335, 10, 2f, red, 4.0, white, 1.0))
    }
}
