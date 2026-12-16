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
    private class Entry(val obj: MapObject, val onClick: (() -> Unit)?)

    private val entries = LinkedHashMap<Any, Entry>()
    private val mutableVersion = MutableStateFlow(0)

    val version: StateFlow<Int> get() = mutableVersion

    val objects: List<MapObject> get() = entries.values.map { it.obj }

    fun put(owner: Any, obj: MapObject, onClick: (() -> Unit)?) {
        val previous = entries.put(owner, Entry(obj, onClick))
        if (previous?.obj != obj) mutableVersion.value++
    }

    fun remove(owner: Any) {
        if (entries.remove(owner) != null) mutableVersion.value++
    }

    fun click(id: String) {
        entries.values.firstOrNull { it.obj.id == id }?.onClick?.invoke()
    }
}

/**
 * A pin. [id] must be stable and unique within the map.
 *
 * With [onClick] a tap only calls it; without, a tap shows a callout with [title] and [snippet].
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
    onClick: (() -> Unit)? = null,
) {
    val pin = MarkerIcon.Pin(if (color == Color.Unspecified) null else color.toMapColor())
    MapNode(
        MapObject.Marker(id, position, title, snippet, pin, alpha, zIndex, clickable = onClick != null),
        onClick,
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
    onClick: (() -> Unit)? = null,
) {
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
        ),
        onClick,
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
        onClick,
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
        onClick,
    )
}

@Composable
private fun MapScope.MapNode(obj: MapObject, onClick: (() -> Unit)?) {
    val owner = remember { Any() }
    SideEffect { scene.put(owner, obj, onClick) }
    DisposableEffect(scene, owner) { onDispose { scene.remove(owner) } }
}

private fun Color.toMapColor(): MapColor = MapColor(toArgb())
