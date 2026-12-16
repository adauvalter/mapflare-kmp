package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dauvalter.mapflare.core.Cluster
import com.dauvalter.mapflare.core.ClusterIndex
import com.dauvalter.mapflare.core.ClusterItem
import com.dauvalter.mapflare.core.ClusterViewport
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MarkerAnchor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Places many items and replaces those that would overlap with clusters. Only what is near the
 * visible part of the map is composed, so thousands of items are fine.
 *
 * ```
 * Clustered(bikes, id = { it.id }, position = { it.position }) { bike ->
 *     Marker(id = bike.id, position = bike.position, icon = bikeIcon)
 * }
 * ```
 *
 * Many items are grouped in the background, so a change of [items] shows a moment later.
 *
 * @param items Pass a new list to change them. Changes inside the same list are not noticed.
 * @param radius How close items must be on the screen to merge.
 * @param maxZoom From the next whole zoom on every item stands alone.
 * @param clusterContent How a cluster looks, with the same freedom as the map's own content.
 * @param itemContent How an item that stands alone looks.
 */
@Composable
public fun <T> MapScope.Clustered(
    items: List<T>,
    id: (T) -> String,
    position: (T) -> LatLng,
    radius: Dp = ClusterIndex.DEFAULT_RADIUS.dp,
    maxZoom: Int = ClusterIndex.DEFAULT_MAX_ZOOM,
    minClusterSize: Int = 2,
    clusterContent: @Composable MapScope.(Cluster<T>) -> Unit = { ClusterMarker(it) },
    itemContent: @Composable MapScope.(T) -> Unit,
) {
    val index = rememberClusterIndex(items, id, position, radius, maxZoom, minClusterSize) ?: return
    val viewport by remember(camera) {
        derivedStateOf {
            camera.viewportSize?.let { size ->
                // The padding moves the target away from the middle, so look as far as the farthest edge.
                val padding = camera.padding
                ClusterViewport.of(
                    camera.position,
                    size.width.value + abs(padding.left - padding.right),
                    size.height.value + abs(padding.top - padding.bottom),
                )
            }
        }
    }
    val visible = remember(index, viewport) { viewport?.let(index::query).orEmpty() }
    for (clustered in visible) {
        key(clustered.id) {
            when (clustered) {
                is Cluster -> clusterContent(clustered)
                is ClusterItem -> itemContent(clustered.item)
            }
        }
    }
}

@Composable
private fun <T> rememberClusterIndex(
    items: List<T>,
    id: (T) -> String,
    position: (T) -> LatLng,
    radius: Dp,
    maxZoom: Int,
    minClusterSize: Int,
): ClusterIndex<T>? {
    val currentId by rememberUpdatedState(id)
    val currentPosition by rememberUpdatedState(position)

    fun build(items: List<T>) =
        ClusterIndex(items, currentId, currentPosition, radius.value.toDouble(), maxZoom, minClusterSize)

    if (items.size <= MAX_ITEMS_AT_ONCE) {
        return remember(items, radius, maxZoom, minClusterSize) { build(items) }
    }
    val currentItems by rememberUpdatedState(items)
    var index by remember(radius, maxZoom, minClusterSize) { mutableStateOf<ClusterIndex<T>?>(null) }
    LaunchedEffect(radius, maxZoom, minClusterSize) {
        // Conflated rather than restarted: items that change all the time would never get finished.
        snapshotFlow { currentItems }.conflate().collect { latest ->
            index = withContext(Dispatchers.Default) { build(latest) }
        }
    }
    return index
}

/** Few enough to group within a frame, which saves the moment without any markers. */
private const val MAX_ITEMS_AT_ONCE = 300

/**
 * The default look of a cluster: a disc with the number of items.
 *
 * @param onClick Zooms in until the cluster falls apart if null.
 */
@Composable
public fun <T> MapScope.ClusterMarker(
    cluster: Cluster<T>,
    color: Color = Color(0xFF1565C0),
    textColor: Color = Color.White,
    onClick: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val measurer = rememberTextMeasurer()
    val label = clusterLabel(cluster.size)

    val icon = remember(label, color, textColor, density) {
        clusterIcons.getOrPut(listOf(label, color, textColor, density)) {
            val style = TextStyle(textColor, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            val text = measurer.measure(label, style, density = density, layoutDirection = layoutDirection)
            val diameter = (32 + 6 * label.length).dp
            ClusterPainter(color, text).toMarkerIcon(
                size = DpSize(diameter, diameter),
                tint = Color.Unspecified,
                anchor = MarkerAnchor.Center,
                density = density,
                layoutDirection = layoutDirection,
            )
        }
    }
    val zoomIn: () -> Unit = {
        // The cluster itself disappears on the way.
        coroutineScope.launch { camera.animateTo(cluster.position, cluster.expansionZoom) }
    }
    Marker(
        id = cluster.id,
        position = cluster.position,
        icon = icon,
        onClick = onClick ?: zoomIn,
    )
}

/** Rounded down, so that there are only a few different pictures: 87, 100+, 2k+. */
internal fun clusterLabel(size: Int): String = when {
    size < 100 -> "$size"
    size < 1000 -> "${size / 100}00+"
    else -> "${size / 1000}k+"
}

private class ClusterPainter(private val color: Color, private val text: TextLayoutResult) : Painter() {
    override val intrinsicSize: Size = Size.Unspecified

    override fun DrawScope.onDraw() {
        drawCircle(color.copy(alpha = color.alpha * 0.3f))
        drawCircle(color, radius = size.minDimension * 0.4f)
        val topLeft = Offset((size.width - text.size.width) / 2, (size.height - text.size.height) / 2)
        drawText(text, topLeft = topLeft)
    }
}
