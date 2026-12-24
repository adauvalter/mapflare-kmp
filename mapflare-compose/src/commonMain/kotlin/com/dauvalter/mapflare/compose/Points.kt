package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.PointData

/**
 * Very many places as small dots, such as all scooters of a city, without clustering them. Tens of
 * thousands stay smooth, unlike markers.
 *
 * ```
 * Points("scooters", scooters, position = { it.position }, color = { if (it.battery < 0.2) Color.Red else Color.Green }) {
 *     selected = it
 * }
 * ```
 *
 * Dots have no pictures and no callouts. A tap near one calls [onClick] with the nearest, or goes to the map.
 * The dots are prepared again only when [items] change, so keep the same list while nothing moves.
 *
 * @param radius With the [strokeWidth] inside it.
 */
@Composable
public fun <T> MapScope.Points(
    id: String,
    items: List<T>,
    position: (T) -> LatLng,
    color: (T) -> Color = { Color(0xFF1A73E8) },
    radius: Dp = 4.dp,
    strokeColor: Color = Color.White,
    strokeWidth: Dp = 1.dp,
    zIndex: Float = 0f,
    onClick: ((T) -> Unit)? = null,
) {
    val currentPosition by rememberUpdatedState(position)
    val currentColor by rememberUpdatedState(color)
    val data = remember(items) {
        PointData(items.map { currentPosition(it) }, items.map { currentColor(it).toMapColor() })
    }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentItems by rememberUpdatedState(items)
    // A finger covers more than a dot.
    val reach = radius.value + TOUCH_SLOP
    val obj = MapObject.Points(
        id,
        data,
        color = Color(0xFF1A73E8).toMapColor(),
        radius = radius.value.toDouble(),
        strokeColor = strokeColor.toMapColor(),
        strokeWidth = strokeWidth.value.toDouble(),
        zIndex = zIndex,
    )
    val actions = remember(data, reach) {
        MapActions(
            onClick = null,
            onMapClick = { place, zoom ->
                val click = currentOnClick
                val index = if (click == null) null else data.nearest(place, zoom, reach.toDouble())
                if (index != null) currentItems.getOrNull(index)?.let { click?.invoke(it) }
                index != null
            },
        )
    }
    MapNode(obj, actions)
}

private const val TOUCH_SLOP = 12f
