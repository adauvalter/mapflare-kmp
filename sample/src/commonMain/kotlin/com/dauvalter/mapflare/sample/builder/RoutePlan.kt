package com.dauvalter.mapflare.sample.builder

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import com.dauvalter.mapflare.core.LatLng
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The way between two waypoints. A straight line until the router answers.
 *
 * @property heights Of [samples]. Null until known.
 */
internal data class Leg(
    val id: Int,
    val points: List<LatLng>,
    val state: State,
    val samples: List<LatLng> = emptyList(),
    val heights: List<Double>? = null,
) {
    enum class State { Searching, OnStreets, Straight }

    val length: Double = points.zipWithNext(::metersBetween).sum()
}

/** A route in the making. Use it on the main thread. */
internal class RoutePlan(private val scope: CoroutineScope, private val services: RouteServices) {
    private val mutableWaypoints = mutableStateListOf<LatLng>()
    private val mutableLegs = mutableStateListOf<Leg>()
    private val searches = HashMap<Int, Job>()
    private var nextId = 0

    val waypoints: List<LatLng> get() = mutableWaypoints

    val legs: List<Leg> get() = mutableLegs

    val line: List<LatLng> get() = legs.flatMapIndexed { i, leg -> if (i == 0) leg.points else leg.points.drop(1) }

    val length: Double get() = legs.sumOf { it.length }

    /** Null until the heights of every leg are known. */
    val profile: Profile? by derivedStateOf { Profile.of(legs) }

    val canClose: Boolean get() = waypoints.size > 2 && waypoints.first() != waypoints.last()

    fun add(point: LatLng) {
        val from = waypoints.lastOrNull()
        mutableWaypoints += point
        if (from == null) return
        // Another chance for legs whose heights did not come.
        legs.filter { it.heights == null && it.id !in searches }.forEach { leg ->
            search(leg.id) { findHeights(leg.id) }
        }
        mutableLegs += Leg(nextId++, listOf(from, point), Leg.State.Searching)
        findWays()
    }

    /** Moves a waypoint. Its legs are straight lines until [findWays]. */
    fun move(index: Int, point: LatLng) {
        val old = waypoints[index]
        // The end of a closed loop moves with its start.
        for (i in waypoints.indices) if (waypoints[i] == old) mutableWaypoints[i] = point
        for (i in legs.indices) {
            val ends = listOf(waypoints[i], waypoints[i + 1])
            if (legs[i].points.first() == ends[0] && legs[i].points.last() == ends[1]) continue
            searches.remove(legs[i].id)?.cancel()
            mutableLegs[i] = Leg(legs[i].id, ends, Leg.State.Searching)
        }
    }

    fun findWays() {
        for (leg in legs.filter { it.state == Leg.State.Searching && it.id !in searches }) {
            search(leg.id) {
                findWay(leg)
                findHeights(leg.id)
            }
        }
    }

    /** Leads back to the start. */
    fun close() {
        if (canClose) add(waypoints.first())
    }

    fun undo() {
        if (waypoints.isEmpty()) return
        mutableWaypoints.removeAt(mutableWaypoints.lastIndex)
        mutableLegs.removeLastOrNull()?.let { searches.remove(it.id)?.cancel() }
    }

    fun clear() {
        while (waypoints.isNotEmpty()) undo()
    }

    private fun search(id: Int, action: suspend () -> Unit) {
        searches[id] = scope.launch {
            action()
            searches -= id
        }
    }

    private suspend fun findWay(leg: Leg) {
        val way = orNull { services.walk(leg.points.first(), leg.points.last()) }
        val points = if (way == null) leg.points else listOf(leg.points.first()) + way + leg.points.last()
        val count = (points.zipWithNext(::metersBetween).sum() / SAMPLE_EVERY_METERS).toInt().coerceIn(2, MAX_SAMPLES)
        change(leg.id) {
            it.copy(
                points = points,
                state = if (way == null) Leg.State.Straight else Leg.State.OnStreets,
                samples = samplesAlong(points, count),
            )
        }
    }

    /** A route without heights is still a route. */
    private suspend fun findHeights(id: Int) {
        val leg = legs.first { it.id == id }
        val heights = orNull { services.elevations(leg.samples) } ?: return
        change(id) { it.copy(heights = heights) }
    }

