package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.isSpecified
import com.dauvalter.mapflare.core.MarkerAnchor
import com.dauvalter.mapflare.core.MarkerIcon
import kotlinx.coroutines.channels.Channel
import kotlin.math.ceil

/**
 * Draws [painter] once into an icon. Call it outside the loop that places the markers, so that they
 * share one picture.
 *
 * The painter must be able to draw at once. For a picture that loads, use the overload with content.
 *
 * @param size The painter's own size if unspecified.
 */
@Composable
public fun rememberMarkerIcon(
    painter: Painter,
    size: DpSize = DpSize.Unspecified,
    tint: Color = Color.Unspecified,
    anchor: MarkerAnchor = MarkerAnchor.BottomCenter,
): MarkerIcon.Image {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    return remember(painter, size, tint, anchor, density, layoutDirection) {
        painter.toMarkerIcon(size, tint, anchor, density, layoutDirection)
    }
}

/**
 * Turns [content] into an icon and keeps it up to date when the content changes. The content is
 * laid out at its own size and never shown or touched itself.
 *
 * Null until the first picture is ready, so a marker never shows a wrong icon:
 *
 * ```
 * val price = rememberMarkerIcon { PriceTag("12 €") }
 * if (price != null) Marker(id = "hotel", position = hotel, icon = price)
 * ```
 *
 * Every call takes its own picture. Markers that look the same should share one.
 */
@Composable
public fun rememberMarkerIcon(
    anchor: MarkerAnchor = MarkerAnchor.BottomCenter,
    content: @Composable () -> Unit,
): MarkerIcon.Image? {
    val density = LocalDensity.current
    val layer = rememberGraphicsLayer()
    val drawn = remember { Channel<Unit>(Channel.CONFLATED) }
    var picture by remember { mutableStateOf<Picture?>(null) }

    Layout(
        content = {
            Layout(
                content = content,
                // A layer of its own, or every redraw of the map would take a new picture.
                modifier = Modifier.graphicsLayer().clearAndSetSemantics {}.drawWithContent {
                    if (size.width < 1 || size.height < 1) return@drawWithContent
                    layer.record { this@drawWithContent.drawContent() }
                    drawn.trySend(Unit)
                },
            ) { measurables, constraints ->
                val placeables = measurables.map { it.measure(constraints) }
                layout(placeables.maxOfOrNull { it.width } ?: 0, placeables.maxOfOrNull { it.height } ?: 0) {
                    placeables.forEach { it.place(0, 0) }
                }
            }
        },
    ) { measurables, _ ->
        val placeable = measurables.single().measure(Constraints())
        // Far outside, where no finger can reach it.
        layout(0, 0) { placeable.place(OFFSCREEN, OFFSCREEN) }
    }

    LaunchedEffect(layer, density) {
        for (signal in drawn) {
            val next = layer.toImageBitmap().toPicture(density.density)
            // A redraw that looks the same must not touch the markers.
            if (picture?.looksLike(next) != true) picture = next
        }
    }
    return remember(picture, anchor) { picture?.toMarkerIcon(anchor) }
}

private const val OFFSCREEN = -100_000

private class Picture(val pixels: IntArray, val width: Int, val height: Int, val density: Float) {
    fun looksLike(other: Picture) = width == other.width && height == other.height &&
        density == other.density && pixels.contentEquals(other.pixels)

    fun toMarkerIcon(anchor: MarkerAnchor) = MarkerIcon.Image(pixels, width, height, density, anchor)
}

private fun ImageBitmap.toPicture(density: Float): Picture {
    val pixels = IntArray(width * height)
    readPixels(pixels)
    return Picture(pixels, width, height, density)
}

/** The same as [rememberMarkerIcon] for code outside a composition. */
public fun Painter.toMarkerIcon(
    size: DpSize,
    tint: Color,
    anchor: MarkerAnchor,
    density: Density,
    layoutDirection: LayoutDirection,
): MarkerIcon.Image {
    val exact = if (size.isSpecified) with(density) { size.toSize() } else intrinsicSize
    require(exact.isSpecified) { "The painter has no size of its own, so pass one" }
    val pixelSize = IntSize(ceil(exact.width).toInt().coerceAtLeast(1), ceil(exact.height).toInt().coerceAtLeast(1))
    val bitmap = ImageBitmap(pixelSize.width, pixelSize.height)
    val area = Size(pixelSize.width.toFloat(), pixelSize.height.toFloat())
    CanvasDrawScope().draw(density, layoutDirection, Canvas(bitmap), area) {
        draw(area, colorFilter = if (tint == Color.Unspecified) null else ColorFilter.tint(tint))
    }
    return bitmap.toPicture(density.density).toMarkerIcon(anchor)
}
