package com.dauvalter.mapflare.core

import kotlin.math.hypot

/** [fraction] of the way along the line as a Web Mercator map shows it, from 0 to 1. */
public data class ColorStop(val fraction: Double, val color: MapColor)

/**
 * For provider authors: the colors of a line by distance, for SDKs that do not take them by point.
 * The fractions grow strictly from 0 to 1. At most about [maxStops] come back, because SDKs draw a
 * gradient with a limited number of steps anyway. Empty if the line has no length or no colors.
 */
public fun MapObject.Polyline.colorStops(maxStops: Int = 256): List<ColorStop> {
    val colors = colors ?: return emptyList()
    val passed = points.map { it.toWorld(1.0) }.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) }
        .runningFold(0.0, Double::plus)
    val length = passed.last()
    if (length == 0.0) return emptyList()
    val stops = points.indices.map { ColorStop(passed[it] / length, colors[it]) }
        .filterSpaced { last, next -> next > last }
    // Only a line with very many points loses some, so that a sharp change stays sharp elsewhere.
    return if (stops.size <= maxStops) stops else stops.filterSpaced { last, next -> next - last >= 1.0 / maxStops }
}

/** Keeps both ends, and of the rest those far enough from the one before. */
private fun List<ColorStop>.filterSpaced(isFarEnough: (Double, Double) -> Boolean): List<ColorStop> {
    val kept = mutableListOf(first().copy(fraction = 0.0))
    for (stop in this) if (isFarEnough(kept.last().fraction, stop.fraction) && stop.fraction < 1) kept += stop
    return kept + last().copy(fraction = 1.0)
}
