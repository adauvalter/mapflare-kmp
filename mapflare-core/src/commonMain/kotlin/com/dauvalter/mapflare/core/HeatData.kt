package com.dauvalter.mapflare.core

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The points of a heat map, prepared for drawing. Making it takes a moment for many points, so do it on a
 * background thread. Compared by identity.
 *
 * @property radius How far one point spreads, in dp.
 * @param weights One for every point, or null if all count the same. Points that weigh nothing are left out.
 */
public class HeatData(points: List<LatLng>, weights: List<Double>? = null, public val radius: Double = 24.0) {
    /** On a world map one unit wide, sorted from the west. */
    private val xs: DoubleArray
    private val ys: DoubleArray
    private val ws: FloatArray

    /** The density of the hottest place, by zoom. */
    private val peaks: DoubleArray

    /** The points that count, with their weights. */
    public val points: List<Pair<LatLng, Double>>

    init {
        require(weights == null || weights.size == points.size) {
            "a heat map has ${points.size} points but ${weights?.size} weights"
        }
        require(radius > 0) { "the radius must be positive, was $radius" }
        this.points = points.mapIndexed { i, point -> point to (weights?.get(i) ?: 1.0) }.filter { it.second > 0 }
        val sorted = this.points.map { (point, weight) -> point.toWorld(1.0) to weight }.sortedBy { it.first.x }
        xs = DoubleArray(sorted.size) { sorted[it].first.x }
        ys = DoubleArray(sorted.size) { sorted[it].first.y }
        ws = FloatArray(sorted.size) { sorted[it].second.toFloat() }
        peaks = findPeaks()
    }

    /**
     * What to multiply the density with at [zoom], so that the hottest place gets 1. Closer up than one
     * sees all points it stays the same, so that single points are faint.
     */
    public fun intensity(zoom: Double): Double {
        val place = zoom.coerceIn(0.0, MAX_ZOOM.toDouble())
        val below = place.toInt().coerceAtMost(MAX_ZOOM - 1)
        val t = place - below
        return (1 - t) / peaks[below] + t / peaks[below + 1]
    }

    /**
     * For SDKs without heat maps: one Web Mercator tile with 256 pixels on each side. The density of a
     * point falls like in MapLibre's heat maps, to about a hundredth at the radius. Null if it is empty.
     *
     * @param ramp Colors as 0xAARRGGBB, from cold to hot, see [heatRamp].
     * @param shownAt The zoom of the map that the tile is for, if the SDK takes tiles of another zoom.
     * @return Rows from the top, each pixel as 0xAARRGGBB without premultiplied alpha.
     */
    public fun tile(x: Int, y: Int, zoom: Int, ramp: IntArray, shownAt: Double = zoom.toDouble()): IntArray? {
        val size = TILE_SIZE
        val count = 1 shl zoom
        val left = x.mod(count).toDouble() / count
        val top = y.toDouble() / count
        val pixel = 1.0 / count / size
        val radiusInPixels = radius * 2.0.pow(zoom - shownAt)
        val margin = ceil(radiusInPixels * REACH).toInt()
        val side = size + 2 * margin

        // A bell is the product of one along each axis, so the points go into pixels first, which are
        // then blurred along the rows and along the columns. That takes the same time for any number.
        var density = FloatArray(side * side)
        var isEmpty = true
        // The world repeats to both sides.
        for (world in -1..1) {
            val from = left + world - margin * pixel
            val to = from + side * pixel
            var i = xs.lowerBound(from)
            while (i < xs.size && xs[i] < to) {
                val column = floor((xs[i] - from) / pixel).toInt()
                val row = floor((ys[i] - top) / pixel).toInt() + margin
                if (row in 0 until side && column in 0 until side) {
                    density[row * side + column] += ws[i]
                    isEmpty = false
                }
                i++
            }
        }
        if (isEmpty) return null
        val bell = FloatArray(margin + 1) { falloff(it / radiusInPixels).toFloat() }
        density = density.blurRows(side, bell)

        val scale = (intensity(shownAt) * (ramp.size - 1)).toFloat()
        return IntArray(size * size) { at ->
            val column = at % size + margin
            val row = at / size + margin
            var sum = density[row * side + column] * bell[0]
            for (d in 1..margin) {
                sum += (density[(row - d) * side + column] + density[(row + d) * side + column]) * bell[d]
            }
            ramp[(sum * scale).roundToInt().coerceIn(0, ramp.lastIndex)]
        }
    }

