package com.dauvalter.mapflare.core

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.tan

/** Beyond this latitude Web Mercator maps show nothing. */
private const val MAX_LATITUDE = 85.051129

/** The position on a square world map [worldSize] wide, from its top-left corner. */
internal fun LatLng.toWorld(worldSize: Double): ScreenPoint {
    val radians = latitude.coerceIn(-MAX_LATITUDE, MAX_LATITUDE) * PI / 180
    return ScreenPoint(
        x = (longitude + 180) / 360 * worldSize,
        y = (0.5 - ln(tan(PI / 4 + radians / 2)) / (2 * PI)) * worldSize,
    )
}

internal fun ScreenPoint.toLatLng(worldSize: Double) = LatLng(
    latitude = (2 * atan(exp((0.5 - y / worldSize) * 2 * PI)) - PI / 2) * 180 / PI,
    longitude = (x / worldSize * 360 - 180).coerceIn(-180.0, 180.0),
)
