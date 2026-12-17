package com.dauvalter.mapflare.core

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val EARTH_RADIUS = 6_371_008.8
private const val RADIANS = PI / 180

/** The shortest way over the ground in metres. The earth counts as a sphere, which is at most 0.6% off. */
public fun LatLng.distanceTo(other: LatLng): Double {
    val latitudes = sin((other.latitude - latitude) * RADIANS / 2).pow(2)
    val longitudes = sin((other.longitude - longitude) * RADIANS / 2).pow(2)
    val a = latitudes + cos(latitude * RADIANS) * cos(other.latitude * RADIANS) * longitudes
    return 2 * EARTH_RADIUS * asin(sqrt(a.coerceIn(0.0, 1.0)))
}

/** The direction in which the shortest way to [other] starts, in degrees clockwise from north, 0 until 360. */
public fun LatLng.bearingTo(other: LatLng): Double {
    val from = latitude * RADIANS
    val to = other.latitude * RADIANS
    val turn = (other.longitude - longitude) * RADIANS
    val east = sin(turn) * cos(to)
    val north = cos(from) * sin(to) - sin(from) * cos(to) * cos(turn)
    return (atan2(east, north) / RADIANS).mod(360.0)
}

/** The points of a circle on the ground with [radius] in metres, for a polygon. */
public fun LatLng.circle(radius: Double, pointCount: Int = 64): List<LatLng> {
    require(radius.isFinite() && radius >= 0) { "radius must not be negative, was $radius" }
    require(pointCount >= 3) { "a circle needs at least 3 points, was $pointCount" }
    val angle = radius / EARTH_RADIUS
    val start = latitude * RADIANS
    return List(pointCount) { index ->
        val bearing = 2 * PI * index / pointCount
        val sine = (sin(start) * cos(angle) + cos(start) * sin(angle) * cos(bearing)).coerceIn(-1.0, 1.0)
        val turn = atan2(sin(bearing) * sin(angle) * cos(start), cos(angle) - sin(start) * sine)
        val east = longitude + turn / RADIANS
        LatLng(
            latitude = (asin(sine) / RADIANS).coerceIn(-90.0, 90.0),
            longitude = if (east > 180) {
                east - 360
            } else if (east < -180) {
                east + 360
            } else {
                east
            },
        )
    }
}
