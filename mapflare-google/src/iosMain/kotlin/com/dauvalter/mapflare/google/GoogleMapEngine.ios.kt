@file:OptIn(ExperimentalForeignApi::class)

package com.dauvalter.mapflare.google

import com.dauvalter.mapflare.compose.TileLoader
import com.dauvalter.mapflare.compose.loader
import com.dauvalter.mapflare.compose.takeMapSnapshot
import com.dauvalter.mapflare.compose.toUIImage
import com.dauvalter.mapflare.core.CameraLimits
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LatLngBounds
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
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.useContents
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreGraphics.CGPointMake
import platform.CoreLocation.CLLocationCoordinate2D
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.Foundation.NSNumber
import platform.QuartzCore.CATransaction
import platform.UIKit.UIColor
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UIImage
import platform.UIKit.UIScreen
import platform.UIKit.UIUserInterfaceStyle
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSCameraPosition
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSCameraUpdate
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSCoordinateBounds
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSLengthKind
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSMapStyle
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSMapView
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSMapViewDelegateProtocol
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSMarker
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSMutablePath
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSOverlay
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSPath
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSPolygon
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSPolyline
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSStrokeStyle
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSStyleSpan
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSStyleSpans
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSTileLayer
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSTileReceiverProtocol
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.animateWithCameraUpdate
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.kGMSTileLayerNoTile
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.kGMSTypeHybrid
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.kGMSTypeNormal
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.kGMSTypeSatellite
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.kGMSTypeTerrain
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.lengthOfKind
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.pow

