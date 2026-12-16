package com.dauvalter.mapflare.maplibre

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.core.MarkerImageCache
import com.dauvalter.mapflare.core.ScreenPoint
import com.dauvalter.mapflare.core.hitTestShapes
import kotlin.math.abs

/**
 * Draws the scene with style layers: one or two per shape, and a single layer above them for all
 * markers. A style loads in the background and takes all layers with it when it is replaced, so the
 * engine remembers the scene and draws it again into every new style.
 *
 * The native map is available from `nativeMap`, an extension on each platform.
 */
public class MapLibreEngine internal constructor(
    internal val platform: MapLibrePlatform,
    private val styles: MapLibreStyles,
    private val createPin: (MapColor) -> MarkerIcon.Image,
) : MapEngine {
    /** [key] names the source and layers, because ids of objects may contain anything. */
    private class Shape(var obj: MapObject, val key: String, var isDrawn: Boolean = false)

    private var listener: MapEngineListener? = null
    private var settings: MapSettings? = null
    private var styleUrl: String? = null
    private var isStyleLoaded = false
    private var createdNames = 0

    /** In drawing order. */
    private val shapes = mutableListOf<Shape>()
    private var dashZoom = platform.cameraPosition.zoom

    private val markers = LinkedHashMap<String, StyledMarker>()
    private var areMarkersOutdated = false

    /** Pictures by their name in the style. */
    private val images = HashMap<String, MarkerIcon.Image>()
    private val pins = HashMap<MapColor, MarkerIcon.Image>()

    /**
     * Pictures no marker wants any more. They stay in the style for one more batch, because the map
     * takes a moment to stop showing them.
     */
    private var unusedImages = mutableListOf<String>()
    private var retiredImages: List<String> = emptyList()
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
        updateStyle()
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

    override fun setPadding(padding: MapPadding) {
        val position = cameraPosition
        platform.setPadding(padding)
        platform.moveCamera(CameraUpdate.To(position))
    }

    override fun moveCamera(update: CameraUpdate): Unit = platform.moveCamera(update)

    override suspend fun animateCamera(update: CameraUpdate, durationMillis: Int) {
        if (durationMillis <= 0) moveCamera(update) else platform.animateCamera(update, durationMillis)
    }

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
        val index = shapes.indexOfFirst { it.obj.zIndex > obj.zIndex }.let { if (it < 0) shapes.size else it }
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
            if (callout === previous) callout = styled.takeIf { it.hasCallout }
            areMarkersOutdated = true
            return
        }
        if (old.zIndex != new.zIndex) {
            removeObject(old)
            addObject(new)
            return
        }
        val shape = shapes.first { it.obj.id == new.id }
        shape.obj = new
        if (!isStyleLoaded) return
        val geoJson = new.geoJson()
        if (geoJson != old.geoJson()) platform.setSource(shape.key, geoJson)
        (shape.layers(new) - shape.layers(old).toSet()).forEach(platform::setLayer)
    }

    override fun removeObject(obj: MapObject) {
        if (obj is MapObject.Marker) {
            val styled = markers.remove(obj.id) ?: return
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
        if (!isStyleLoaded) return
        platform.setSource(MARKERS, markers.values.toGeoJson())
        retiredImages.forEach(platform::removeImage)
        retiredImages = unused
    }

    private fun drawEverything() {
        isStyleLoaded = true
        retiredImages = emptyList()
        shapes.forEach { it.isDrawn = false }
        for ((name, image) in images) platform.addImage(name, image)
        platform.addSource(MARKERS, markers.values.toGeoJson())
        platform.addLayer(StyleLayer.Markers(MARKERS, MARKERS), below = null)
        shapes.forEach(::draw)
    }

    /** Shapes above this one may be drawn already or not. */
    private fun draw(shape: Shape) {
        platform.addSource(shape.key, shape.obj.geoJson())
        val above = shapes.drop(shapes.indexOf(shape) + 1).firstOrNull { it.isDrawn }
        val below = above?.let { it.layers(it.obj).first().id } ?: MARKERS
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

    private fun MapObject.geoJson(): String = when (this) {
        is MapObject.Polyline -> toGeoJson(dashZoom)
        is MapObject.Polygon -> toGeoJson()
        is MapObject.Marker -> error("Markers share one source")
    }

    /** From the bottom up, and always the same number for one type of object. */
    private fun Shape.layers(obj: MapObject): List<StyleLayer> = when (obj) {
        is MapObject.Polyline -> listOf(
            StyleLayer.Line(key, key, obj.color, obj.width, hasRoundEnds = obj.dash == null),
        )

        is MapObject.Polygon -> listOf(
            StyleLayer.Fill("$key-fill", key, obj.fillColor),
            StyleLayer.Line("$key-line", key, obj.strokeColor, obj.strokeWidth),
        )

        is MapObject.Marker -> error("Markers share one layer")
    }

    private val StyledMarker.hasCallout: Boolean get() = !marker.clickable && marker.title != null

    private fun markerAt(point: ScreenPoint): StyledMarker? = markers.values
        .filter { it.contains(point) }
        // Of equals the last one, which lies on top.
        .reduceOrNull { top, next -> if (next.marker.zIndex >= top.marker.zIndex) next else top }

    private fun StyledMarker.contains(point: ScreenPoint): Boolean {
        val position = platform.toScreen(marker.position) ?: return false
        val width = icon.width / icon.density
        val height = icon.height / icon.density
        val left = position.x - icon.anchor.x * width
        val top = position.y - icon.anchor.y * height
        return point.x in left..left + width && point.y in top..top + height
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

        override fun onLongPress(point: ScreenPoint) {
            platform.toLatLng(point)?.let { listener?.onMapLongClick(it) }
        }
    }
}

internal const val MARKERS = "mapflare-markers"
private val DEFAULT_PIN_COLOR = MapColor(0xFFE53935.toInt())
