package com.dauvalter.mapflare.sample

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dauvalter.mapflare.core.MapColorScheme
import com.dauvalter.mapflare.core.MapSettings

internal val Ink = Color(0xFF0D111B)
internal val Panel = Color(0xFF121826)
internal val Volt = Color(0xFFC8FF4D)
internal val Muted = Color(0xFF8D97AD)

/** For screens where only the own lines and markers matter. */
internal val calmMap = MapSettings(
    colorScheme = MapColorScheme.Dark,
    isCompassEnabled = false,
    isPoiEnabled = false,
    isTransitEnabled = false,
)

/** Digits of one width, so that running numbers do not jump. */
internal fun digits(size: Int) = TextStyle(fontSize = size.sp, fontFeatureSettings = "tnum")

internal enum class Demo(val title: String) {
    Race("Race replay"),
    Builder("Route builder"),
    Courier("Courier"),
    Sharing("Scooter zone"),
    Clouds("Clouds"),
    Playground("Playground"),
}

/** A screen's title that opens the list of the other screens. */
@Composable
internal fun DemoTitle(title: String, onOpen: (Demo) -> Unit, modifier: Modifier = Modifier) {
    var isOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(Modifier.clickable { isOpen = true }, verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
            Canvas(Modifier.padding(start = 8.dp, top = 3.dp).size(11.dp, 6.dp)) {
                val arrow = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width / 2, size.height)
                    lineTo(size.width, 0f)
                }
                drawPath(arrow, Muted, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        DropdownMenu(isOpen, onDismissRequest = { isOpen = false }, containerColor = Panel) {
            for (demo in Demo.entries) {
                DropdownMenuItem(
                    text = { Text(demo.title, color = Color.White) },
                    onClick = {
                        isOpen = false
                        onOpen(demo)
                    },
                )
            }
        }
    }
}
