package com.dauvalter.mapflare.sample

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.compose.Clustered
import com.dauvalter.mapflare.compose.MapProvider
import com.dauvalter.mapflare.compose.MapView
import com.dauvalter.mapflare.compose.Marker
import com.dauvalter.mapflare.compose.Polygon
import com.dauvalter.mapflare.compose.Polyline
import com.dauvalter.mapflare.compose.TileLayer
import com.dauvalter.mapflare.compose.UserLocationFollow
import com.dauvalter.mapflare.compose.UserLocationMarker
import com.dauvalter.mapflare.compose.rememberCameraState
import com.dauvalter.mapflare.compose.rememberMarkerIcon
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LatLngBounds
import com.dauvalter.mapflare.core.LineDash
import com.dauvalter.mapflare.core.MapColorScheme
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.MarkerAnchor
import com.dauvalter.mapflare.location.rememberUserLocation
import com.dauvalter.mapflare.maplibre.MapLibreMaps
import com.dauvalter.mapflare.maplibre.MapLibreStyles
import com.dauvalter.mapflare.sample.builder.RouteBuilder
import com.dauvalter.mapflare.sample.courier.CourierScreen
import com.dauvalter.mapflare.sample.race.RaceReplay
import com.dauvalter.mapflare.sample.sharing.SharingZone
import com.dauvalter.mapflare.sample.weather.Clouds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** The SDKs this platform offers, by the name on their button. */
expect val mapProviders: Map<String, MapProvider>

/** Returns a function that asks the user for the permission to use their location. */
@Composable
expect fun rememberLocationRequest(): () -> Unit

private val alexanderplatz = LatLng(52.5219, 13.4132)
private val brandenburgGate = LatLng(52.5163, 13.3777)
private val route = listOf(
    alexanderplatz,
    LatLng(52.5195, 13.4030),
    LatLng(52.5176, 13.3950),
    LatLng(52.5170, 13.3888),
    brandenburgGate,
)
private val tiergarten = listOf(
    LatLng(52.5160, 13.3760),
    LatLng(52.5095, 13.3755),
    LatLng(52.5100, 13.3500),
    LatLng(52.5150, 13.3500),
)
private val victoryColumn = listOf(
    LatLng(52.5140, 13.3580),
    LatLng(52.5125, 13.3580),
    LatLng(52.5125, 13.3610),
    LatLng(52.5140, 13.3610),
)

@Composable
fun App() {
    MaterialTheme {
        var demo by rememberSaveable { mutableStateOf(Demo.Race) }
        when (demo) {
            Demo.Race -> RaceReplay(blueProviders) { demo = it }
            Demo.Builder -> RouteBuilder(blueProviders) { demo = it }
            Demo.Courier -> CourierScreen(blueProviders) { demo = it }
            Demo.Sharing -> SharingZone(blueProviders) { demo = it }
            Demo.Clouds -> Clouds(blueProviders) { demo = it }
            Demo.Playground -> Playground()
        }
    }
}

/** The designed screens look best on a blue map. */
private val blueMap = MapLibreMaps(MapLibreStyles("https://tiles.openfreemap.org/styles/fiord"))

private val blueProviders =
    mapProviders.mapValues { (_, provider) -> if (provider is MapLibreMaps) blueMap else provider }

/** Everything, without places and stops, and without any names. */
private enum class Look { Full, Quiet, Blank }

