package com.dauvalter.mapflare.testing

import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LatLngBounds
import com.dauvalter.mapflare.core.MapEngine
import com.dauvalter.mapflare.core.ScreenPoint
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow

/**
 * Camera checks that every real [MapEngine] must pass, so that one camera means the same thing on
 * every SDK. Call each from a test of the provider; they fail with [IllegalStateException].
 *
 * @param createEngine Makes an engine over a map of the given width and height in dp.
 */
public class MapEngineContract(private val createEngine: (width: Double, height: Double) -> MapEngine) {
    private val berlin = LatLng(52.52, 13.40)
    private val munich = LatLng(48.14, 11.58)

    /** The world must be 256 * 2^zoom dp wide, whatever the view's shape or the latitude. */
    public fun zoomHasTheWebMercatorScale() {
        for ((width, height) in listOf(400.0 to 800.0, 800.0 to 400.0)) {
            for (target in listOf(LatLng(0.0, 0.0), berlin)) {
                val engine = createEngine(width, height)
                engine.moveCamera(CameraUpdate.To(CameraPosition(target, zoom = 14.0)))
                val here = engine.screen(target)
                val east = engine.screen(target.copy(longitude = target.longitude + 0.005))
                val expected = 0.005 / 360 * 256 * 2.0.pow(14)
                near("scale in $width x $height at $target", expected, east.x - here.x, expected * 0.02)
            }
        }
    }

    public fun cameraPositionRoundTrips() {
        val engine = createEngine(400.0, 800.0)
        engine.moveCamera(CameraUpdate.To(CameraPosition(berlin, zoom = 13.5, bearing = 45.0, tilt = 30.0)))
        val actual = engine.cameraPosition
        near("latitude", berlin.latitude, actual.target.latitude, 1e-3)
        near("longitude", berlin.longitude, actual.target.longitude, 1e-3)
        near("zoom", 13.5, actual.zoom, 0.05)
        near("bearing", 45.0, actual.bearing, 0.5)
        near("tilt", 30.0, actual.tilt, 0.5)
    }

    public fun fitShowsTheWholeBounds() {
        val engine = createEngine(400.0, 800.0)
        engine.moveCamera(CameraUpdate.Fit(LatLngBounds.of(listOf(berlin, munich)), padding = 40.0))
        for (city in listOf(berlin, munich)) {
            val point = engine.screen(city)
            check(point.x in 39.0..361.0 && point.y in 39.0..761.0) { "$city is at $point, outside the padding" }
        }
    }

    /** Fiji and Samoa are close neighbours, not at opposite ends of the world. */
    public fun fitCrossesTheAntimeridian() {
        val engine = createEngine(400.0, 800.0)
        val islands = LatLngBounds.of(listOf(LatLng(-18.0, 178.0), LatLng(-14.0, -172.0)))
        engine.moveCamera(CameraUpdate.Fit(islands))
        val camera = engine.cameraPosition
        near("longitude", islands.center.longitude, camera.target.longitude, 0.1)
        // Ten degrees across 400 dp.
        near("zoom", log2(400.0 * 360 / 10 / 256), camera.zoom, 0.1)
    }

    public fun screenPointsRoundTrip() {
        val engine = createEngine(400.0, 800.0)
        engine.moveCamera(CameraUpdate.To(CameraPosition(berlin, zoom = 14.0)))
        val center = checkNotNull(engine.toLatLng(ScreenPoint(200.0, 400.0))) { "the view's centre misses the map" }
        near("latitude of the centre", berlin.latitude, center.latitude, 1e-3)
        near("longitude of the centre", berlin.longitude, center.longitude, 1e-3)
    }

    private fun MapEngine.screen(position: LatLng) =
        checkNotNull(toScreen(position)) { "$position has no screen point" }

    private fun near(what: String, expected: Double, actual: Double, tolerance: Double) =
        check(abs(expected - actual) <= tolerance) { "$what: expected $expected ± $tolerance but was $actual" }
}
