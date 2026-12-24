package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LineDash
import com.dauvalter.mapflare.core.MapColor
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MarkerIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@DslMarker
public annotation class MapDsl

/** Receiver of the [MapView] content. */
@MapDsl
@Stable
public class MapScope internal constructor(
    internal val scene: MapScene,
    internal val camera: CameraState,
    /** Lives as long as the map, unlike the markers that start something in it. */
    internal val coroutineScope: CoroutineScope,
) {
    /** Clusters that look the same share one picture. */
    internal val clusterIcons: MutableMap<Any, MarkerIcon.Image> = HashMap()
}

/**
 * The objects the composition currently wants, keyed by the call that declared them. Effects write
 * here; the map reads a settled snapshot afterwards, so moves between calls do not recreate objects.
 */
internal class MapScene {
    private class Entry(val obj: MapObject, val actions: MapActions)

    private class Drag(val id: String, val position: LatLng?)

    private val entries = LinkedHashMap<Any, Entry>()
    private val mutableVersion = MutableStateFlow(0)

    /** A marker under a finger is shown there, whatever position the composition gives it. */
    private var drag: Drag? = null

    val version: StateFlow<Int> get() = mutableVersion

    val objects: List<MapObject>
        get() = entries.values.map { entry ->
            val obj = entry.obj
            val dragged = drag?.takeIf { it.id == obj.id }?.position
            if (dragged != null && obj is MapObject.Marker) obj.copy(position = dragged) else obj
        }

    fun put(owner: Any, obj: MapObject, actions: MapActions) {
        val previous = entries.put(owner, Entry(obj, actions))
        if (previous?.obj != obj) mutableVersion.value++
    }

    fun remove(owner: Any) {
        if (entries.remove(owner) != null) mutableVersion.value++
    }

    fun click(id: String) {
        actionsOf(id)?.onClick?.invoke()
    }

    fun dragStart(id: String) {
        drag = Drag(id, position = null)
    }

    fun drag(id: String, position: LatLng) {
        drag = Drag(id, position)
        mutableVersion.value++
        actionsOf(id)?.onDrag?.invoke(position)
    }

    /** The marker stays where it is until the result is called, so that the composition can take the new position. */
    fun dragEnd(id: String, position: LatLng): () -> Unit {
        val last = Drag(id, position)
        drag = last
        mutableVersion.value++
        actionsOf(id)?.onDragEnd?.invoke(position)
        return {
            if (drag === last) {
                drag = null
                mutableVersion.value++
            }
        }
    }

    /** Offers a tap on the map to objects that find their parts by place, the top one first. */
    fun mapClick(position: LatLng, zoom: Double): Boolean = entries.values
        .filter { it.actions.onMapClick != null }
        .sortedByDescending { it.obj.zIndex }
        .any { it.actions.onMapClick?.invoke(position, zoom) == true }

    private fun actionsOf(id: String) = entries.values.firstOrNull { it.obj.id == id }?.actions
}

/** @property onMapClick For objects that the SDK cannot tap, such as points: whether the tap was theirs. */
internal class MapActions(
    val onClick: (() -> Unit)?,
    val onDrag: ((LatLng) -> Unit)? = null,
    val onDragEnd: ((LatLng) -> Unit)? = null,
    val onMapClick: ((position: LatLng, zoom: Double) -> Boolean)? = null,
) {
    val canDrag: Boolean get() = onDrag != null || onDragEnd != null
}

/**
 * A pin. [id] must be stable and unique within the map.
 *
 * With [onClick] a tap only calls it; without, a tap shows a callout with [title] and [snippet].
 *
 * With [onDrag] or [onDragEnd] a long press picks the marker up, and it follows the finger. [onDrag] gets
 * every position on the way and [onDragEnd] the last one. Keep it and pass it as [position], or the
 * marker goes back to where it was.
 */
