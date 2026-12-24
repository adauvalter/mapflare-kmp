package com.dauvalter.mapflare.maplibre

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dauvalter.mapflare.core.CameraLimits
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapColor
import com.dauvalter.mapflare.core.MapColorScheme
import com.dauvalter.mapflare.core.MapEngine
import com.dauvalter.mapflare.core.MapEngineListener
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MapPadding
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.MapSnapshot
import com.dauvalter.mapflare.core.MarkerDrag
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.core.MarkerImageCache
import com.dauvalter.mapflare.core.ScreenPoint
import com.dauvalter.mapflare.core.colorStops
import com.dauvalter.mapflare.core.hitTestShapes
import com.dauvalter.mapflare.core.isAbove
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Draws the scene with style layers: one or two per shape, and above them one layer for markers that
 * stand still and one for those that move. A style loads in the background and takes all layers with it when it is replaced, so the
 * engine remembers the scene and draws it again into every new style.
 *
 * The native map is available from `nativeMap`, an extension on each platform.
 */
public class MapLibreEngine internal constructor(
    internal val platform: MapLibrePlatform,
    private val styles: MapLibreStyles,
    private val clock: TimeSource = TimeSource.Monotonic,
    private val createPin: (MapColor) -> MarkerIcon.Image,
) : MapEngine {
    /** [key] names the source and layers, because ids of objects may contain anything. */
    private class Shape(var obj: MapObject, val key: String, var isDrawn: Boolean = false)

    private var listener: MapEngineListener? = null
    private val markerDrag = MarkerDrag(this)
    private var settings: MapSettings? = null
    private var limits = CameraLimits.None
    private var styleUrl: String? = null
    private var isStyleLoaded = false
    private var baseLayers: List<BaseLayer> = emptyList()
    private var hiddenLayers: Set<String> = emptySet()
    private var createdNames = 0

    /** In drawing order. */
    private val shapes = mutableListOf<Shape>()
    private var dashZoom = platform.cameraPosition.zoom

    private val markers = LinkedHashMap<String, StyledMarker>()
    private var areMarkersOutdated = false

    /** Decides which markers must keep up with the camera. */
    private val movers = Movers()

    /** What the sources of the markers hold now. */
    private var shownStill: List<StyledMarker> = emptyList()
    private var shownMoving: List<StyledMarker> = emptyList()

    /** Pictures by their name in the style. */
    private val images = HashMap<String, MarkerIcon.Image>()
    private val pins = HashMap<MapColor, MarkerIcon.Image>()

    /**
     * Pictures no marker wants any more, since when. They stay in the style for a while, because the
     * map takes some frames to stop showing them, and a marker without its picture blinks.
     */
    private var unusedImages = mutableListOf<String>()
    private val retiredImages = ArrayDeque<Pair<String, TimeMark>>()
    private val imageNames = MarkerImageCache(onRemoved = { unusedImages += it }) { image ->
        val name = newName()
        images[name] = image
        if (isStyleLoaded) platform.addImage(name, image)
        name
    }

    /** Follows the device. Matters only for [MapColorScheme.System]. */
    internal var isSystemDark: Boolean = false
        set(value) {
            field = value
            updateStyle()
        }

    /** The marker whose title is shown, because the SDKs have no callouts for style layers. */
    internal var callout: StyledMarker? by mutableStateOf(null)
        private set

    /** Changes whenever screen positions do. */
    internal var cameraRevision: Int by mutableIntStateOf(0)
        private set

    init {
        platform.listener = PlatformListener()
    }

    override val cameraPosition: CameraPosition get() = platform.cameraPosition

    override fun setListener(listener: MapEngineListener?) {
        this.listener = listener
    }

    override fun applySettings(settings: MapSettings) {
        this.settings = settings
        platform.applyGestures(settings)
        applyLimits(settings.cameraLimits)
        updateStyle()
        if (isStyleLoaded) hideBaseLayers()
    }

    private fun applyLimits(new: CameraLimits) {
        if (new == limits) return
        limits = new
        val position = cameraPosition
        platform.setLimits(new)
        if (new.coerce(position) != position) moveCamera(CameraUpdate.To(position))
    }

    private fun updateStyle() {
        val settings = settings ?: return
        val isDark = when (settings.colorScheme) {
            MapColorScheme.System -> isSystemDark
            MapColorScheme.Light -> false
            MapColorScheme.Dark -> true
        }
        val url = styles.urlFor(settings.mapType, isDark)
        if (url == styleUrl) return
        styleUrl = url
        isStyleLoaded = false
        platform.loadStyle(url)
    }

    private fun hideBaseLayers() {
        val settings = settings ?: return
        val hidden = baseLayers.filterNot { it.isShown(settings) }.mapTo(HashSet()) { it.id }
        for (id in hidden - hiddenLayers) platform.setVisible(id, isVisible = false)
        for (id in hiddenLayers - hidden) platform.setVisible(id, isVisible = true)
        hiddenLayers = hidden
    }

    override fun setPadding(padding: MapPadding) {
        val position = cameraPosition
        platform.setPadding(padding)
        platform.moveCamera(CameraUpdate.To(position))
    }

    override fun moveCamera(update: CameraUpdate): Unit = platform.moveCamera(limits.coerce(update))

    override suspend fun animateCamera(update: CameraUpdate, durationMillis: Int) {
        if (durationMillis <= 0) moveCamera(update) else platform.animateCamera(limits.coerce(update), durationMillis)
    }

    override suspend fun snapshot(): MapSnapshot? = platform.snapshot()

    override fun toScreen(position: LatLng): ScreenPoint? = platform.toScreen(position)

    override fun toLatLng(point: ScreenPoint): LatLng? = platform.toLatLng(point)

    override fun addObject(obj: MapObject) {
        if (obj is MapObject.Marker) {
            val icon = obj.image()
            markers[obj.id] = StyledMarker(obj, imageNames.acquire(icon), icon)
            areMarkersOutdated = true
            return
        }
        val shape = Shape(obj, newName())
        val index = shapes.indexOfFirst { it.obj.isAbove(obj) }.let { if (it < 0) shapes.size else it }
        shapes.add(index, shape)
        if (isStyleLoaded) draw(shape)
    }

    override fun updateObject(old: MapObject, new: MapObject) {
        if (new is MapObject.Marker) {
            val icon = new.image()
            val previous = markers.getValue(new.id)
            val styled = StyledMarker(new, imageNames.acquire(icon), icon)
            imageNames.release(previous.icon)
            markers[new.id] = styled
            movers.onChange(new.id)
            if (callout === previous) callout = styled.takeIf { it.hasCallout }
            areMarkersOutdated = true
            return
        }
        if (old.zIndex != new.zIndex || old.hasGradient != new.hasGradient || old.hasOtherTilesThan(new)) {
            removeObject(old)
            addObject(new)
            return
        }
        val shape = shapes.first { it.obj.id == new.id }
        shape.obj = new
        if (!isStyleLoaded) return
        // Many points, so they are not even written down again for a new color.
        val hasSameData =
            new is MapObject.Tiles || (new is MapObject.HeatMap && new.data === (old as MapObject.HeatMap).data) ||
                (new is MapObject.Points && new.data === (old as MapObject.Points).data && new.color == old.color)
        if (!hasSameData) {
            val geoJson = new.geoJson()
            if (geoJson != old.geoJson()) platform.setSource(shape.key, geoJson)
        }
        (shape.layers(new) - shape.layers(old).toSet()).forEach(platform::setLayer)
    }

    override fun removeObject(obj: MapObject) {
        if (obj is MapObject.Marker) {
            val styled = markers.remove(obj.id) ?: return
            movers.onRemove(obj.id)
            imageNames.release(styled.icon)
            if (callout === styled) callout = null
            areMarkersOutdated = true
            return
        }
        val index = shapes.indexOfFirst { it.obj.id == obj.id }
        if (index < 0) return
        val shape = shapes.removeAt(index)
        if (!isStyleLoaded) return
        shape.layers(shape.obj).forEach { platform.removeLayer(it.id) }
        platform.removeSource(shape.key)
    }

    override fun flush() {
        if (!areMarkersOutdated) return
        areMarkersOutdated = false
        val unused = unusedImages
        unusedImages = mutableListOf()
        for (name in unused) images.remove(name)
        movers.onFlush()
        if (!isStyleLoaded) return
        showMarkers()
        unused.mapTo(retiredImages) { it to clock.markNow() }
        while (retiredImages.isNotEmpty() && retiredImages.first().second.elapsedNow() > IMAGE_RETIREMENT) {
            platform.removeImage(retiredImages.removeFirst().first)
        }
    }

    private fun showMarkers() {
        val (moving, still) = movers.split(markers.values)
        // First where they appear, so that a marker that changes sides is never missing.
        if (moving != shownMoving) platform.setSource(MOVING_MARKERS, moving.toGeoJson())
        if (still != shownStill) platform.setSource(MARKERS, still.toGeoJson())
        shownMoving = moving
        shownStill = still
    }

    private fun drawEverything() {
        isStyleLoaded = true
        baseLayers = platform.baseLayers()
        hiddenLayers = emptySet()
        hideBaseLayers()
        retiredImages.clear()
        shapes.forEach { it.isDrawn = false }
        for ((name, image) in images) platform.addImage(name, image)
        shownMoving = emptyList()
        shownStill = emptyList()
        platform.addSource(MARKERS, EMPTY_GEO_JSON, isImmediate = false, hasGradient = false)
        platform.addSource(MOVING_MARKERS, EMPTY_GEO_JSON, isImmediate = true, hasGradient = false)
        for (source in listOf(MARKERS, MOVING_MARKERS)) {
            platform.addLayer(StyleLayer.Markers(flatLayer(source), source, isFlat = true), below = null)
            platform.addLayer(StyleLayer.Markers(source, source, isFlat = false), below = null)
        }
        showMarkers()
        shapes.forEach(::draw)
    }

    /** Shapes above this one may be drawn already or not. */
    private fun draw(shape: Shape) {
        val obj = shape.obj
        if (obj is MapObject.Tiles) {
            platform.addTileSource(shape.key, obj)
        } else {
            platform.addSource(
                shape.key,
                obj.geoJson(),
                isImmediate = obj.pointCount <= MAX_IMMEDIATE_POINTS,
                hasGradient = obj.hasGradient,
            )
        }
        val above = shapes.drop(shapes.indexOf(shape) + 1).firstOrNull { it.isDrawn }
        val below = above?.let { it.layers(it.obj).first().id } ?: flatLayer(MARKERS)
        for (layer in shape.layers(shape.obj)) platform.addLayer(layer, below)
        shape.isDrawn = true
    }

    private fun refreshDashes(minZoomChange: Double) {
        val zoom = cameraPosition.zoom
        if (abs(zoom - dashZoom) < minZoomChange) return
        dashZoom = zoom
        if (!isStyleLoaded) return
        for (shape in shapes) {
            val line = shape.obj as? MapObject.Polyline ?: continue
            if (line.dash != null) platform.setSource(shape.key, line.geoJson())
        }
    }

    private fun newName() = "mapflare-${createdNames++}"

    private fun MapObject.Marker.image(): MarkerIcon.Image = when (val icon = icon) {
        is MarkerIcon.Image -> icon
        is MarkerIcon.Pin -> (icon.color ?: DEFAULT_PIN_COLOR).let { pins.getOrPut(it) { createPin(it) } }
    }

    private val MapObject.hasGradient: Boolean get() = (this as? MapObject.Polyline)?.colors != null

    private fun MapObject.hasOtherTilesThan(other: MapObject): Boolean =
        this is MapObject.Tiles && copy(alpha = (other as MapObject.Tiles).alpha) != other

    private val MapObject.pointCount: Int
        get() = when (this) {
            is MapObject.Polyline -> points.size
            is MapObject.Polygon -> points.size + holes.sumOf { it.size }
            is MapObject.Marker, is MapObject.Tiles -> 1
            is MapObject.HeatMap -> data.points.size
            is MapObject.Points -> data.points.size
        }

    private fun MapObject.geoJson(): String = when (this) {
        is MapObject.Polyline -> toGeoJson(dashZoom)
        is MapObject.Polygon -> toGeoJson()
        is MapObject.Marker -> error("Markers share their sources")
        is MapObject.Tiles -> error("Tiles come from a server")
        is MapObject.HeatMap -> data.toGeoJson()
        is MapObject.Points -> toGeoJson()
    }

    /** From the bottom up, and always the same number for one type of object. */
    private fun Shape.layers(obj: MapObject): List<StyleLayer> = when (obj) {
        is MapObject.Polyline -> listOf(
            StyleLayer.Line(
                key,
                key,
                obj.color,
                obj.width,
                hasRoundEnds = obj.dash == null,
                gradient = obj.colorStops(),
            ),
        )

        is MapObject.Polygon -> listOf(
            StyleLayer.Fill("$key-fill", key, obj.fillColor),
            StyleLayer.Line("$key-line", key, obj.strokeColor, obj.strokeWidth),
        )

        is MapObject.Tiles -> listOf(StyleLayer.Raster(key, key, obj.alpha))

        is MapObject.HeatMap -> listOf(StyleLayer.Heat(key, key, obj.data, obj.colors, obj.alpha))

        is MapObject.Points -> listOf(StyleLayer.Circles(key, key, obj.radius, obj.strokeColor, obj.strokeWidth))

        is MapObject.Marker -> error("Markers share their layers")
    }

    private val StyledMarker.hasCallout: Boolean get() = !marker.clickable && marker.title != null

    private fun markerAt(point: ScreenPoint): StyledMarker? = markers.values
        .filter { it.contains(point) }
        // As the layers are: still below moving, flat below upright. Of equals the last one is on top.
        .sortedWith(compareBy({ it in shownMoving }, { !it.isFlat }, { it.marker.zIndex }))
        .lastOrNull()

    private fun StyledMarker.contains(point: ScreenPoint): Boolean {
        val position = platform.toScreen(marker.position) ?: return false
        val width = icon.width / icon.density
        val height = icon.height / icon.density
        val left = position.x - icon.anchor.x * width
        val top = position.y - icon.anchor.y * height
        // Turn the finger back instead of the picture.
        val turned =
            point.turned(around = position, if (isFlat) cameraPosition.bearing - rotation else -rotation.toDouble())
        return turned.x in left..left + width && turned.y in top..top + height
    }

    private inner class PlatformListener : MapLibrePlatform.Listener {
        override fun onStyleLoaded() = drawEverything()

        override fun onCameraMoveStarted(byGesture: Boolean) {
            listener?.onCameraMoveStarted(byGesture)
        }

        override fun onCameraMove() {
            cameraRevision++
            refreshDashes(minZoomChange = 0.25)
            listener?.onCameraMove(cameraPosition)
        }

        override fun onCameraIdle() {
            cameraRevision++
            refreshDashes(minZoomChange = 0.01)
            listener?.onCameraIdle(cameraPosition)
        }

        override fun onTap(point: ScreenPoint) {
            val styled = markerAt(point)
            callout = styled?.takeIf { it.hasCallout }
            if (styled != null) {
                if (styled.marker.clickable) listener?.onObjectClick(styled.marker.id)
                return
            }
            val shape = hitTestShapes(shapes.map { it.obj }, point, toScreen = platform::toScreen)
            if (shape != null) {
                listener?.onObjectClick(shape.id)
            } else {
                platform.toLatLng(point)?.let { listener?.onMapClick(it) }
            }
        }

        override fun onLongPress(point: ScreenPoint): Boolean {
            val marker = markerAt(point)?.marker
            if (marker != null) return markerDrag.start(marker, point, listener)
            platform.toLatLng(point)?.let { listener?.onMapLongClick(it) }
            return false
        }

        override fun onDrag(point: ScreenPoint) = markerDrag.move(point, listener)

        override fun onDragEnd() = markerDrag.end(listener)
    }
}

private fun flatLayer(source: String) = "$source-flat"

/** Clockwise. */
private fun ScreenPoint.turned(around: ScreenPoint, degrees: Double): ScreenPoint {
    val angle = degrees * PI / 180
    val (dx, dy) = x - around.x to y - around.y
    return ScreenPoint(around.x + dx * cos(angle) - dy * sin(angle), around.y + dx * sin(angle) + dy * cos(angle))
}

internal const val MARKERS = "mapflare-markers"
internal const val MOVING_MARKERS = "mapflare-moving-markers"

/** Larger shapes would hold up the map while they are read. */
private const val MAX_IMMEDIATE_POINTS = 1000
private val IMAGE_RETIREMENT = 1.seconds
private val DEFAULT_PIN_COLOR = MapColor(0xFFE53935.toInt())