    private fun change(id: Int, change: (Leg) -> Leg) {
        val index = legs.indexOfFirst { it.id == id }
        if (index >= 0) mutableLegs[index] = change(legs[index])
    }

    private suspend fun <T> orNull(request: suspend () -> T): T? = try {
        request()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val SAMPLE_EVERY_METERS = 60
        const val MAX_SAMPLES = 50
    }
}

/** @property distances Metres from the start to every point. */
internal class Profile(val points: List<LatLng>, val distances: List<Double>, heights: List<Double>) {
    /** Averaged with the neighbours, because the raw heights jump by a metre or two. */
    val heights: List<Double> = heights.indices.map { i ->
        heights.subList((i - 1).coerceAtLeast(0), (i + 2).coerceAtMost(heights.size)).average()
    }

    val length: Double get() = distances.last()

    /** Metres climbed in total. */
    val climb: Double = this.heights.zipWithNext { a, b -> (b - a).coerceAtLeast(0.0) }.sum()

    /** Metres up per metre, around a place [distance] metres from the start. */
    fun slopeAt(distance: Double): Double {
        val next = distances.indexOfFirst { it >= distance }.let { if (it < 0) distances.lastIndex else it }
        val from = (next - 2).coerceAtLeast(0)
        val to = (next + 1).coerceAtMost(distances.lastIndex)
        val way = distances[to] - distances[from]
        return if (way == 0.0) 0.0 else (heights[to] - heights[from]) / way
    }

    /** The index of the point closest to [fraction] of the way. */
    fun indexAt(fraction: Float): Int = distances.indices.minBy { abs(distances[it] - fraction * length) }

    companion object {
        fun of(legs: List<Leg>): Profile? {
            if (legs.isEmpty() || legs.any { it.heights == null }) return null
            val points = mutableListOf<LatLng>()
            val distances = mutableListOf<Double>()
            val heights = mutableListOf<Double>()
            var start = 0.0
            for (leg in legs) {
                // The samples of a leg begin where those of the last one end.
                for (i in (if (points.isEmpty()) 0 else 1)..leg.samples.lastIndex) {
                    points += leg.samples[i]
                    distances += start + leg.length * i / leg.samples.lastIndex
                    heights += leg.heights.orEmpty()[i]
                }
                start += leg.length
            }
            return Profile(points, distances, heights)
        }
    }
}

/** [line] with points in between wherever it has none for [meters], so that its color can change there. */
internal fun withPointsEvery(meters: Double, line: List<LatLng>): List<LatLng> = line.zipWithNext { from, to ->
    val count = (metersBetween(from, to) / meters).toInt() + 1
    List(count) { i ->
        val t = i.toDouble() / count
        LatLng(
            from.latitude + (to.latitude - from.latitude) * t,
            from.longitude + (to.longitude - from.longitude) * t,
        )
    }
}.flatten() + line.takeLast(1)

/** [count] points at even distances along [line], both ends included. */
internal fun samplesAlong(line: List<LatLng>, count: Int): List<LatLng> {
    val passed = line.zipWithNext(::metersBetween).runningFold(0.0, Double::plus)
    var segment = 0
    return List(count) { i ->
        val distance = passed.last() * i / (count - 1)
        while (segment < line.size - 2 && passed[segment + 1] < distance) segment++
        val length = passed[segment + 1] - passed[segment]
        val t = if (length == 0.0) 0.0 else ((distance - passed[segment]) / length).coerceIn(0.0, 1.0)
        val from = line[segment]
        val to = line[segment + 1]
        LatLng(
            from.latitude + (to.latitude - from.latitude) * t,
            from.longitude + (to.longitude - from.longitude) * t,
        )
    }
}

/** Haversine. */
internal fun metersBetween(a: LatLng, b: LatLng): Double {
    fun radians(degrees: Double) = degrees * PI / 180

    val latitudes = sin(radians(b.latitude - a.latitude) / 2).pow(2)
    val longitudes = sin(radians(b.longitude - a.longitude) / 2).pow(2)
    val h = latitudes + cos(radians(a.latitude)) * cos(radians(b.latitude)) * longitudes
    return 2 * 6_371_000 * asin(sqrt(h))
}
