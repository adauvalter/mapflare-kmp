package com.dauvalter.mapflare.maplibre

import com.dauvalter.mapflare.core.CameraLimits
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapPadding
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tan

/** A place on the world map, which is 1 wide and 1 high. [x] may count on past the antimeridian. */
internal data class WorldPoint(val x: Double, val y: Double)

internal fun LatLng.toWorld(): WorldPoint {
    val radians = latitude.coerceIn(-MAX_LATITUDE, MAX_LATITUDE) * PI / 180
    return WorldPoint((longitude + 180) / 360, 0.5 - ln(tan(PI / 4 + radians / 2)) / (2 * PI))
}

internal fun WorldPoint.toLatLng() = LatLng(
    latitude = (2 * atan(exp((0.5 - y) * 2 * PI)) - PI / 2) * 180 / PI,
    longitude = wrapLongitude(x * 360 - 180),
)

/**
 * Keeps the camera where a map [width] x [height] dp large shows something: within the limits of the app
 * and, looking straight down, not beyond the poles.
 */
internal fun CameraPosition.within(limits: CameraLimits, width: Double, height: Double): CameraPosition {
    val smallest = log2(maxOf(height, width / MAX_WORLDS) / WORLD_SIZE).coerceAtLeast(0.0)
    val limited = limits.coerce(copy(zoom = zoom.coerceIn(smallest, MAX_ZOOM), tilt = tilt.coerceIn(0.0, MAX_TILT)))
    val half = height / 2 / (WORLD_SIZE * 2.0.pow(limited.zoom))
    val world = limited.target.toWorld()
    val y = if (half >= 0.5) 0.5 else world.y.coerceIn(half, 1 - half)
    return if (y == world.y) limited else limited.copy(target = world.copy(y = y).toLatLng())
}

/** The camera target is in the middle of what is not covered, so that the padding only makes the map smaller. */
internal fun CameraUpdate.Fit.positionIn(width: Double, height: Double, edges: MapPadding): CameraPosition {
    val north = bounds.northeast.toWorld()
    val south = bounds.southwest.toWorld()
    val east = north.x + if (bounds.crossesAntimeridian) 1.0 else 0.0
    val freeWidth = (width - edges.left - edges.right - 2 * padding).coerceAtLeast(1.0)
    val freeHeight = (height - edges.top - edges.bottom - 2 * padding).coerceAtLeast(1.0)
    val scale = min(freeWidth / (east - south.x), freeHeight / (south.y - north.y))
    val zoom = if (scale.isFinite()) log2(scale / WORLD_SIZE).coerceIn(0.0, MAX_ZOOM) else MAX_ZOOM
    return CameraPosition(WorldPoint((south.x + east) / 2, (south.y + north.y) / 2).toLatLng(), zoom)
}

/** On the way to [other], the short way around the world and around the compass. */
internal fun CameraPosition.towards(other: CameraPosition, progress: Double): CameraPosition {
    if (progress >= 1) return other
    val from = target.toWorld()
    val to = other.target.toWorld()
    val x = from.x + ((to.x - from.x + 0.5).mod(1.0) - 0.5) * progress
    return CameraPosition(
        target = WorldPoint(x, from.y + (to.y - from.y) * progress).toLatLng(),
        zoom = zoom + (other.zoom - zoom) * progress,
        bearing = (bearing + ((other.bearing - bearing + 180).mod(360.0) - 180) * progress).mod(360.0),
        tilt = tilt + (other.tilt - tilt) * progress,
    )
}

private const val MAX_LATITUDE = 85.051129
private const val WORLD_SIZE = 256.0

/** How many worlds may lie side by side on a wide window. */
private const val MAX_WORLDS = 3.0
internal const val MAX_ZOOM = 23.0
internal const val MAX_TILT = 60.0
