package com.dauvalter.mapflare.core

import kotlin.math.hypot
import kotlin.math.pow

/**
 * Cuts [points] into the visible dashes of a line as it looks at [zoom], for SDKs that cannot draw
 * dashes of a fixed screen length. At most about [maxDashes] come back: a long line seen closely
 * gets longer dashes instead.
 */
public fun cutIntoDashes(
    points: List<LatLng>,
    dash: LineDash,
    zoom: Double,
    maxDashes: Int = 2000,
): List<List<LatLng>> {
    if (points.size < 2) return emptyList()
    val path = points.map { it.toWorld(256 * 2.0.pow(zoom)) }
    val length = (1 until path.size).sumOf { distance(path[it - 1], path[it]) }
    val stretch = maxOf(1.0, length / (maxDashes * (dash.length + dash.gap)))

    val dashes = mutableListOf<List<LatLng>>()
    var current = mutableListOf(points.first())
    var drawing = true
    var left = dash.length * stretch
    for (i in 1 until path.size) {
        val from = path[i - 1]
        val to = path[i]
        val segment = distance(from, to)
        var done = 0.0
        while (segment - done > left) {
            done += left
            val t = done / segment
            val cut = ScreenPoint(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t)
                .toLatLng(256 * 2.0.pow(zoom))
            if (drawing) {
                current += cut
                dashes += current
            } else {
                current = mutableListOf(cut)
            }
            drawing = !drawing
            left = (if (drawing) dash.length else dash.gap) * stretch
        }
        left -= segment - done
        if (drawing) current += points[i]
    }
    if (drawing && current.size > 1) dashes += current
    return dashes
}

private fun distance(a: ScreenPoint, b: ScreenPoint) = hypot(b.x - a.x, b.y - a.y)
