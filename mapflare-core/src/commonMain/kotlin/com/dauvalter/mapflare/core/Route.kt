package com.dauvalter.mapflare.core

import kotlin.math.round

/**
 * A way along a line, measured in metres from its start: where one is after a kilometre, how far it
 * still is, and which place on the way is closest to a location.
 *
 * ```
 * val route = Route(points)
 * val here = route.nearest(location.position)
 * val left = route.length - here.distance
 * val isLost = here.deviation > 50
 * ```
 *
 * Places between two points lie on the straight line that a map draws, so give points that are up to a few
 * kilometres apart: on longer lines the distances get less exact. Create a route once and keep it, because it
 * measures all of its points.
 */
public data class Route(val points: List<LatLng>) {
    init {
        require(points.isNotEmpty()) { "a route needs at least one point" }
    }

    /** Without repeated points, so that every part between two of them has a length and a direction. */
    private val corners = points.filterIndexed { i, point -> i == 0 || point != points[i - 1] }

    /** The distance from the start at every corner. */
    private val passed = DoubleArray(corners.size).also {
        for (i in 1..corners.lastIndex) it[i] = it[i - 1] + corners[i - 1].distanceTo(corners[i])
    }

    /** In metres. */
    public val length: Double get() = passed.last()

    /** The place after [distance] metres. Before the start it is the start, after the end the end. */
    public fun positionAt(distance: Double): LatLng {
        if (corners.size == 1) return corners.first()
        val i = partAt(distance)
        return corners[i].towards(corners[i + 1], (distance - passed[i]) / (passed[i + 1] - passed[i]))
    }

    /** The direction of the way after [distance] metres, in degrees clockwise from north. */
    public fun bearingAt(distance: Double): Double {
        if (corners.size == 1) return 0.0
        val i = partAt(distance)
        return corners[i].bearingTo(corners[i + 1])
    }

    /** The line between two distances, for example what is done or what is left. It has at least two points. */
    public fun part(from: Double = 0.0, to: Double = length): List<LatLng> {
        require(from <= to) { "the part must not end before it starts, was $from..$to" }
        return buildList {
            add(positionAt(from))
            var i = firstAfter(from)
            while (i < corners.size && passed[i] < to) add(corners[i++])
            add(positionAt(to))
        }
    }

    /**
     * The place on the way that is closest to [point]. If several are equally close, it is the first one.
     *
     * Where a way crosses itself or leads back along the same street, [from] and [to] limit the search
     * to the part where the place must be, such as the next kilometre.
     */
    public fun nearest(point: LatLng, from: Double = 0.0, to: Double = length): RoutePlace {
        require(from <= to) { "the part must not end before it starts, was $from..$to" }
        val start = from.coerceIn(0.0, length)
        val end = to.coerceIn(0.0, length)
        var best = positionAt(start).let { RoutePlace(it, start, it.distanceTo(point)) }
        if (corners.size == 1) return best
        for (i in partAt(start)..partAt(end)) {
            val size = passed[i + 1] - passed[i]
            val fraction = point.fractionBetween(corners[i], corners[i + 1])
            val distance = (passed[i] + size * fraction).coerceIn(start, end)
            val place = corners[i].towards(corners[i + 1], (distance - passed[i]) / size)
            val deviation = place.distanceTo(point)
            if (deviation < best.deviation) best = RoutePlace(place, distance, deviation)
        }
        return best
    }

    /** The index of the corner before [distance], never the last one. */
    private fun partAt(distance: Double) = (firstAfter(distance) - 1).coerceIn(0, corners.size - 2)

    private fun firstAfter(distance: Double): Int {
        var low = 0
        var high = passed.size
        while (low < high) {
            val middle = (low + high) / 2
            if (passed[middle] <= distance) low = middle + 1 else high = middle
        }
        return low
    }

    override fun toString(): String = "Route(${points.size} points, $length m)"
}

/**
 * A place on a [Route].
 *
 * @property distance In metres from the start along the way.
 * @property deviation In metres from the point that was asked for. If it is large, that point is off the route.
 */
public data class RoutePlace(val position: LatLng, val distance: Double, val deviation: Double)

/** On the straight line of a Web Mercator map, the short way around the world. */
private fun LatLng.towards(other: LatLng, fraction: Double): LatLng {
    if (fraction <= 0) return this
    if (fraction >= 1) return other
    val from = toWorld(1.0)
    val to = other.toWorld(1.0)
    val x = from.x + shortWay(to.x - from.x) * fraction
    return ScreenPoint(x.mod(1.0), from.y + (to.y - from.y) * fraction).toLatLng(1.0)
}

/** How far on the line from [a] to [b] this point comes closest, from 0 to 1. */
private fun LatLng.fractionBetween(a: LatLng, b: LatLng): Double {
    val p = toWorld(1.0)
    val from = a.toWorld(1.0)
    val to = b.toWorld(1.0)
    val x = shortWay(to.x - from.x)
    val y = to.y - from.y
    val size = x * x + y * y
    if (size == 0.0) return 0.0
    // The copy of the point on the same side of the world as the middle of the line.
    val px = shortWay(p.x - from.x - x / 2) + x / 2
    return ((px * x + (p.y - from.y) * y) / size).coerceIn(0.0, 1.0)
}

private fun shortWay(x: Double) = x - round(x)
