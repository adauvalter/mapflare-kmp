package com.dauvalter.mapflare.maplibre

/** MapLibre's world is 512 dp wide at zoom 0, twice as wide as ours. */
internal const val ZOOM_OFFSET = 1.0

/** The SDKs count on past the antimeridian after a map was dragged across it. */
internal fun wrapLongitude(longitude: Double): Double =
    if (longitude in -180.0..180.0) longitude else (longitude + 180).mod(360.0) - 180

/** Of tiles from a server, in dp. */
internal const val TILE_SIZE = 256
