package com.dauvalter.mapflare.sample.builder

import com.dauvalter.mapflare.core.LatLng
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RoutePlanTest {
    private val a = LatLng(37.80, -122.45)
    private val b = LatLng(37.80, -122.44)
    private val c = LatLng(37.81, -122.44)
    private val services = FakeServices()

    private fun TestScope.plan() = RoutePlan(backgroundScope, services)

    @Test
    fun legIsStraightUntilTheStreetsAreKnown() = runTest {
        val plan = plan()
        plan.add(a)
        plan.add(b)
        assertEquals(Leg.State.Searching, plan.legs.single().state)
        assertEquals(listOf(a, b), plan.line)

        runCurrent()
        assertEquals(1, services.walks.size)
        services.walks[0].complete(listOf(a, c, b))
        runCurrent()
        assertEquals(Leg.State.OnStreets, plan.legs.single().state)
        assertTrue(c in plan.line)
        assertNotNull(plan.profile)
    }

    @Test
    fun answersMayComeInAnyOrder() = runTest {
        val plan = plan()
        listOf(a, b, c).forEach(plan::add)
        runCurrent()
        services.walks[1].complete(listOf(b, c))
        runCurrent()
        assertEquals(listOf(Leg.State.Searching, Leg.State.OnStreets), plan.legs.map { it.state })
        assertNull(plan.profile)
        services.walks[0].complete(listOf(a, b))
        runCurrent()
        assertTrue(plan.legs.all { it.state == Leg.State.OnStreets })
        assertNotNull(plan.profile)
    }

    @Test
    fun lateAnswerForAnUndoneLegIsIgnored() = runTest {
        val plan = plan()
        listOf(a, b, c).forEach(plan::add)
        runCurrent()
        plan.undo()
        services.walks[1].complete(listOf(b, c))
        services.walks[0].complete(listOf(a, b))
        runCurrent()
        assertEquals(listOf(a, b), plan.waypoints)
        assertEquals(1, plan.legs.size)
    }

    @Test
    fun withoutAnswerTheLegStaysStraight() = runTest {
        val plan = plan()
        plan.add(a)
        plan.add(b)
        runCurrent()
        services.walks[0].completeExceptionally(IllegalStateException("offline"))
        runCurrent()
        assertEquals(Leg.State.Straight, plan.legs.single().state)
        assertEquals(metersBetween(a, b), plan.length, 0.001)
    }

    @Test
    fun routeSurvivesWithoutHeights() = runTest {
        services.hasHeights = false
        val plan = plan()
        plan.add(a)
        plan.add(b)
        runCurrent()
        services.walks[0].complete(listOf(a, b))
        runCurrent()
        assertNull(plan.profile)
        assertEquals(1, plan.legs.size)

        // The next tap asks for the missing ones again.
        services.hasHeights = true
        plan.add(c)
        runCurrent()
        services.walks[1].complete(listOf(b, c))
        runCurrent()
        assertNotNull(plan.profile)
    }

    @Test
    fun heightsAreAskedOncePerLeg() = runTest {
        val plan = plan()
        listOf(a, b, c).forEach(plan::add)
        runCurrent()
        services.walks[0].complete(listOf(a, b))
        services.walks[1].complete(listOf(b, c))
        runCurrent()
        val profile = assertNotNull(plan.profile)
        assertEquals(2, services.heightRequests)
        assertEquals(plan.length, profile.length, 0.001)
        assertEquals(profile.distances.sorted().distinct(), profile.distances)
        plan.undo()
        assertNotNull(plan.profile)
        assertEquals(2, services.heightRequests)
    }

    @Test
    fun closingLeadsBackOnce() = runTest {
        val plan = plan()
        listOf(a, b).forEach(plan::add)
        plan.close()
        assertEquals(2, plan.waypoints.size)
        plan.add(c)
        plan.close()
        plan.close()
        assertEquals(listOf(a, b, c, a), plan.waypoints)
        plan.clear()
        assertTrue(plan.waypoints.isEmpty() && plan.legs.isEmpty())
    }

    @Test
    fun samplesAreEvenlySpaced() {
        val samples = samplesAlong(listOf(a, b, c), 5)
        assertEquals(a, samples.first())
        assertEquals(c, samples.last())
        val steps = samples.zipWithNext(::metersBetween)
        // Around the corner the way is longer than the distance.
        assertTrue(steps.count { it > metersBetween(a, b) * 0.3 } >= 4, "$steps")
        assertEquals(3, samplesAlong(listOf(a, a), 3).size)
    }

    @Test
    fun climbCountsOnlyTheWayUp() {
        val flatEnds = listOf(0.0, 0.0, 0.0, 30.0, 30.0, 30.0, 10.0, 10.0, 10.0)
        assertEquals(30.0, Profile(List(9) { a }, List(9) { it * 100.0 }, flatEnds).climb, 1e-9)
    }

    @Test
    fun distanceMatchesTheGlobe() {
        // One degree of latitude.
        assertEquals(111_195.0, metersBetween(LatLng(0.0, 0.0), LatLng(1.0, 0.0)), 1.0)
    }

    @Test
    fun slopeComesFromTheHeightsAround() {
        val distances = List(11) { it * 100.0 }
        val profile =
            Profile(List(11) { LatLng(0.0, it * 0.001) }, distances, distances.map { maxOf(0.0, it - 500) / 10 })
        assertEquals(0.0, profile.slopeAt(100.0), 1e-9)
        assertEquals(0.1, profile.slopeAt(800.0), 1e-9)
    }

    @Test
    fun longStraightsGetPointsInBetween() {
        val line = listOf(LatLng(0.0, 0.0), LatLng(0.0, 0.01), LatLng(0.0, 0.0101))
        val dense = withPointsEvery(100.0, line)
        assertTrue(dense.containsAll(line))
        assertTrue(dense.zipWithNext(::metersBetween).all { it <= 100 })
    }
}

private class FakeServices : RouteServices {
    val walks = mutableListOf<CompletableDeferred<List<LatLng>>>()
    var hasHeights = true
    var heightRequests = 0

    override suspend fun walk(from: LatLng, to: LatLng): List<LatLng> =
        CompletableDeferred<List<LatLng>>().also { walks += it }.await()

    override suspend fun elevations(points: List<LatLng>): List<Double> {
        check(hasHeights) { "no heights" }
        heightRequests++
        return points.indices.map { it.toDouble() }
    }
}
