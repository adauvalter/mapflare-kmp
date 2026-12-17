package com.dauvalter.mapflare.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.Route
import com.dauvalter.mapflare.core.distanceTo
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class MovementTest {
    private val south = LatLng(52.500, 13.400)
    private val corner = LatLng(52.501, 13.400)
    private val east = LatLng(52.501, 13.402)
    private val around = Route(listOf(south, corner, east))

    private var position by mutableStateOf(south)
    private var heading by mutableStateOf<Double?>(null)
    private var route by mutableStateOf<Route?>(null)
    private var duration by mutableStateOf<Int?>(null)
    private lateinit var car: Movement

    private fun ComposeUiTest.start() {
        setContent { car = rememberMovement(position, heading, route, duration) }
        waitForIdle()
        mainClock.autoAdvance = false
    }

    private fun ComposeUiTest.pass(millis: Long, check: () -> Unit = {}) {
        var left = millis
        while (left > 0) {
            mainClock.advanceTimeByFrame()
            left -= 16
            check()
        }
    }

    @Test
    fun startsWhereItIsAndGlidesOn() = runComposeUiTest {
        start()
        assertEquals(south, car.position)
        assertNull(car.heading)
        position = corner
        pass(500)
        val done = south.distanceTo(car.position) / south.distanceTo(corner)
        assertTrue(done in 0.1..0.5, "it speeds up gently, was at $done")
        assertEquals(0.0, car.heading)
        pass(900)
        assertEquals(corner, car.position)
        assertNull(car.routeDistance)
    }

    @Test
    fun takesABitLongerThanThePositionsAreApart() = runComposeUiTest {
        start()
        position = LatLng(52.501, 13.400)
        pass(3000)
        position = LatLng(52.502, 13.400)
        pass(3500)
        assertTrue(car.position.latitude < 52.502)
        pass(400)
        assertEquals(position, car.position)
        // Now it stands for a minute. The next move still takes as long.
        pass(60_000)
        position = LatLng(52.503, 13.400)
        pass(3000)
        assertTrue(car.position.latitude < 52.503)
        pass(2000)
        assertEquals(position, car.position)
    }

    @Test
    fun movesEvenlyWhenPositionsDoNot() = runComposeUiTest {
        val way = Route(listOf(south, LatLng(52.530, 13.400)))
        route = way
        start()
        val noise = Random(5)
        val steps = mutableListOf<Double>()
        for (i in 1..40) {
            val place = way.positionAt(i * 42.0)
            position = place.copy(latitude = place.latitude + noise.nextDouble(-7.0, 7.0) / 111_320)
            var last = car.routeDistance!!
            // Some come a few frames late.
            pass(750L + noise.nextInt(0, 4) * 16) {
                steps += car.routeDistance!! - last
                last = car.routeDistance!!
            }
        }
        val onTheWay = steps.drop(150)
        val usual = onTheWay.average()
        assertTrue(onTheWay.min() > usual / 2, "it nearly stopped")
        assertTrue(onTheWay.max() < usual * 1.6, "it raced")
        val change = onTheWay.zipWithNext { a, b -> abs(b - a) }.max()
        assertTrue(change < usual * 0.1, "it jerked by ${change / usual}")
    }

    @Test
    fun givenDurationWins() = runComposeUiTest {
        duration = 200
        start()
        position = corner
        pass(250)
        assertEquals(corner, car.position)
    }

    @Test
    fun goesAroundTheCornersOfItsRoute() = runComposeUiTest {
        route = around
        start()
        assertEquals(0.0, car.routeDistance)
        assertEquals(0.0, car.heading)
        // Next to the route, not on it.
        position = LatLng(52.5011, 13.402)
        var last = 0.0
        pass(1500) {
            assertEquals(0.0, around.nearest(car.position).deviation, 0.01)
            val distance = assertNotNull(car.routeDistance)
            assertTrue(distance >= last)
            last = distance
        }
        assertEquals(east, car.position)
        assertEquals(around.length, car.routeDistance)
        assertEquals(90.0, car.heading!!, 0.01)
    }

    @Test
    fun leavesTheRouteAndComesBack() = runComposeUiTest {
        route = around
        start()
        position = LatLng(52.500, 13.402)
        pass(1400)
        assertEquals(position, car.position)
        assertNull(car.routeDistance)
        assertEquals(90.0, car.heading!!, 0.01)
        position = east
        pass(2000)
        assertEquals(east, car.position)
        assertEquals(around.length, car.routeDistance)
    }

    @Test
    fun staysOnItsWayWhereTheRouteComesBack() = runComposeUiTest {
        val far = LatLng(52.520, 13.400)
        route = Route(listOf(south, far, south))
        start()
        for (i in 1..5) {
            position = LatLng(52.500 + i * 0.001, 13.4001)
            pass(1000)
        }
        pass(1000)
        assertEquals(south.distanceTo(car.position), car.routeDistance!!, 0.1)
    }

    @Test
    fun noiseDoesNotPutItOnTheOppositeLane() = runComposeUiTest {
        // Up one lane, a turn, and back on the other one ten metres to the west.
        val way = Route(
            listOf(south, LatLng(52.505, 13.400), LatLng(52.505, 13.39985), LatLng(52.500, 13.39985)),
        )
        route = way
        start()
        // With this noise it was once led all the way back on the wrong lane.
        val noise = Random(13)
        for (i in 1..25) {
            val place = way.positionAt(i * 42.0)
            position = LatLng(
                place.latitude + noise.nextDouble(-7.0, 7.0) / 111_320,
                place.longitude + noise.nextDouble(-7.0, 7.0) / 67_800,
            )
            pass(3000)
            // It is always a little behind.
            assertEquals(i * 42.0 - 10, car.routeDistance!!, 20.0, "at report $i")
        }
    }

    @Test
    fun noiseDoesNotPushItBack() = runComposeUiTest {
        route = around
        position = LatLng(52.5005, 13.400)
        start()
        val distance = car.routeDistance
        position = LatLng(52.50042, 13.4001)
        pass(1100)
        assertEquals(distance, car.routeDistance)
        position = LatLng(52.5001, 13.400)
        pass(2000)
        assertEquals(position.latitude, car.position.latitude, 1e-6)
    }

    @Test
    fun farPlacesAreTakenAtOnce() = runComposeUiTest {
        start()
        position = LatLng(48.0, 2.0)
        pass(50)
        assertEquals(position, car.position)
    }

    @Test
    fun turnsTheShortWay() = runComposeUiTest {
        heading = 350.0
        start()
        assertEquals(350.0, car.heading)
        heading = 10.0
        pass(1500) { car.heading!!.let { assertTrue(it >= 349.9 || it <= 10.1, "turned through $it") } }
        assertEquals(10.0, car.heading)
        assertEquals(south, car.position)
    }

    @Test
    fun followsAPositionThatAlreadyMovesSmoothly() = runComposeUiTest {
        start()
        repeat(60) { i ->
            position = LatLng(52.500 + (i + 1) * 0.00001, 13.400)
            mainClock.advanceTimeByFrame()
        }
        assertTrue(car.position.latitude > 52.5004, "stuck at ${car.position}")
    }
}
