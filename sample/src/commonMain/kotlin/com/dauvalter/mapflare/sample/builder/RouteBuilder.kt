package com.dauvalter.mapflare.sample.builder

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dauvalter.mapflare.compose.Callout
import com.dauvalter.mapflare.compose.MapProvider
import com.dauvalter.mapflare.compose.MapScope
import com.dauvalter.mapflare.compose.MapView
import com.dauvalter.mapflare.compose.Marker
import com.dauvalter.mapflare.compose.Polyline
import com.dauvalter.mapflare.compose.rememberCameraState
import com.dauvalter.mapflare.compose.rememberMarkerIcon
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LatLngBounds
import com.dauvalter.mapflare.core.LineDash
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
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Minutes per kilometre for the estimate. */
private const val EASY_PACE = 6.0

private val presidio = LatLng(37.7960, -122.4500)

/** Tap the map and the way there follows the streets, with its length and its hills. */
@Composable
internal fun RouteBuilder(providers: Map<String, MapProvider>, onOpen: (Demo) -> Unit) {
    val scope = rememberCoroutineScope()
    val plan = remember { RoutePlan(scope, PublicRouteServices) }
    val camera = rememberCameraState(presidio, zoom = 13.6)
    var providerName by remember { mutableStateOf(providers.keys.first()) }
    // Where the finger is on the height profile, from 0 to 1.
    var inspected by remember { mutableStateOf<Float?>(null) }

    Column(Modifier.fillMaxSize().background(Ink)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            MapView(
                provider = providers.getValue(providerName),
                camera = camera,
                modifier = Modifier.fillMaxSize(),
                settings = MapSettings(colorScheme = MapColorScheme.Dark, isCompassEnabled = false),
                onMapClick = plan::add,
            ) {
                PlannedRoute(plan)
                val profile = plan.profile
                val at = inspected
                if (profile != null && at != null) {
                    val i = profile.indexAt(at)
                    val icon = rememberMarkerIcon(MarkerAnchor.Center) { Dot(Color.White, Ink, 18) }
                    if (icon != null) Marker("inspected", profile.points[i], icon, zIndex = 1000f)
                    Callout(profile.points[i], offset = DpOffset(0.dp, (-16).dp)) {
                        HeightCard(profile.heights[i], profile.slopeAt(profile.distances[i]))
                    }
                }
            }
            Header(
                hint = when {
                    plan.waypoints.isEmpty() -> "Tap the map to set the start"
                    plan.profile != null -> "Hold a point to move it, or slide along the hills"
                    plan.waypoints.size == 1 -> "Tap where to go next"
                    else -> "Keep tapping, or hold a point to move it"
                },
                providerName = providerName,
                onNextProvider = {
                    val names = providers.keys.toList()
                    providerName = names[(names.indexOf(providerName) + 1) % names.size]
                },
                onOpen = onOpen,
            )
        }
        Column(
            Modifier.fillMaxWidth().background(Panel).navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
        ) {
            Numbers(plan, inspected)
            Spacer(Modifier.height(12.dp))
            HeightChart(plan, inspected, onInspect = { inspected = it })
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Action("Undo", plan.waypoints.isNotEmpty(), Modifier.weight(1f)) { plan.undo() }
                Action("Close loop", plan.canClose, Modifier.weight(1.3f)) { plan.close() }
                Action("Show all", plan.legs.isNotEmpty(), Modifier.weight(1.2f), isMain = true) {
                    scope.launch { camera.animateTo(LatLngBounds.of(plan.line), padding = 72.dp, durationMillis = 900) }
                }
            }
        }
    }
}