/** Every feature at once, behind plain buttons. */
@Composable
private fun Playground() {
    Box {
        val camera = rememberCameraState(alexanderplatz, zoom = 13.0)
        val scope = rememberCoroutineScope()
        var providerName by remember { mutableStateOf(mapProviders.keys.first()) }
        var dark by remember { mutableStateOf(false) }
        var look by remember { mutableStateOf(Look.Full) }
        var showBikes by remember { mutableStateOf(false) }
        var isNight by remember { mutableStateOf(false) }
        val bikeIcon = rememberMarkerIcon(BikePainter, DpSize(18.dp, 18.dp), anchor = MarkerAnchor.Center)
        var event by remember { mutableStateOf("Tap something") }
        var bus by remember { mutableStateOf(route.first()) }
        var busHeading by remember { mutableStateOf(0f) }

        val location by rememberUserLocation()
        val requestLocation = rememberLocationRequest()
        var follow by remember { mutableStateOf(UserLocationFollow.Off) }
        val density = LocalDensity.current
        var photo by remember { mutableStateOf<ImageBitmap?>(null) }
        var panelHeight by remember { mutableStateOf(0.dp) }
        var isPanelTall by remember { mutableStateOf(false) }
        val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

        var seconds by remember { mutableStateOf(0) }
        val busIcon = rememberMarkerIcon(BusPainter, DpSize(40.dp, 40.dp), anchor = MarkerAnchor.Center)

        LaunchedEffect(Unit) {
            while (true) {
                delay(1000)
                seconds++
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                withFrameMillis {
                    val next = pointOnRoute((it % 10_000) / 10_000.0)
                    if (next != bus) busHeading = headingOf(bus, next)
                    bus = next
                }
            }
        }

        Box(Modifier.fillMaxSize()) {
            MapView(
                provider = mapProviders.getValue(providerName),
                camera = camera,
                modifier = Modifier.fillMaxSize(),
                settings = MapSettings(
                    colorScheme = if (dark) MapColorScheme.Dark else MapColorScheme.Light,
                    isPoiEnabled = look == Look.Full,
                    isTransitEnabled = look == Look.Full,
                    areLabelsEnabled = look != Look.Blank,
                ),
                contentPadding = PaddingValues(top = statusBar, bottom = panelHeight),
                onMapClick = { event = "Map ${it.short()}" },
                onMapLongClick = { event = "Long press ${it.short()}" },
            ) {
                if (isNight) TileLayer("night", NIGHT_LIGHTS, maxZoom = 8, alpha = 0.85f)
                Marker("alex", alexanderplatz, title = "Alexanderplatz", snippet = "Shows a callout")
                Marker("gate", brandenburgGate, color = Color(0xFF2E7D32), onClick = { event = "Marker gate" })
                Marker(
                    id = "bus",
                    position = bus,
                    icon = busIcon,
                    rotation = busHeading,
                    isFlat = true,
                    zIndex = 1f,
                    onClick = { event = "Marker bus" },
                )
                location?.let {
                    UserLocationMarker(
                        location = it,
                        follow = follow,
                        followZoom = 16.0,
                        onFollowEnd = { follow = UserLocationFollow.Off },
                    )
                }
                val price = rememberMarkerIcon { PriceTag("$seconds €") }
                if (price != null) {
                    Marker("hotel", LatLng(52.5230, 13.3880), price, onClick = { event = "Marker hotel" })
                }
                if (showBikes) {
                    Clustered(bikes, id = { it.id }, position = { it.position }) { bike ->
                        Marker(bike.id, bike.position, bikeIcon, onClick = { event = "Bike ${bike.id}" })
                    }
                }
                Polyline("route", route, color = Color(0xFF1565C0), width = 6.dp, onClick = { event = "Line route" })
                Polyline("walk", listOf(brandenburgGate, LatLng(52.5145, 13.3501)), dash = LineDash(8.0, 6.0))
                Polygon(
                    id = "park",
                    points = tiergarten,
                    holes = listOf(victoryColumn),
                    fillColor = Color(0x552E7D32),
                    strokeColor = Color(0xFF2E7D32),
                    onClick = { event = "Polygon park" },
                )
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .onSizeChanged { panelHeight = with(density) { it.height.toDp() } }
                    .background(Color(0xDDFFFFFF))
                    .navigationBarsPadding().padding(8.dp),
            ) {
                if (isPanelTall) Spacer(Modifier.height(200.dp))
                Text(event)
                with(camera.position) {
                    Text("${target.short()}, zoom ${zoom.short()}${if (camera.isMoving) ", moving" else ""}")
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        scope.launch {
                            camera.animateTo(LatLngBounds.of(route + tiergarten), padding = 48.dp)
                            event = "Fit done"
                        }
                    }) { Text("Fit") }
                    Button(onClick = {
                        scope.launch {
                            camera.animateTo(alexanderplatz, zoom = 15.0, durationMillis = 1500)
                            event = "Fly done"
                        }
                    }) { Text("Fly") }
                    Button(onClick = { dark = !dark }) { Text("Dark") }
                    Button(onClick = { look = Look.entries[(look.ordinal + 1) % Look.entries.size] }) {
                        Text(look.name)
                    }
                    Button(onClick = { showBikes = !showBikes }) { Text("Bikes") }
                    Button(onClick = {
                        requestLocation()
                        follow = when (follow) {
                            UserLocationFollow.Off -> UserLocationFollow.Position
                            UserLocationFollow.Position -> UserLocationFollow.Heading
                            UserLocationFollow.Heading -> UserLocationFollow.Off
                        }
                    }) { Text("Follow: $follow") }
                    Button(onClick = { isPanelTall = !isPanelTall }) { Text("Panel") }
                    Button(onClick = {
                        isNight = !isNight
                        if (isNight) {
                            scope.launch {
                                camera.animateTo(LatLng(47.0, 9.0), zoom = 4.3, durationMillis = 2000)
                            }
                        }
                    }) { Text("Night") }
                    Button(onClick = { scope.launch { photo = camera.snapshot() } }) { Text("Photo") }
                    if (mapProviders.size > 1) {
                        val names = mapProviders.keys.toList()
                        val next = names[(names.indexOf(providerName) + 1) % names.size]
                        Button(onClick = { providerName = next }) { Text(next) }
                    }
                }
            }
            photo?.let {
                Image(
                    bitmap = it,
                    contentDescription = "Photo of the map",
                    modifier = Modifier.align(Alignment.Center).fillMaxSize(0.6f).rotate(-4f)
                        .border(6.dp, Color.White).clickable { photo = null },
                )
            }
        }
    }
}

