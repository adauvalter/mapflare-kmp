package com.dauvalter.mapflare.sample.weather

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dauvalter.mapflare.compose.MapProvider
import com.dauvalter.mapflare.compose.MapView
import com.dauvalter.mapflare.compose.TileFrames
import com.dauvalter.mapflare.compose.rememberCameraState
import com.dauvalter.mapflare.compose.rememberFrameAnimation
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.sample.Demo
import com.dauvalter.mapflare.sample.DemoTitle
import com.dauvalter.mapflare.sample.Ink
import com.dauvalter.mapflare.sample.Muted
import com.dauvalter.mapflare.sample.Panel
import com.dauvalter.mapflare.sample.Volt
import com.dauvalter.mapflare.sample.calmMap
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** The clouds of the last days over Europe, from one satellite picture a day. */
@Composable
internal fun Clouds(providers: Map<String, MapProvider>, onOpen: (Demo) -> Unit) {
    val days = remember { lastDays(DAYS) }
    val frames = remember(days) { days.map { cloudsOf(it) } }
    val animation = rememberFrameAnimation(frames.size, framesPerSecond = 1.5f)
    // South enough that the north, dark in winter, takes little room.
    val camera = rememberCameraState(LatLng(38.0, 10.0), zoom = 3.6)
    var providerName by remember { mutableStateOf(providers.keys.first()) }

    Column(Modifier.fillMaxSize().background(Ink)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            MapView(providers.getValue(providerName), camera, Modifier.fillMaxSize(), settings = calmMap) {
                TileFrames("clouds", frames, animation.frame, maxZoom = 9, alpha = 0.85f)
            }
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Ink, Ink.copy(alpha = 0.7f), Color.Transparent)))
                    .statusBarsPadding().padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    DemoTitle(Demo.Clouds.title, onOpen)
                    Text("Daily pictures by NASA's NOAA-20", color = Muted, fontSize = 13.sp)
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
                    days[animation.frame.coerceIn(days.indices)],
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                )
                Slider(
                    value = animation.frame.toFloat(),
                    onValueChange = {
                        animation.isPlaying = false
                        animation.frame = it.toInt()
                    },
                    valueRange = 0f..(frames.size - 1).toFloat(),
                    steps = frames.size - 2,
                    colors = SliderDefaults.colors(thumbColor = Volt, activeTrackColor = Volt),
                )
            }
            Spacer(Modifier.width(16.dp))
            Text(
                if (animation.isPlaying) "Pause" else "Play",
                Modifier.clip(RoundedCornerShape(14.dp)).clickable { animation.isPlaying = !animation.isPlaying }
                    .background(Volt).padding(horizontal = 18.dp, vertical = 12.dp),
                color = Ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

private const val DAYS = 10

/** A day's picture, which NASA's GIBS gives free to use. */
private fun cloudsOf(day: String) = "https://gibs.earthdata.nasa.gov/wmts/epsg3857/best/" +
    "VIIRS_NOAA20_CorrectedReflectance_TrueColor/default/$day/GoogleMapsCompatible_Level9/{z}/{y}/{x}.jpg"

/** The [count] days before today, oldest first, as 2026-12-24. Today's picture is not complete yet. */
@OptIn(ExperimentalTime::class)
private fun lastDays(count: Int): List<String> {
    val today = Clock.System.now().toEpochMilliseconds().floorDiv(86_400_000L)
    return (count downTo 1).map { dateOf(today - it) }
}

/** The civil date of a day since 1970, by Howard Hinnant's algorithm. */
private fun dateOf(epochDay: Long): String {
    val z = epochDay + 719_468
    val era = z.floorDiv(146_097)
    val dayOfEra = z - era * 146_097
    val yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
    val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
    val shifted = (5 * dayOfYear + 2) / 153
    val day = dayOfYear - (153 * shifted + 2) / 5 + 1
    val month = if (shifted < 10) shifted + 3 else shifted - 9
    val year = yearOfEra + era * 400 + if (month <= 2) 1 else 0
    return "$year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
}
