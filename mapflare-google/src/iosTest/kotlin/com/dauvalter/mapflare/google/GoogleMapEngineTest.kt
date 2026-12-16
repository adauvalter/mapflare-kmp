@file:OptIn(ExperimentalForeignApi::class)

package com.dauvalter.mapflare.google

import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LineDash
import com.dauvalter.mapflare.core.MapColor
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MarkerAnchor
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.testing.MapEngineContract
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSDate
import platform.Foundation.NSRunLoop
import platform.Foundation.dateByAddingTimeInterval
import platform.Foundation.runUntilDate
import platform.UIKit.UIWindow
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSMapView
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSMapViewOptions
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GoogleMapEngineTest {
    private val berlin = LatLng(52.52, 13.40)
    private val contract = MapEngineContract(::engine).apply {
        awaitFrame = { NSRunLoop.currentRunLoop.runUntilDate(NSDate().dateByAddingTimeInterval(0.05)) }
    }

    /** Only a map in a window draws frames. A view does not keep its window. */
    private val windows = mutableListOf<UIWindow>()

    private fun engine(width: Double = 400.0, height: Double = 800.0): GoogleMapEngine {
        // Any text will do: the SDK checks the key only when it loads tiles.
        GoogleMaps.provideApiKey("test")
        val options = GMSMapViewOptions().apply { frame = CGRectMake(0.0, 0.0, width, height) }
        val view = GMSMapView(options)
        windows += UIWindow(CGRectMake(0.0, 0.0, width, height)).apply {
            addSubview(view)
            hidden = false
        }
        return GoogleMapEngine(view)
    }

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
    fun dashesKeepTheirScreenLength() {
        val dash = LineDash(8.0, 6.0)
        for (zoom in listOf(5.0, 14.0)) {
            val worldWidth = 256 * 2.0.pow(zoom)
            val onScreen = dash.length * projectedDashScale(dash, pathLength = 0.0, zoom) / 2 * worldWidth
            assertEquals(8.0, onScreen, 1e-9)
        }
    }

    @Test
    fun longLinesSeenCloselyGetALimitedNumberOfDashes() {
        val dash = LineDash(1.0, 1.0)
        val scale = projectedDashScale(dash, pathLength = 1.0, zoom = 20.0)
        assertTrue(1.0 / (2 * scale) <= 2000.0)
    }

    @Test
    fun objectsCanBeAddedChangedAndRemoved() {
        val engine = engine()
        engine.moveCamera(CameraUpdate.To(CameraPosition(berlin, zoom = 12.0)))
        val points = listOf(berlin, LatLng(52.53, 13.41), LatLng(52.50, 13.45))
        val white = MapColor(-1)
        val marker = MapObject.Marker("marker", berlin, title = "Berlin", icon = MarkerIcon.Pin(white))
        val line = MapObject.Polyline("line", points, white, 4.0, LineDash(8.0, 6.0))
        val area = MapObject.Polygon(
            "area",
            points,
            holes = listOf(points),
            fillColor = white,
            strokeColor = white,
            strokeWidth = 1.0,
        )
        for (obj in listOf(marker, line, area)) engine.addObject(obj)
        val picture = MarkerIcon.Image(IntArray(6 * 4) { -1 }, width = 6, height = 4, density = 2f, MarkerAnchor.Center)
        val pictured = marker.copy(position = points[1], icon = picture, rotation = 30f, isFlat = true)
        engine.updateObject(marker, pictured)
        val plain = line.copy(dash = null)
        val gradient = plain.copy(colors = points.map { white })
        engine.updateObject(line, plain)
        engine.updateObject(plain, gradient)
        engine.updateObject(gradient, plain)
        engine.updateObject(area, area.copy(holes = emptyList()))
        // Reaches the dash refresh with and without dashed lines.
        engine.moveCamera(CameraUpdate.To(CameraPosition(berlin, zoom = 15.0)))
        for (obj in listOf(pictured, line, area)) engine.removeObject(obj)
    }
}
