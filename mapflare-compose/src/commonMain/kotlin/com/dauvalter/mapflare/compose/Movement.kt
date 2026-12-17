package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.Route
import com.dauvalter.mapflare.core.RoutePlace
import com.dauvalter.mapflare.core.bearingTo
import com.dauvalter.mapflare.core.distanceTo
import kotlin.math.abs
import kotlin.math.exp

/**
 * Glides from one position to the next, for a car, a courier or a friend whose place comes every few seconds.
 *
 * ```
 * val car = rememberMovement(courier.position, route = route)
 * MapView(provider, camera) {
 *     Polyline("left", route.part(from = car.routeDistance ?: 0.0))
 *     Marker("car", car.position, carIcon, rotation = car.heading?.toFloat() ?: 0f, isFlat = true)
 * }
 * ```
 *
 * Every move takes a bit longer than the last two positions were apart, so what is shown is a little more than
 * one position behind. This way it does not stop and go when a position is late, and its speed changes
 * gently. Places that are too far away for a drive are taken at once.
 *
 * @param heading Where it faces, in degrees clockwise from north. If null, it faces where it goes.
 * @param route The way it follows, if there is one. Positions close to it are put on it, and the movement
 * goes around its corners instead of cutting them. Further away it is off the route and moves freely.
 * @param durationMillis How long every move takes, if it should not be found out.
 */
@Composable
public fun rememberMovement(
    position: LatLng,
    heading: Double? = null,
    route: Route? = null,
    durationMillis: Int? = null,
): Movement {
    val movement = remember { Movement(position, heading, route) }
    LaunchedEffect(movement, position, heading, route, durationMillis) {
        movement.follow(position, heading, route, durationMillis)
    }
    return movement
}

/** Something on its way, see [rememberMovement]. Its values change with every frame while it moves. */
@Stable
public class Movement internal constructor(position: LatLng, heading: Double?, route: Route?) {
    private var plan = MovePlan(position, route, onRoute = route?.find(position))

    /** Where it is now. */
    public var position: LatLng by mutableStateOf(plan.end)
        private set

    /** Where it faces, in degrees clockwise from north, 0 until 360. Null if that is not known yet. */
    public var heading: Double? by mutableStateOf((heading ?: plan.headingAt(plan.toDistance))?.mod(360.0))
        private set

    /** How far it is along the route, in metres. Null without a route and off it. */
    public var routeDistance: Double? by mutableStateOf(plan.toDistance)
        private set

    private var lastFrame: Long? = null
    private var lastChange: Long? = null
    private var lastGap: Long? = null

    /** Moves until it has arrived. A new call goes on from wherever this one was. */
    internal suspend fun follow(goal: LatLng, heading: Double?, route: Route?, durationMillis: Int?) {
        do {
            val isMoving = withFrameMillis { now ->
                if (goal != plan.goal || route != plan.route) plan = planTo(goal, route, now, durationMillis)
                showAt(now, heading).also { lastFrame = now }
            }
        } while (isMoving)
    }

    private fun planTo(goal: LatLng, route: Route?, now: Long, durationMillis: Int?): MovePlan {
        val duration = durationMillis ?: timeUntilNext(now)
        val here = routeDistance.takeIf { route == plan.route && plan.isOnRoute }
            ?: route?.nearest(position)?.takeIf { it.deviation < SAME_PLACE_METERS }?.distance
        val reach = REACH_METERS + 3 * position.distanceTo(goal)
        val onRoute = route?.find(goal, from = here, reach = reach)
        val isJump = position.distanceTo(onRoute?.position ?: goal) > MAX_GLIDE_METERS
        return MovePlan(
            goal = goal,
            route = route,
            onRoute = onRoute,
            start = position.takeIf { !isJump },
            // A place far along the route but close by, such as the other side of a street, is taken directly.
            startDistance = here?.takeIf { onRoute != null && abs(onRoute.distance - it) <= reach },
            startSpeed = plan.speedAt(now),
            // The position came since the last frame. Positions that come with every frame would never be reached otherwise.
            startMillis = now - timeSinceLastFrame(now, atMost = FRAME_MILLIS),
            durationMillis = if (isJump) 0 else duration,
        )
    }

    /** The next position will come after about the same time as this one did. */
    private fun timeUntilNext(now: Long): Int {
        val gap = lastChange?.let { now - it }
        val usual = lastGap
        lastChange = now
        lastGap = gap
        val expected = when {
            gap == null -> FIRST_MILLIS

            // One long gap was a stop on the way. Only a second one is the new pace.
            usual != null && gap > 3 * usual -> usual.coerceAtLeast(FIRST_MILLIS)

            else -> gap
        }
        return (expected * LATE).toLong().coerceAtMost(MAX_GLIDE_MILLIS).toInt()
    }

    private fun timeSinceLastFrame(now: Long, atMost: Long) =
        lastFrame?.let { (now - it).coerceAtMost(atMost) } ?: atMost

