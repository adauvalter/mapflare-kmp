package com.dauvalter.mapflare.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.core.UserLocation
import com.dauvalter.mapflare.core.distanceTo
import com.dauvalter.mapflare.testing.FakeMapEngine
import com.dauvalter.mapflare.testing.FakeMapProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class UserLocationMarkerTest {
    private val home = LatLng(52.5200, 13.4050)
    private val corner = LatLng(52.5210, 13.4050)
    private val provider = FakeMapProvider()
    private val camera = CameraState(CameraPosition(LatLng(52.50, 13.30), zoom = 10.0))

    private var location by mutableStateOf(UserLocation(home, accuracy = 20.0))
    private var follow by mutableStateOf(UserLocationFollow.Off)
    private var ends = 0

    private fun ComposeUiTest.engine(): FakeMapEngine {
        waitForIdle()
        return checkNotNull(provider.engine)
    }

    private fun ComposeUiTest.show(followZoom: Double? = null) = setContent {
        MapView(provider, camera) {
            UserLocationMarker(location, follow = follow, followZoom = followZoom, onFollowEnd = { ends++ })
        }
    }

    private val FakeMapEngine.dot get() = objects.getValue("user-location") as MapObject.Marker

    @Test
    fun showsADotInACircleOfItsAccuracy() = runComposeUiTest {
        show()
        assertEquals(home, engine().dot.position)
        val circle = engine().objects.getValue("user-location-accuracy") as MapObject.Polygon
        for (point in circle.points) assertEquals(20.0, home.distanceTo(point), 0.01)

        location = UserLocation(home)
        assertEquals(setOf("user-location"), engine().objects.keys)
    }

    @Test
    fun glidesToTheNextLocation() = runComposeUiTest {
        show()
        engine()
        mainClock.autoAdvance = false
        location = UserLocation(corner, accuracy = 20.0)
        mainClock.advanceTimeBy(500)
        val onTheWay = provider.engine!!.dot.position
        assertTrue(onTheWay.latitude > home.latitude && onTheWay.latitude < corner.latitude, "was $onTheWay")
        mainClock.autoAdvance = true
        assertEquals(corner, engine().dot.position)
        assertEquals(1, engine().changes.count { it == "add user-location" })
    }

    @Test
    fun followingMovesTheCameraWithTheUser() = runComposeUiTest {
        show(followZoom = 16.0)
        assertEquals(10.0, engine().cameraPosition.zoom)

        follow = UserLocationFollow.Position
        assertEquals(CameraPosition(home, zoom = 16.0), engine().cameraPosition)
        location = UserLocation(corner, heading = 90.0)
        assertEquals(CameraPosition(corner, zoom = 16.0), engine().cameraPosition)
    }

    @Test
    fun followingTheHeadingTurnsTheMapTheShortWay() = runComposeUiTest {
        location = UserLocation(home, heading = 350.0)
        follow = UserLocationFollow.Heading
        show()
        assertEquals(350.0, engine().cameraPosition.bearing.mod(360.0), 0.001)

        mainClock.autoAdvance = false
        location = UserLocation(home, heading = 10.0)
        repeat(20) {
            mainClock.advanceTimeByFrame()
            val bearing = provider.engine!!.cameraPosition.bearing.mod(360.0)
            assertTrue(bearing >= 349.9 || bearing <= 10.1, "turned through $bearing")
        }
        mainClock.autoAdvance = true
        assertEquals(10.0, engine().cameraPosition.bearing, 0.001)
    }

    @Test
    fun aGestureEndsFollowing() = runComposeUiTest {
        follow = UserLocationFollow.Position
        show()
        val engine = engine()
        val dragged = CameraPosition(LatLng(52.0, 13.0), zoom = 10.0)
        engine.listener!!.onCameraMoveStarted(byGesture = true)
        engine.listener!!.onCameraMove(dragged)
        engine.listener!!.onCameraIdle(dragged)
        waitForIdle()
        assertEquals(1, ends)
        location = UserLocation(corner)
        waitForIdle()
        assertEquals(dragged.target, camera.position.target)

        // Following can start again.
        follow = UserLocationFollow.Off
        waitForIdle()
        follow = UserLocationFollow.Position
        waitForIdle()
        assertEquals(corner, camera.position.target)
        assertEquals(1, ends)
    }

    @Test
    fun followingNeverMovesTheCameraUnderTheFingers() = runComposeUiTest {
        follow = UserLocationFollow.Position
        show()
        val engine = engine()
        engine.isGestureActive = true
        location = UserLocation(corner)
        waitForIdle()
        assertEquals(home, engine.cameraPosition.target)
        assertEquals(1, ends)
    }

    @Test
    fun aGestureEndsTheWayToTheUser() = runComposeUiTest {
        show()
        val engine = engine()
        mainClock.autoAdvance = false
        follow = UserLocationFollow.Position
        mainClock.advanceTimeBy(300)
        val dragged = CameraPosition(LatLng(52.0, 13.0), zoom = 10.0)
        engine.listener!!.onCameraMoveStarted(byGesture = true)
        engine.listener!!.onCameraMove(dragged)
        mainClock.autoAdvance = true
        waitForIdle()
        assertEquals(1, ends)
        assertEquals(dragged.target, camera.position.target)
    }

    @Test
    fun theBeamTurnsWithTheMap() = runComposeUiTest {
        location = UserLocation(home, heading = 90.0)
        show()
        val east: MarkerIcon = engine().dot.icon
        camera.moveTo(camera.position.copy(zoom = 12.0))
        assertEquals(90f, engine().dot.rotation)
        camera.moveTo(camera.position.copy(bearing = 100.0))
        assertEquals(350f, engine().dot.rotation)
        assertSame(east, engine().dot.icon)
    }
}