@Composable
private fun MapScope.PlannedRoute(plan: RoutePlan) {
    val profile = plan.profile
    if (profile != null) {
        val line = remember(profile) { withPointsEvery(40.0, plan.line) }
        val colors = remember(profile) {
            val passed = line.zipWithNext(::metersBetween).runningFold(0.0, Double::plus)
            passed.map { slopeColor(profile.slopeAt(it)) }
        }
        Polyline("hills", line, colors, width = 6.dp, zIndex = 2f)
    }
    for (leg in plan.legs) {
        key(leg.id) {
            if (leg.state == Leg.State.OnStreets) {
                Polyline("leg-edge-${leg.id}", leg.points, color = Ink, width = 11.dp, zIndex = 0f)
                Polyline("leg-${leg.id}", leg.points, color = Volt, width = 6.dp, zIndex = 1f)
            } else {
                // Still searching, or no street leads there.
                val color = if (leg.state == Leg.State.Searching) Muted else Volt
                Polyline("guess-${leg.id}", leg.points, color, width = 4.dp, dash = LineDash(8.0, 7.0), zIndex = 1f)
            }
        }
    }
    plan.waypoints.forEachIndexed { i, point ->
        // The end of a closed loop lies on its start.
        if (i > 0 && point == plan.waypoints.first()) return@forEachIndexed
        key(i) {
            val isStart = i == 0
            val icon = rememberMarkerIcon(MarkerAnchor.Center) {
                if (isStart) Dot(Volt, Ink, 24) else Dot(Ink, Volt, 24, "$i")
            }
            if (icon != null) {
                Marker(
                    id = "waypoint-$i",
                    position = point,
                    icon = icon,
                    zIndex = 10f + i,
                    onDrag = { plan.move(i, it) },
                    onDragEnd = { plan.findWays() },
                )
            }
        }
    }
}

