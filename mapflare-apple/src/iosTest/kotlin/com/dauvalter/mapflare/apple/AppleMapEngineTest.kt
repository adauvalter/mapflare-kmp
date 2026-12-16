@file:OptIn(ExperimentalForeignApi::class)

package com.dauvalter.mapflare.apple

import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LineDash
import com.dauvalter.mapflare.core.MapColor
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MarkerAnchor
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.core.colorStops
import com.dauvalter.mapflare.testing.MapEngineContract
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSDate
import platform.Foundation.NSRunLoop
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runUntilDate
import platform.MapKit.MKMapView
import platform.MapKit.MKMultiPolyline
import platform.MapKit.MKPolygon
import platform.MapKit.MKPolyline
import platform.MapKit.overlays
import platform.QuartzCore.CACurrentMediaTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AppleMapEngineTest {
    private val berlin = LatLng(52.52, 13.40)

    private fun engine(width: Double = 400.0, height: Double = 800.0) =
        AppleMapEngine(MKMapView(CGRectMake(0.0, 0.0, width, height)))

    private val contract = MapEngineContract(::engine)

    @Test
    fun zoomHasTheWebMercatorScale() = contract.zoomHasTheWebMercatorScale()

    @Test
    fun cameraPositionRoundTrips() = contract.cameraPositionRoundTrips()

    @Test
    fun fitShowsTheWholeBounds() = contract.fitShowsTheWholeBounds()

    @Test
    fun fitCrossesTheAntimeridian() = contract.fitCrossesTheAntimeridian()

    @Test
    fun paddingMovesTheTarget() = contract.paddingMovesTheTarget()

    @Test
    fun changingThePaddingKeepsTheCameraPosition() = contract.changingThePaddingKeepsTheCameraPosition()

    @Test
    fun fitStaysInsideThePadding() = contract.fitStaysInsideThePadding()

    @Test
    fun limitsHoldTheCamera() = contract.limitsHoldTheCamera()

    @Test
    fun screenPointsRoundTrip() = contract.screenPointsRoundTrip()

    @Test
    fun longGradientsAreSplitIntoSharpParts() {
        for (count in listOf(2, 16, 17, 31, 5000)) {
            val points = List(count) { LatLng(50.0, it * 0.001) }
            val line = MapObject.Polyline("a", points, MapColor(-1), 4.0, colors = List(count) { MapColor(it) })
            val parts = line.splitGradient()
            assertTrue(parts.size <= 24)
            assertTrue(parts.all { it.colorStops(MAX_SHARP_STOPS - 1).size in 2..MAX_SHARP_STOPS })
            assertEquals(points, parts.first().points + parts.drop(1).flatMap { it.points.drop(1) })
        }
        val engine = engine()
        val line = MapObject.Polyline("a", List(40) { LatLng(50.0, it * 0.1) }, MapColor(-1), 4.0)
        val colored = line.copy(colors = List(40) { MapColor(it) })
        engine.addObject(line)
        engine.updateObject(line, colored)
        engine.removeObject(colored)
        assertTrue(engine.nativeMap.overlays.isEmpty())
    }

    @Test
    fun flatMarkersTurnWithTheMapAroundTheirAnchor() {
        val engine = engine()
        val icon = MarkerIcon.Image(IntArray(10 * 20), 10, 20, density = 1f, MarkerAnchor.BottomCenter)
        val marker = MapObject.Marker("a", berlin, icon = icon, rotation = 90f, isFlat = true)
        engine.addObject(marker)
        val annotation = engine.nativeMap.annotations.single() as ObjectAnnotation

        fun centerOffset() = engine.viewFor(annotation).centerOffset.useContents { x to y }
        // The picture lies to the right of its anchor.
        assertEquals(10.0, centerOffset().first, 1e-6)
        assertEquals(0.0, centerOffset().second, 1e-6)
        engine.moveCamera(CameraUpdate.To(CameraPosition(berlin, zoom = 15.0, bearing = 90.0)))
        assertEquals(0.0, centerOffset().first, 0.1)
        assertEquals(-10.0, centerOffset().second, 0.1)
    }

    @Test
    fun shapesAreOrderedByZIndexAndKeepTheirOverlayOnRestyle() {
        val engine = engine()
        val points = listOf(berlin, LatLng(52.53, 13.41), LatLng(52.50, 13.45))
        val line = MapObject.Polyline("line", points, MapColor(-1), 4.0, zIndex = 2f)
        val area = MapObject.Polygon(
            "area",
            points,
            fillColor = MapColor(-1),
            strokeColor = MapColor(-1),
            strokeWidth = 1.0,
            zIndex = 1f,
        )
        engine.addObject(line)
        engine.addObject(area)
        val before = engine.nativeMap.overlays
        assertEquals(listOf("MKPolygon", "MKMultiPolyline", "MKPolyline"), engine.overlayTypes())

        val red = line.copy(color = MapColor(0xFFFF0000.toInt()))
        engine.updateObject(line, red)
        assertEquals(before, engine.nativeMap.overlays)

        val dashedBelow = red.copy(dash = LineDash(4.0, 4.0), zIndex = 0f)
        engine.updateObject(red, dashedBelow)
        assertEquals(listOf("MKMultiPolyline", "MKPolygon", "MKMultiPolyline"), engine.overlayTypes())
        engine.removeObject(area)
        assertEquals(listOf("MKMultiPolyline"), engine.overlayTypes())
        engine.removeObject(dashedBelow)
        assertEquals(emptyList(), engine.overlayTypes())
    }

    @Test
    fun growingLineIsNotReplacedInEveryFrame() {
        val engine = engine()
        var line = MapObject.Polyline("line", listOf(berlin, berlin), MapColor(-1), 4.0)
        engine.addObject(line)
        val seen = mutableSetOf<Any>()
        val end = CACurrentMediaTime() + 1.0
        while (CACurrentMediaTime() < end) {
            val longer = line.copy(points = line.points + LatLng(52.0 + seen.size * 0.01, line.points.size * 0.01))
            engine.updateObject(line, longer)
            line = longer
            NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.016))
            val overlays = engine.nativeMap.overlays
            assertTrue(overlays.isNotEmpty())
            seen.addAll(overlays.filterNotNull())
        }
        assertTrue(seen.size in 5..12, "${seen.size} overlays in a second")

        // In the end only the latest is left.
        NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.6))
        val last = engine.nativeMap.overlays.single() as MKPolyline
        assertEquals(line.points.size, last.pointCount.toInt())
    }

    private fun AppleMapEngine.overlayTypes() = nativeMap.overlays.map {
        when (it) {
            is MKPolyline -> "MKPolyline"
            is MKMultiPolyline -> "MKMultiPolyline"
            is MKPolygon -> "MKPolygon"
            else -> "other"
        }
    }

    @Test
    fun movingAMarkerKeepsItsAnnotation() {
        val engine = engine()
        val marker = MapObject.Marker("a", berlin)
        engine.addObject(marker)
        val before = engine.nativeMap.annotations.single()
        engine.updateObject(marker, marker.copy(position = LatLng(1.0, 2.0)))
        assertSame(before, engine.nativeMap.annotations.single())
        val moved = marker.copy(position = LatLng(1.0, 2.0))

        fun picture() = MarkerIcon.Image(IntArray(6 * 4) { -1 }, width = 6, height = 4, density = 2f)
        val pictured = moved.copy(icon = picture())
        engine.updateObject(moved, pictured)
        val annotation = engine.nativeMap.annotations.single() as ObjectAnnotation
        val image = assertNotNull(annotation.image)
        assertEquals(3.0 to 2.0, image.size.useContents { width to height })

        val other = pictured.copy(icon = picture())
        engine.updateObject(pictured, other)
        assertSame(annotation, engine.nativeMap.annotations.single())
        assertNotSame(image, annotation.image)
        engine.removeObject(other)
        assertEquals(0, engine.nativeMap.annotations.size)
    }
}
