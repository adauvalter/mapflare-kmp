package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.HeatData
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapColor
import com.dauvalter.mapflare.core.MapObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** From nothing over blue and green to red. */
public val HeatColors: List<Color> = listOf(
    Color.Transparent,
    Color(0xFF2962FF),
    Color(0xFF00BFA5),
    Color(0xFFFFD600),
    Color(0xFFFF6D00),
    Color(0xFFD50000),
)

/**
 * Shows where many points are close together, such as runs, rides or orders. It lies below lines, areas and
 * markers, and takes tens of thousands of points.
 *
 * The colors adapt to the zoom: the place with the most points is always the hottest one. Closer up single
 * points stay faint.
 *
 * @param weights How much every point counts, such as the value of an order. Null if all count the same.
 * @param radius How far one point spreads, whatever the zoom.
 * @param colors From cold to hot, at even distances. The first one should be transparent.
 */
@Composable
public fun MapScope.HeatMap(
    id: String,
    points: List<LatLng>,
    weights: List<Double>? = null,
    radius: Dp = 24.dp,
    colors: List<Color> = HeatColors,
    alpha: Float = 0.8f,
    zIndex: Float = 0f,
) {
    val data by produceState<HeatData?>(null, points, weights, radius) {
        value = withContext(Dispatchers.Default) { HeatData(points, weights, radius.value.toDouble()) }
    }
    val mapColors = remember(colors) { colors.map { MapColor(it.toArgb()) } }
    val ready = data ?: return
    MapNode(MapObject.HeatMap(id, ready, mapColors, alpha, zIndex), MapActions(onClick = null))
}
