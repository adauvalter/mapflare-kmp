@file:OptIn(ExperimentalWasmJsInterop::class)

package com.dauvalter.mapflare.maplibre

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.dauvalter.mapflare.compose.MapGestures
import com.dauvalter.mapflare.compose.NativeMapHost
import com.dauvalter.mapflare.core.CameraLimits
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapColor
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MapPadding
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.MapSnapshot
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.core.ScreenPoint
import kotlinx.browser.document
import kotlinx.coroutines.suspendCancellableCoroutine
import org.khronos.webgl.Int32Array
import org.khronos.webgl.get
import org.khronos.webgl.set
import org.w3c.dom.HTMLElement
import kotlin.coroutines.resume
import kotlin.js.ExperimentalWasmJsInterop

/** The native map, for anything the common API does not cover. */
public val MapLibreEngine.nativeMap: JsMap get() = (platform as WebMapLibrePlatform).map

@Composable
internal actual fun MapLibreView(
    initialCamera: CameraPosition,
    onCreated: (MapLibrePlatform) -> Unit,
    modifier: Modifier,
) {
    val gestures = remember { WebGestures() }
    NativeMapHost(
        createElement = ::createMapElement,
        createEngine = { element ->
            WebMapLibrePlatform(element, initialCamera).also { gestures.platform = it }
        },
        gestures = gestures,
        onReady = onCreated,
        onRelease = {
            gestures.platform = null
            it.map.remove()
        },
        modifier = modifier,
    )
}

private class WebGestures : MapGestures {
    var platform: WebMapLibrePlatform? = null

    override fun onTap(point: ScreenPoint) {
        platform?.listener?.onTap(point)
    }

    override fun onLongPress(point: ScreenPoint): Boolean = platform?.listener?.onLongPress(point) ?: false

    override fun onDrag(point: ScreenPoint) {
        platform?.listener?.onDrag(point)
    }

    override fun onDragEnd() {
        platform?.listener?.onDragEnd()
    }
}

internal fun createMapElement(): HTMLElement {
    if (document.getElementById(STYLE_ID) == null) {
        val style = document.createElement("style")
        style.id = STYLE_ID
        style.textContent = MAP_CSS
        document.head?.appendChild(style)
    }
    return document.createElement("div") as HTMLElement
}

internal class WebMapLibrePlatform(element: HTMLElement, initialCamera: CameraPosition) : MapLibrePlatform {
    val map: JsMap = with(initialCamera) {
        createMap(element, target.longitude, target.latitude, zoom - ZOOM_OFFSET, bearing, tilt)
    }
    override var listener: MapLibrePlatform.Listener? = null

    init {
        map.onMoveStart { byGesture -> listener?.onCameraMoveStarted(byGesture) }
        map.on("move") { listener?.onCameraMove() }
        map.on("moveend") { listener?.onCameraIdle() }
    }

    override val cameraPosition: CameraPosition
        get() = CameraPosition(
            target = centerOf(map).toCore(),
            zoom = map.getZoom() + ZOOM_OFFSET,
            bearing = map.getBearing().mod(360.0),
            tilt = map.getPitch(),
        )

    override fun applyGestures(settings: MapSettings) {
        with(settings) { setGestures(map, isScrollEnabled, isZoomEnabled, isRotateEnabled, isTiltEnabled) }
        setCompass(map, settings.isCompassEnabled)
    }

    override fun setLimits(limits: CameraLimits) {
        map.setMinZoom(limits.minZoom?.let { it - ZOOM_OFFSET })
        map.setMaxZoom(limits.maxZoom?.let { it - ZOOM_OFFSET })
        val bounds = limits.bounds ?: return clearCenterBounds(map)
        with(bounds) { setCenterBounds(map, southwest.longitude, southwest.latitude, east, northeast.latitude) }
    }

    override fun setPadding(padding: MapPadding) = with(padding) { setPadding(map, left, top, right, bottom) }

    override fun moveCamera(update: CameraUpdate) {
        val position = update.toPosition()
        with(position) { jumpTo(map, target.longitude, target.latitude, zoom - ZOOM_OFFSET, bearing, tilt) }
        drawSoon(map)
    }

    override suspend fun animateCamera(update: CameraUpdate, durationMillis: Int) {
        val position = update.toPosition()
        suspendCancellableCoroutine { continuation ->
            with(position) {
                easeTo(map, target.longitude, target.latitude, zoom - ZOOM_OFFSET, bearing, tilt, durationMillis)
            }
            map.once("moveend") { if (continuation.isActive) continuation.resume(Unit) }
            continuation.invokeOnCancellation { map.stop() }
        }
    }

    private fun CameraUpdate.toPosition(): CameraPosition = when (this) {
        is CameraUpdate.To -> position

        is CameraUpdate.Fit -> {
            val fitted = with(bounds) {
                fit(map, southwest.longitude, southwest.latitude, east, northeast.latitude, padding)
            }
            checkNotNull(fitted) { "$bounds do not fit the map" }
            CameraPosition(fitted.center.toCore(), fitted.zoom + ZOOM_OFFSET)
        }
    }

    override suspend fun snapshot(): MapSnapshot? = suspendCancellableCoroutine { continuation ->
        takePicture(map) { picture ->
            val pixels = IntArray(picture.width * picture.height) { swapRedAndBlue(picture.pixels[it]) }
            val snapshot = MapSnapshot(pixels, picture.width, picture.height, picture.density.toFloat())
            if (continuation.isActive) continuation.resume(snapshot)
        }
    }