/** @property nativeMap The native map, for anything the common API does not cover. Its delegate is taken. */
public class GoogleMapEngine internal constructor(
    public val nativeMap: GMSMapView,
    private val styles: GoogleMapStyles = GoogleMapStyles(),
    isSystemDark: Boolean = false,
) : MapEngine {
    private val mapView = nativeMap
    private var listener: MapEngineListener? = null
    private val overlays = HashMap<String, GMSOverlay>()
    private val images = MarkerImageCache { it.toUIImage() }
    private val clickableMarkers = HashSet<String>()
    private val tileLayers = HashMap<String, GMSTileLayer>()
    private val dashedLines = HashMap<String, MapObject.Polyline>()
    private var dashZoom = mapView.camera.zoom.toDouble()

    /** What is on screen now. During an animation `mapView.camera` may already be the destination. */
    private var visibleCamera: GMSCameraPosition = mapView.camera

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
    private val widestZoom = mapView.minZoom
    private val closestZoom = mapView.maxZoom

    // The map holds it weakly.
    private val delegate = MapDelegate(this)

    init {
        mapView.delegate = delegate
    }

    override val cameraPosition: CameraPosition get() = mapView.camera.toCore()

    override fun setListener(listener: MapEngineListener?) {
        this.listener = listener
    }

    override fun applySettings(settings: MapSettings) {
        mapView.mapType = when (settings.mapType) {
            MapType.Standard -> kGMSTypeNormal
            MapType.Satellite -> kGMSTypeSatellite
            MapType.Hybrid -> kGMSTypeHybrid
            MapType.Terrain -> kGMSTypeTerrain
        }
        mapView.overrideUserInterfaceStyle = when (settings.colorScheme) {
            MapColorScheme.System -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
            MapColorScheme.Light -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
            MapColorScheme.Dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
        }
        mapView.trafficEnabled = settings.isTrafficEnabled
        with(mapView.settings) {
            compassButton = settings.isCompassEnabled
            scrollGestures = settings.isScrollEnabled
            zoomGestures = settings.isZoomEnabled
            rotateGestures = settings.isRotateEnabled
            tiltGestures = settings.isTiltEnabled
        }
        applyStyle(settings)
        applyLimits(settings.cameraLimits)
    }

    private fun applyStyle(settings: MapSettings) {
        this.settings = settings
        val json = styles.jsonFor(settings, isSystemDark)
        if (json == style) return
        style = json
        mapView.mapStyle = json?.let { GMSMapStyle.styleWithJSONString(it, error = null) }
    }

    private fun applyLimits(new: CameraLimits) {
        if (new == limits) return
        limits = new
        val position = cameraPosition
        mapView.setMinZoom(new.minZoom?.toFloat() ?: widestZoom, maxZoom = new.maxZoom?.toFloat() ?: closestZoom)
        mapView.cameraTargetBounds = new.bounds?.toGoogle()
        if (new.coerce(position) != position) moveCamera(CameraUpdate.To(position))
    }

    /** The SDK shows it in its next frame, but already reckons with it when it fits bounds. */
    override fun setPadding(padding: MapPadding) {
        val position = cameraPosition
        mapView.padding = with(padding) { UIEdgeInsetsMake(top, left, bottom, right) }
        moveCamera(CameraUpdate.To(position))
    }

    override fun moveCamera(update: CameraUpdate) {
        mapView.moveCamera(limits.coerce(update).toGoogle())
        refreshDashes()
    }

    override suspend fun animateCamera(update: CameraUpdate, durationMillis: Int) {
        if (durationMillis <= 0) return moveCamera(update)
        suspendCancellableCoroutine { continuation ->
            CATransaction.begin()
            CATransaction.setAnimationDuration(durationMillis / 1000.0)
            CATransaction.setCompletionBlock { if (continuation.isActive) continuation.resume(Unit) }
            mapView.animateWithCameraUpdate(limits.coerce(update).toGoogle())
            CATransaction.commit()
            continuation.invokeOnCancellation { mapView.moveCamera(GMSCameraUpdate.setCamera(visibleCamera)) }
        }
    }

    override fun addObject(obj: MapObject) {
        val loader = when (obj) {
            is MapObject.Tiles -> obj.loader()

            is MapObject.HeatMap -> obj.loader()

            // The SDK enlarges the tiles of a whole zoom until the next one, so they are made for the middle between.
            is MapObject.Points -> obj.loader(UIScreen.mainScreen.scale.toFloat(), zoomAhead = -0.5)

            else -> null
        }
        if (loader != null) {
            tileLayers[obj.id] = LoadedTileLayer(loader).apply {
                tileSize = (TILE_SIZE * UIScreen.mainScreen.scale).toLong()
                setLook(obj)
                map = mapView
            }
            return
        }
        val overlay = when (obj) {
            is MapObject.Tiles, is MapObject.HeatMap, is MapObject.Points -> error("Tiles are no overlays")
            is MapObject.Marker -> GMSMarker()
            is MapObject.Polyline -> GMSPolyline()
            is MapObject.Polygon -> GMSPolygon()
        }
        overlays[obj.id] = overlay
        overlay.set(obj, old = null)
        overlay.map = mapView
    }

    override fun updateObject(old: MapObject, new: MapObject) {
        val isSameLayer = when (new) {
            is MapObject.Tiles -> new.copy(alpha = (old as MapObject.Tiles).alpha, zIndex = old.zIndex) == old
            is MapObject.HeatMap -> new.copy(alpha = (old as MapObject.HeatMap).alpha, zIndex = old.zIndex) == old
            is MapObject.Points -> new.copy(zIndex = old.zIndex) == old
            else -> return overlays.getValue(new.id).set(new, old)
        }
        if (isSameLayer) {
            tileLayers.getValue(new.id).setLook(new)
        } else {
            removeObject(old)
            addObject(new)
        }
    }

    /** The SDK orders them together with lines and areas. */
    private fun GMSTileLayer.setLook(obj: MapObject) {
        val index = (obj.zIndex * Z_INDEX_STEPS).toInt()
        when (obj) {
            is MapObject.Tiles -> {
                opacity = obj.alpha
                zIndex = TILES_Z_INDEX + index
            }

            is MapObject.HeatMap -> {
                opacity = obj.alpha
                zIndex = HEAT_MAPS_Z_INDEX + index
            }

            is MapObject.Points -> zIndex = index

            else -> Unit
        }
    }

    override fun removeObject(obj: MapObject) {
        dashedLines.remove(obj.id)
        clickableMarkers.remove(obj.id)
        ((obj as? MapObject.Marker)?.icon as? MarkerIcon.Image)?.let(images::release)
        overlays.remove(obj.id)?.map = null
        tileLayers.remove(obj.id)?.map = null
    }

    override suspend fun snapshot(): MapSnapshot? = mapView.takeMapSnapshot()

    override fun toScreen(position: LatLng): ScreenPoint? =
        mapView.projection.pointForCoordinate(position.toGoogle()).useContents {
            if (x.isFinite() && y.isFinite()) ScreenPoint(x, y) else null
        }

    override fun toLatLng(point: ScreenPoint): LatLng? =
        mapView.projection.coordinateForPoint(CGPointMake(point.x, point.y)).toCoreOrNull()

    /** The SDK animates overlay changes by default, which makes a marker moved every frame lag behind. */
    private fun GMSOverlay.set(new: MapObject, old: MapObject?) {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        userData = new.id
        zIndex = (new.zIndex * Z_INDEX_STEPS).toInt()
        when (new) {
            is MapObject.Marker -> (this as GMSMarker).setMarker(new, old as MapObject.Marker?)
            is MapObject.Polyline -> (this as GMSPolyline).setLine(new, old as MapObject.Polyline?)
            is MapObject.Polygon -> (this as GMSPolygon).setArea(new, old as MapObject.Polygon?)
            is MapObject.Tiles, is MapObject.HeatMap, is MapObject.Points -> error("Tiles are no overlays")
        }
        CATransaction.commit()
    }

    private fun GMSMarker.setMarker(new: MapObject.Marker, old: MapObject.Marker?) {
        position = new.position.toGoogle()
        title = new.title
        snippet = new.snippet
        opacity = new.alpha
        val canTurn = new.icon is MarkerIcon.Image
        rotation = if (canTurn) new.rotation.toDouble() else 0.0
        flat = canTurn && new.isFlat
        draggable = new.isDraggable
        // Every marker stays tappable for the SDK, because a tap may show its callout.
        if (new.clickable) clickableMarkers.add(new.id) else clickableMarkers.remove(new.id)
        if (old?.icon != new.icon) {
            when (val newIcon = new.icon) {
                is MarkerIcon.Pin -> {
                    icon = newIcon.color?.let { GMSMarker.markerImageWithColor(it.toUIColor()) }
                    groundAnchor = CGPointMake(0.5, 1.0)
                }

                is MarkerIcon.Image -> {
                    icon = images.acquire(newIcon)
                    groundAnchor = CGPointMake(newIcon.anchor.x.toDouble(), newIcon.anchor.y.toDouble())
                }
            }
            (old?.icon as? MarkerIcon.Image)?.let(images::release)
        }
    }

    private fun GMSPolyline.setLine(new: MapObject.Polyline, old: MapObject.Polyline?) {
        if (old?.points != new.points) path = new.points.toPath()
        strokeColor = new.color.toUIColor()
        strokeWidth = new.width
        tappable = new.clickable
        if (new.dash == null) {
            dashedLines.remove(new.id)
            spans = new.colors?.zipWithNext { from, to ->
                // One segment of the line.
                GMSStyleSpan.spanWithStyle(GMSStrokeStyle.gradientFromColor(from.toUIColor(), toColor = to.toUIColor()))
            }
        } else {
            dashedLines[new.id] = new
            setDashes(new)
        }
    }

    private fun GMSPolygon.setArea(new: MapObject.Polygon, old: MapObject.Polygon?) {
        if (old?.points != new.points) path = new.points.toPath()
        if (old?.holes != new.holes) holes = new.holes.map { it.toPath() }
        fillColor = new.fillColor.toUIColor()
        strokeColor = new.strokeColor.toUIColor()
        strokeWidth = new.strokeWidth
        tappable = new.clickable
    }

    /** The SDK measures dashes on the map, not on the screen, so their length depends on the zoom. */
    private fun GMSPolyline.setDashes(line: MapObject.Polyline) {
        val dash = line.dash ?: return
        val path = path ?: return
        val scale = projectedDashScale(
            dash = dash,
            pathLength = path.lengthOfKind(GMSLengthKind.kGMSLengthProjected),
            zoom = dashZoom,
        )
        spans = GMSStyleSpans(
            path = path,
            styles = listOf(
                GMSStrokeStyle.solidColor(line.color.toUIColor()),
                GMSStrokeStyle.solidColor(UIColor.clearColor),
            ),
            lengths = listOf(NSNumber(dash.length * scale), NSNumber(dash.gap * scale)),
            lengthKind = GMSLengthKind.kGMSLengthProjected,
        )
    }

    private fun refreshDashes() {
        val zoom = visibleCamera.zoom.toDouble()
        if (abs(zoom - dashZoom) < DASH_ZOOM_STEP) return
        dashZoom = zoom
        for ((id, line) in dashedLines) (overlays.getValue(id) as GMSPolyline).setDashes(line)
    }

    internal fun onMoveStarted(byGesture: Boolean) {
        listener?.onCameraMoveStarted(byGesture)
    }

    internal fun onMove(position: GMSCameraPosition) {
        visibleCamera = position
        refreshDashes()
        listener?.onCameraMove(position.toCore())
    }

    internal fun onIdle(position: GMSCameraPosition) {
        visibleCamera = position
        listener?.onCameraIdle(position.toCore())
    }

    internal fun onTap(position: LatLng) {
        listener?.onMapClick(position)
    }

    internal fun onLongPress(position: LatLng) {
        listener?.onMapLongClick(position)
    }

    internal fun onMarkerTap(marker: GMSMarker) {
        val id = marker.userData as? String ?: return
        if (id in clickableMarkers) listener?.onObjectClick(id) else mapView.selectedMarker = marker
    }

    internal fun onMarkerDragStart(marker: GMSMarker) {
        listener?.onMarkerDragStart(marker.userData as? String ?: return)
        onMarkerDrag(marker)
    }

    internal fun onMarkerDrag(marker: GMSMarker) {
        listener?.onMarkerDrag(marker.userData as? String ?: return, marker.position.toCoreOrNull() ?: return)
    }

    internal fun onMarkerDragEnd(marker: GMSMarker) {
        listener?.onMarkerDragEnd(marker.userData as? String ?: return, marker.position.toCoreOrNull() ?: return)
    }

    internal fun onShapeTap(overlay: GMSOverlay) {
        (overlay.userData as? String)?.let { listener?.onObjectClick(it) }
    }
}

