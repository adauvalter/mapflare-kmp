package com.dauvalter.mapflare.core

import kotlin.math.round

/**
 * A territory, such as the zone of a sharing service.
 *
 * @property outline Its border. The last point connects to the first, which need not be repeated.
 * @property holes Parts inside the border that do not belong to it.
 */
public data class Area(val outline: List<LatLng>, val holes: List<List<LatLng>> = emptyList()) {
    /**
     * Whether [point] lies in the area, by the same borders that a Web Mercator map draws. Borders may
     * cross the antimeridian, but not reach around a pole.
     */
    public operator fun contains(point: LatLng): Boolean =
        outline.surrounds(point) && holes.none { it.surrounds(point) }
}

/** Counts the borders between the point and the far west. */
private fun List<LatLng>.surrounds(point: LatLng): Boolean {
    if (size < 3) return false
    val p = point.toWorld(1.0)
    val ring = ArrayList<ScreenPoint>(size)
    for (corner in this) {
        val next = corner.toWorld(1.0)
        // The short way from the last corner, even if it leads out of the world map.
        val x = ring.lastOrNull()?.let { next.x - round(next.x - it.x) } ?: next.x
        ring += ScreenPoint(x, next.y)
    }
    // A ring that leaves the world map on one side is seen on its other side too.
    return (-1..1).any { world -> isInside(ring, ScreenPoint(p.x + world, p.y)) }
}
