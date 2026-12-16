package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MarkerAnchor
import com.dauvalter.mapflare.core.UserLocation
import com.dauvalter.mapflare.core.circle
import com.dauvalter.mapflare.core.distanceTo
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What the camera does while the user moves. */
public enum class UserLocationFollow {
    /** The camera stays where it is. */
    Off,

    /** The user stays in the middle of the map. */
    Position,

    /** The user stays in the middle and the map turns so that they face up. */
    Heading,
}

/**
 * The user as a dot with a circle of its accuracy and a beam where they face. It looks the same on
 * every SDK and glides from one location to the next.
 *
 * The location can come from anywhere, such as `rememberUserLocation()` of `mapflare-location`:
 *
 * ```
 * val location by rememberUserLocation()
 * var follow by remember { mutableStateOf(UserLocationFollow.Position) }
 * MapView(provider, camera) {
 *     location?.let { UserLocationMarker(it, follow = follow, onFollowEnd = { follow = UserLocationFollow.Off }) }
 * }
 * ```
 *
 * @param follow Moves the camera to the user and keeps it there. Do not move the camera yourself meanwhile.
 * @param followZoom The zoom to take when following starts. Null keeps the current one.
 * @param onFollowEnd Called when the user moves the map by hand. The camera is already free then;
 * set [follow] to [UserLocationFollow.Off], so that it can be turned on again.
 */
@Composable
public fun MapScope.UserLocationMarker(
    location: UserLocation,
    id: String = "user-location",
    color: Color = Color(0xFF1A73E8),
    zIndex: Float = 1000f,
    follow: UserLocationFollow = UserLocationFollow.Off,
    followZoom: Double? = null,
    onFollowEnd: () -> Unit = {},
    onClick: (() -> Unit)? = null,
) {
    val shown = remember { ShownLocation(location) }
    LaunchedEffect(location.position, location.accuracy) { shown.glideTo(location.position, location.accuracy) }
    LaunchedEffect(location.heading) { shown.turnTo(location.heading) }
    FollowUser(shown, follow, followZoom, onFollowEnd)

    val accuracy = shown.accuracy
    if (accuracy != null && accuracy > 0) {
        Polygon(
            id = "$id-accuracy",
            points = remember(shown.position, accuracy) { shown.position.circle(accuracy) },
            fillColor = color.copy(alpha = color.alpha * 0.15f),
            strokeColor = color.copy(alpha = color.alpha * 0.3f),
            strokeWidth = 1.dp,
            zIndex = zIndex,
        )
    }
    // In steps, because every angle is a picture of its own.
    val beam by remember(camera) {
        derivedStateOf {
            shown.heading?.let { (((it - camera.position.bearing) / BEAM_STEP).roundToInt() * BEAM_STEP).mod(360) }
        }
    }
    val painter = remember(color, beam) { UserPainter(color, beam) }
    val icon = rememberMarkerIcon(painter, DpSize(72.dp, 72.dp), anchor = MarkerAnchor.Center)
    Marker(id = id, position = shown.position, icon = icon, zIndex = zIndex, onClick = onClick)
}

@Composable
private fun MapScope.FollowUser(shown: ShownLocation, follow: UserLocationFollow, zoom: Double?, onEnd: () -> Unit) {
    val currentZoom by rememberUpdatedState(zoom)
    val currentOnEnd by rememberUpdatedState(onEnd)
    LaunchedEffect(camera, follow) {
        if (follow == UserLocationFollow.Off) return@LaunchedEffect
        val gestures = camera.gestureCount
        coroutineScope {
            val following =
                launch { camera.follow(shown, withHeading = follow == UserLocationFollow.Heading, currentZoom) }
            snapshotFlow { camera.gestureCount }.first { it != gestures }
            following.cancel()
        }
        currentOnEnd()
    }
}

