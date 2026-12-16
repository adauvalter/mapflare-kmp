package com.dauvalter.mapflare.sample.builder

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dauvalter.mapflare.core.LatLng
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The way between two waypoints. A straight line until the router answers. */
internal data class Leg(val id: Int, val points: List<LatLng>, val state: State) {
    enum class State { Searching, OnStreets, Straight }

    val length: Double = points.zipWithNext(::metersBetween).sum()
}

/** A route in the making. Use it on the main thread. */
internal class RoutePlan(private val scope: CoroutineScope, private val services: RouteServices) {
    private val mutableWaypoints = mutableStateListOf<LatLng>()
    private val mutableLegs = mutableStateListOf<Leg>()
    private val searches = HashMap<Int, Job>()
    private var elevationSearch: Job? = null
    private var nextId = 0

    val waypoints: List<LatLng> get() = mutableWaypoints

    val legs: List<Leg> get() = mutableLegs

    val line: List<LatLng> get() = legs.flatMapIndexed { i, leg -> if (i == 0) leg.points else leg.points.drop(1) }

    val length: Double get() = legs.sumOf { it.length }

    /** Null while there is nothing to show or the answer is on its way. */
    var profile: Profile? by mutableStateOf(null)
        private set

    val canClose: Boolean get() = waypoints.size > 2 && waypoints.first() != waypoints.last()

    fun add(point: LatLng) {
        val from = waypoints.lastOrNull()
        mutableWaypoints += point
        if (from != null) connect(from, point)
    }

    /** Leads back to the start. */
    fun close() {
        if (canClose) add(waypoints.first())
    }

    fun undo() {
        if (waypoints.isEmpty()) return
        mutableWaypoints.removeAt(mutableWaypoints.lastIndex)
        mutableLegs.removeLastOrNull()?.let { searches.remove(it.id)?.cancel() }
        refreshProfile()
    }

    fun clear() {
        while (waypoints.isNotEmpty()) undo()
    }

    private fun connect(from: LatLng, to: LatLng) {
        val id = nextId++
        mutableLegs += Leg(id, listOf(from, to), Leg.State.Searching)
        profile = null
        searches[id] = scope.launch {
            val found = try {
                val way = services.walk(from, to)
                Leg(id, listOf(from) + way + to, Leg.State.OnStreets)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Leg(id, listOf(from, to), Leg.State.Straight)
            }
            searches -= id
            mutableLegs[mutableLegs.indexOfFirst { it.id == id }] = found
            refreshProfile()
        }
    }

    private fun refreshProfile() {
        elevationSearch?.cancel()
        profile = null
        if (legs.isEmpty() || legs.any { it.state == Leg.State.Searching }) return
        val line = line
        elevationSearch = scope.launch {
            val samples = samplesAlong(line, PROFILE_SAMPLES)
            profile = try {
                Profile(samples, services.elevations(samples), line.zipWithNext(::metersBetween).sum())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A route without heights is still a route.
                null
            }
        }
    }

    private companion object {
        /** As many as the elevation server takes at once. */
        const val PROFILE_SAMPLES = 100
    }
}

/** Heights at even distances along a route of [length] metres. */
internal class Profile(val points: List<LatLng>, heights: List<Double>, val length: Double) {
    /** Averaged with the neighbours, because the raw heights jump by a metre or two. */
    val heights: List<Double> = heights.indices.map { i ->
        heights.subList((i - 1).coerceAtLeast(0), (i + 2).coerceAtMost(heights.size)).average()
    }

    /** Metres climbed in total. */
    val climb: Double = this.heights.zipWithNext { a, b -> (b - a).coerceAtLeast(0.0) }.sum()
}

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
