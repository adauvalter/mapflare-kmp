package com.dauvalter.mapflare.core

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Many points, prepared for drawing and for finding the one under a finger. Making it takes a moment for
 * very many points. Compared by identity.
 *
 * @param colors One for every point, or null if all have the color of the [MapObject.Points].
 */
public class PointData(public val points: List<LatLng>, public val colors: List<MapColor>? = null) {
    /** On a world map one unit wide, sorted from the west. */
    private val xs: DoubleArray
    private val ys: DoubleArray

    /** Where each sorted point is in [points]. */
    private val order: IntArray

    init {
        require(colors == null || colors.size == points.size) {
            "there are ${points.size} points but ${colors?.size} colors"
        }
        val world = points.map { it.toWorld(1.0) }
        order = world.indices.sortedBy { world[it].x }.toIntArray()
        xs = DoubleArray(order.size) { world[order[it]].x }
        ys = DoubleArray(order.size) { world[order[it]].y }
    }

    /**
     * The point nearest to [position] that lies within [distance] dp of it at [zoom], or null. Its index in
     * [points].
     */
    public fun nearest(position: LatLng, zoom: Double, distance: Double): Int? {
        val worldSize = TILE_SIZE * 2.0.pow(zoom)
        val p = position.toWorld(1.0)
        val reach = distance / worldSize
        var best: Int? = null
        var bestSquared = reach * reach
        for (world in -1..1) {
            val x = p.x + world
            var i = xs.lowerBound(x - reach)
            while (i < xs.size && xs[i] <= x + reach) {
                val dx = xs[i] - x
                val dy = ys[i] - p.y
                val squared = dx * dx + dy * dy
                if (squared <= bestSquared) {
                    bestSquared = squared
                    best = order[i]
                }
                i++
            }
        }
        return best
    }

    /**
     * For SDKs that cannot draw circles: one Web Mercator tile, [density] times 256 pixels on each side, with
     * a disc for every point. Later points lie over earlier ones. Null if no point touches it.
     *
     * @param radius Of the discs in dp, with the [strokeWidth] inside it.
     * @param shownAt The zoom of the map that the tile is for, if the SDK takes tiles of another zoom.
     * @return Rows from the top, each pixel as 0xAARRGGBB without premultiplied alpha.
     */
    public fun tile(
        x: Int,
        y: Int,
        zoom: Int,
        density: Float,
        color: MapColor,
        radius: Double,
        strokeColor: MapColor,
        strokeWidth: Double,
        shownAt: Double = zoom.toDouble(),
    ): IntArray? {
        val size = (TILE_SIZE * density).roundToInt()
        val count = 1 shl zoom
        val left = x.mod(count).toDouble() / count
        val top = y.toDouble() / count
        val pixel = 1.0 / count / size
        val scale = density * 2.0.pow(zoom - shownAt)
        val outer = radius * scale
        val inner = max(0.0, outer - strokeWidth * scale)
        val reach = (outer + 1) * pixel

        // Premultiplied, so that discs blend over each other.
        val red = FloatArray(size * size)
        val green = FloatArray(size * size)
        val blue = FloatArray(size * size)
        val alpha = FloatArray(size * size)
        // The world repeats to both sides, so a point near the antimeridian may touch the tile twice.
        val drawn = LinkedHashSet<Int>()
        for (world in -1..1) {
            val from = left + world - reach
            val to = left + world + size * pixel + reach
            var i = xs.lowerBound(from)
            while (i < xs.size && xs[i] < to) {
                if (ys[i] >= top - reach && ys[i] <= top + size * pixel + reach) drawn += i
                i++
            }
        }
        if (drawn.isEmpty()) return null
        // In the order of the points, not from the west.
        for (i in drawn.sortedBy { order[it] }) {
            val fill = colors?.get(order[i]) ?: color
            for (world in -1..1) {
                val cx = (xs[i] - left - world) / pixel
                val cy = (ys[i] - top) / pixel
                if (cx < -outer - 1 || cx > size + outer + 1) continue
                val fromColumn = max(0, floor(cx - outer - 1).toInt())
                val toColumn = min(size - 1, ceil(cx + outer + 1).toInt())
                val fromRow = max(0, floor(cy - outer - 1).toInt())
                val toRow = min(size - 1, ceil(cy + outer + 1).toInt())
                for (row in fromRow..toRow) {
                    for (column in fromColumn..toColumn) {
                        val dx = column + 0.5 - cx
                        val dy = row + 0.5 - cy
                        val d = sqrt(dx * dx + dy * dy)
                        // How much of the pixel each part covers, smoothed over one pixel.
                        val disc = (outer - d + 0.5).coerceIn(0.0, 1.0)
                        if (disc == 0.0) continue
                        val inside = if (strokeWidth > 0) (inner - d + 0.5).coerceIn(0.0, 1.0) else disc
                        val at = row * size + column
                        blend(red, green, blue, alpha, at, strokeColor, (disc - inside).toFloat())
                        blend(red, green, blue, alpha, at, fill, inside.toFloat())
                    }
                }
            }
        }
        return IntArray(size * size) { at ->
            val a = alpha[at]
            if (a <= 0f) {
                0
            } else {
                val channel = { value: Float -> (value / a * 255).roundToInt().coerceIn(0, 255) }
                ((a * 255).roundToInt().coerceIn(0, 255) shl 24) or (channel(red[at]) shl 16) or
                    (channel(green[at]) shl 8) or channel(blue[at])
            }
        }
    }

    private fun blend(
        red: FloatArray,
        green: FloatArray,
        blue: FloatArray,
        alpha: FloatArray,
        at: Int,
        color: MapColor,
        coverage: Float,
    ) {
        val a = color.alpha / 255f * coverage
        if (a <= 0f) return
        val keep = 1 - a
        red[at] = color.red / 255f * a + red[at] * keep
        green[at] = color.green / 255f * a + green[at] * keep
        blue[at] = color.blue / 255f * a + blue[at] * keep
        alpha[at] = a + alpha[at] * keep
    }

    private companion object {
        const val TILE_SIZE = 256.0
    }
}

private fun DoubleArray.lowerBound(value: Double): Int {
    var low = 0
    var high = size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (this[middle] < value) low = middle + 1 else high = middle
    }
    return low
}
