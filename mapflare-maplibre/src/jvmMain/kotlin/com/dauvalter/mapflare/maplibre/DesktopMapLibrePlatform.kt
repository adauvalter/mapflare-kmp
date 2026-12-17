package com.dauvalter.mapflare.maplibre

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import com.dauvalter.mapflare.core.CameraLimits
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MapPadding
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.MapSnapshot
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.core.ScreenPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.maplibre.nativeffi.CameraOptions
import org.maplibre.nativeffi.ConstrainMode
import org.maplibre.nativeffi.EdgeInsets
import org.maplibre.nativeffi.FrameDemand
import org.maplibre.nativeffi.GeoJsonSourceOptions
import org.maplibre.nativeffi.LogicalExtent
import org.maplibre.nativeffi.LogicalSize
import org.maplibre.nativeffi.MapHandle
import org.maplibre.nativeffi.MapMode
import org.maplibre.nativeffi.MapOptions
import org.maplibre.nativeffi.MapProjectionHandle
import org.maplibre.nativeffi.MapViewportOptions
import org.maplibre.nativeffi.OffscreenDescriptor
import org.maplibre.nativeffi.PremultipliedRgba8Image
import org.maplibre.nativeffi.RenderDriverKind
import org.maplibre.nativeffi.RenderResult
import org.maplibre.nativeffi.RenderSessionAttachOptions
import org.maplibre.nativeffi.RenderSessionHandle
import org.maplibre.nativeffi.RuntimeEventHandler
import org.maplibre.nativeffi.RuntimeEventType
import org.maplibre.nativeffi.RuntimeHandle
import org.maplibre.nativeffi.StyleImageOptions
import org.maplibre.nativeffi.StyleLayerVisibility
import org.maplibre.nativeffi.StyleTransitionOptions
import org.maplibre.nativeffi.TextureReadbackResult
import org.maplibre.nativeffi.Wake
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import org.maplibre.nativeffi.CameraUpdate as NativeCameraUpdate
import org.maplibre.nativeffi.LatLng as NativeLatLng
import org.maplibre.nativeffi.ScreenPoint as NativeScreenPoint

/**
 * MapLibre draws into memory on a thread of its own, and Compose shows the picture. [draw] waits for it, so
 * that the map moves together with everything that Compose draws.
 *
 * The camera lives here and not in MapLibre, which takes orders but answers later. So it can be read
 * right after it was moved.
 *
 * @param scope Runs on the main thread with the frames of Compose, as long as the map is shown.
 */