    private fun showAt(now: Long, givenHeading: Double?): Boolean {
        val plan = plan
        val progress = plan.progressAt(now)
        val distance = plan.distanceAt(progress)
        position = plan.positionAt(progress)
        routeDistance = distance

        val wanted = givenHeading ?: plan.headingAt(distance) ?: heading
        val left = heading?.let { from -> wanted?.let { turn(from, it) } } ?: 0.0
        val passed = timeSinceLastFrame(now, atMost = MAX_FRAME_MILLIS)
        val turned = left * (1 - exp(-passed / TURN_MILLIS))
        val isTurning = abs(left - turned) > 0.5
        heading = (if (isTurning) heading?.plus(turned) else wanted)?.mod(360.0)
        return progress < 1 || isTurning
    }
}

/**
 * One move from a place to the next.
 *
 * It starts with the speed of the last move and ends with the average speed of this one.
 *
 * @property goal The position that was given, next to the route perhaps.
 * @param startSpeed In metres per millisecond, along the route if the move is on it.
 */
private class MovePlan(
    val goal: LatLng,
    val route: Route?,
    onRoute: RoutePlace?,
    private val start: LatLng? = null,
    private val startDistance: Double? = null,
    startSpeed: Double = 0.0,
    private val startMillis: Long = 0,
    private val durationMillis: Int = 0,
) {
    val end: LatLng = onRoute?.position ?: goal
    val toDistance: Double? = onRoute?.distance

    /** Whether the whole move is on the route. */
    val isOnRoute: Boolean = toDistance != null && (start == null || startDistance != null)

    private val direction = start?.takeIf { it.distanceTo(end) > MIN_DIRECTION_METERS }?.bearingTo(end)

    private val metres = when {
        start == null -> 0.0
        toDistance != null && startDistance != null -> toDistance - startDistance
        else -> start.distanceTo(end)
    }

    /** Compared to the average speed. Up to three times as fast it never overshoots. */
    private val startPace = if (metres == 0.0) 1.0 else (startSpeed * durationMillis / metres).coerceIn(0.0, 3.0)

    private fun timeAt(now: Long): Double =
        if (durationMillis == 0) 1.0 else ((now - startMillis).toDouble() / durationMillis).coerceIn(0.0, 1.0)

    fun progressAt(now: Long): Double {
        val t = timeAt(now)
        return if (t == 1.0) 1.0 else (startPace + (startPace - 1) * t * (t - 2)) * t
    }

    fun speedAt(now: Long): Double {
        val t = timeAt(now)
        return if (t == 1.0) 0.0 else (startPace + (startPace - 1) * t * (3 * t - 4)) * metres / durationMillis
    }

    fun distanceAt(progress: Double): Double? {
        val to = toDistance ?: return null
        val from = startDistance ?: return to
        return from + (to - from) * progress
    }

    fun positionAt(progress: Double): LatLng {
        val distance = distanceAt(progress)
        return when {
            progress >= 1 || start == null -> end
            isOnRoute && route != null && distance != null -> route.positionAt(distance)
            else -> between(start, end, progress)
        }
    }

    fun headingAt(distance: Double?): Double? =
        if (isOnRoute && distance != null) route?.bearingAt(distance) else direction
}

/**
 * The place of [point] on the route, or null if it is off it. Looks right ahead of [from] first and then further
 * away, because a route may come back along the same street. Small steps back are only the noise of the location.
 */
private fun Route.find(point: LatLng, from: Double? = null, reach: Double = 0.0): RoutePlace? {
    val place = if (from == null) nearest(point) else findAhead(point, from, reach) ?: nearest(point)
    if (place.deviation > MAX_DEVIATION_METERS) return null
    if (from == null || place.distance !in from - MAX_NOISE_METERS..from) return place
    return place.copy(position = positionAt(from), distance = from)
}

/** Null if another part of the route fits clearly better, for example because the car has turned back. */
private fun Route.findAhead(point: LatLng, from: Double, reach: Double): RoutePlace? {
    val close = nearest(point, from - MAX_NOISE_METERS, from + reach / 2)
    if (close.deviation <= SURE_DEVIATION_METERS) return close
    val ahead = nearest(point, from - MAX_NOISE_METERS, from + reach)
    return ahead.takeIf { it.deviation <= nearest(point).deviation + SURE_DEVIATION_METERS }
}

/** For the first move, before it is known how often positions come. */
private const val FIRST_MILLIS = 1000L

/** The next position may be this much later than the last one without a stop. */
private const val LATE = 1.25
private const val MAX_GLIDE_MILLIS = 10_000L
private const val FRAME_MILLIS = 16L
private const val MAX_FRAME_MILLIS = 50L
private const val TURN_MILLIS = 150.0

/** Further than a train gets in the longest glide. */
private const val MAX_GLIDE_METERS = 1000
private const val MAX_DEVIATION_METERS = 40
private const val SURE_DEVIATION_METERS = 20
private const val MAX_NOISE_METERS = 15
private const val MIN_DIRECTION_METERS = 3
private const val SAME_PLACE_METERS = 5
private const val REACH_METERS = 50
