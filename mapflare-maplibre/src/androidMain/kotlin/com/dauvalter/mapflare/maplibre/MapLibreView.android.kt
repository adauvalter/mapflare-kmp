package com.dauvalter.mapflare.maplibre

import android.graphics.Bitmap
import android.graphics.PointF
import android.os.Bundle
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.MotionEvent
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import com.dauvalter.mapflare.compose.NativeMapHost
import com.dauvalter.mapflare.compose.toMapSnapshot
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
import kotlinx.coroutines.suspendCancellableCoroutine
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.HeatmapLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.TransitionOptions
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.RasterSource
import org.maplibre.android.style.sources.TileSet
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import org.maplibre.android.camera.CameraPosition as MapLibreCameraPosition

/** The native map, for anything the common API does not cover. */
public val MapLibreEngine.nativeMap: MapLibreMap get() = (platform as AndroidMapLibrePlatform).map

@Composable
internal actual fun MapLibreView(
    initialCamera: CameraPosition,
    onCreated: (MapLibrePlatform) -> Unit,
    modifier: Modifier,
) {
    NativeMapHost(
        createView = { context ->
            MapLibre.getInstance(context)
            MapView(context, MapLibreMapOptions.createFromAttributes(context).camera(initialCamera.toMapLibre()))
        },
        onLifecycle = MapView::onLifecycle,
        createEngine = { view, onReady ->
            view.getMapAsync { onReady(AndroidMapLibrePlatform(view, it)) }
        },
        onReady = onCreated,
        modifier = modifier,
    )
}

private fun MapView.onLifecycle(event: Lifecycle.Event) {
    when (event) {
        Lifecycle.Event.ON_CREATE -> onCreate(Bundle())
        Lifecycle.Event.ON_START -> onStart()
        Lifecycle.Event.ON_RESUME -> onResume()
        Lifecycle.Event.ON_PAUSE -> onPause()
        Lifecycle.Event.ON_STOP -> onStop()
        Lifecycle.Event.ON_DESTROY -> onDestroy()
        Lifecycle.Event.ON_ANY -> Unit
    }
}

internal class AndroidMapLibrePlatform(private val view: MapView, val map: MapLibreMap) : MapLibrePlatform {
    private val density = view.resources.displayMetrics.density
    override var listener: MapLibrePlatform.Listener? = null
    private var style: Style? = null

    /** Whether the finger on the map moves a marker. */
    private var isDragging = false
    private val widestZoom = map.minZoomLevel
    private val closestZoom = map.maxZoomLevel

    private val ornaments = with(map.uiSettings) {
        listOf(
            Ornament(compassMarginLeft, compassMarginTop, compassMarginRight, compassMarginBottom, ::setCompassMargins),
            Ornament(logoMarginLeft, logoMarginTop, logoMarginRight, logoMarginBottom, ::setLogoMargins),
            Ornament(
                attributionMarginLeft,
                attributionMarginTop,
                attributionMarginRight,
                attributionMarginBottom,
                ::setAttributionMargins,
            ),
        )
    }

    /** The compass, the logo or the credits with the margins they have without padding. */
    private class Ornament(
        val start: Int,
        val top: Int,
        val end: Int,
        val bottom: Int,
        val set: (Int, Int, Int, Int) -> Unit,
    ) {
        /** The SDK calls the sides left and right, but swaps them when the layout runs from right to left. */
        fun setMargins(padding: IntArray, isRightToLeft: Boolean) {
            val (left, top, right, bottom) = padding
            val (startPadding, endPadding) = if (isRightToLeft) right to left else left to right
            set(start + startPadding, this.top + top, end + endPadding, this.bottom + bottom)
        }
    }

    private val loadedStyle: Style get() = checkNotNull(style) { "The style has not loaded yet" }