/** Closes the distance to the user first, then moves with them. Ends when a finger moves the map. */
private suspend fun CameraState.follow(shown: ShownLocation, withHeading: Boolean, zoom: Double?) {
    val gestures = gestureCount
    val from = position
    animateFrames(FOLLOW_START_MILLIS) { progress ->
        val eased = progress * progress * (3 - 2 * progress)
        val bearing = shown.heading.takeIf { withHeading } ?: from.bearing
        follow(
            from.copy(
                target = between(from.target, shown.position, eased),
                zoom = from.zoom + ((zoom ?: from.zoom) - from.zoom) * eased,
                bearing = from.bearing + turn(from.bearing, bearing) * eased,
            ),
            gestures,
        )
    }
    // Not from the current position: some SDKs report it a frame late.
    val resting = from.copy(zoom = zoom ?: from.zoom)
    snapshotFlow { shown.position to shown.heading.takeIf { withHeading } }.collect { (target, heading) ->
        follow(resting.copy(target = target, bearing = heading ?: resting.bearing), gestures)
    }
}

/** The location on its way from one fix to the next. */
private class ShownLocation(start: UserLocation) {
    var position by mutableStateOf(start.position)
        private set
    var accuracy by mutableStateOf(start.accuracy)
        private set
    var heading by mutableStateOf(start.heading)
        private set

    suspend fun glideTo(position: LatLng, accuracy: Double?) {
        val fromPosition = this.position
        val fromAccuracy = this.accuracy
        if (fromPosition == position && fromAccuracy == accuracy) return
        // Nobody walks that far between two fixes.
        val isJump = fromPosition.distanceTo(position) > MAX_GLIDE_METERS
        if (!isJump) {
            animateFrames(GLIDE_MILLIS) { progress ->
                this.position = between(fromPosition, position, progress)
                this.accuracy = accuracy?.let { (fromAccuracy ?: it) + (it - (fromAccuracy ?: it)) * progress }
            }
        }
        this.position = position
        this.accuracy = accuracy
    }

    suspend fun turnTo(heading: Double?) {
        val from = this.heading
        if (from != null && heading != null && from != heading) {
            val turn = turn(from, heading)
            animateFrames(TURN_MILLIS) { progress -> this.heading = (from + turn * progress).mod(360.0) }
        }
        this.heading = heading
    }
}

/** Calls [block] in every frame with the progress, the last time with 1. */
private suspend fun animateFrames(durationMillis: Int, block: (Double) -> Unit) {
    val start = withFrameMillis { it }
    var progress = 0.0
    while (progress < 1) {
        withFrameMillis { now ->
            progress = ((now - start).toDouble() / durationMillis).coerceIn(0.0, 1.0)
            block(progress)
        }
    }
}

private fun between(from: LatLng, to: LatLng, progress: Double): LatLng {
    if (progress >= 1) return to
    val longitude = from.longitude + turn(from.longitude, to.longitude) * progress
    return LatLng(
        latitude = from.latitude + (to.latitude - from.latitude) * progress,
        longitude = if (longitude > 180) {
            longitude - 360
        } else if (longitude < -180) {
            longitude + 360
        } else {
            longitude
        },
    )
}

/** The short way from one angle to another, -180..180. */
private fun turn(from: Double, to: Double): Double = (to - from + 180).mod(360.0) - 180

/** A fix comes about once a second. */
private const val GLIDE_MILLIS = 1000
private const val TURN_MILLIS = 200
private const val FOLLOW_START_MILLIS = 600
private const val MAX_GLIDE_METERS = 500
private const val BEAM_STEP = 5

/** [beam] is the direction on the screen in degrees clockwise from the top. */
private class UserPainter(private val color: Color, private val beam: Int?) : Painter() {
    override val intrinsicSize: Size = Size.Unspecified

    override fun DrawScope.onDraw() {
        val radius = size.minDimension / 2
        if (beam != null) {
            drawArc(
                brush = Brush.radialGradient(
                    listOf(color.copy(alpha = color.alpha * 0.9f), color.copy(alpha = 0f)),
                    radius = radius,
                ),
                startAngle = beam - 90f - BEAM_WIDTH / 2,
                sweepAngle = BEAM_WIDTH,
                useCenter = true,
            )
        }
        drawCircle(Color.Black.copy(alpha = 0.2f), radius * 0.3f, center + Offset(0f, radius * 0.02f))
        drawCircle(Color.White, radius * 0.28f)
        drawCircle(color, radius * 0.2f)
    }

    private companion object {
        const val BEAM_WIDTH = 60f
    }
}
