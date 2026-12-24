package com.dauvalter.mapflare.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.Area
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.ScreenPoint
import com.dauvalter.mapflare.core.union
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Lets the user draw a zone with a finger, the mouse or a pen. While it is shown, touches draw instead of
 * moving the map, so show it only in a mode for drawing, for example after a button.
 *
 * ```
 * var isDrawing by remember { mutableStateOf(false) }
 * var zones by remember { mutableStateOf(emptyList<Area>()) }
 * MapView(provider, camera) {
 *     zones.forEachIndexed { i, zone -> Polygon("zone-$i", zone.outline, holes = zone.holes) }
 *     if (isDrawing) ZoneDrawing(onDrawn = { zones = (zones + it).union() })
 * }
 * ```
 *
 * The line closes by itself when the finger lifts. It is smoothed, and a line that crosses itself gives
 * the parts it encloses, so [onDrawn] gets one area for a loop and several for a figure eight. A line that
 * encloses almost nothing gives nothing.
 */
@Composable
public fun MapScope.ZoneDrawing(onDrawn: (List<Area>) -> Unit, color: Color = Color(0xFF1A73E8), width: Dp = 3.dp) {
    val currentOnDrawn by rememberUpdatedState(onDrawn)
    val points = remember { mutableStateListOf<Offset>() }
    val camera = camera
    Canvas(
        Modifier.then(OverMap).pointerInput(camera) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                points.clear()
                points += down.position
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    if (!change.pressed) break
                    if ((change.position - points.last()).getDistance() >= 2.dp.toPx()) points += change.position
                }
                val drawn = points.map { ScreenPoint(it.x.toDp().value.toDouble(), it.y.toDp().value.toDouble()) }
                points.clear()
                val areas = zoneFrom(drawn) { camera.toLatLng(it) }
                if (areas.isNotEmpty()) currentOnDrawn(areas)
            }
        },
    ) {
        if (points.size < 2) return@Canvas
        val line = Path().apply {
            moveTo(points[0].x, points[0].y)
            for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
        }
        drawPath(line, color.copy(alpha = color.alpha * 0.15f))
        drawPath(line, color, style = Stroke(width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        // Where the line will close.
        drawLine(
            color.copy(alpha = color.alpha * 0.6f),
            points.last(),
            points.first(),
            strokeWidth = width.toPx() * 0.6f,
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.dp.toPx())),
        )
    }
}

/** How far, in dp, the smoothed line may stray from the drawn one. */
private const val TOLERANCE = 2.0

/** Less than this many square dp is no zone, but a tap or a scribble. */
private const val SMALLEST = 400.0

/** The zones that a line drawn on the screen encloses, in dp. */
internal fun zoneFrom(drawn: List<ScreenPoint>, toLatLng: (ScreenPoint) -> LatLng?): List<Area> {
    val outline = simplify(drawn, TOLERANCE)
    if (outline.size < 3) return emptyList()
    val screenBox =
        (outline.maxOf { it.x } - outline.minOf { it.x }) * (outline.maxOf { it.y } - outline.minOf { it.y })
    if (screenBox < SMALLEST) return emptyList()
    val places = outline.map { toLatLng(it) ?: return emptyList() }
    // How many square dp a square degree is here, to leave out the tiny parts where the line crossed itself.
    val placeBox = (places.maxOf { it.latitude } - places.minOf { it.latitude }) *
        (places.maxOf { it.longitude } - places.minOf { it.longitude })
    if (placeBox == 0.0) return emptyList()
    // Turns crossings into the parts that they enclose.
    return listOf(Area(places)).union().filter { abs(it.outline.degreeArea()) * screenBox / placeBox >= SMALLEST }
}

private fun List<LatLng>.degreeArea(): Double {
    var sum = 0.0
    for (i in indices) {
        val a = this[i]
        val b = this[(i + 1) % size]
        sum += a.longitude * b.latitude - b.longitude * a.latitude
    }
    return sum / 2
}

/** Douglas-Peucker: keeps the points that the line needs to stay within [tolerance]. */
internal fun simplify(points: List<ScreenPoint>, tolerance: Double): List<ScreenPoint> {
    if (points.size < 3) return points
    val keep = BooleanArray(points.size)
    keep[0] = true
    keep[points.lastIndex] = true
    val stack = ArrayDeque<IntRange>()
    stack += 0..points.lastIndex
    while (stack.isNotEmpty()) {
        val range = stack.removeLast()
        val a = points[range.first]
        val b = points[range.last]
        var farthest = -1
        var distance = tolerance
        for (i in range.first + 1 until range.last) {
            val d = distanceToSegment(points[i], a, b)
            if (d > distance) {
                distance = d
                farthest = i
            }
        }
        if (farthest >= 0) {
            keep[farthest] = true
            stack += range.first..farthest
            stack += farthest..range.last
        }
    }
    return points.filterIndexed { i, _ -> keep[i] }
}

private fun distanceToSegment(p: ScreenPoint, a: ScreenPoint, b: ScreenPoint): Double {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val lengthSquared = dx * dx + dy * dy
    if (lengthSquared == 0.0) return hypot(p.x - a.x, p.y - a.y)
    val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lengthSquared).coerceIn(0.0, 1.0)
    return hypot(p.x - a.x - t * dx, p.y - a.y - t * dy)
}