    override fun toScreen(position: LatLng): ScreenPoint =
        project(map, position.longitude, position.latitude).let { ScreenPoint(it.x, it.y) }

    override fun toLatLng(point: ScreenPoint): LatLng = unproject(map, point.x, point.y).toCore()

    override fun loadStyle(url: String) = setStyle(map, url) { listener?.onStyleLoaded() }

    /** The SDK always prepares data in the background, so the moving markers have layers of their own. */
    override fun addSource(id: String, geoJson: String, isImmediate: Boolean, hasGradient: Boolean) {
        if (id == MOVING_MARKERS) return setSource(id, geoJson)
        addSource(map, id, """{"type":"geojson","lineMetrics":$hasGradient,"data":$geoJson}""")
    }

    override fun addTileSource(id: String, tiles: MapObject.Tiles) = addSource(
        map,
        id,
        """{"type":"raster","tiles":[${tiles.url.quoted()}],"tileSize":$TILE_SIZE,""" +
            """"minzoom":${tiles.minZoom},"maxzoom":${tiles.maxZoom}}""",
    )

    override fun setSource(id: String, geoJson: String) {
        if (id != MOVING_MARKERS) return setData(map, id, geoJson)
        setMovingMarkers(map, geoJson)
        drawSoon(map)
    }

    override fun removeSource(id: String) = map.removeSource(id)

    override fun addLayer(layer: StyleLayer, below: String?) {
        if (layer is StyleLayer.Markers && layer.source == MOVING_MARKERS) {
            addMovingMarkers(map, layer.id, layer.isFlat)
        } else {
            addLayer(map, layer.toJson(), below)
        }
    }

    override fun setLayer(layer: StyleLayer) = setLayer(map, layer.id, layer.toJson())

    override fun removeLayer(id: String) = map.removeLayer(id)

    override fun addImage(id: String, image: MarkerIcon.Image) {
        val pixels = Int32Array(image.pixels.size)
        for (i in image.pixels.indices) pixels[i] = swapRedAndBlue(image.pixels[i])
        addImage(map, id, image.width, image.height, image.density.toDouble(), pixels)
    }

    override fun removeImage(id: String) = removeImage(map, id)

    private val com.dauvalter.mapflare.core.LatLngBounds.east: Double
        get() = northeast.longitude + if (crossesAntimeridian) 360.0 else 0.0
}

private fun JsLngLat.toCore() = LatLng(lat.coerceIn(-90.0, 90.0), wrapLongitude(lng))

/** Android's order of colors to that of the browser and back. */
private fun swapRedAndBlue(pixel: Int): Int =
    pixel and 0xFF00FF00.toInt() or (pixel shr 16 and 0xFF) or (pixel and 0xFF shl 16)

private fun StyleLayer.toJson(): String = when (this) {
    is StyleLayer.Line -> json(
        "line",
        paint = listOfNotNull(
            "line-color" to color.toJson(),
            "line-width" to width,
            gradientExpression?.let { "line-gradient" to it },
        ),
        layout = listOf("line-join" to "\"round\"", "line-cap" to if (hasRoundEnds) "\"round\"" else "\"butt\""),
    )

    // The outline has a layer of its own.
    is StyleLayer.Fill -> json("fill", paint = listOf("fill-color" to color.toJson(), "fill-antialias" to false))

    is StyleLayer.Raster -> json("raster", paint = listOf("raster-opacity" to alpha))

    is StyleLayer.Heat -> json(
        "heatmap",
        paint = listOf(
            "heatmap-radius" to radius,
            "heatmap-weight" to MarkerProperty.WEIGHT_EXPRESSION,
            "heatmap-intensity" to intensityExpression,
            "heatmap-color" to colorExpression,
            "heatmap-opacity" to alpha,
        ),
    )

    is StyleLayer.Markers -> json(
        "symbol",
        paint = listOf("icon-opacity" to MarkerProperty.OPACITY_EXPRESSION),
        layout = listOf(
            "icon-image" to MarkerProperty.IMAGE_EXPRESSION,
            "icon-offset" to MarkerProperty.OFFSET_EXPRESSION,
            "icon-rotate" to MarkerProperty.ROTATION_EXPRESSION,
            "icon-rotation-alignment" to "\"$alignment\"",
            "icon-pitch-alignment" to "\"$alignment\"",
            "symbol-sort-key" to MarkerProperty.ORDER_EXPRESSION,
            "icon-allow-overlap" to true,
            "icon-ignore-placement" to true,
        ),
        filter = filter,
    )
}

private fun StyleLayer.json(
    type: String,
    paint: List<Pair<String, Any>>,
    layout: List<Pair<String, Any>> = emptyList(),
    filter: String? = null,
): String {
    fun List<Pair<String, Any>>.toJson() = joinToString(",", "{", "}") { (name, value) -> "\"$name\":$value" }
    val filterPart = if (filter == null) "" else "\"filter\":$filter,"
    return """{"id":"$id","type":"$type","source":"$source",$filterPart"paint":${paint.toJson()},""" +
        """"layout":${layout.toJson()}}"""
}

private fun MapColor.toJson() = "\"rgba($red,$green,$blue,${alpha / 255.0})\""

private fun String.quoted() = "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

private const val TILE_SIZE = 256
private const val STYLE_ID = "mapflare-maplibre"
