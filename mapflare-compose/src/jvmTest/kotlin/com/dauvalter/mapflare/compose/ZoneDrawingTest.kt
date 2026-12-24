package com.dauvalter.mapflare.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.Area
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.ScreenPoint
import com.dauvalter.mapflare.testing.FakeMapProvider
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ZoneDrawingTest {
    private val berlin = LatLng(52.52, 13.40)

    /** Around the middle of a map 400 dp wide and high. */
    private fun loop(radius: Float, corners: Int = 60) = List(corners + 1) { i ->
        val angle = 2 * PI * i / corners
        Offset(200f + radius * cos(angle).toFloat(), 200f + radius * sin(angle).toFloat())
    }

    @Test
    fun aDrawnLoopIsAZoneAroundThePlacesInside() = runComposeUiTest {
        val drawn = mutableListOf<List<Area>>()
        val camera = CameraState(CameraPosition(berlin, zoom = 12.0))
        setContent {
            Box(Modifier.size(400.dp, 400.dp).testTag("map")) {
                MapView(FakeMapProvider(), camera, Modifier.fillMaxSize()) {
                    ZoneDrawing(onDrawn = { drawn += it })
                }
            }
        }
        waitForIdle()
        onNodeWithTag("map").performTouchInput {
            val points = loop(radius = 100f)
            down(points.first() * density)
            points.drop(1).forEach { moveTo(it * density) }
            up()
        }
        waitForIdle()
        assertEquals(1, drawn.size)
        val zone = drawn.single().single()
        assertTrue(berlin in zone)
        assertFalse(LatLng(52.52, 13.60) in zone)
        // Smoothed, but still round.
        assertTrue(zone.outline.size in 8..60, "${zone.outline.size} corners")
    }

    private fun fakeMap(point: ScreenPoint) = LatLng(-point.y / 1000, point.x / 1000)

    @Test
    fun aFigureEightGivesTwoZones() {
        val eight = List(81) { i ->
            val t = 2 * PI * i / 80
            ScreenPoint(200 + 150 * sin(t), 200 + 80 * sin(2 * t))
        }
        assertEquals(2, zoneFrom(eight, ::fakeMap).size)
    }

    @Test
    fun aScribbleOrATapGivesNothing() {
        assertTrue(zoneFrom(listOf(ScreenPoint(10.0, 10.0)), ::fakeMap).isEmpty())
        val scribble = List(20) { ScreenPoint(10.0 + it, 10.0 + (it % 2) * 3) }
        assertTrue(zoneFrom(scribble, ::fakeMap).isEmpty())
    }

    @Test
    fun withoutAMapThereIsNoZone() {
        val square =
            listOf(ScreenPoint(0.0, 0.0), ScreenPoint(100.0, 0.0), ScreenPoint(100.0, 100.0), ScreenPoint(0.0, 100.0))
        assertTrue(zoneFrom(square) { null }.isEmpty())
        assertEquals(1, zoneFrom(square, ::fakeMap).size)
    }

    @Test
    fun aStraightLineKeepsOnlyItsEnds() {
        val line = List(50) { ScreenPoint(it * 2.0, it * 1.0 + (it % 2) * 0.5) }
        assertEquals(listOf(line.first(), line.last()), simplify(line, tolerance = 2.0))
    }
}
