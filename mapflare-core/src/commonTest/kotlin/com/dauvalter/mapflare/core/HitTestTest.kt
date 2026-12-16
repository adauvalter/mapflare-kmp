package com.dauvalter.mapflare.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HitTestTest {
    private val color = MapColor(0)

    private fun square(from: Double, to: Double) =
        listOf(LatLng(from, from), LatLng(from, to), LatLng(to, to), LatLng(to, from))

    private fun polygon(id: String, zIndex: Float = 0f, clickable: Boolean = true) = MapObject.Polygon(
        id = id,
        points = square(0.0, 60.0),
        holes = listOf(square(20.0, 40.0)),
        fillColor = color,
        strokeColor = color,
        strokeWidth = 1.0,
        zIndex = zIndex,
        clickable = clickable,
    )

    private fun hit(x: Double, y: Double, vararg objects: MapObject): String? =
        hitTestShapes(objects.toList(), ScreenPoint(x, y), tolerance = 5.0) {
            ScreenPoint(it.longitude, it.latitude)
        }?.id

    @Test
    fun polygonIsHitInsideButNotInItsHole() {
        assertEquals("a", hit(10.0, 10.0, polygon("a")))
        assertNull(hit(30.0, 30.0, polygon("a")))
        assertNull(hit(70.0, 10.0, polygon("a")))
    }

    @Test
    fun lineIsHitWithinTolerance() {
        val line = MapObject.Polyline(
            "line",
            listOf(LatLng(0.0, 0.0), LatLng(0.0, 50.0)),
            color,
            width = 2.0,
            clickable = true,
        )
        assertEquals("line", hit(25.0, 4.0, line))
        assertNull(hit(25.0, 6.0, line))
        assertNull(hit(56.0, 0.0, line))
    }

    @Test
    fun topmostClickableShapeWins() {
        assertEquals("a", hit(10.0, 10.0, polygon("a", zIndex = 1f), polygon("b")))
        assertEquals("b", hit(10.0, 10.0, polygon("a"), polygon("b")))
        assertEquals("a", hit(10.0, 10.0, polygon("a"), polygon("b", zIndex = 2f, clickable = false)))
    }
}