internal class DesktopMapLibrePlatform private constructor(
    private val runtime: RuntimeHandle,
    val map: MapHandle,
    private val scope: CoroutineScope,
    private var width: Double,
    private var height: Double,
    private val density: Float,
    initialCamera: CameraPosition,
) : MapLibrePlatform {
    override var listener: MapLibrePlatform.Listener? = null
    private lateinit var session: RenderSessionHandle

    /** The same as [cameraPosition], for those who want to follow it. */
    var shownPosition: CameraPosition by mutableStateOf(initialCamera)
        private set
    override val cameraPosition: CameraPosition get() = shownPosition
    private var limits = CameraLimits.None
    private var animation: Job? = null
    private var projection: MapProjectionHandle? = null

    var gestures: MapSettings by mutableStateOf(MapSettings())
        private set
    var edges: MapPadding by mutableStateOf(MapPadding.Zero)
        private set

    /** The names of those who made the map, as the style gives them, in HTML. */
    var credits: List<String> by mutableStateOf(emptyList())
        private set

    /** Changes when there is something new to draw. */
    private var revision: Int by mutableIntStateOf(0)
    private val finishedFrames = Semaphore(0)

    @Volatile
    private var isOutdated = true
    private var isDrawing = false
    private var pixels: TextureReadbackResult? = null
    private var picture: Image? = null
    private var styleUrl: String? = null
    private var layersOfStyle: List<BaseLayer> = emptyList()

    private suspend fun start() {
        runtime.setEventHandler(
            RuntimeEventHandler { events ->
                val types = events.filter { it.source == map.id }.map { it.type }
                if (RuntimeEventType.MAP_STYLE_LOADED in types) scope.launch { onStyleLoaded() }
                if (RuntimeEventType.MAP_SOURCE_CHANGED in types) scope.launch { readCredits() }
            },
        ).await()
        // The camera stays where it is put, see within().
        map.discarding.setViewportOptions(MapViewportOptions(constrainMode = ConstrainMode.NONE))
        session = map.attachOffscreen(
            OffscreenDescriptor(logicalSize(width, height)),
            RenderSessionAttachOptions(
                driver = RenderDriverKind.CORE_WORKER,
                frameWake = Wake {
                    finishedFrames.release()
                    scope.launch { if (isDrawing) revision++ }
                },
                redrawWake = Wake {
                    isOutdated = true
                    scope.launch { revision++ }
                },
            ),
        )
        session.ready.await()
        show(cameraPosition)
    }

    /** Gives back everything. Does not wait, because the threads of MapLibre finish by themselves. */
    fun close() {
        animation?.cancel()
        projection?.release()
        session.dispose()
        map.dispose()
        runtime.dispose()
    }

    fun resize(width: Double, height: Double) {
        if (width == this.width && height == this.height) return
        this.width = width
        this.height = height
        session.discarding.resize(logicalSize(width, height))
        show(cameraPosition)
        listener?.onCameraMove()
        listener?.onCameraIdle()
    }

    private suspend fun onStyleLoaded() {
        // The event may belong to a style that was replaced meanwhile.
        if (map.getStyleUrl().await() != styleUrl) return
        // Otherwise a marker fades between its old and its new icon and shows both for a moment.
        change { it.setStyleTransitionOptions(StyleTransitionOptions(enablePlacementTransitions = false)) }
        layersOfStyle = map.listStyleLayers().await()
            .filter { it.visibility != StyleLayerVisibility.NONE && it.type in listOf("symbol", "circle") }
            .map { BaseLayer(it.id, it.sourceLayer, isSymbol = it.type == "symbol") }
        listener?.onStyleLoaded()
        readCredits()
    }

    private suspend fun readCredits() {
        credits = map.listStyleSources().await().map { it.attribution }.filter { it.isNotBlank() }.distinct()
    }

    private inline fun change(order: (org.maplibre.nativeffi.MapDiscarding) -> Unit) {
        order(map.discarding)
        isOutdated = true
        revision++
    }

    /**
     * The newest picture of the map, for the draw phase. If MapLibre takes too long, for example while it reads
     * many new tiles, this is the last one, and the next comes as soon as it is ready.
     */
    fun draw(): Image? {
        // Draws again when this changes.
        revision
        if (isOutdated && !isDrawing) {
            isOutdated = false
            isDrawing = true
            finishedFrames.drainPermits()
            session.demandFrame(FrameDemand())
        }
        if (isDrawing && finishedFrames.tryAcquire(PATIENCE_MILLIS, TimeUnit.MILLISECONDS)) takePicture()
        return picture
    }

    private fun takePicture() {
        val results = session.drainFrameResults().map { it.disposition }
        if (results.isEmpty()) return
        isDrawing = false
        if (RenderResult.RENDERED !in results) return
        val new = runBlocking { withTimeoutOrNull(READ_TIMEOUT_MILLIS) { session.readTexture().await() } } ?: return
        pixels = new
        val info =
            ImageInfo(new.info.width.toInt(), new.info.height.toInt(), ColorType.RGBA_8888, ColorAlphaType.OPAQUE)
        picture?.close()
        picture = Image.makeRaster(info, new.data, new.info.stride.toInt())
    }

    override suspend fun snapshot(): MapSnapshot? {
        // Two frames, so that everything that has just changed is on it.
        repeat(2) { withFrame() }
        val pixels = pixels ?: return null
        val width = pixels.info.width.toInt()
        val height = pixels.info.height.toInt()
        val stride = pixels.info.stride.toInt()
        val data = pixels.data
        val colors = IntArray(width * height) { i ->
            val at = i / width * stride + i % width * 4
            0xFF shl 24 or (data[at].toInt() and 0xFF shl 16) or (data[at + 1].toInt() and 0xFF shl 8) or
                (data[at + 2].toInt() and 0xFF)
        }
        return MapSnapshot(colors, width, height, density)
    }

    private suspend fun withFrame() = scope.launch { withFrameMillis {} }.join()

    override fun applyGestures(settings: MapSettings) {
        gestures = settings
    }

    override fun setLimits(limits: CameraLimits) {
        this.limits = limits
    }

    override fun setPadding(padding: MapPadding) {
        edges = padding
        show(cameraPosition)
    }

    override fun moveCamera(update: CameraUpdate) {
        animation?.cancel()
        listener?.onCameraMoveStarted(byGesture = false)
        show(update.toPosition())
        listener?.onCameraMove()
        listener?.onCameraIdle()
    }

    override suspend fun animateCamera(update: CameraUpdate, durationMillis: Int) {
        val from = cameraPosition
        val to = update.toPosition()
        val job = startMoving(byGesture = false) { millis ->
            val progress = (millis.toDouble() / durationMillis).coerceAtMost(1.0)
            show(from.towards(to, progress * progress * (3 - 2 * progress)))
            progress < 1
        }
        try {
            job.join()
        } finally {
            job.cancel()
        }
    }

    /** Calls [frame] with the time since the start until it returns false or the camera is moved otherwise. */
    private fun startMoving(byGesture: Boolean, frame: (millis: Long) -> Boolean): Job {
        animation?.cancel()
        return scope.launch {
            listener?.onCameraMoveStarted(byGesture)
            val start = withFrameMillis { it }
            try {
                while (withFrameMillis { now -> frame(now - start).also { listener?.onCameraMove() } }) Unit
            } finally {
                listener?.onCameraIdle()
            }
        }.also { animation = it }
    }

    /** The user takes the camera. Calls [endGesture] when they let go. */
    fun startGesture() {
        animation?.cancel()
        listener?.onCameraMoveStarted(byGesture = true)
    }

    fun moveByGesture(position: CameraPosition) {
        show(position)
        listener?.onCameraMove()
    }

    fun endGesture() {
        listener?.onCameraIdle()
    }

    /** Goes on without fingers, such as after a flick. */
    fun glide(frame: (millis: Long) -> Boolean) {
        startMoving(byGesture = true, frame)
    }

    private fun CameraUpdate.toPosition() = when (this) {
        is CameraUpdate.To -> position
        is CameraUpdate.Fit -> positionIn(width, height, edges)
    }

    private fun show(position: CameraPosition) {
        shownPosition = position.within(limits, width, height)
        projection?.release()
        projection = null
        change { it.updateCamera(NativeCameraUpdate(camera = cameraPosition.toOptions())) }
    }

    private fun CameraPosition.toOptions() = CameraOptions(
        center = NativeLatLng(target.latitude, target.longitude),
        padding = with(edges) { EdgeInsets(top = top, left = left, bottom = bottom, right = right) },
        zoom = zoom - ZOOM_OFFSET,
        bearing = bearing,
        pitch = tilt,
    )

    private fun projection(): MapProjectionHandle = projection ?: run {
        val view = map.getSnapshot().view
        val extent = LogicalExtent(width.toLogical(), height.toLogical(), density.toDouble())
        MapProjectionHandle.create(view.copy(extent = extent)).also {
            it.setCamera(cameraPosition.toOptions())
            projection = it
        }
    }

    override fun toScreen(position: LatLng): ScreenPoint {
        // The copy of the world that is closest to the middle of the map.
        val center = cameraPosition.target.longitude
        val longitude = center + (position.longitude - center + 180).mod(360.0) - 180
        val point = projection().pixelForLatLng(NativeLatLng(position.latitude, longitude))
        return ScreenPoint(point.x, point.y)
    }

    override fun toLatLng(point: ScreenPoint): LatLng =
        projection().latLngForPixel(NativeScreenPoint(point.x, point.y)).let {
            LatLng(it.latitude.coerceIn(-90.0, 90.0), wrapLongitude(it.longitude))
        }

    override fun loadStyle(url: String) {
        styleUrl = url
        change { it.setStyleUrl(url) }
    }

    override fun baseLayers(): List<BaseLayer> = layersOfStyle

    override fun setVisible(layerId: String, isVisible: Boolean) = change {
        it.setStyleLayerProperty(layerId, "visibility", if (isVisible) "\"visible\"" else "\"none\"")
    }

    override fun addSource(id: String, geoJson: String, isImmediate: Boolean, hasGradient: Boolean) = change {
        it.addGeoJsonSource(id, GeoJsonSourceOptions(lineMetrics = hasGradient))
        it.setGeoJsonSourceSynchronousTiling(id, isImmediate)
        it.setGeoJsonSourceData(id, geoJson)
    }

    override fun addTileSource(id: String, tiles: MapObject.Tiles) =
        change { it.addStyleSourceJson(id, tiles.toSourceJson()) }

    override fun setSource(id: String, geoJson: String) = change { it.setGeoJsonSourceData(id, geoJson) }

    override fun removeSource(id: String) = change { it.removeStyleSource(id) }

    override fun addLayer(layer: StyleLayer, below: String?) = change { it.addStyleLayerJson(layer.toJson(), below) }

    override fun setLayer(layer: StyleLayer) = change {
        for ((name, value) in layer.properties()) it.setStyleLayerProperty(layer.id, name, "$value")
    }

    override fun removeLayer(id: String) = change { it.removeStyleLayer(id) }

    override fun addImage(id: String, image: MarkerIcon.Image) {
        val bytes = ByteArray(image.pixels.size * 4)
        image.pixels.forEachIndexed { i, pixel ->
            val alpha = pixel ushr 24
            for ((channel, shift) in COLOR_SHIFTS) {
                bytes[i * 4 + channel] = ((pixel shr shift and 0xFF) * alpha / 255).toByte()
            }
            bytes[i * 4 + 3] = alpha.toByte()
        }
        val native =
            PremultipliedRgba8Image(image.width.toUInt(), image.height.toUInt(), image.width.toUInt() * 4u, bytes)
        change { it.setStyleImage(id, native, StyleImageOptions(pixelRatio = image.density)) }
    }

    override fun removeImage(id: String) = change { it.removeStyleImage(id) }

    companion object {
        /** @param width In dp, like [height]. */
        suspend fun create(
            scope: CoroutineScope,
            width: Double,
            height: Double,
            density: Float,
            camera: CameraPosition,
        ): DesktopMapLibrePlatform {
            val runtime = RuntimeHandle.create().await()
            val extent = LogicalExtent(width.toLogical(), height.toLogical(), density.toDouble())
            val map = runtime.createMap(MapOptions(extent, mapMode = MapMode.CONTINUOUS))
            map.ready.await()
            return DesktopMapLibrePlatform(runtime, map, scope, width, height, density, camera).also { it.start() }
        }

        /** Half a frame of a slow screen. Waiting longer would hold up the app. */
        private const val PATIENCE_MILLIS = 9L
        private const val READ_TIMEOUT_MILLIS = 200L

        /** Where red, green and blue are in the bytes and in the pixel. */
        private val COLOR_SHIFTS = listOf(0 to 16, 1 to 8, 2 to 0)
    }
}

private fun logicalSize(width: Double, height: Double) = LogicalSize(width.toLogical(), height.toLogical())

/** Rather a bit too large than a gap at the edge. */
private fun Double.toLogical(): UInt = kotlin.math.ceil(this).toInt().coerceAtLeast(1).toUInt()
