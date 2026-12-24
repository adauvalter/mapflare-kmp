package com.dauvalter.mapflare.google

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Point
import com.dauvalter.mapflare.compose.toMapSnapshot
import com.dauvalter.mapflare.core.CameraLimits
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LineDash
import com.dauvalter.mapflare.core.MapColor
import com.dauvalter.mapflare.core.MapColorScheme
import com.dauvalter.mapflare.core.MapEngine
import com.dauvalter.mapflare.core.MapEngineListener
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MapPadding
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.MapSnapshot
import com.dauvalter.mapflare.core.MapType
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.core.MarkerImageCache
import com.dauvalter.mapflare.core.ScreenPoint
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.PatternItem
import com.google.android.gms.maps.model.Polygon
import com.google.android.gms.maps.model.PolygonOptions
import com.google.android.gms.maps.model.Polyline
import com.google.android.gms.maps.model.PolylineOptions
import com.google.android.gms.maps.model.StrokeStyle
import com.google.android.gms.maps.model.StyleSpan
import com.google.android.gms.maps.model.TileOverlay
import com.google.android.gms.maps.model.TileOverlayOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** @property nativeMap The native map, for anything the common API does not cover. */
public class GoogleMapEngine internal constructor(
    public val nativeMap: GoogleMap,
    private val density: Float,
    private val styles: GoogleMapStyles = GoogleMapStyles(),
    isSystemDark: Boolean = false,
) : MapEngine {
    private val map = nativeMap

    /** Follows the device. Matters only for [MapColorScheme.System]. */
    internal var isSystemDark: Boolean = isSystemDark
        set(value) {
            if (field == value) return
            field = value
            settings?.let(::applyStyle)
        }
    private var settings: MapSettings? = null
    private var style: String? = null
    private var limits = CameraLimits.None
    private val natives = HashMap<String, Any>()
    private val images = MarkerImageCache { it.toDescriptor() }

    override val cameraPosition: CameraPosition get() = map.cameraPosition.toCore()

    override fun setListener(listener: MapEngineListener?) {
        if (listener == null) {
            map.setOnCameraMoveStartedListener(null)
            map.setOnCameraMoveListener(null)
            map.setOnCameraIdleListener(null)
            map.setOnMapClickListener(null)
            map.setOnMapLongClickListener(null)
            map.setOnMarkerClickListener(null)
            map.setOnMarkerDragListener(null)
            map.setOnPolylineClickListener(null)
            map.setOnPolygonClickListener(null)
            return
        }
        map.setOnCameraMoveStartedListener { reason ->
            listener.onCameraMoveStarted(reason == GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE)
        }
        map.setOnCameraMoveListener { listener.onCameraMove(cameraPosition) }
        map.setOnCameraIdleListener { listener.onCameraIdle(cameraPosition) }
        map.setOnMapClickListener { listener.onMapClick(it.toCore()) }
        map.setOnMapLongClickListener { listener.onMapLongClick(it.toCore()) }
        map.setOnPolylineClickListener { listener.onObjectClick(it.tag as String) }
        map.setOnPolygonClickListener { listener.onObjectClick(it.tag as String) }
        map.setOnMarkerClickListener { marker ->
            val obj = marker.tag as MapObject.Marker
            if (obj.clickable) listener.onObjectClick(obj.id) else marker.showInfoWindow()
            // Consumed, so that the SDK does not also recentre the camera on the marker.
            true
        }
        map.setOnMarkerDragListener(
            object : GoogleMap.OnMarkerDragListener {
                override fun onMarkerDragStart(marker: Marker) {
                    listener.onMarkerDragStart(marker.id())
                    listener.onMarkerDrag(marker.id(), marker.position.toCore())
                }

                override fun onMarkerDrag(marker: Marker) = listener.onMarkerDrag(marker.id(), marker.position.toCore())

                override fun onMarkerDragEnd(marker: Marker) =
                    listener.onMarkerDragEnd(marker.id(), marker.position.toCore())

                private fun Marker.id() = (tag as MapObject.Marker).id
            },
        )
    }

    override fun applySettings(settings: MapSettings) {
        map.mapType = when (settings.mapType) {
            MapType.Standard -> GoogleMap.MAP_TYPE_NORMAL
            MapType.Satellite -> GoogleMap.MAP_TYPE_SATELLITE
            MapType.Hybrid -> GoogleMap.MAP_TYPE_HYBRID
            MapType.Terrain -> GoogleMap.MAP_TYPE_TERRAIN
        }
        map.mapColorScheme = when (settings.colorScheme) {
            MapColorScheme.System -> com.google.android.gms.maps.model.MapColorScheme.FOLLOW_SYSTEM
            MapColorScheme.Light -> com.google.android.gms.maps.model.MapColorScheme.LIGHT
            MapColorScheme.Dark -> com.google.android.gms.maps.model.MapColorScheme.DARK
        }
        map.isTrafficEnabled = settings.isTrafficEnabled
        with(map.uiSettings) {
            isCompassEnabled = settings.isCompassEnabled
            isScrollGesturesEnabled = settings.isScrollEnabled
            isZoomGesturesEnabled = settings.isZoomEnabled
            isRotateGesturesEnabled = settings.isRotateEnabled
            isTiltGesturesEnabled = settings.isTiltEnabled
            isMapToolbarEnabled = false
        }
        applyStyle(settings)
        applyLimits(settings.cameraLimits)
    }

    private fun applyStyle(settings: MapSettings) {
        this.settings = settings
        val json = styles.jsonFor(settings, isSystemDark)
        if (json == style) return
        style = json
        map.setMapStyle(json?.let(::MapStyleOptions))
    }

    private fun applyLimits(new: CameraLimits) {
        if (new == limits) return
        limits = new
        val position = cameraPosition
        map.resetMinMaxZoomPreference()
        new.minZoom?.let { map.setMinZoomPreference(it.toFloat()) }
        new.maxZoom?.let { map.setMaxZoomPreference(it.toFloat()) }
        map.setLatLngBoundsForCameraTarget(new.bounds?.toGoogle())
        if (new.coerce(position) != position) moveCamera(CameraUpdate.To(position))
    }

    override fun setPadding(padding: MapPadding) {
        val position = cameraPosition
        with(padding) {
            map.setPadding(
                left.toPx().roundToInt(),
                top.toPx().roundToInt(),
                right.toPx().roundToInt(),
                bottom.toPx().roundToInt(),
            )
        }
        moveCamera(CameraUpdate.To(position))
    }

    override fun moveCamera(update: CameraUpdate) {
        map.stopAnimation()
        map.moveCamera(limits.coerce(update).toGoogle())
    }

    override suspend fun animateCamera(update: CameraUpdate, durationMillis: Int) {
        if (durationMillis <= 0) return moveCamera(update)
        suspendCancellableCoroutine { continuation ->
            val callback = object : GoogleMap.CancelableCallback {
                override fun onFinish() = end()

                override fun onCancel() = end()

                private fun end() {
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
            map.animateCamera(limits.coerce(update).toGoogle(), durationMillis, callback)
            continuation.invokeOnCancellation { map.stopAnimation() }
        }
    }

    override fun addObject(obj: MapObject) {
        natives[obj.id] = when (obj) {
            is MapObject.Marker ->
                checkNotNull(map.addMarker(MarkerOptions().position(obj.position.toGoogle()))).also { it.set(obj) }

            is MapObject.Polyline -> map.addPolyline(PolylineOptions()).also { it.set(obj) }

            // The SDK refuses to add a polygon without points.
            is MapObject.Polygon ->
                map.addPolygon(PolygonOptions().addAll(obj.points.toGoogle())).also { it.set(obj) }

            is MapObject.Tiles ->
                checkNotNull(map.addTileOverlay(TileOverlayOptions().tileProvider(UrlTileProvider(obj))))
                    .also { it.set(obj.alpha, TILES_Z_INDEX + obj.zIndex) }

            is MapObject.HeatMap ->
                checkNotNull(map.addTileOverlay(TileOverlayOptions().tileProvider(HeatTileProvider(obj))))
                    .also { it.set(obj.alpha, HEAT_MAPS_Z_INDEX + obj.zIndex) }

            is MapObject.Points ->
                checkNotNull(map.addTileOverlay(TileOverlayOptions().tileProvider(PointTileProvider(obj, density))))
                    .also { it.set(1f, obj.zIndex) }
        }
    }

    override fun updateObject(old: MapObject, new: MapObject) {
        val native = natives.getValue(new.id)
        when (new) {
            is MapObject.Tiles -> if (new.copy(alpha = (old as MapObject.Tiles).alpha, zIndex = old.zIndex) == old) {
                (native as TileOverlay).set(new.alpha, TILES_Z_INDEX + new.zIndex)
            } else {
                replace(old, new)
            }

            is MapObject.HeatMap ->
                if (new.copy(alpha = (old as MapObject.HeatMap).alpha, zIndex = old.zIndex) == old) {
                    (native as TileOverlay).set(new.alpha, HEAT_MAPS_Z_INDEX + new.zIndex)
                } else {
                    replace(old, new)
                }

            is MapObject.Points -> if (new.copy(zIndex = old.zIndex) == old) {
                (native as TileOverlay).set(1f, new.zIndex)
            } else {
                replace(old, new)
            }

            is MapObject.Marker -> (native as Marker).set(new, old as MapObject.Marker)

            is MapObject.Polyline -> (native as Polyline).set(new)

            is MapObject.Polygon -> (native as Polygon).set(new)
        }
    }

    override fun removeObject(obj: MapObject) {
        ((obj as? MapObject.Marker)?.icon as? MarkerIcon.Image)?.let(images::release)
        when (val native = natives.remove(obj.id)) {
            is Marker -> native.remove()
            is Polyline -> native.remove()
            is Polygon -> native.remove()
            is TileOverlay -> native.remove()
        }
    }

    override suspend fun snapshot(): MapSnapshot? = suspendCancellableCoroutine { continuation ->
        map.snapshot { if (continuation.isActive) continuation.resume(it?.toMapSnapshot(density)) }
    }

    override fun toScreen(position: LatLng): ScreenPoint {
        val point = map.projection.toScreenLocation(position.toGoogle())
        return ScreenPoint(point.x.toDouble() / density, point.y.toDouble() / density)
    }

    @Suppress("UNNECESSARY_SAFE_CALL") // Null in practice when the point is above the horizon.
    override fun toLatLng(point: ScreenPoint): LatLng? =
        map.projection.fromScreenLocation(Point(point.x.toPx().roundToInt(), point.y.toPx().roundToInt()))?.toCore()

    private fun Marker.set(new: MapObject.Marker, old: MapObject.Marker? = null) {
        tag = new
        // The SDK already shows a dragged marker there. Setting it again would fight with the finger.
        if (new.position.toGoogle() != position) position = new.position.toGoogle()
        title = new.title
        snippet = new.snippet
        alpha = new.alpha
        zIndex = new.zIndex
        val canTurn = new.icon is MarkerIcon.Image
        rotation = if (canTurn) new.rotation else 0f
        isFlat = canTurn && new.isFlat
        isDraggable = new.isDraggable
        if (old?.icon != new.icon) {
            when (val icon = new.icon) {
                is MarkerIcon.Pin -> {
                    setIcon(icon.toDescriptor())
                    setAnchor(0.5f, 1f)
                }

                is MarkerIcon.Image -> {
                    setIcon(images.acquire(icon))
                    setAnchor(icon.anchor.x, icon.anchor.y)
                }
            }
            (old?.icon as? MarkerIcon.Image)?.let(images::release)
        }
        if (isInfoWindowShown) showInfoWindow()
    }

    private fun replace(old: MapObject, new: MapObject) {
        removeObject(old)
        addObject(new)
    }

    private fun TileOverlay.set(alpha: Float, newZIndex: Float) {
        transparency = 1 - alpha
        zIndex = newZIndex
    }

    private fun Polyline.set(new: MapObject.Polyline) {
        tag = new.id
        points = new.points.toGoogle()
        color = new.color.argb
        setSpans(new.colors?.zipWithNext { from, to -> from.blendInto(to) }.orEmpty())
        width = new.width.toPx()
        pattern = new.dash?.toPattern()
        zIndex = new.zIndex
        isClickable = new.clickable
    }

    private fun Polygon.set(new: MapObject.Polygon) {
        tag = new.id
        points = new.points.toGoogle()
        holes = new.holes.map { it.toGoogle() }
        fillColor = new.fillColor.argb
        strokeColor = new.strokeColor.argb
        strokeWidth = new.strokeWidth.toPx()
        zIndex = new.zIndex
        isClickable = new.clickable
    }

    /** The SDK shows a bitmap pixel for pixel, so one made for another density is scaled. */
    private fun MarkerIcon.Image.toDescriptor(): BitmapDescriptor {
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        val scale = this@GoogleMapEngine.density / density
        val sized = if (scale == 1f) {
            bitmap
        } else {
            bitmap.scale((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
        }
        return BitmapDescriptorFactory.fromBitmap(sized)
    }

    private fun Bitmap.scale(width: Int, height: Int) = Bitmap.createScaledBitmap(this, width, height, true)

    private fun LineDash.toPattern(): List<PatternItem> = listOf(Dash(length.toPx()), Gap(gap.toPx()))

    private fun Double.toPx(): Float = (this * density).toFloat()

    private fun CameraUpdate.toGoogle() = when (this) {
        is CameraUpdate.To -> CameraUpdateFactory.newCameraPosition(position.toGoogle())

        is CameraUpdate.Fit -> CameraUpdateFactory.newLatLngBounds(
            bounds.toGoogle(),
            padding.toPx().roundToInt(),
        )
    }
}

/**
 * The SDK orders tiles together with lines and areas, so they go below everything that has a sensible
 * index. Not lower, because a float would lose the steps between layers.
 */
private const val TILES_Z_INDEX = -10_000f
private const val HEAT_MAPS_Z_INDEX = -5_000f

/** One segment of a line. */
private fun MapColor.blendInto(other: MapColor) = StyleSpan(StrokeStyle.gradientBuilder(argb, other.argb).build())

/** The stock pin can only be recoloured by hue. */
private fun MarkerIcon.Pin.toDescriptor(): BitmapDescriptor {
    val color = color ?: return BitmapDescriptorFactory.defaultMarker()
    val hsv = FloatArray(3)
    Color.colorToHSV(color.argb, hsv)
    return BitmapDescriptorFactory.defaultMarker(hsv[0])
}

private typealias GoogleLatLng = com.google.android.gms.maps.model.LatLng
private typealias GoogleCameraPosition = com.google.android.gms.maps.model.CameraPosition

private fun LatLng.toGoogle() = GoogleLatLng(latitude, longitude)

private fun com.dauvalter.mapflare.core.LatLngBounds.toGoogle() =
    LatLngBounds(southwest.toGoogle(), northeast.toGoogle())

private fun List<LatLng>.toGoogle() = map { it.toGoogle() }

private fun GoogleLatLng.toCore() = LatLng(latitude, longitude)

internal fun CameraPosition.toGoogle() =
    GoogleCameraPosition(target.toGoogle(), zoom.toFloat(), tilt.toFloat(), bearing.toFloat())

private fun GoogleCameraPosition.toCore() =
    CameraPosition(target.toCore(), zoom.toDouble(), bearing.toDouble(), tilt.toDouble())