private const val Z_INDEX_STEPS = 1000

/** Below everything that has a sensible index. */
private const val TILES_Z_INDEX = -1_000_000_000
private const val HEAT_MAPS_Z_INDEX = -500_000_000

/** In points. */
private const val TILE_SIZE = 256
private const val DASH_ZOOM_STEP = 0.1

/** The most dashes in one line. Each is an object in the SDK, so a long line seen closely needs a limit. */
private const val MAX_DASHES = 2000

/**
 * Projected units per dp: the SDK's projected world is 2 units wide and 256 * 2^zoom dp. Grows
 * when the line would otherwise get more than [MAX_DASHES].
 */
internal fun projectedDashScale(dash: LineDash, pathLength: Double, zoom: Double): Double {
    val exact = 2 / (256 * 2.0.pow(zoom))
    val smallestAllowed = pathLength / (MAX_DASHES * (dash.length + dash.gap))
    return maxOf(exact, smallestAllowed)
}

private class LoadedTileLayer(private val loader: TileLoader) : GMSTileLayer() {
    override fun requestTileForX(x: ULong, y: ULong, zoom: ULong, receiver: GMSTileReceiverProtocol) {
        loader.load(x.toInt(), y.toInt(), zoom.toInt()) { result ->
            val image = when (result) {
                is TileLoader.Result.Picture -> result.image

                TileLoader.Result.Nothing -> kGMSTileLayerNoTile

                // The SDK asks again.
                TileLoader.Result.Failure -> null
            }
            dispatch_async(dispatch_get_main_queue()) { receiver.receiveTileWithX(x, y, zoom, image) }
        }
    }
}

