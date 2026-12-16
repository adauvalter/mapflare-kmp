package com.dauvalter.mapflare.maplibre

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dauvalter.mapflare.compose.MapProvider
import com.dauvalter.mapflare.compose.toMarkerIcon
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.MapCapability
import com.dauvalter.mapflare.core.MapEngine
import com.dauvalter.mapflare.core.MarkerAnchor
import kotlin.math.roundToInt

/**
 * MapLibre, an open map SDK for vector maps from any server. Needs no key of its own.
 *
 * @property styles Which maps to show.
 */
public data class MapLibreMaps(val styles: MapLibreStyles = MapLibreStyles.OpenFreeMap) : MapProvider {
    override val capabilities: Set<MapCapability> get() = styles.capabilities

    @Composable
    override fun Host(initialCamera: CameraPosition, modifier: Modifier, onReady: (MapEngine) -> Unit) {
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val isDark = isSystemInDarkTheme()
        var engine by remember { mutableStateOf<MapLibreEngine?>(null) }

        Box(modifier.clipToBounds()) {
            MapLibreView(
                initialCamera = initialCamera,
                onCreated = { platform ->
                    val created = MapLibreEngine(platform, styles) { color ->
                        val pin = PinPainter(Color(color.argb))
                        pin.toMarkerIcon(
                            PIN_SIZE,
                            Color.Unspecified,
                            MarkerAnchor.BottomCenter,
                            density,
                            layoutDirection,
                        )
                    }
                    created.isSystemDark = isDark
                    engine = created
                    onReady(created)
                },
                modifier = Modifier.fillMaxSize(),
            )
            engine?.let { current ->
                SideEffect { current.isSystemDark = isDark }
                current.callout?.let { Callout(it, current) }
            }
        }
    }
}

/** Shows the SDK's view and reports its platform once the map has a size. */
@Composable
internal expect fun MapLibreView(
    initialCamera: CameraPosition,
    onCreated: (MapLibrePlatform) -> Unit,
    modifier: Modifier,
)

/** Title and snippet above a marker. Touches go through to the map. */
@Composable
private fun Callout(styled: StyledMarker, engine: MapLibreEngine) {
    Column(
        Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(Constraints(maxWidth = constraints.maxWidth))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    // Read here, so that a moving camera only places the callout again.
                    engine.cameraRevision
                    val position = engine.toScreen(styled.marker.position) ?: return@layout
                    val icon = styled.icon
                    val top = position.y - icon.anchor.y * icon.height / icon.density
                    placeable.place(
                        x = position.x.dp.toPx().roundToInt() - placeable.width / 2,
                        y = (top - CALLOUT_GAP).dp.toPx().roundToInt() - placeable.height,
                    )
                }
            }.shadow(4.dp, RoundedCornerShape(6.dp))
            .background(Color.White)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .widthIn(max = 240.dp),
    ) {
        val marker = styled.marker
        BasicText(
            marker.title.orEmpty(),
            style = TextStyle(Color.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
        )
        marker.snippet?.let { BasicText(it, style = TextStyle(Color.DarkGray, fontSize = 13.sp)) }
    }
}

private const val CALLOUT_GAP = 6.0
private val PIN_SIZE = DpSize(27.dp, 38.dp)

private class PinPainter(private val color: Color) : Painter() {
    override val intrinsicSize: Size = Size.Unspecified

    override fun DrawScope.onDraw() {
        val radius = size.width / 2
        val center = Offset(radius, radius)
        val path = Path().apply {
            moveTo(radius, size.height)
            cubicTo(radius * 0.8f, size.height * 0.75f, 0f, size.height * 0.6f, 0f, radius)
            cubicTo(0f, radius * 0.45f, radius * 0.45f, 0f, radius, 0f)
            cubicTo(radius * 1.55f, 0f, size.width, radius * 0.45f, size.width, radius)
            cubicTo(size.width, size.height * 0.6f, radius * 1.2f, size.height * 0.75f, radius, size.height)
            close()
        }
        drawPath(path, color)
        drawCircle(lerp(color, Color.Black, 0.4f), radius * 0.38f, center)
    }
}
