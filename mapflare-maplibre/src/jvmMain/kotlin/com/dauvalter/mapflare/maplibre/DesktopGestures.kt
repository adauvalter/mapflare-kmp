package com.dauvalter.mapflare.maplibre

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.ScreenPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp

/**
 * Drag to move the map, turn the wheel or click twice to zoom, and drag with the right button or with Ctrl to turn
 * and tilt. MapLibre has no gestures for the desktop.
 */
internal fun Modifier.mapGestures(platform: DesktopMapLibrePlatform): Modifier = pointerInput(platform) {
    coroutineScope {
        val mouse = MapMouse(platform, density, viewConfiguration.touchSlop, this)
        awaitPointerEventScope { while (true) mouse.handle(awaitPointerEvent()) }
    }
}

private class MapMouse(
    private val platform: DesktopMapLibrePlatform,
    private val density: Float,
    private val slop: Float,
    private val scope: CoroutineScope,
) {
    private enum class Mode { Waiting, Moving, Turning, Marker }

    private var mode = Mode.Waiting

    /** Where the button went down, until it is clear what it does. */
    private var start: Offset? = null
    private var isTurn = false
    private var longPress: Job? = null
    private var firstTap: Job? = null
    private var firstTapAt = Offset.Zero
    private var last = Offset.Zero

    /** The place that the mouse has picked up and takes along. */
    private var held: LatLng? = null
    private val flick = Flick()
    private var wheelEnd: Job? = null

    fun handle(event: PointerEvent) {
        val change = event.changes.first()
        if (change.isConsumed) return
        when (event.type) {
            PointerEventType.Press -> press(event, change.position)
            PointerEventType.Move -> if (change.pressed) move(change.position, change.uptimeMillis) else return
            PointerEventType.Release -> release(change.position, change.uptimeMillis)
            PointerEventType.Scroll -> scroll(change.position, change.scrollDelta.y)
            else -> return
        }
        change.consume()
    }

    private fun press(event: PointerEvent, at: Offset) {
        if (start != null || mode != Mode.Waiting) return
        start = at
        last = at
        isTurn = isSecondary(event)
        longPress?.cancel()
        if (isTurn) return
        longPress = scope.launch {
            delay(LONG_PRESS_MILLIS)
            start = null
            if (platform.listener?.onLongPress(at.toScreen()) == true) mode = Mode.Marker
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun isSecondary(event: PointerEvent) =
        event.buttons.isSecondaryPressed || event.keyboardModifiers.isCtrlPressed

    private fun move(at: Offset, millis: Long) {
        val from = start
        if (mode == Mode.Waiting && from != null && (at - from).getDistance() > slop) {
            start = null
            longPress?.cancel()
            val settings = platform.gestures
            if (isTurn && (settings.isRotateEnabled || settings.isTiltEnabled)) {
                begin(Mode.Turning)
            } else if (!isTurn && settings.isScrollEnabled) {
                begin(Mode.Moving)
                held = platform.toLatLng(from.toScreen())
                flick.clear()
            }
        }
        when (mode) {
            Mode.Moving -> {
                held?.let { drag(it, at.toScreen()) }
                flick.add(at / density, millis)
            }

            Mode.Turning -> turn((at - last) / density)

            Mode.Marker -> platform.listener?.onDrag(at.toScreen())

            Mode.Waiting -> Unit
        }
        last = at
    }

    private fun begin(new: Mode) {
        mode = new
        platform.startGesture()
    }

    /** Moves the camera so that [place] lies at [point] again. */
    private fun drag(place: LatLng, point: ScreenPoint, position: CameraPosition = platform.cameraPosition) {
        platform.moveByGesture(position)
        val there = platform.toLatLng(point).toWorld()
        val goal = place.toWorld()
        val center = platform.cameraPosition.target.toWorld()
        // The short way, where the antimeridian lies between them.
        val x = (goal.x - there.x + 0.5).mod(1.0) - 0.5
        val target = WorldPoint(center.x + x, center.y + goal.y - there.y).toLatLng()
        platform.moveByGesture(platform.cameraPosition.copy(target = target))
    }

    private fun turn(by: Offset) {
        val settings = platform.gestures
        val position = platform.cameraPosition
        platform.moveByGesture(
            position.copy(
                bearing = if (settings.isRotateEnabled) {
                    (position.bearing + by.x * DEGREES_PER_DP).mod(360.0)
                } else {
                    position.bearing
                },
                tilt = if (settings.isTiltEnabled) {
                    (position.tilt - by.y * DEGREES_PER_DP).coerceIn(0.0, MAX_TILT)
                } else {
                    position.tilt
                },
            ),
        )
    }

    private fun release(at: Offset, millis: Long) {
        longPress?.cancel()
        val wasMode = mode
        mode = Mode.Waiting
        when (wasMode) {
            Mode.Moving -> {
                platform.endGesture()
                flick.speed(millis)?.let { glide(at, it) }
            }

            Mode.Turning -> platform.endGesture()

            Mode.Marker -> platform.listener?.onDragEnd()

            Mode.Waiting -> if (start != null && !isTurn) click(at)
        }
        start = null
    }

    /** Runs out like a thing that was pushed. */
    private fun glide(from: Offset, speed: Offset) {
        val place = platform.toLatLng(from.toScreen())
        val start = from / density
        platform.glide { millis ->
            val way = speed * ((1 - exp(-millis / GLIDE_MILLIS)) * GLIDE_MILLIS).toFloat()
            val at = start + way
            drag(place, ScreenPoint(at.x.toDouble(), at.y.toDouble()))
            millis < GLIDE_MILLIS * 5
        }
    }

    private fun click(at: Offset) {
        val previous = firstTap
        firstTap = null
        if (previous?.isActive == true && (at - firstTapAt).getDistance() < slop * 2) {
            previous.cancel()
            if (platform.gestures.isZoomEnabled) zoomIn(at.toScreen())
            return
        }
        firstTapAt = at
        firstTap = scope.launch {
            // A second click may follow.
            if (platform.gestures.isZoomEnabled) delay(DOUBLE_CLICK_MILLIS)
            platform.listener?.onTap(at.toScreen())
        }
    }

    private fun zoomIn(at: ScreenPoint) {
        val place = platform.toLatLng(at)
        val from = platform.cameraPosition
        platform.glide { millis ->
            val progress = (millis / ZOOM_MILLIS).coerceAtMost(1.0)
            drag(place, at, from.copy(zoom = from.zoom + progress * (2 - progress)))
            progress < 1
        }
    }

    private fun scroll(at: Offset, lines: Float) {
        if (!platform.gestures.isZoomEnabled || lines == 0f) return
        if (wheelEnd?.isActive != true) platform.startGesture()
        wheelEnd?.cancel()
        val point = at.toScreen()
        val position = platform.cameraPosition
        val step = (lines * ZOOM_PER_LINE).coerceIn(-MAX_ZOOM_STEP, MAX_ZOOM_STEP)
        drag(platform.toLatLng(point), point, position.copy(zoom = (position.zoom - step).coerceAtLeast(0.0)))
        wheelEnd = scope.launch {
            delay(WHEEL_END_MILLIS)
            platform.endGesture()
        }
    }

    private fun Offset.toScreen() = ScreenPoint((x / density).toDouble(), (y / density).toDouble())
}

/** How fast the mouse was when it let go, in dp per millisecond. */
private class Flick {
    private val points = ArrayDeque<Pair<Offset, Long>>()

    fun clear() = points.clear()

    fun add(at: Offset, millis: Long) {
        points += at to millis
        while (millis - points.first().second > MEMORY_MILLIS) points.removeFirst()
    }

    /** Null if it stood still before. */
    fun speed(now: Long): Offset? {
        val (from, start) = points.firstOrNull() ?: return null
        val (to, end) = points.last()
        if (now - end > STILL_MILLIS || end - start < 10) return null
        val speed = (to - from) / (end - start).toFloat()
        return speed.takeIf { abs(it.x) + abs(it.y) > MIN_SPEED }
    }

    private companion object {
        const val MEMORY_MILLIS = 80
        const val STILL_MILLIS = 50
        const val MIN_SPEED = 0.15f
    }
}

private const val LONG_PRESS_MILLIS = 500L
private const val DOUBLE_CLICK_MILLIS = 250L
private const val WHEEL_END_MILLIS = 150L
private const val ZOOM_MILLIS = 250.0
private const val GLIDE_MILLIS = 250.0
private const val DEGREES_PER_DP = 0.5f
private const val ZOOM_PER_LINE = 0.25
private const val MAX_ZOOM_STEP = 0.6
