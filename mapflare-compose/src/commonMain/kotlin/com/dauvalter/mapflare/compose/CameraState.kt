package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LatLngBounds
import com.dauvalter.mapflare.core.MapEngine
import com.dauvalter.mapflare.core.MapPadding
import com.dauvalter.mapflare.core.ScreenPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reads and moves the camera of one [MapView]. Use it on the main thread. */
@Stable
public class CameraState(initialPosition: CameraPosition) {
    private val engine = MutableStateFlow<MapEngine?>(null)
    private var pending: CameraUpdate? = null
    private val animations = mutableSetOf<Job>()

    public var position: CameraPosition by mutableStateOf(initialPosition)
        private set

    public var isMoving: Boolean by mutableStateOf(false)
        private set

    /** Whether the current or last movement was started by the user's fingers. */
    public var isMovedByGesture: Boolean by mutableStateOf(false)
        private set

    /** A gesture that a programmatic move replaces within one frame still counts. */
    internal var gestureCount: Int by mutableIntStateOf(0)
        private set

    /** Null until the map is laid out. */
    internal var viewportSize: DpSize? by mutableStateOf(null)

    /** Changes whenever points of the map may have moved on the screen. */
    private var projection: Int by mutableIntStateOf(0)

    internal var padding: MapPadding by mutableStateOf(MapPadding.Zero)
        private set

    public fun moveTo(position: CameraPosition): Unit = move(CameraUpdate.To(position))

    public fun moveTo(bounds: LatLngBounds, padding: Dp = 0.dp): Unit =
        move(CameraUpdate.Fit(bounds, padding.value.toDouble()))

    /** Waits for the map to be ready, then returns when the animation ends or is interrupted. */
    public suspend fun animateTo(position: CameraPosition, durationMillis: Int = DEFAULT_DURATION_MILLIS): Unit =
        animate(CameraUpdate.To(position), durationMillis)

    /** Keeps the current zoom, bearing and tilt unless [zoom] is given. */
    public suspend fun animateTo(target: LatLng, zoom: Double? = null, durationMillis: Int = DEFAULT_DURATION_MILLIS) {
        val engine = awaitEngine()
        val current = engine.cameraPosition
        val next = current.copy(target = target, zoom = zoom ?: current.zoom)
        animate(engine, CameraUpdate.To(next), durationMillis)
    }

    public suspend fun animateTo(
        bounds: LatLngBounds,
        padding: Dp = 0.dp,
        durationMillis: Int = DEFAULT_DURATION_MILLIS,
    ): Unit = animate(CameraUpdate.Fit(bounds, padding.value.toDouble()), durationMillis)

    private fun move(update: CameraUpdate) {
        val engine = engine.value
        if (engine != null) {
            engine.moveCamera(update)
        } else {
            pending = update
            if (update is CameraUpdate.To) position = update.position
        }
    }

    /** Moves unless a gesture has come since there were [gestures] of them. */
    internal fun follow(position: CameraPosition, gestures: Int) {
        if (gestureCount == gestures && engine.value?.isGestureActive == true) gestureCount++
        if (gestureCount == gestures) moveTo(position)
    }

    private suspend fun animate(update: CameraUpdate, durationMillis: Int) {
        animate(awaitEngine(), update, durationMillis)
    }

    private suspend fun animate(engine: MapEngine, update: CameraUpdate, durationMillis: Int) = coroutineScope {
        val animation = launch { engine.animateCamera(update, durationMillis) }
        animations += animation
        try {
            animation.join()
        } finally {
            animations -= animation
        }
    }

    /**
     * A picture of the map as it looks now, with markers, lines and areas, for example for a list of
     * routes or to share. Waits for the map to be ready, but not for its tiles: take it once the user has
     * seen what it should show. Null if the SDK cannot take one at the moment.
     *
     * The logo of the SDK is on it, [Callout]s are not. The credits that MapLibre shows behind its button
     * belong next to the picture: most map data may be used only with them.
     */
    public suspend fun snapshot(): ImageBitmap? {
        val snapshot = awaitEngine().snapshot() ?: return null
        // Millions of pixels, too many for one frame.
        return withContext(Dispatchers.Default) { snapshot.toImageBitmap() }
    }

    private suspend fun awaitEngine(): MapEngine = engine.filterNotNull().first()

    /** Only a change reaches the map, because it ends a running animation. */
    internal fun setPadding(padding: MapPadding) {
        if (padding == this.padding) return
        this.padding = padding
        engine.value?.setPadding(padding)
    }

    internal fun attach(engine: MapEngine) {
        check(this.engine.value == null) { "A CameraState can drive only one MapView at a time." }
        // Read first: the padding makes the map report where it is now, which replaces the position.
        val start = pending ?: CameraUpdate.To(position)
        if (padding != MapPadding.Zero) engine.setPadding(padding)
        engine.moveCamera(start)
        pending = null
        this.engine.value = engine
        projection++
    }

    /** A state that changes with the camera. Null while the point cannot be seen. */
    internal fun toScreen(position: LatLng): ScreenPoint? {
        projection
        viewportSize ?: return null
        return engine.value?.toScreen(position)
    }

    /** The place under a point of the map, in dp from its top-left corner. Null while there is no map. */
    internal fun toLatLng(point: ScreenPoint): LatLng? {
        viewportSize ?: return null
        return engine.value?.toLatLng(point)
    }

    internal fun detach() {
        // A map that goes away never reports the end of its animations.
        animations.toList().forEach { it.cancel() }
        engine.value = null
        isMoving = false
    }

    internal fun onMoveStarted(byGesture: Boolean) {
        isMoving = true
        isMovedByGesture = byGesture
        if (byGesture) gestureCount++
    }

    internal fun onMove(position: CameraPosition) {
        this.position = position
        projection++
    }

    internal fun onIdle(position: CameraPosition) {
        this.position = position
        projection++
        isMoving = false
    }

    public companion object {
        public const val DEFAULT_DURATION_MILLIS: Int = 500

        public val Saver: Saver<CameraState, *> = listSaver(
            save = { with(it.position) { listOf(target.latitude, target.longitude, zoom, bearing, tilt) } },
            restore = { CameraState(CameraPosition(LatLng(it[0], it[1]), it[2], it[3], it[4])) },
        )
    }
}

@Composable
public fun rememberCameraState(initialPosition: CameraPosition): CameraState =
    rememberSaveable(saver = CameraState.Saver) { CameraState(initialPosition) }

@Composable
public fun rememberCameraState(target: LatLng, zoom: Double = 12.0): CameraState =
    rememberCameraState(CameraPosition(target, zoom))
