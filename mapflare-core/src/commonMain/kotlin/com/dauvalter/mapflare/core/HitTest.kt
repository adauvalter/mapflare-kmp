package com.dauvalter.mapflare.core

import kotlin.math.hypot

/**
 * Finds the topmost clickable line or polygon under [tap], for SDKs that do not report clicks on
 * shapes. [tolerance] in dp widens thin lines. On equal z-index the later shape wins, because it is
 * drawn on top. Markers are ignored: SDKs report those themselves.
 */
public fun hitTestShapes(
    objects: Iterable<MapObject>,
    tap: ScreenPoint,
    tolerance: Double = 12.0,
    toScreen: (LatLng) -> ScreenPoint?,
): MapObject? {
    var best: MapObject? = null
    for (obj in objects) {
        if (!obj.clickable || (best != null && obj.zIndex < best.zIndex)) continue
        val hit = when (obj) {
            is MapObject.Marker, is MapObject.Tiles, is MapObject.HeatMap, is MapObject.Points -> false

            is MapObject.Polyline ->
                isNearPath(obj.points.mapNotNull(toScreen), tap, maxOf(obj.width / 2, tolerance))

            is MapObject.Polygon ->
                isInside(obj.points.mapNotNull(toScreen), tap) &&
                    obj.holes.none { isInside(it.mapNotNull(toScreen), tap) }
        }
        if (hit) best = obj
    }
    return best
}

private fun isNearPath(path: List<ScreenPoint>, tap: ScreenPoint, distance: Double): Boolean =
    (1 until path.size).any { distanceToSegment(tap, path[it - 1], path[it]) <= distance }

private fun distanceToSegment(p: ScreenPoint, a: ScreenPoint, b: ScreenPoint): Double {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val lengthSquared = dx * dx + dy * dy
    val t = if (lengthSquared == 0.0) 0.0 else ((p.x - a.x) * dx + (p.y - a.y) * dy) / lengthSquared
    val clamped = t.coerceIn(0.0, 1.0)
    return hypot(p.x - (a.x + clamped * dx), p.y - (a.y + clamped * dy))
}

/** Ray casting. */
internal fun isInside(ring: List<ScreenPoint>, p: ScreenPoint): Boolean {
    var inside = false
    var j = ring.size - 1
    for (i in ring.indices) {
        val a = ring[i]
        val b = ring[j]
        if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside
        j = i
    }
    return inside
}
