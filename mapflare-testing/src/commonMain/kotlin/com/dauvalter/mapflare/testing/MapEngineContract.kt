package com.dauvalter.mapflare.testing

import com.dauvalter.mapflare.core.CameraLimits
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LatLngBounds
import com.dauvalter.mapflare.core.MapEngine
import com.dauvalter.mapflare.core.MapPadding
import com.dauvalter.mapflare.core.MapSettings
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
    /**
     * For an SDK that shows a new padding only in one of its next frames: lets the map draw for a
     * moment. Called again until the padding is there or too much time has passed.
     */
    public var awaitFrame: (() -> Unit)? = null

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

    /** Limits hold moves by code and bring a camera back that is outside. */
    public fun limitsHoldTheCamera() {
        val engine = createEngine(400.0, 800.0)
        val around = LatLngBounds(LatLng(52.4, 13.2), LatLng(52.6, 13.6))
        val limits = CameraLimits(minZoom = 10.0, maxZoom = 15.0, bounds = around)
        engine.moveCamera(CameraUpdate.To(CameraPosition(munich, zoom = 17.0)))
        engine.applySettings(MapSettings(cameraLimits = limits))
        eventually { engine.hasCamera(CameraPosition(LatLng(52.4, 13.2), zoom = 15.0)) }
        engine.moveCamera(CameraUpdate.To(CameraPosition(LatLng(53.0, 13.4), zoom = 5.0)))
        eventually { engine.hasCamera(CameraPosition(LatLng(52.6, 13.4), zoom = 10.0)) }
        engine.moveCamera(CameraUpdate.To(CameraPosition(berlin, zoom = 12.0)))
        eventually { engine.hasCamera(CameraPosition(berlin, zoom = 12.0)) }

        engine.applySettings(MapSettings())
        engine.moveCamera(CameraUpdate.To(CameraPosition(munich, zoom = 16.0)))
        eventually { engine.hasCamera(CameraPosition(munich, zoom = 16.0)) }
    }

    public fun screenPointsRoundTrip() {
        val engine = createEngine(400.0, 800.0)
        engine.moveCamera(CameraUpdate.To(CameraPosition(berlin, zoom = 14.0)))
        val center = checkNotNull(engine.toLatLng(ScreenPoint(200.0, 400.0))) { "the view's centre misses the map" }
        near("latitude of the centre", berlin.latitude, center.latitude, 1e-3)
        near("longitude of the centre", berlin.longitude, center.longitude, 1e-3)
    }

    /** The target lies in the middle of what is not covered, with and without tilt. */
    public fun paddingMovesTheTarget() {
        for (tilt in listOf(0.0, 30.0)) {
            val engine = createEngine(400.0, 800.0)
            val position = CameraPosition(berlin, zoom = 14.0, bearing = 30.0, tilt = tilt)
            engine.setPadding(MapPadding(left = 40.0, top = 100.0, bottom = 300.0))
            engine.moveCamera(CameraUpdate.To(position))
            eventually {
                val target = engine.screen(berlin)
                near("x of the target with tilt $tilt", 220.0, target.x, 1.5)
                near("y of the target with tilt $tilt", 300.0, target.y, 1.5)
            }
            engine.hasCamera(position)
        }
    }

    /** A sheet that opens or closes must not change where the camera looks. */
    public fun changingThePaddingKeepsTheCameraPosition() {
        val engine = createEngine(400.0, 800.0)
        val position = CameraPosition(berlin, zoom = 14.0, bearing = 30.0, tilt = 20.0)
        engine.moveCamera(CameraUpdate.To(position))
        for ((bottom, y) in listOf(400.0 to 200.0, 200.0 to 300.0, 0.0 to 400.0)) {
            engine.setPadding(MapPadding(bottom = bottom))
            eventually { near("y of the target above $bottom dp", y, engine.screen(berlin).y, 1.5) }
            engine.hasCamera(position)
        }
    }

    public fun fitStaysInsideThePadding() {
        val engine = createEngine(400.0, 800.0)
        engine.setPadding(MapPadding(top = 50.0, right = 100.0, bottom = 350.0))
        engine.moveCamera(CameraUpdate.Fit(LatLngBounds.of(listOf(berlin, munich)), padding = 20.0))
        eventually {
            val north = engine.screen(berlin)
            val south = engine.screen(munich)
            for (point in listOf(north, south)) {
                check(point.x in 19.0..281.0 && point.y in 69.0..431.0) { "$point is outside the padding" }
            }
            near("height of the fitted bounds", 360.0, south.y - north.y, 4.0)
        }
    }

    private fun eventually(check: () -> Unit) {
        val awaitFrame = awaitFrame ?: return check()
        repeat(MAX_FRAMES) {
            if (runCatching(check).isSuccess) return
            awaitFrame()
        }
        check()
    }

    private fun MapEngine.hasCamera(expected: CameraPosition) {
        val actual = cameraPosition
        near("latitude", expected.target.latitude, actual.target.latitude, 1e-4)
        near("longitude", expected.target.longitude, actual.target.longitude, 1e-4)
        near("zoom", expected.zoom, actual.zoom, 0.05)
        near("bearing", expected.bearing, actual.bearing, 0.5)
        near("tilt", expected.tilt, actual.tilt, 0.5)
    }

    private fun MapEngine.screen(position: LatLng) =
        checkNotNull(toScreen(position)) { "$position has no screen point" }

    private fun near(what: String, expected: Double, actual: Double, tolerance: Double) =
        check(abs(expected - actual) <= tolerance) { "$what: expected $expected ± $tolerance but was $actual" }
}

/** Generous, because a slow machine may need many seconds for the first frame of a map. */
private const val MAX_FRAMES = 1200
