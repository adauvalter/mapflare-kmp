package com.dauvalter.mapflare.core

/**
 * For provider authors: how to get one tile of a map from a server that may not have this zoom. Cut the
 * square in [column] and [row] out of the picture at [url], which is [parts] squares wide and high.
 */
public data class TileRequest(val url: String, val parts: Int = 1, val column: Int = 0, val row: Int = 0)

/** Null if there is nothing to show at this place. */
public fun MapObject.Tiles.request(x: Int, y: Int, zoom: Int): TileRequest? {
    if (zoom < minZoom || zoom > MAX_TILE_ZOOM || y !in 0 until (1 shl zoom)) return null
    val missing = (zoom - maxZoom).coerceAtLeast(0)
    // Less than a pixel of the picture would be left.
    if (missing > MAX_MISSING_ZOOMS) return null
    val parts = 1 shl missing
    // The world repeats to both sides.
    val column = x.mod(1 shl zoom)
    val url = url.replace("{z}", "${zoom - missing}").replace("{x}", "${column / parts}").replace("{y}", "${y / parts}")
    return TileRequest(url, parts, column % parts, y % parts)
}

private const val MAX_TILE_ZOOM = 30
private const val MAX_MISSING_ZOOMS = 7