private class MapDelegate(private val engine: GoogleMapEngine) :
    NSObject(),
    GMSMapViewDelegateProtocol {
    override fun mapView(mapView: GMSMapView, willMove: Boolean) = engine.onMoveStarted(willMove)

    @ObjCSignatureOverride
    override fun mapView(mapView: GMSMapView, didChangeCameraPosition: GMSCameraPosition) =
        engine.onMove(didChangeCameraPosition)

    @ObjCSignatureOverride
    override fun mapView(mapView: GMSMapView, idleAtCameraPosition: GMSCameraPosition) =
        engine.onIdle(idleAtCameraPosition)

    @ObjCSignatureOverride
    override fun mapView(mapView: GMSMapView, didTapAtCoordinate: CValue<CLLocationCoordinate2D>) {
        didTapAtCoordinate.toCoreOrNull()?.let(engine::onTap)
    }

    @ObjCSignatureOverride
    override fun mapView(mapView: GMSMapView, didLongPressAtCoordinate: CValue<CLLocationCoordinate2D>) {
        didLongPressAtCoordinate.toCoreOrNull()?.let(engine::onLongPress)
    }

    /** Consumed, so that the SDK does not also recentre the camera on the marker. */
    @ObjCSignatureOverride
    override fun mapView(mapView: GMSMapView, didTapMarker: GMSMarker): Boolean {
        engine.onMarkerTap(didTapMarker)
        return true
    }

    override fun mapView(mapView: GMSMapView, didTapOverlay: GMSOverlay) = engine.onShapeTap(didTapOverlay)

    @ObjCSignatureOverride
    override fun mapView(mapView: GMSMapView, didBeginDraggingMarker: GMSMarker) =
        engine.onMarkerDragStart(didBeginDraggingMarker)

    @ObjCSignatureOverride
    override fun mapView(mapView: GMSMapView, didDragMarker: GMSMarker) = engine.onMarkerDrag(didDragMarker)

    @ObjCSignatureOverride
    override fun mapView(mapView: GMSMapView, didEndDraggingMarker: GMSMarker) =
        engine.onMarkerDragEnd(didEndDraggingMarker)
}

