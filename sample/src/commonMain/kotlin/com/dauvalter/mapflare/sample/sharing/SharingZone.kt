package com.dauvalter.mapflare.sample.sharing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dauvalter.mapflare.compose.Callout
import com.dauvalter.mapflare.compose.HeatMap
import com.dauvalter.mapflare.compose.MapProvider
import com.dauvalter.mapflare.compose.MapView
import com.dauvalter.mapflare.compose.Marker
import com.dauvalter.mapflare.compose.Mask
import com.dauvalter.mapflare.compose.Points
import com.dauvalter.mapflare.compose.ZoneDrawing
import com.dauvalter.mapflare.compose.rememberCameraState
import com.dauvalter.mapflare.compose.rememberMarkerIcon
import com.dauvalter.mapflare.core.Area
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MarkerAnchor
import com.dauvalter.mapflare.core.union
import com.dauvalter.mapflare.geojson.GeoJson
import com.dauvalter.mapflare.sample.Demo
import com.dauvalter.mapflare.sample.DemoTitle
import com.dauvalter.mapflare.sample.Ink
import com.dauvalter.mapflare.sample.Muted
import com.dauvalter.mapflare.sample.Panel
import com.dauvalter.mapflare.sample.Volt
import com.dauvalter.mapflare.sample.calmMap

private val Stop = Color(0xFFFF5A5A)
private val Low = Color(0xFFFFB020)

/**
 * A scooter service: everything outside its zone is covered, and so are the parks inside. Thousands of
 * scooters are dots, and more zone can be drawn by hand.
 */
@Composable
internal fun SharingZone(providers: Map<String, MapProvider>, onOpen: (Demo) -> Unit) {
    val zone = remember { GeoJson.parse(BERLIN_ZONE) }
    val scooters = remember { scootersIn(zone) }
    val camera = rememberCameraState(LatLng(52.507, 13.392), zoom = 11.2)
    var providerName by remember { mutableStateOf(providers.keys.first()) }
    var spot by remember { mutableStateOf<LatLng?>(null) }
    var selected by remember { mutableStateOf<Scooter?>(null) }
    val demand = remember { demandIn(zone) }
    var showsDemand by remember { mutableStateOf(false) }
    var isDrawing by remember { mutableStateOf(false) }
    var drawn by remember { mutableStateOf(emptyList<Area>()) }
    val areas = remember(drawn) { if (drawn.isEmpty()) zone.areas else (zone.areas + drawn).union() }

    Column(Modifier.fillMaxSize().background(Ink)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            MapView(
                provider = providers.getValue(providerName),
                camera = camera,
                modifier = Modifier.fillMaxSize(),
                settings = calmMap,
                onMapClick = {
                    spot = it
                    selected = null
                },
            ) {
                Mask("zone", areas, color = Ink.copy(alpha = 0.72f), outlineColor = Volt, outlineWidth = 3.dp)
                if (showsDemand) HeatMap("demand", demand)
                if (!showsDemand) {
                    Points(
                        "scooters",
                        scooters,
                        position = { it.position },
                        color = { if (it.battery < 25) Low else Volt },
                        radius = 4.dp,
                        strokeColor = Ink,
                        strokeWidth = 1.5.dp,
                        zIndex = 1f,
                    ) {
                        selected = it
                        spot = null
                    }
                }
                selected?.let { scooter ->
                    val ring = rememberMarkerIcon(MarkerAnchor.Center) {
                        Box(Modifier.size(22.dp).border(3.dp, Color.White, CircleShape))
                    }
                    if (ring != null) Marker("selected", scooter.position, ring, zIndex = 2f)
                    Callout(scooter.position, offset = DpOffset(0.dp, (-16).dp)) { ScooterCard(scooter) }
                }
                if (isDrawing) {
                    ZoneDrawing(onDrawn = {
                        drawn = drawn + it
                        isDrawing = false
                    }, color = Volt)
                }
                spot?.let { place ->
                    val isAllowed = areas.any { place in it }
                    val dot = rememberMarkerIcon(MarkerAnchor.Center) {
                        Box(Modifier.size(20.dp).background(Color.White, CircleShape).border(4.dp, Ink, CircleShape))
                    }
                    if (dot != null) Marker("spot", place, dot, zIndex = 2f)
                    Callout(place, offset = DpOffset(0.dp, (-16).dp)) { ParkingCard(isAllowed) }
                }
            }
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Ink, Ink.copy(alpha = 0.7f), Color.Transparent)))
                    .statusBarsPadding().padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    DemoTitle("Scooter zone", onOpen)
                    Text(
                        if (isDrawing) "Circle an area to add it" else "Tap anywhere to see if you may park",
                        color = Muted,
                        fontSize = 13.sp,
                    )
                }
                Text(
                    "on $providerName",
                    Modifier.clip(CircleShape).clickable {
                        val names = providers.keys.toList()
                        providerName = names[(names.indexOf(providerName) + 1) % names.size]
                    }.background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 3.dp),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().background(Panel).navigationBarsPadding().padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    zone.features.first().string("name").orEmpty(),
                    color = Color.White,
                    fontSize = 17.sp,
                    maxLines = 1,
                    fontWeight = FontWeight.Black,
                )
                Text(
                    if (showsDemand) "${demand.size} trips of a day" else "${scooters.size} scooters",
                    color = Muted,
                    fontSize = 13.sp,
                )
            }
            Text(
                when {
                    isDrawing -> "Cancel"
                    drawn.isEmpty() -> "Draw"
                    else -> "Reset"
                },
                Modifier.clip(RoundedCornerShape(14.dp)).clickable {
                    when {
                        isDrawing -> isDrawing = false

                        drawn.isEmpty() -> {
                            isDrawing = true
                            spot = null
                            selected = null
                        }

                        else -> drawn = emptyList()
                    }
                }.border(1.dp, Volt, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 11.dp),
                color = Volt,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                if (showsDemand) "Scooters" else "Demand",
                Modifier.clip(RoundedCornerShape(14.dp)).clickable { showsDemand = !showsDemand }.background(Volt)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                color = Ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun ScooterCard(scooter: Scooter) {
    val color = if (scooter.battery < 25) Low else Volt
    Column(
        Modifier.background(Ink, RoundedCornerShape(12.dp)).border(1.dp, color, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text("Scooter ${scooter.number}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black)
        Text("${scooter.battery} % battery", color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ParkingCard(isAllowed: Boolean) {
    val color = if (isAllowed) Volt else Stop
    Text(
        if (isAllowed) "Park here" else "No parking",
        Modifier.background(Ink, RoundedCornerShape(12.dp)).border(1.dp, color, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        color = color,
        fontSize = 15.sp,
        fontWeight = FontWeight.Black,
    )
}