    private fun FloatArray.blurRows(side: Int, bell: FloatArray): FloatArray {
        val blurred = FloatArray(size)
        for (row in 0 until side) {
            val start = row * side
            for (column in 0 until side) {
                val value = this[start + column]
                if (value == 0f) continue
                blurred[start + column] += value * bell[0]
                for (d in 1 until bell.size) {
                    if (column - d >= 0) blurred[start + column - d] += value * bell[d]
                    if (column + d < side) blurred[start + column + d] += value * bell[d]
                }
            }
        }
        return blurred
    }

    private fun findPeaks(): DoubleArray {
        if (xs.isEmpty()) return DoubleArray(MAX_ZOOM + 1) { 1.0 }
        val width = maxOf(xs.last() - xs.first(), ys.max() - ys.min(), 1e-9)
        // Here the points fill a phone about four times over.
        val closest = (log2(VIEW_WIDTH / TILE_SIZE / width) + 2).roundToInt().coerceIn(0, MAX_ZOOM)
        val peaks = DoubleArray(MAX_ZOOM + 1)
        for (zoom in 0..closest) peaks[zoom] = peakAt(zoom)
        for (zoom in closest + 1..MAX_ZOOM) peaks[zoom] = peaks[closest]
        return peaks
    }

    /** The density at the heaviest spots, measured on a grid with several cells in the radius. */
    private fun peakAt(zoom: Int): Double {
        val cellsInWorld = TILE_SIZE * (1 shl zoom) / radius * CELLS_IN_RADIUS
        val cells = HashMap<Long, Double>()

        fun key(column: Long, row: Long) = column shl 32 or (row and 0xFFFFFFFF)
        for (i in xs.indices) {
            val key = key((xs[i] * cellsInWorld).toLong(), (ys[i] * cellsInWorld).toLong())
            cells[key] = (cells[key] ?: 0.0) + ws[i]
        }
        val reach = ceil(CELLS_IN_RADIUS * REACH).toInt()
        return cells.entries.sortedByDescending { it.value }.take(CANDIDATES).maxOf { (center, _) ->
            val column = center shr 32
            val row = center.toInt().toLong()
            var sum = 0.0
            for (dy in -reach..reach) {
                for (dx in -reach..reach) {
                    val weight = cells[key(column + dx, row + dy)] ?: continue
                    sum += weight * falloff(dx.toDouble() / CELLS_IN_RADIUS) * falloff(dy.toDouble() / CELLS_IN_RADIUS)
                }
            }
            sum
        }
    }

    private companion object {
        const val TILE_SIZE = 256
        const val MAX_ZOOM = 22
        const val VIEW_WIDTH = 400.0

        /** In radiuses. Beyond it nothing can be seen. */
        const val REACH = 1.3
        const val CELLS_IN_RADIUS = 3
        const val CANDIDATES = 100
    }
}

/** Of one point along one axis, with the distance in radiuses. */
private fun falloff(distance: Double): Double = exp(-4.5 * distance * distance)

private fun DoubleArray.lowerBound(value: Double): Int {
    var low = 0
    var high = size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (this[middle] < value) low = middle + 1 else high = middle
    }
    return low
}

/** 256 steps from the first of [colors] to the last, at even distances, blended like MapLibre does it. */
public fun heatRamp(colors: List<MapColor>): IntArray {
    require(colors.size >= 2) { "a heat map needs at least two colors" }
    return IntArray(256) { step ->
        val place = step / 255.0 * (colors.size - 1)
        val i = place.toInt().coerceAtMost(colors.size - 2)
        blend(colors[i], colors[i + 1], place - i).argb
    }
}

/** With premultiplied alpha, so that the hue of a transparent color does not matter. */
private fun blend(from: MapColor, to: MapColor, t: Double): MapColor {
    val alpha = from.alpha * (1 - t) + to.alpha * t
    if (alpha < 0.5) return MapColor(0)

    fun channel(a: Int, b: Int) = ((a * from.alpha * (1 - t) + b * to.alpha * t) / alpha).roundToInt().coerceIn(0, 255)
    val red = channel(from.red, to.red)
    val green = channel(from.green, to.green)
    val blue = channel(from.blue, to.blue)
    return MapColor((alpha.roundToInt() shl 24) or (red shl 16) or (green shl 8) or blue)
}