@Composable
private fun HeightCard(height: Double, slope: Double) {
    Row(
        Modifier.background(Ink, RoundedCornerShape(12.dp)).border(
            1.dp,
            Color.White.copy(alpha = 0.2f),
            RoundedCornerShape(12.dp),
        )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${height.roundToInt()} m", color = Color.White, style = digits(16), fontWeight = FontWeight.Black)
        Text(
            "${if (slope > 0) "+" else ""}${(slope * 100).roundToInt()} %",
            color = slopeColor(slope),
            style = digits(14),
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun Dot(color: Color, ring: Color, size: Int, label: String = "") {
    Box(
        Modifier.size(size.dp).background(color, CircleShape).border(3.dp, ring, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (label.isNotEmpty()) Text(label, color = ring, fontSize = 11.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun Header(hint: String, providerName: String, onNextProvider: () -> Unit, onOpen: (Demo) -> Unit) {
    Box(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Ink, Ink.copy(alpha = 0.7f), Color.Transparent))),
    ) {
        Row(
            Modifier.statusBarsPadding().padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                DemoTitle("New route", onOpen)
                Text(hint, color = Muted, fontSize = 13.sp)
            }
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

/** For the whole route, or up to the finger on the profile. */
@Composable
private fun Numbers(plan: RoutePlan, inspected: Float?) {
    val profile = plan.profile
    val meters = plan.length * (inspected.takeIf { profile != null } ?: 1f)
    Row(Modifier.fillMaxWidth()) {
        Number("Distance", meters.kilometers(), "km", Modifier.weight(1f))
        if (inspected != null && profile != null) {
            val height = profile.heights[profile.indexAt(inspected)]
            Number("Height", "${height.roundToInt()}", "m", Modifier.weight(1f))
        } else {
            Number("Climb", profile?.climb?.roundToInt()?.toString() ?: "–", "m", Modifier.weight(1f))
        }
        Number("Easy run", (meters / 1000 * EASY_PACE).minutes(), "", Modifier.weight(1f))
    }
}

@Composable
private fun Number(label: String, value: String, unit: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = Muted, fontSize = 12.sp)
        Row {
            Text(value, Modifier.alignByBaseline(), Color.White, style = digits(26), fontWeight = FontWeight.Black)
            Text(" $unit", Modifier.alignByBaseline(), Muted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun HeightChart(plan: RoutePlan, inspected: Float?, onInspect: (Float?) -> Unit) {
    val profile = plan.profile
    Box(Modifier.fillMaxWidth().height(84.dp), contentAlignment = Alignment.Center) {
        if (profile == null) {
            val isSearching = plan.legs.any { it.state == Leg.State.Searching }
            val text = when {
                plan.legs.isEmpty() -> "Hills show up here"
                isSearching -> "Looking for streets…"
                plan.legs.any { it.heights == null } -> "Measuring the hills…"
                else -> ""
            }
            Text(text, color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
            return@Box
        }
        Canvas(
            Modifier.fillMaxSize().pointerInput(profile) {
                awaitEachGesture {
                    var change = awaitFirstDown()
                    while (change.pressed) {
                        onInspect((change.position.x / size.width).coerceIn(0f, 1f))
                        change.consume()
                        change = awaitPointerEvent().changes.first()
                    }
                    onInspect(null)
                }
            },
        ) { drawHeights(profile, inspected) }
    }
}

/** Hot uphill, cool downhill. */
private fun slopeColor(slope: Double): Color = when {
    slope < 0 -> lerp(Volt, Color(0xFF38BDF8), (-slope / STEEP).toFloat().coerceAtMost(1f))
    slope < STEEP / 2 -> lerp(Volt, Color(0xFFFFB020), (slope / STEEP * 2).toFloat())
    else -> lerp(Color(0xFFFFB020), Color(0xFFFF3B3B), (slope / STEEP * 2 - 1).toFloat().coerceAtMost(1f))
}

/** A tenth up is hard to run. */
private const val STEEP = 0.1

private fun DrawScope.drawHeights(profile: Profile, inspected: Float?) {
    val lowest = profile.heights.min()
    // Flat routes must look flat.
    val range = (profile.heights.max() - lowest).coerceAtLeast(30.0)

    fun at(i: Int) = Offset(
        x = (size.width * profile.distances[i] / profile.length).toFloat(),
        y = (size.height * (0.94 - 0.84 * (profile.heights[i] - lowest) / range)).toFloat(),
    )

    val line = Path().apply {
        moveTo(0f, at(0).y)
        for (i in 1..profile.heights.lastIndex) lineTo(at(i).x, at(i).y)
    }
    val area = Path().apply {
        addPath(line)
        lineTo(size.width, size.height)
        lineTo(0f, size.height)
        close()
    }
    drawPath(area, Brush.verticalGradient(listOf(Volt.copy(alpha = 0.35f), Volt.copy(alpha = 0.02f))))
    val colors = profile.distances.map { (it / profile.length).toFloat() to slopeColor(profile.slopeAt(it)) }
    drawPath(line, Brush.horizontalGradient(*colors.toTypedArray()), style = Stroke(2.5.dp.toPx()))
    if (inspected != null) {
        val spot = at(profile.indexAt(inspected))
        drawLine(Color.White.copy(alpha = 0.5f), Offset(spot.x, 0f), Offset(spot.x, size.height), 1.dp.toPx())
        drawCircle(Ink, 7.dp.toPx(), spot)
        drawCircle(Color.White, 5.dp.toPx(), spot)
    }
}

@Composable
private fun Action(
    text: String,
    isEnabled: Boolean,
    modifier: Modifier = Modifier,
    isMain: Boolean = false,
    onClick: () -> Unit,
) {
    val alpha = if (isEnabled) 1f else 0.35f
    Text(
        text,
        modifier.clip(RoundedCornerShape(14.dp)).clickable(isEnabled, onClick = onClick)
            .background(
                (if (isMain) Volt else Color.White.copy(alpha = 0.1f)).let { it.copy(alpha = it.alpha * alpha) },
            )
            .padding(vertical = 13.dp),
        color = (if (isMain) Ink else Color.White).copy(alpha = alpha),
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        maxLines = 1,
    )
}

private fun Double.kilometers(): String {
    val hundredths = (this / 10).roundToInt()
    return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
}

private fun Double.minutes(): String {
    val minutes = roundToInt()
    return if (minutes < 60) "$minutes min" else "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')} h"
}