@Composable
public fun MapScope.Marker(
    id: String,
    position: LatLng,
    title: String? = null,
    snippet: String? = null,
    color: Color = Color.Unspecified,
    alpha: Float = 1f,
    zIndex: Float = 0f,
    onDrag: ((LatLng) -> Unit)? = null,
    onDragEnd: ((LatLng) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val pin = MarkerIcon.Pin(if (color == Color.Unspecified) null else color.toMapColor())
    val actions = MapActions(onClick, onDrag, onDragEnd)
    MapNode(
        MapObject.Marker(
            id,
            position,
            title,
            snippet,
            pin,
            alpha,
            zIndex,
            clickable = onClick != null,
            isDraggable = actions.canDrag,
        ),
        actions,
    )
}

/**
 * A marker with its own picture, see [rememberMarkerIcon]. Otherwise the same as a pin.
 *
 * @param rotation Turns the picture around its anchor, in degrees clockwise.
 * @param isFlat Whether the marker lies on the map, like a car or an arrow on a road: it turns and
 * tilts with the map, and [rotation] is its direction from north. Otherwise it faces the viewer.
 */
@Composable
public fun MapScope.Marker(
    id: String,
    position: LatLng,
    icon: MarkerIcon.Image,
    title: String? = null,
    snippet: String? = null,
    alpha: Float = 1f,
    rotation: Float = 0f,
    isFlat: Boolean = false,
    zIndex: Float = 0f,
    onDrag: ((LatLng) -> Unit)? = null,
    onDragEnd: ((LatLng) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val actions = MapActions(onClick, onDrag, onDragEnd)
    MapNode(
        MapObject.Marker(
            id,
            position,
            title,
            snippet,
            icon,
            alpha,
            zIndex,
            clickable = onClick != null,
            rotation = rotation,
            isFlat = isFlat,
            isDraggable = actions.canDrag,
        ),
        actions,
    )
}

@Composable
public fun MapScope.Polyline(
    id: String,
    points: List<LatLng>,
    color: Color = Color.Blue,
    width: Dp = 4.dp,
    dash: LineDash? = null,
    zIndex: Float = 0f,
    onClick: (() -> Unit)? = null,
) {
    MapNode(
        MapObject.Polyline(
            id,
            points,
            color.toMapColor(),
            width.value.toDouble(),
            dash,
            zIndex,
            clickable = onClick != null,
        ),
        MapActions(onClick),
    )
}

/**
 * A line that changes its color on the way, for example with the pace or the height.
 *
 * @param colors One for every point. Between the points they blend.
 */
@Composable
public fun MapScope.Polyline(
    id: String,
    points: List<LatLng>,
    colors: List<Color>,
    width: Dp = 4.dp,
    zIndex: Float = 0f,
    onClick: (() -> Unit)? = null,
) {
    val mapColors = remember(colors) { colors.map { it.toMapColor() } }
    MapNode(
        MapObject.Polyline(
            id = id,
            points = points,
            color = mapColors.firstOrNull() ?: Color.Transparent.toMapColor(),
            width = width.value.toDouble(),
            zIndex = zIndex,
            clickable = onClick != null,
            colors = mapColors,
        ),
        MapActions(onClick),
    )
}

/** [holes] are rings inside [points] that stay empty. */
@Composable
public fun MapScope.Polygon(
    id: String,
    points: List<LatLng>,
    holes: List<List<LatLng>> = emptyList(),
    fillColor: Color = Color.Blue.copy(alpha = 0.2f),
    strokeColor: Color = Color.Blue,
    strokeWidth: Dp = 2.dp,
    zIndex: Float = 0f,
    onClick: (() -> Unit)? = null,
) {
    MapNode(
        MapObject.Polygon(
            id = id,
            points = points,
            holes = holes,
            fillColor = fillColor.toMapColor(),
            strokeColor = strokeColor.toMapColor(),
            strokeWidth = strokeWidth.value.toDouble(),
            zIndex = zIndex,
            clickable = onClick != null,
        ),
        MapActions(onClick),
    )
}

/**
 * Your own pictures over the map: weather, relief, old maps. They lie below lines, areas and markers.
 * Google and Apple Maps keep most of their labels on top, MapLibre does not.
 *
 * ```
 * TileLayer("rain", url = "https://example.com/rain/{z}/{x}/{y}.png", maxZoom = 12, alpha = 0.6f)
 * ```
 *
 * The server must cut the world like Google and OpenStreetMap do, into Web Mercator tiles. Follow its terms
 * and show its credits, the map does not do that.
 *
 * @param minZoom The first zoom that the server has. Nothing is shown before it.
 * @param maxZoom The last zoom that the server has. Closer up its tiles are enlarged.
 * @param zIndex Orders several layers of tiles.
 */
@Composable
public fun MapScope.TileLayer(
    id: String,
    url: String,
    minZoom: Int = 0,
    maxZoom: Int = 22,
    alpha: Float = 1f,
    zIndex: Float = 0f,
) {
    MapNode(MapObject.Tiles(id, url, minZoom, maxZoom, alpha, zIndex), MapActions(onClick = null))
}

@Composable
internal fun MapScope.MapNode(obj: MapObject, actions: MapActions) {
    val owner = remember { Any() }
    SideEffect { scene.put(owner, obj, actions) }
    DisposableEffect(scene, owner) { onDispose { scene.remove(owner) } }
}

internal fun Color.toMapColor(): MapColor = MapColor(toArgb())
