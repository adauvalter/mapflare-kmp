package com.dauvalter.mapflare.sample.courier

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dauvalter.mapflare.compose.CameraState
import com.dauvalter.mapflare.compose.MapProvider
import com.dauvalter.mapflare.compose.MapView
import com.dauvalter.mapflare.compose.Marker
import com.dauvalter.mapflare.compose.Movement
import com.dauvalter.mapflare.compose.Polyline
import com.dauvalter.mapflare.compose.rememberCameraState
import com.dauvalter.mapflare.compose.rememberMarkerIcon
import com.dauvalter.mapflare.compose.rememberMovement
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.MapColorScheme
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.MarkerAnchor
import com.dauvalter.mapflare.sample.Demo
import com.dauvalter.mapflare.sample.DemoTitle
import com.dauvalter.mapflare.sample.Ink
import com.dauvalter.mapflare.sample.Muted
import com.dauvalter.mapflare.sample.Panel
import com.dauvalter.mapflare.sample.Volt
import com.dauvalter.mapflare.sample.digits
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.roundToInt

/** How much faster than in real life. */
private val SPEEDS = listOf(4, 10, 1)

private const val ARRIVED_MILLIS = 4000L

private val Done = Color(0xFF5B6784)

/** A courier on the way. Its place comes every three seconds, but the car drives along the street all the time. */
@Composable
internal fun CourierScreen(providers: Map<String, MapProvider>, onOpen: (Demo) -> Unit) {
    val route = courier.route
    val camera = rememberCameraState(CameraPosition(route.positionAt(0.0), zoom = 16.2, tilt = 45.0))
    var providerName by remember { mutableStateOf(providers.keys.first()) }
    var second by remember { mutableIntStateOf(0) }
    var isRaw by remember { mutableStateOf(false) }
    var isFollowed by remember { mutableStateOf(true) }

    var speed by remember { mutableIntStateOf(SPEEDS.first()) }

    LaunchedEffect(speed) {
        while (true) {
            delay(Courier.REPORT_SECONDS * 1000L / speed)
            if (second < courier.duration) {
                second += Courier.REPORT_SECONDS
            } else {
                delay(ARRIVED_MILLIS)
                second = 0
            }
        }
    }
    val report = remember(second) { courier.reportAt(second) }
    val car = rememberMovement(
        position = report,
        route = route.takeIf { !isRaw },
        durationMillis = if (isRaw) 0 else null,
    )
    if (isFollowed) FollowCar(car, camera, onEnd = { isFollowed = false })

    Column(Modifier.fillMaxSize().background(Ink)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            MapView(
                provider = providers.getValue(providerName),
                camera = camera,
                modifier = Modifier.fillMaxSize(),
                settings = MapSettings(colorScheme = MapColorScheme.Dark, isCompassEnabled = false),
            ) {
                val done = car.routeDistance ?: route.nearest(car.position).distance
                Polyline("edge", route.points, color = Ink, width = 12.dp)
                Polyline("left", route.part(from = done), color = Volt, width = 7.dp, zIndex = 1f)
                Polyline("done", route.part(to = done), color = Done, width = 7.dp, zIndex = 2f)
                val door = rememberMarkerIcon(MarkerAnchor.Center) { Door() }
                if (door != null) Marker("door", route.points.last(), door, zIndex = 3f)
                val icon = rememberMarkerIcon(MarkerAnchor.Center) { Car() }
                if (icon != null) {
                    Marker(
                        id = "car",
                        position = car.position,
                        icon = icon,
                        rotation = car.heading?.toFloat() ?: 0f,
                        isFlat = true,
                        zIndex = 4f,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Ink, Ink.copy(alpha = 0.7f), Color.Transparent)))
                    .statusBarsPadding().padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    DemoTitle("Courier", onOpen)
                    Text("GPS only every 3 seconds", color = Muted, fontSize = 13.sp)
                }
                Text(
                    "on $providerName",
                    Modifier.clip(CircleShape).clickable {
                        val names = providers.keys.toList()
                        providerName = names[(names.indexOf(providerName) + 1) % names.size]
                        isFollowed = true
                    }.background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 3.dp),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (!isFollowed) {
                PillButton("Follow the car", Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp)) {
                    isFollowed = true
                }
            }
        }
        Arrival(
            car = car,
            speed = speed,
            isRaw = isRaw,
            onSpeed = { speed = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size] },
            onToggle = { isRaw = !isRaw },
        )
    }
}

/** Keeps the car in the middle until a finger moves the map. */
@Composable
private fun FollowCar(car: Movement, camera: CameraState, onEnd: () -> Unit) {
    LaunchedEffect(car, camera) {
        val view = camera.position
        snapshotFlow { car.position to (camera.isMoving && camera.isMovedByGesture) }.collect { (position, isHeld) ->
            if (isHeld) onEnd() else camera.moveTo(view.copy(target = position))
        }
    }
}

@Composable
private fun Arrival(car: Movement, speed: Int, isRaw: Boolean, onSpeed: () -> Unit, onToggle: () -> Unit) {
    val route = courier.route
    val done = car.routeDistance ?: route.nearest(car.position).distance
    val left = route.length - done
    Column(Modifier.fillMaxWidth().background(Panel).navigationBarsPadding().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val minutes = ceil(left / Courier.SPEED / 60).toInt()
                Text(
                    if (left < 20) "Your order is here" else "Arrives in $minutes min",
                    color = Color.White,
                    style = digits(20),
                    fontWeight = FontWeight.Black,
                )
                Text("${(left / 10).roundToInt() / 100.0} km to go", color = Muted, style = digits(13))
            }
            PillButton("$speed×", Modifier.padding(end = 8.dp), color = Color.White, onClick = onSpeed)
            PillButton(if (isRaw) "Smooth" else "Raw GPS", onClick = onToggle)
        }
        Spacer(Modifier.height(16.dp))
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            val corner = CornerRadius(size.height)
            drawRoundRect(Color.White.copy(alpha = 0.14f), cornerRadius = corner)
            drawRoundRect(
                Volt,
                size = Size((size.width * done / route.length).toFloat(), size.height),
                cornerRadius = corner,
            )
        }
    }
}

@Composable
private fun PillButton(text: String, modifier: Modifier = Modifier, color: Color = Volt, onClick: () -> Unit) {
    Text(
        text,
        modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).background(color)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        color = Ink,
        style = digits(15),
        fontWeight = FontWeight.Bold,
    )
}

/** Seen from above, driving north. */
@Composable
private fun Car() {
    Canvas(Modifier.size(34.dp, 58.dp)) {
        val unit = size.width / 34
        fun box(color: Color, x: Float, y: Float, width: Float, height: Float, corner: Float) = drawRoundRect(
            color,
            Offset(x * unit, y * unit),
            Size(width * unit, height * unit),
            CornerRadius(corner * unit),
        )
        box(Ink, 2f, 2f, 30f, 54f, 11f)
        box(Color.White, 4f, 4f, 26f, 50f, 9f)
        box(Ink, 7f, 15f, 20f, 10f, 4f)
        box(Ink, 8f, 42f, 18f, 6f, 3f)
        box(Volt, 8f, 27f, 18f, 13f, 2f)
        box(Color(0xFFFFE9A8), 6f, 5f, 6f, 4f, 2f)
        box(Color(0xFFFFE9A8), 22f, 5f, 6f, 4f, 2f)
    }
}

@Composable
private fun Door() {
    Text(
        "YOU",
        Modifier.background(Color.White, CircleShape).border(3.dp, Ink, CircleShape)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        color = Ink,
        fontSize = 13.sp,
        fontWeight = FontWeight.Black,
    )
}