@Composable
private fun PriceTag(text: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text,
            Modifier
                .background(Color(0xFFC62828), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            color = Color.White,
        )
        Box(Modifier.size(2.dp, 10.dp).background(Color(0xFFC62828)))
    }
}

/** An arrow that points north in a translucent halo. */
private object BusPainter : Painter() {
    override val intrinsicSize = Size.Unspecified

    override fun DrawScope.onDraw() {
        drawCircle(Color(0x551565C0))
        val arrow = Path().apply {
            moveTo(size.width * 0.5f, size.height * 0.1f)
            lineTo(size.width * 0.8f, size.height * 0.82f)
            lineTo(size.width * 0.5f, size.height * 0.66f)
            lineTo(size.width * 0.2f, size.height * 0.82f)
            close()
        }
        drawPath(arrow, Color(0xFF1565C0))
        drawPath(arrow, Color.White, style = Stroke(size.width * 0.05f, join = StrokeJoin.Round))
    }
}

private class Bike(val id: String, val position: LatLng)

private val bikes = Random(1).let { random ->
    List(5000) {
        // Denser towards the centre.
        val distance = random.nextDouble() * random.nextDouble()
        val angle = random.nextDouble() * 2 * PI
        Bike("bike-$it", LatLng(52.52 + distance * 0.15 * sin(angle), 13.40 + distance * 0.25 * cos(angle)))
    }
}

private object BikePainter : Painter() {
    override val intrinsicSize = Size.Unspecified

    override fun DrawScope.onDraw() {
        drawCircle(Color.White)
        drawCircle(Color(0xFFEF6C00), radius = size.minDimension * 0.38f)
    }
}

private fun pointOnRoute(progress: Double): LatLng {
    val position = progress * (route.size - 1)
    val from = route[position.toInt()]
    val to = route[position.toInt() + 1]
    val t = position - position.toInt()
    return LatLng(
        from.latitude + (to.latitude - from.latitude) * t,
        from.longitude + (to.longitude - from.longitude) * t,
    )
}

/** Degrees clockwise from north. Good enough for a few metres. */
private fun headingOf(from: LatLng, to: LatLng): Float {
    val east = (to.longitude - from.longitude) * cos(from.latitude * PI / 180)
    return (atan2(east, to.latitude - from.latitude) * 180 / PI).toFloat()
}

private fun Double.short(): String = ((this * 1000).roundToInt() / 1000.0).toString()

private fun LatLng.short(): String = "${latitude.short()}, ${longitude.short()}"

/** Lights of the earth, put together from many nights of 2012. Imagery by NASA's GIBS, free to use. */
private const val NIGHT_LIGHTS = "https://gibs.earthdata.nasa.gov/wmts/epsg3857/best/" +
    "VIIRS_CityLights_2012/default/GoogleMapsCompatible_Level8/{z}/{y}/{x}.jpg"