private fun CameraUpdate.toGoogle(): GMSCameraUpdate = when (this) {
    is CameraUpdate.To -> GMSCameraUpdate.setCamera(position.toGoogle())

    is CameraUpdate.Fit -> GMSCameraUpdate.fitBounds(
        bounds.toGoogle(),
        withPadding = padding,
    )
}

private fun LatLngBounds.toGoogle() = GMSCoordinateBounds(northeast.toGoogle(), southwest.toGoogle())

internal fun CameraPosition.toGoogle(): GMSCameraPosition = GMSCameraPosition(
    target = target.toGoogle(),
    zoom = zoom.toFloat(),
    bearing = bearing,
    viewingAngle = tilt,
)

private fun GMSCameraPosition.toCore() = CameraPosition(
    target = target.toCoreOrNull() ?: LatLng(0.0, 0.0),
    zoom = zoom.toDouble().coerceAtLeast(0.0),
    bearing = bearing,
    tilt = viewingAngle.coerceIn(0.0, 90.0),
)

private fun LatLng.toGoogle(): CValue<CLLocationCoordinate2D> = CLLocationCoordinate2DMake(latitude, longitude)

/** Null for the invalid coordinates the SDK returns when a point misses the map. */
private fun CValue<CLLocationCoordinate2D>.toCoreOrNull(): LatLng? = useContents {
    if (latitude in -90.0..90.0 && longitude in -180.0..180.0) LatLng(latitude, longitude) else null
}

private fun List<LatLng>.toPath(): GMSPath = GMSMutablePath().also { path ->
    forEach { path.addCoordinate(it.toGoogle()) }
}

private fun MapColor.toUIColor() =
    UIColor(red = red / 255.0, green = green / 255.0, blue = blue / 255.0, alpha = alpha / 255.0)
