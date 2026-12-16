package com.dauvalter.mapflare.sample.race

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dauvalter.mapflare.compose.MapProvider
import com.dauvalter.mapflare.compose.MapScope
import com.dauvalter.mapflare.compose.MapView
import com.dauvalter.mapflare.compose.Marker
import com.dauvalter.mapflare.compose.Polyline
import com.dauvalter.mapflare.compose.rememberCameraState
import com.dauvalter.mapflare.compose.rememberMarkerIcon
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapColorScheme
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.MarkerAnchor
import kotlinx.coroutines.delay
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

internal val Ink = Color(0xFF0D111B)
private val Panel = Color(0xFF121826)
private val Volt = Color(0xFFC8FF4D)
private val Muted = Color(0xFF8D97AD)

/** Seconds of the race per second of the replay. */
private const val SPEED = 48.0
private const val FINISH_PAUSE_MILLIS = 6000L

/** The whole course, turned so that it runs up the screen. */
private val overview = CameraPosition(LatLng(37.8045, -122.4345), zoom = 12.6, bearing = 284.0, tilt = 30.0)

/** A race replayed on the map: everyone moves by their own times while the camera follows the front. */
@Composable
fun RaceReplay(providers: Map<String, MapProvider>, onOpenPlayground: () -> Unit) {
    var providerName by remember { mutableStateOf(providers.keys.first()) }
    var time by remember { mutableDoubleStateOf(0.0) }
    var isPlaying by remember { mutableStateOf(true) }
    var focused by remember { mutableStateOf<Racer?>(null) }
    val camera = rememberCameraState(overview)
    val standings = race.standings(time)

    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            if (time == 0.0) {
                camera.animateTo(overview, durationMillis = 600)
                delay(1200)
                camera.animateTo(chaseView(race.standings(0.0), null), durationMillis = 2200)
            }
            val chase = Chase(camera.position)
            var last = withFrameNanos { it }
            while (time < race.longestTime) {
                withFrameNanos { now ->
                    // A frame that comes late must not make the race jump.
                    val passed = ((now - last) / 1e9).coerceAtMost(0.1)
                    last = now
                    time = (time + passed * SPEED).coerceAtMost(race.longestTime)
                    camera.moveTo(chase.towards(chaseView(race.standings(time), focused), passed))
                }
            }
            delay(FINISH_PAUSE_MILLIS)
            camera.animateTo(overview, durationMillis = 2600)
            time = 0.0
        }
    }

    Column(Modifier.fillMaxSize().background(Ink)) {
        // The panel stands below the map, not on it, because the map's credits must stay visible.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            MapView(
                provider = providers.getValue(providerName),
                camera = camera,
                modifier = Modifier.fillMaxSize(),
                settings = MapSettings(colorScheme = MapColorScheme.Dark, isCompassEnabled = false),
                onMapClick = { focused = null },
            ) {
                Course(leader = standings.first())
                val metersPerDp = METERS_PER_DP_AT_ZOOM_0 / 2.0.pow(camera.position.zoom)
                standings.forEachIndexed { i, standing ->
                    key(standing.racer.name) {
                        val racer = standing.racer
                        val isFocused = racer === focused || (focused == null && i == 0)
                        val icon = rememberMarkerIcon { RacerMarker(racer.look, i + 1, isFocused) }
                        if (icon != null) {
                            Marker(
                                id = racer.name,
                                position = place(standing, i, time, metersPerDp, camera.position.bearing),
                                icon = icon,
                                zIndex = if (isFocused) 100f else 50f - i,
                                onClick = { focused = racer },
                            )
                        }
                    }
                }
            }
            Header(
                time = time,
                providerName = providerName,
                onNextProvider = {
                    val names = providers.keys.toList()
                    providerName = names[(names.indexOf(providerName) + 1) % names.size]
                },
                onOpenPlayground = onOpenPlayground,
            )
        }
        Standings(
            standings = standings,
            focused = focused,
            time = time,
            isPlaying = isPlaying,
            onFocus = { focused = if (focused === it) null else it },
            onPlay = { isPlaying = !isPlaying },
            onSeek = { time = it * race.longestTime },
        )
    }
}