    init {
        map.addOnCameraMoveStartedListener { reason ->
            listener?.onCameraMoveStarted(reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE)
        }
        map.addOnCameraMoveListener { listener?.onCameraMove() }
        map.addOnCameraIdleListener { listener?.onCameraIdle() }
        map.addOnMapClickListener { position ->
            listener?.onTap(toScreen(position))
            true
        }
        map.addOnMapLongClickListener { position ->
            isDragging = listener?.onLongPress(toScreen(position)) ?: false
            if (isDragging) letGoOfTheMap()
            true
        }
        view.setOnTouchListener { _, event -> isDragging.also { if (it) onDragTouch(event) } }
    }

    /** The SDK has seen the finger go down, so without this it would wait for the rest. */
    private fun letGoOfTheMap() {
        val now = SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        view.onTouchEvent(cancel)
        cancel.recycle()
        view.parent?.requestDisallowInterceptTouchEvent(true)
    }

    private fun onDragTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE ->
                listener?.onDrag(ScreenPoint(event.x.toDouble() / density, event.y.toDouble() / density))

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
                listener?.onDragEnd()
            }
        }
    }

    override val cameraPosition: CameraPosition
        get() = with(map.cameraPosition) {
            CameraPosition(
                target = target?.toCore() ?: LatLng(0.0, 0.0),
                zoom = zoom + ZOOM_OFFSET,
                bearing = bearing,
                tilt = tilt,
            )
        }

    override fun applyGestures(settings: MapSettings) {
        with(map.uiSettings) {
            isCompassEnabled = settings.isCompassEnabled
            isScrollGesturesEnabled = settings.isScrollEnabled
            isZoomGesturesEnabled = settings.isZoomEnabled
            isRotateGesturesEnabled = settings.isRotateEnabled
            isTiltGesturesEnabled = settings.isTiltEnabled
        }
    }

    override fun setLimits(limits: CameraLimits) {
        map.setMinZoomPreference(limits.minZoom?.let { it - ZOOM_OFFSET }?.coerceAtLeast(0.0) ?: widestZoom)
        map.setMaxZoomPreference(limits.maxZoom?.let { it - ZOOM_OFFSET }?.coerceAtLeast(0.0) ?: closestZoom)
        map.setLatLngBoundsForCameraTarget(limits.bounds?.toMapLibre())
    }

    override fun setPadding(padding: MapPadding) {
        val edges = with(padding) { intArrayOf(left.toIntPx(), top.toIntPx(), right.toIntPx(), bottom.toIntPx()) }
        map.setPadding(edges[0], edges[1], edges[2], edges[3])
        // The SDK moves the camera target only.
        val isRightToLeft = view.layoutDirection == View.LAYOUT_DIRECTION_RTL
        for (ornament in ornaments) ornament.setMargins(edges, isRightToLeft)
    }

    override fun moveCamera(update: CameraUpdate) {
        map.cancelTransitions()
        map.moveCamera(update.toMapLibre())
    }

    override suspend fun animateCamera(update: CameraUpdate, durationMillis: Int) {
        suspendCancellableCoroutine { continuation ->
            val callback = object : MapLibreMap.CancelableCallback {
                override fun onFinish() = end()

                override fun onCancel() = end()

                private fun end() {
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
            map.easeCamera(update.toMapLibre(), durationMillis, callback)
            continuation.invokeOnCancellation { map.cancelTransitions() }
        }
    }

    override suspend fun snapshot(): MapSnapshot? = suspendCancellableCoroutine { continuation ->
        map.snapshot { if (continuation.isActive) continuation.resume(it.toMapSnapshot(density)) }
    }

    override fun toScreen(position: LatLng): ScreenPoint = toScreen(position.toMapLibre())

    private fun toScreen(position: MapLibreLatLng): ScreenPoint {
        val point = map.projection.toScreenLocation(position)
        return ScreenPoint(point.x.toDouble() / density, point.y.toDouble() / density)
    }

    override fun toLatLng(point: ScreenPoint): LatLng =
        map.projection.fromScreenLocation(PointF(point.x.toPx(), point.y.toPx())).toCore()

    override fun loadStyle(url: String) {
        style = null
        map.setStyle(url) {
            style = it
            // Otherwise a marker fades between its old and its new icon and shows both for a moment.
            it.transition = TransitionOptions(it.transition.duration, it.transition.delay, false)
            listener?.onStyleLoaded()
        }
    }

    override fun baseLayers(): List<BaseLayer> = loadedStyle.layers
        .filter { it.visibility.value != Property.NONE }
        .mapNotNull { layer ->
            when (layer) {
                is SymbolLayer -> BaseLayer(layer.id, layer.sourceLayer, isSymbol = true)
                is CircleLayer -> BaseLayer(layer.id, layer.sourceLayer, isSymbol = false)
                else -> null
            }
        }

    override fun setVisible(layerId: String, isVisible: Boolean) {
        val visibility = if (isVisible) Property.VISIBLE else Property.NONE
        checkNotNull(loadedStyle.getLayer(layerId)).setProperties(PropertyFactory.visibility(visibility))
    }

    override fun addSource(id: String, geoJson: String, isImmediate: Boolean, hasGradient: Boolean) {
        val options = GeoJsonOptions().withSynchronousUpdate(isImmediate).withLineMetrics(hasGradient)
        loadedStyle.addSource(GeoJsonSource(id, geoJson, options))
    }

    override fun addTileSource(id: String, tiles: MapObject.Tiles) {
        val set = TileSet("2.2.0", tiles.url)
        set.minZoom = tiles.minZoom.toFloat()
        set.maxZoom = tiles.maxZoom.toFloat()
        loadedStyle.addSource(RasterSource(id, set, TILE_SIZE))
    }

    override fun setSource(id: String, geoJson: String) {
        (loadedStyle.getSource(id) as GeoJsonSource).setGeoJson(geoJson)
    }

    override fun removeSource(id: String) {
        loadedStyle.removeSource(id)
    }

    override fun addLayer(layer: StyleLayer, below: String?) {
        val native = when (layer) {
            is StyleLayer.Line -> LineLayer(layer.id, layer.source)
            is StyleLayer.Fill -> FillLayer(layer.id, layer.source)
            is StyleLayer.Raster -> RasterLayer(layer.id, layer.source)
            is StyleLayer.Heat -> HeatmapLayer(layer.id, layer.source)
            is StyleLayer.Circles -> CircleLayer(layer.id, layer.source)
            is StyleLayer.Markers -> SymbolLayer(layer.id, layer.source).withFilter(Expression.raw(layer.filter))
        }
        native.set(layer)
        if (below == null) loadedStyle.addLayer(native) else loadedStyle.addLayerBelow(native, below)
    }

    override fun setLayer(layer: StyleLayer) = checkNotNull(loadedStyle.getLayer(layer.id)).set(layer)

    override fun removeLayer(id: String) {
        loadedStyle.removeLayer(id)
    }

    /** The SDK reads the size in dp from the density of the bitmap. */
    override fun addImage(id: String, image: MarkerIcon.Image) {
        val bitmap = Bitmap.createBitmap(image.pixels, image.width, image.height, Bitmap.Config.ARGB_8888)
        bitmap.density = (image.density * DisplayMetrics.DENSITY_DEFAULT).roundToInt()
        loadedStyle.addImage(id, bitmap)
    }

    override fun removeImage(id: String) = loadedStyle.removeImage(id)

    private fun Layer.set(layer: StyleLayer) {
        when (layer) {
            is StyleLayer.Line -> setProperties(
                PropertyFactory.lineColor(layer.color.argb),
                PropertyFactory.lineWidth(layer.width.toFloat()),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineCap(
                    if (layer.hasRoundEnds) Property.LINE_CAP_ROUND else Property.LINE_CAP_BUTT,
                ),
                *listOfNotNull(layer.gradientExpression?.let { PropertyFactory.lineGradient(Expression.raw(it)) })
                    .toTypedArray(),
            )

            is StyleLayer.Heat -> setProperties(
                PropertyFactory.heatmapRadius(layer.radius.toFloat()),
                PropertyFactory.heatmapWeight(Expression.raw(MarkerProperty.WEIGHT_EXPRESSION)),
                PropertyFactory.heatmapIntensity(Expression.raw(layer.intensityExpression)),
                PropertyFactory.heatmapColor(Expression.raw(layer.colorExpression)),
                PropertyFactory.heatmapOpacity(layer.alpha),
            )

            is StyleLayer.Raster -> setProperties(PropertyFactory.rasterOpacity(layer.alpha))

            is StyleLayer.Circles -> setProperties(
                PropertyFactory.circleRadius(layer.innerRadius.toFloat()),
                PropertyFactory.circleColor(Expression.raw(MarkerProperty.COLOR_EXPRESSION)),
                PropertyFactory.circleStrokeColor(layer.strokeColor.argb),
                PropertyFactory.circleStrokeWidth(layer.strokeWidth.toFloat()),
            )

            is StyleLayer.Fill -> setProperties(
                PropertyFactory.fillColor(layer.color.argb),
                // The outline has a layer of its own.
                PropertyFactory.fillAntialias(false),
            )

            is StyleLayer.Markers -> setProperties(
                PropertyFactory.iconImage(Expression.raw(MarkerProperty.IMAGE_EXPRESSION)),
                PropertyFactory.iconOpacity(Expression.raw(MarkerProperty.OPACITY_EXPRESSION)),
                PropertyFactory.iconOffset(Expression.raw(MarkerProperty.OFFSET_EXPRESSION)),
                PropertyFactory.iconRotate(Expression.raw(MarkerProperty.ROTATION_EXPRESSION)),
                PropertyFactory.iconRotationAlignment(layer.alignment),
                PropertyFactory.iconPitchAlignment(layer.alignment),
                PropertyFactory.symbolSortKey(Expression.raw(MarkerProperty.ORDER_EXPRESSION)),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            )
        }
    }

    private fun Double.toPx(): Float = (this * density).toFloat()

    private fun Double.toIntPx(): Int = toPx().roundToInt()

    private fun CameraUpdate.toMapLibre() = CameraUpdateFactory.newCameraPosition(
        when (this) {
            is CameraUpdate.To -> position.toMapLibre()
            is CameraUpdate.Fit -> toCameraPosition()
        },
    )

    /** The SDK's own update for bounds replaces the padding of the map instead of adding to it. */
    private fun CameraUpdate.Fit.toCameraPosition(): MapLibreCameraPosition {
        val edges = map.padding.map { it + padding.toIntPx() }.toIntArray()
        val fitted =
            checkNotNull(map.getCameraForLatLngBounds(bounds.toMapLibre(), edges, 0.0, 0.0)) {
                "$bounds do not fit the map"
            }
        return MapLibreCameraPosition.Builder().target(fitted.target).zoom(fitted.zoom).bearing(0.0).tilt(0.0).build()
    }
}

private typealias MapLibreLatLng = org.maplibre.android.geometry.LatLng

private fun LatLng.toMapLibre() = MapLibreLatLng(latitude, longitude)

private fun MapLibreLatLng.toCore() = LatLng(latitude.coerceIn(-90.0, 90.0), wrapLongitude(longitude))

private fun CameraPosition.toMapLibre(): MapLibreCameraPosition = MapLibreCameraPosition
    .Builder()
    .target(target.toMapLibre())
    .zoom(zoom - ZOOM_OFFSET)
    .bearing(bearing)
    .tilt(tilt)
    .build()

private fun com.dauvalter.mapflare.core.LatLngBounds.toMapLibre() = LatLngBounds.from(
    northeast.latitude,
    northeast.longitude + if (crossesAntimeridian) 360.0 else 0.0,
    southwest.latitude,
    southwest.longitude,
)