@Composable
private fun MapScope.Course(leader: Standing) {
    val route = race.route
    Polyline("course-edge", route.points, color = Ink, width = 11.dp, zIndex = 0f)
    Polyline("course", route.points, color = Color(0xFF5B6784), width = 6.dp, zIndex = 1f)
    Polyline("done-glow", route.upTo(leader.distance), color = Volt.copy(alpha = 0.25f), width = 16.dp, zIndex = 2f)
    Polyline("done", route.upTo(leader.distance), color = Volt, width = 6.dp, zIndex = 3f)

    for (km in 1..(route.length / 1000).toInt()) {
        key(km) {
            val icon = rememberMarkerIcon(MarkerAnchor.Center) { Milestone("$km") }
            if (icon != null) Marker("km-$km", route.at(km * 1000.0), icon, zIndex = -1f)
        }
    }
    val start = rememberMarkerIcon(MarkerAnchor.Center) { Milestone("START", Volt, Ink) }
    if (start != null) Marker("start", route.points.first(), start, zIndex = -1f)
    val finish = rememberMarkerIcon(MarkerAnchor.Center) { Milestone("FINISH", Color.White, Ink) }
    if (finish != null) Marker("finish", route.points.last(), finish, zIndex = -1f)
}

@Composable
private fun Milestone(text: String, color: Color = Ink, textColor: Color = Color.White) {
    Text(
        text,
        Modifier
            .background(color, CircleShape)
            .border(1.5.dp, textColor.copy(alpha = 0.6f), CircleShape)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        color = textColor,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun Header(time: Double, providerName: String, onNextProvider: () -> Unit, onOpenPlayground: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().background(
            Brush.verticalGradient(listOf(Ink, Ink.copy(alpha = 0.7f), Color.Transparent)),
        ),
    ) {
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).clickable(onClick = onOpenPlayground)) {
                Text(race.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                val km = (race.route.length / 100).roundToInt() / 10.0
                Text("${race.place} · $km km", color = Muted, fontSize = 13.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(time.clock(), color = Volt, style = digits(26), fontWeight = FontWeight.Black)
                Text(
                    "on $providerName",
                    Modifier.clip(CircleShape).clickable(onClick = onNextProvider)
                        .background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 3.dp),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun Standings(
    standings: List<Standing>,
    focused: Racer?,
    time: Double,
    isPlaying: Boolean,
    onFocus: (Racer) -> Unit,
    onPlay: () -> Unit,
    onSeek: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().background(Panel)
            .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
    ) {
        Timeline(time / race.longestTime, isPlaying, onPlay, onSeek)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(ROW_HEIGHT * VISIBLE_ROWS).clipToBounds()) {
            standings.forEachIndexed { i, standing ->
                key(standing.racer.name) {
                    val top by animateDpAsState(ROW_HEIGHT * i)
                    StandingRow(
                        rank = i + 1,
                        standing = standing,
                        isFocused = standing.racer === focused,
                        modifier = Modifier.offset(y = top).clickable { onFocus(standing.racer) },
                    )
                }
            }
        }
    }
}

private val ROW_HEIGHT = 42.dp
private const val VISIBLE_ROWS = 5

@Composable
private fun StandingRow(rank: Int, standing: Standing, isFocused: Boolean, modifier: Modifier = Modifier) {
    val racer = standing.racer
    Row(
        modifier.fillMaxWidth().height(ROW_HEIGHT).clip(RoundedCornerShape(12.dp))
            .background(if (isFocused) racer.look.jersey.copy(alpha = 0.16f) else Color.Transparent)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$rank",
            Modifier.width(24.dp),
            color = if (rank == 1) Volt else Muted,
            style = digits(16),
            fontWeight = FontWeight.Black,
        )
        Box(Modifier.border(2.dp, racer.look.jersey, CircleShape).padding(2.dp)) { Avatar(racer.look, 28.dp) }
        Text(
            racer.name,
            Modifier.padding(start = 12.dp).weight(1f),
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
        val pace = if (standing.finishTime == null) "${racer.paceAt(standing.distance).clock()} /km" else "finished"
        Text(pace, color = Muted, style = digits(13))
        val result = when {
            rank == 1 && standing.finishTime != null -> standing.finishTime.clock()
            rank == 1 -> "leads"
            else -> "+${standing.gap.clock()}"
        }
        Text(
            result,
            Modifier.width(68.dp).padding(start = 8.dp),
            color = if (rank == 1) Volt else Color.White,
            style = digits(15),
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun Timeline(progress: Double, isPlaying: Boolean, onPlay: () -> Unit, onSeek: (Double) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Canvas(Modifier.size(40.dp).clip(CircleShape).background(Volt).clickable(onClick = onPlay)) {
            val side = size.width
            if (isPlaying) {
                for (x in listOf(0.36f, 0.54f)) {
                    drawRoundRect(
                        Ink,
                        Offset(side * x, side * 0.32f),
                        Size(side * 0.1f, side * 0.36f),
                        CornerRadius(3f),
                    )
                }
            } else {
                val triangle = Path().apply {
                    moveTo(side * 0.4f, side * 0.3f)
                    lineTo(side * 0.7f, side * 0.5f)
                    lineTo(side * 0.4f, side * 0.7f)
                    close()
                }
                drawPath(triangle, Ink)
            }
        }
        Canvas(
            Modifier.weight(1f).height(40.dp)
                .pointerInput(Unit) { detectTapGestures { onSeek((it.x / size.width).toDouble().coerceIn(0.0, 1.0)) } }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        onSeek((change.position.x / size.width).toDouble().coerceIn(0.0, 1.0))
                    }
                },
        ) {
            val middle = size.height / 2
            val bar = 6.dp.toPx()
            val end = (size.width * progress).toFloat()
            val topLeft = Offset(0f, middle - bar / 2)
            drawRoundRect(Color.White.copy(alpha = 0.14f), topLeft, Size(size.width, bar), CornerRadius(bar))
            drawRoundRect(Volt, topLeft, Size(end, bar), CornerRadius(bar))
            drawCircle(Color.White, 8.dp.toPx(), Offset(end.coerceIn(bar, size.width - bar), middle))
        }
    }
}

/** In San Francisco. */
private const val METERS_PER_DP_AT_ZOOM_0 = 123_700.0

/** Keeps the front of the race, or one racer, above the panel and looks the way they run. */
private fun chaseView(standings: List<Standing>, focused: Racer?): CameraPosition {
    val route = race.route
    val own = standings.firstOrNull { it.racer === focused }
    val front = (own ?: standings.first()).distance
    val back = own?.distance ?: standings[3].distance
    val middle = (front + back) / 2
    val bearing = route.bearing(middle - 250, middle + 650)
    // Close enough to tell them apart, far enough to have all of them on the screen.
    val metersPerDp = ((front - back) / 190).coerceIn(1.15, 3.2)
    val zoom = log2(METERS_PER_DP_AT_ZOOM_0 / metersPerDp)
    val target = route.move(route.at(middle), meters = -8 * metersPerDp, bearing = bearing)
    return CameraPosition(target, zoom, (bearing + 360) % 360, tilt = 52.0)
}

/** Everyone keeps to a lane, so that they cover each other less, and lines up behind the finish. */
private fun place(standing: Standing, rank: Int, time: Double, metersPerDp: Double, up: Double): LatLng {
    val route = race.route
    val along = route.bearing(standing.distance - 60, standing.distance + 60)
    val lane = if (race.racers.indexOf(standing.racer) % 2 == 0) -15.0 else 15.0
    val finishTime = standing.finishTime
        ?: return route.move(route.at(standing.distance), lane * metersPerDp, along + 90)

    // The winner in the middle of the front row, the others to both sides and behind.
    val (aside, behind) = podium[rank]
    val arrived = ((time - finishTime) / 30).coerceIn(0.0, 1.0)
    val side = lane + (aside - lane) * arrived
    val row = route.move(route.points.last(), behind * arrived * metersPerDp, up)
    return route.move(row, side * metersPerDp, up + 90)
}

/** Places around the finish, in dp. */
private val podium = listOf(
    0.0 to 60.0,
    -66.0 to 30.0,
    66.0 to 30.0,
    -124.0 to -14.0,
    124.0 to -14.0,
    -66.0 to -52.0,
    66.0 to -52.0,
    0.0 to -84.0,
)

/** Glides after a goal that moves itself. */
private class Chase(private var current: CameraPosition) {
    fun towards(goal: CameraPosition, seconds: Double): CameraPosition {
        val quick = 1 - exp(-seconds * 3.2)
        val slow = 1 - exp(-seconds * 1.1)
        val turn = (goal.bearing - current.bearing + 540).mod(360.0) - 180
        current = CameraPosition(
            target = LatLng(
                current.target.latitude + (goal.target.latitude - current.target.latitude) * quick,
                current.target.longitude + (goal.target.longitude - current.target.longitude) * quick,
            ),
            zoom = current.zoom + (goal.zoom - current.zoom) * slow,
            bearing = (current.bearing + turn * slow).mod(360.0),
            tilt = current.tilt + (goal.tilt - current.tilt) * slow,
        )
        return current
    }
}

/** Digits of one width, so that running numbers do not jump. */
private fun digits(size: Int) = TextStyle(fontSize = size.sp, fontFeatureSettings = "tnum")

private fun Double.clock(): String {
    val seconds = toInt()
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
