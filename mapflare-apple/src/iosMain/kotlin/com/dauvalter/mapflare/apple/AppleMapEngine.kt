@file:OptIn(ExperimentalForeignApi::class)

package com.dauvalter.mapflare.apple

import com.dauvalter.mapflare.compose.MapTapRecognizer
import com.dauvalter.mapflare.compose.loader
import com.dauvalter.mapflare.compose.takeMapSnapshot
import com.dauvalter.mapflare.compose.toUIImage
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
import com.dauvalter.mapflare.core.MapType
import com.dauvalter.mapflare.core.MarkerDrag
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.core.MarkerImageCache
import com.dauvalter.mapflare.core.ScreenPoint
import com.dauvalter.mapflare.core.colorStops
import com.dauvalter.mapflare.core.cutIntoDashes
import com.dauvalter.mapflare.core.hitTestShapes
import com.dauvalter.mapflare.core.isAbove
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.useContents
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreGraphics.CGAffineTransformMake
import platform.CoreGraphics.CGLineCap
import platform.CoreGraphics.CGPointApplyAffineTransform
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSNumber
import platform.MapKit.MKAnnotationProtocol
import platform.MapKit.MKAnnotationView
import platform.MapKit.MKGradientPolylineRenderer
import platform.MapKit.MKMapCamera
import platform.MapKit.MKMapCameraBoundary
import platform.MapKit.MKMapCameraZoomRange
import platform.MapKit.MKMapTypeHybrid
import platform.MapKit.MKMapTypeSatellite
import platform.MapKit.MKMapTypeStandard
import platform.MapKit.MKMapView
import platform.MapKit.MKMapViewDelegateProtocol
import platform.MapKit.MKMarkerAnnotationView
import platform.MapKit.MKMultiPolyline
import platform.MapKit.MKMultiPolylineRenderer
import platform.MapKit.MKOverlayPathRenderer
import platform.MapKit.MKOverlayProtocol
import platform.MapKit.MKOverlayRenderer
import platform.MapKit.MKPointAnnotation
import platform.MapKit.MKPointOfInterestCategoryPublicTransport
import platform.MapKit.MKPointOfInterestFilter
import platform.MapKit.MKPolygon
import platform.MapKit.MKPolygonRenderer
import platform.MapKit.MKPolyline
import platform.MapKit.MKPolylineRenderer
import platform.MapKit.insertOverlay
import platform.MapKit.removeOverlay
import platform.MapKit.rendererForOverlay
import platform.QuartzCore.CACurrentMediaTime
import platform.UIKit.UIColor
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UIGestureRecognizer
import platform.UIKit.UIGestureRecognizerStateBegan
import platform.UIKit.UIGestureRecognizerStateChanged
import platform.UIKit.UIGestureRecognizerStateEnded
import platform.UIKit.UIImage
import platform.UIKit.UIImageView
import platform.UIKit.UIScreen
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.UIKit.UIViewAnimationOptionAllowUserInteraction
import platform.UIKit.UIViewAnimationOptionCurveEaseInOut
import platform.UIKit.gestureRecognizers
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSObject
import platform.darwin.dispatch_after
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** @property nativeMap The native map, for anything the common API does not cover. Its delegate is taken. */
public class AppleMapEngine internal constructor(public val nativeMap: MKMapView) : MapEngine {
    private val mapView = nativeMap

    /**
     * On the map lie first [retired], then [overlays], each bottom first.
     *
     * @property retired What the shape looked like before, until MapKit has drawn its successor.
     */
    private class Shape(var obj: MapObject, var overlays: List<MKOverlayProtocol>) {
        var retired: List<MKOverlayProtocol> = emptyList()
        var drawnAt = CACurrentMediaTime()
        var isWaiting = false

        val all: List<MKOverlayProtocol> get() = retired + overlays
    }

    private var listener: MapEngineListener? = null
    private val images = MarkerImageCache { it.toUIImage() }
    private val annotations = HashMap<String, ObjectAnnotation>()

    /** In drawing order, the same as the map's own overlay list. */
    private val shapes = mutableListOf<Shape>()
    private var dashZoom = 0.0

    /** What each overlay of a gradient shows, because a long one has several. */
    private val gradientParts = HashMap<MKOverlayProtocol, MapObject.Polyline>()

    // MapKit and UIKit hold both weakly.
    private val delegate = MapDelegate(this)

    private val markerDrag = MarkerDrag(this)
    private var limits = CameraLimits.None

    /** Metres from the ground, closest and farthest. */
    private var zoomRange = 0.0 to Double.MAX_VALUE

    // MapKit reports taps on pins only.
    private val gestures = MapTapRecognizer(
        view = mapView,
        onTap = ::onTap,
        onLongPress = ::onLongPress,
        onDrag = { markerDrag.move(it, listener) },
        onDragEnd = { markerDrag.end(listener) },
    )

    init {
        mapView.delegate = delegate
    }

    override val cameraPosition: CameraPosition
        get() {
            val camera = mapView.camera
            val target = camera.centerCoordinate.toCoreOrNull() ?: LatLng(0.0, 0.0)
            return CameraPosition(
                target = target,
                zoom = distanceToZoom(camera.centerCoordinateDistance, target.latitude, viewHeight),
                bearing = camera.heading,
                tilt = camera.pitch.coerceIn(0.0, 90.0),
            )
        }

    private val viewHeight: Double get() = mapView.bounds.useContents { size.height }

    override fun setListener(listener: MapEngineListener?) {
        this.listener = listener
    }

    override fun applySettings(settings: MapSettings) {
        mapView.mapType = when (settings.mapType) {
            MapType.Standard, MapType.Terrain -> MKMapTypeStandard
            MapType.Satellite -> MKMapTypeSatellite
            MapType.Hybrid -> MKMapTypeHybrid
        }
        mapView.overrideUserInterfaceStyle = when (settings.colorScheme) {
            MapColorScheme.System -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
            MapColorScheme.Light -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
            MapColorScheme.Dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
        }
        mapView.showsTraffic = settings.isTrafficEnabled
        mapView.showsCompass = settings.isCompassEnabled
        // The SDK cannot hide the names of streets and cities.
        val showsPoi = settings.isPoiEnabled && settings.areLabelsEnabled
        val showsTransit = settings.isTransitEnabled && settings.areLabelsEnabled
        val transit = listOf(MKPointOfInterestCategoryPublicTransport)
        mapView.pointOfInterestFilter = when {
            showsPoi && showsTransit -> MKPointOfInterestFilter.filterIncludingAllCategories
            showsPoi -> MKPointOfInterestFilter(excludingCategories = transit)
            showsTransit -> MKPointOfInterestFilter(includingCategories = transit)
            else -> MKPointOfInterestFilter.filterExcludingAllCategories
        }
        mapView.scrollEnabled = settings.isScrollEnabled
        mapView.zoomEnabled = settings.isZoomEnabled
        mapView.rotateEnabled = settings.isRotateEnabled
        mapView.pitchEnabled = settings.isTiltEnabled
        applyLimits(settings.cameraLimits)
    }

    private fun applyLimits(new: CameraLimits) {
        if (new == limits) return
        limits = new
        val position = cameraPosition
        mapView.setCameraBoundary(new.bounds?.let { MKMapCameraBoundary(it.toMapRect()) }, animated = false)
        limitZoom(position.target.latitude)
        if (new.coerce(position) != position) moveCamera(CameraUpdate.To(position))
    }

    /** MapKit limits the distance to the ground, which means another zoom at another latitude or size. */
    private fun limitZoom(latitude: Double) {
        val closest = limits.maxZoom?.let { zoomToDistance(it, latitude, viewHeight) } ?: 0.0
        val farthest = limits.minZoom?.let { zoomToDistance(it, latitude, viewHeight) } ?: Double.MAX_VALUE
        if (viewHeight <= 0 || closest to farthest == zoomRange) return
        zoomRange = closest to farthest
        mapView.setCameraZoomRange(MKMapCameraZoomRange(closest, farthest), animated = false)
    }

    override fun setPadding(padding: MapPadding) {
        val position = cameraPosition
        mapView.layoutMargins = with(padding) { UIEdgeInsetsMake(top, left, bottom, right) }
        moveCamera(CameraUpdate.To(position))
    }

    override fun moveCamera(update: CameraUpdate): Unit = moveWithin(limits.coerce(update))

    private fun moveWithin(update: CameraUpdate) {
        when (update) {
            is CameraUpdate.To -> {
                limitZoom(update.position.target.latitude)
                mapView.setCamera(update.position.toCamera(), animated = false)
            }

            is CameraUpdate.Fit -> {
                limitZoom(update.bounds.center.latitude)
                val inset = update.padding
                mapView.setVisibleMapRect(
                    update.bounds.toMapRect(),
                    edgePadding = UIEdgeInsetsMake(inset, inset, inset, inset),
                    animated = false,
                )
            }
        }
    }

    override suspend fun animateCamera(update: CameraUpdate, durationMillis: Int) {
        if (durationMillis <= 0) return moveCamera(update)
        suspendCancellableCoroutine { continuation ->
            UIView.animateWithDuration(
                duration = durationMillis / 1000.0,
                delay = 0.0,
                options = UIViewAnimationOptionCurveEaseInOut or UIViewAnimationOptionAllowUserInteraction,
                animations = { moveCamera(update) },
                completion = { if (continuation.isActive) continuation.resume(Unit) },
            )
            continuation.invokeOnCancellation { mapView.setCamera(mapView.camera, animated = false) }
        }
    }

    override fun addObject(obj: MapObject) {
        when (obj) {
            is MapObject.Marker -> {
                val annotation = ObjectAnnotation(obj, (obj.icon as? MarkerIcon.Image)?.let(images::acquire))
                annotations[obj.id] = annotation
                mapView.addAnnotation(annotation)
            }

            else -> addShape(obj)
        }
    }

    override fun updateObject(old: MapObject, new: MapObject) {
        if (new is MapObject.Marker) {
            updateMarker(old as MapObject.Marker, new)
            return
        }
        val shape = shapes.first { it.obj.id == new.id }
        if (old.zIndex != new.zIndex || old::class != new::class) {
            removeObject(old)
            addShape(new)
            return
        }
        shape.obj = new
        if (old.hasGeometryOf(new)) {
            for (overlay in shape.overlays) {
                (mapView.rendererForOverlay(overlay) as? TileRenderer)?.opacity = new.opacityOfTiles
                (mapView.rendererForOverlay(overlay) as? MKOverlayPathRenderer)?.let {
                    it.style(lookOf(overlay, new))
                    it.setNeedsDisplay()
                }
            }
        } else {
            redrawSoon(shape)
        }
    }

    /**
     * MapKit overlays cannot change their points, so a new one takes over. MapKit draws it a moment
     * later. Were a line that grows in every frame replaced in every frame, it would never be seen.
     */
    private fun redrawSoon(shape: Shape) {
        if (shape.isWaiting) return
        val wait = shape.drawnAt + REDRAW_SECONDS - CACurrentMediaTime()
        if (wait <= 0) return redraw(shape)
        shape.isWaiting = true
        onMainAfter(wait) {
            shape.isWaiting = false
            if (shape in shapes) redraw(shape)
        }
    }

    private fun redraw(shape: Shape) {
        val old = shape.overlays
        shape.retired += old
        shape.overlays = createOverlays(shape.obj)
        shape.drawnAt = CACurrentMediaTime()
        insertOverlays(shape)
        onMainAfter(TAKEOVER_SECONDS) {
            old.forEach(::removeOverlay)
            shape.retired -= old.toSet()
        }
    }

    private fun updateMarker(old: MapObject.Marker, new: MapObject.Marker) {
        if ((old.icon is MarkerIcon.Image) != (new.icon is MarkerIcon.Image)) {
            // A pin and a picture are different kinds of view.
            removeObject(old)
            addObject(new)
            return
        }
        val annotation = annotations.getValue(new.id)
        if (old.icon != new.icon) {
            annotation.image = (new.icon as? MarkerIcon.Image)?.let(images::acquire)
            (old.icon as? MarkerIcon.Image)?.let(images::release)
        }
        annotation.update(new)
        mapView.viewForAnnotation(annotation)?.style(annotation, mapView.camera)
    }

    override fun removeObject(obj: MapObject) {
        if (obj is MapObject.Marker) {
            annotations.remove(obj.id)?.let(mapView::removeAnnotation)
            (obj.icon as? MarkerIcon.Image)?.let(images::release)
        } else {
            val index = shapes.indexOfFirst { it.obj.id == obj.id }
            if (index >= 0) shapes.removeAt(index).all.forEach(::removeOverlay)
        }
    }

    private fun addShape(obj: MapObject) {
        val index = shapes.indexOfFirst { it.obj.isAbove(obj) }.let { if (it < 0) shapes.size else it }
        val shape = Shape(obj, createOverlays(obj))
        shapes.add(index, shape)
        insertOverlays(shape)
    }

    /**
     * MapKit draws dashed lines and outlined polygons as bitmaps, which it stretches up to twice
     * between zoom levels, so their lines get too thick. Solid lines and plain fills stay sharp:
     * dashes become short solid lines and an outline becomes a line of its own.
     */
    private fun createOverlays(obj: MapObject): List<MKOverlayProtocol> = when (obj) {
        is MapObject.Polyline -> {
            val dash = obj.dash
            if (obj.colors != null) {
                obj.splitGradient().map { part -> part.points.toPolyline().also { gradientParts[it] = part } }
            } else if (dash == null) {
                listOf(obj.points.toPolyline())
            } else {
                listOf(cutIntoDashes(obj.points, dash, currentDashZoom()).toMultiPolyline())
            }
        }

        is MapObject.Polygon -> {
            val rings = (listOf(obj.points) + obj.holes).filter { it.isNotEmpty() }
            listOf(obj.points.toPolygon(obj.holes), rings.map { it + it.first() }.toMultiPolyline())
        }

        is MapObject.Tiles -> listOf(TileOverlay(obj.loader()))

        // MapKit never enlarges tiles, it takes those of the next zoom.
        is MapObject.HeatMap -> listOf(TileOverlay(obj.loader(zoomAhead = 0.5)))

        is MapObject.Points -> listOf(TileOverlay(obj.loader(UIScreen.mainScreen.scale.toFloat(), zoomAhead = 0.5)))

        is MapObject.Marker -> error("Markers are annotations, not overlays")
    }

    private fun removeOverlay(overlay: MKOverlayProtocol) {
        mapView.removeOverlay(overlay)
        gradientParts -= overlay
    }

    private fun lookOf(overlay: MKOverlayProtocol, obj: MapObject): MapObject =
        gradientParts[overlay]?.copy(width = (obj as MapObject.Polyline).width) ?: obj

    private fun insertOverlays(shape: Shape) {
        val start = shapes.takeWhile { it !== shape }.sumOf { it.all.size } + shape.retired.size
        shape.overlays.forEachIndexed { i, overlay -> mapView.insertOverlay(overlay, atIndex = (start + i).toULong()) }
    }

    /** All dashed lines share one zoom, so that a line added later looks the same. */
    private fun currentDashZoom(): Double {
        if (shapes.none { it.isDashed }) dashZoom = cameraPosition.zoom
        return dashZoom
    }

    private val Shape.isDashed: Boolean get() = (obj as? MapObject.Polyline)?.dash != null

    private fun refreshDashes(minZoomChange: Double) {
        if (shapes.none { it.isDashed }) return
        val zoom = cameraPosition.zoom
        if (abs(zoom - dashZoom) < minZoomChange) return
        dashZoom = zoom
        for (shape in shapes) {
            if (shape.isDashed) redrawSoon(shape)
        }
    }

    override suspend fun snapshot(): MapSnapshot? = mapView.takeMapSnapshot()

    override fun toScreen(position: LatLng): ScreenPoint? =
        mapView.convertCoordinate(position.toApple(), toPointToView = mapView).useContents {
            if (x.isFinite() && y.isFinite()) ScreenPoint(x, y) else null
        }

    override fun toLatLng(point: ScreenPoint): LatLng? =
        mapView.convertPoint(CGPointMake(point.x, point.y), toCoordinateFromView = mapView).toCoreOrNull()

    private fun CameraPosition.toCamera(): MKMapCamera = MKMapCamera.cameraLookingAtCenterCoordinate(
        centerCoordinate = target.toApple(),
        fromDistance = zoomToDistance(zoom, target.latitude, viewHeight),
        pitch = tilt,
        heading = bearing,
    )

    // MapKit does not say who moves the camera, so look whether one of its recognizers is active.
    override val isGestureActive: Boolean
        get() = (listOf(mapView) + mapView.subviews).any { view ->
            (view as UIView).gestureRecognizers.orEmpty().any {
                val state = (it as UIGestureRecognizer).state
                state == UIGestureRecognizerStateBegan || state == UIGestureRecognizerStateChanged ||
                    state == UIGestureRecognizerStateEnded
            }
        }

    internal fun onMoveStarted() {
        listener?.onCameraMoveStarted(isGestureActive)
    }

    internal fun onMove() {
        turnFlatMarkers()
        refreshDashes(minZoomChange = 0.25)
        listener?.onCameraMove(cameraPosition)
    }

    internal fun onIdle() {
        limitZoom(cameraPosition.target.latitude)
        refreshDashes(minZoomChange = 0.01)
        listener?.onCameraIdle(cameraPosition)
    }

    /** MapKit has no markers that lie on the map. */
    private fun turnFlatMarkers() {
        val flat = annotations.values.filter { it.obj.isFlat && it.image != null }
        if (flat.isEmpty()) return
        val camera = mapView.camera
        for (annotation in flat) (mapView.viewForAnnotation(annotation) as? PictureView)?.turn(annotation.obj, camera)
    }

    internal fun rendererFor(overlay: MKOverlayProtocol): MKOverlayRenderer {
        val shape = shapes.firstOrNull { overlay in it.all } ?: return MKOverlayRenderer(overlay)
        val renderer = when (overlay) {
            is MKPolyline -> if (overlay in gradientParts) {
                MKGradientPolylineRenderer(polyline = overlay)
            } else {
                MKPolylineRenderer(polyline = overlay)
            }

            is MKMultiPolyline -> MKMultiPolylineRenderer(multiPolyline = overlay)

            is MKPolygon -> MKPolygonRenderer(polygon = overlay)

            is TileOverlay -> return TileRenderer(overlay).apply { opacity = shape.obj.opacityOfTiles }

            else -> return MKOverlayRenderer(overlay)
        }
        renderer.style(lookOf(overlay, shape.obj))
        return renderer
    }

    internal fun viewFor(annotation: ObjectAnnotation): MKAnnotationView {
        val isPin = annotation.image == null
        val reuseId = if (isPin) PIN_REUSE_ID else IMAGE_REUSE_ID
        val view = mapView.dequeueReusableAnnotationViewWithIdentifier(reuseId)
            ?: if (isPin) MKMarkerAnnotationView(annotation, reuseId) else PictureView(annotation, reuseId)
        view.annotation = annotation
        view.style(annotation, mapView.camera)
        return view
    }

    internal fun onMarkerSelected(annotation: ObjectAnnotation) {
        if (!annotation.obj.clickable) return
        // Otherwise the pin stays selected and the next tap on it is not reported.
        mapView.deselectAnnotation(annotation, animated = false)
        listener?.onObjectClick(annotation.obj.id)
    }

    private fun annotationAt(point: ScreenPoint): MKAnnotationView? {
        val touched = mapView.hitTest(CGPointMake(point.x, point.y), withEvent = null)
        return generateSequence(touched) { it.superview }.firstNotNullOfOrNull { it as? MKAnnotationView }
    }

    private fun onTap(tap: ScreenPoint) {
        if (annotationAt(tap) != null) return
        val shape = hitTestShapes(shapes.map { it.obj }, tap, toScreen = ::toScreen)
        if (shape != null) {
            listener?.onObjectClick(shape.id)
        } else {
            toLatLng(tap)?.let { listener?.onMapClick(it) }
        }
    }

    private fun onLongPress(point: ScreenPoint): Boolean {
        val view = annotationAt(point)
        if (view == null) {
            toLatLng(point)?.let { listener?.onMapLongClick(it) }
            return false
        }
        val marker = (view.annotation as? ObjectAnnotation)?.obj ?: return false
        return markerDrag.start(marker, point, listener)
    }
}

/** The shortest time between two versions of a shape. */
private const val REDRAW_SECONDS = 0.1

/** Longer than MapKit needs to draw a new overlay. */
private const val TAKEOVER_SECONDS = 0.25

private fun onMainAfter(seconds: Double, action: () -> Unit) =
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (seconds * 1e9).toLong()), dispatch_get_main_queue(), action)

private const val PIN_REUSE_ID = "mapflare-pin"
private const val IMAGE_REUSE_ID = "mapflare-image"

/** @property image The picture of a marker that is not a pin. */
internal class ObjectAnnotation(obj: MapObject.Marker, var image: UIImage?) : MKPointAnnotation() {
    var obj: MapObject.Marker = obj
        private set

    init {
        update(obj)
    }

    fun update(new: MapObject.Marker) {
        obj = new
        setCoordinate(new.position.toApple())
        setTitle(new.title)
        setSubtitle(new.snippet)
    }
}

private fun MKAnnotationView.style(annotation: ObjectAnnotation, camera: MKMapCamera) {
    val marker = annotation.obj
    when (val icon = marker.icon) {
        is MarkerIcon.Pin -> (this as MKMarkerAnnotationView).markerTintColor = icon.color?.toUIColor()

        is MarkerIcon.Image -> {
            (this as PictureView).picture.image = annotation.image
            turn(marker, camera)
        }
    }
    alpha = marker.alpha.toDouble()
    zPriority = marker.zIndex
    canShowCallout = !marker.clickable && marker.title != null
    // MapKit otherwise hides pins that overlap, which other SDKs do not do.
    displayPriority = platform.MapKit.MKFeatureDisplayPriorityRequired
}

/** Turns only the picture in it, because the callout belongs to the view and would turn with it. */
internal class PictureView(annotation: ObjectAnnotation, reuseId: String) : MKAnnotationView(annotation, reuseId) {
    val picture = UIImageView()

    init {
        addSubview(picture)
    }

    /** Around the anchor. A flat marker also gets as low as the tilted map makes the ground under it. */
    fun turn(marker: MapObject.Marker, camera: MKMapCamera) {
        val icon = marker.icon as? MarkerIcon.Image ?: return
        val width = icon.width / icon.density.toDouble()
        val height = icon.height / icon.density.toDouble()
        val angle = (marker.rotation - if (marker.isFlat) camera.heading else 0.0) * PI / 180
        val flatness = if (marker.isFlat) cos(camera.pitch * PI / 180) else 1.0
        // First turned, then pressed flat.
        val turn =
            CGAffineTransformMake(cos(angle), sin(angle) * flatness, -sin(angle), cos(angle) * flatness, 0.0, 0.0)
        val boxWidth = abs(cos(angle)) * width + abs(sin(angle)) * height
        val boxHeight = (abs(sin(angle)) * width + abs(cos(angle)) * height) * flatness
        setBounds(CGRectMake(0.0, 0.0, boxWidth, boxHeight))
        picture.setBounds(CGRectMake(0.0, 0.0, width, height))
        picture.center = CGPointMake(boxWidth / 2, boxHeight / 2)
        picture.transform = turn
        // MapKit puts the centre of the view on the position.
        val offset = CGPointMake((0.5 - icon.anchor.x) * width, (0.5 - icon.anchor.y) * height)
        centerOffset = CGPointApplyAffineTransform(offset, turn)
    }
}

private fun MKOverlayPathRenderer.style(obj: MapObject) {
    when (obj) {
        is MapObject.Polyline -> {
            stroke(obj.color, obj.width)
            lineCap = if (obj.hasRoundEnds) CGLineCap.kCGLineCapRound else CGLineCap.kCGLineCapButt
            if (this is MKGradientPolylineRenderer) {
                // Otherwise it shows through where the gradient is transparent.
                strokeColor = UIColor.clearColor
                val stops = obj.colorStops(MAX_SHARP_STOPS - 1)
                setColors(stops.map { it.color.toUIColor() }, atLocations = stops.map { NSNumber(it.fraction) })
            }
        }

        is MapObject.Polygon ->
            if (this is MKPolygonRenderer) {
                fillColor = obj.fillColor.toUIColor()
            } else {
                stroke(obj.strokeColor, obj.strokeWidth)
            }

        is MapObject.Marker, is MapObject.Tiles, is MapObject.HeatMap, is MapObject.Points -> Unit
    }
}

private val MapObject.opacityOfTiles: Double
    get() = when (this) {
        is MapObject.Tiles -> alpha.toDouble()
        is MapObject.HeatMap -> alpha.toDouble()
        else -> 1.0
    }

/** MapKit draws a gradient with more colors as a bitmap, which it stretches like dashes. */
internal const val MAX_SHARP_STOPS = 16

/** More overlays than this would slow the map down, so a longer line loses some of its colors. */
private const val MAX_PARTS = 24

/** Parts of the line with few enough colors to stay sharp. Each begins where the last one ends. */
internal fun MapObject.Polyline.splitGradient(): List<MapObject.Polyline> {
    val colors = checkNotNull(colors)
    val segments = points.size - 1
    val step = maxOf(MAX_SHARP_STOPS - 1, (segments + MAX_PARTS - 1) / MAX_PARTS)
    if (segments <= step) return listOf(this)
    return (0 until segments step step).map { from ->
        val to = minOf(from + step, segments) + 1
        copy(points = points.subList(from, to), colors = colors.subList(from, to))
    }
}

/** MapKit takes a width of 0 for the width of a road. */
private fun MKOverlayPathRenderer.stroke(color: MapColor, width: Double) {
    strokeColor = if (width > 0) color.toUIColor() else UIColor.clearColor
    lineWidth = width
}

/** The round ends of two parts would overlap and show where the line is transparent. */
private val MapObject.Polyline.hasRoundEnds: Boolean get() = dash == null && colors.orEmpty().all { it.alpha == 255 }

private fun MapObject.hasGeometryOf(other: MapObject): Boolean = when (this) {
    is MapObject.Polyline ->
        other is MapObject.Polyline && points == other.points && dash == other.dash &&
            colors == other.colors

    is MapObject.Polygon -> other is MapObject.Polygon && points == other.points && holes == other.holes

    is MapObject.Tiles -> this == (other as? MapObject.Tiles)?.copy(alpha = alpha)

    is MapObject.HeatMap -> this == (other as? MapObject.HeatMap)?.copy(alpha = alpha)

    is MapObject.Points -> this == (other as? MapObject.Points)?.copy(zIndex = zIndex)

    is MapObject.Marker -> false
}

private class MapDelegate(private val engine: AppleMapEngine) :
    NSObject(),
    MKMapViewDelegateProtocol {
    @ObjCSignatureOverride
    override fun mapView(mapView: MKMapView, regionWillChangeAnimated: Boolean) = engine.onMoveStarted()

    override fun mapViewDidChangeVisibleRegion(mapView: MKMapView) = engine.onMove()

    @ObjCSignatureOverride
    override fun mapView(mapView: MKMapView, regionDidChangeAnimated: Boolean) = engine.onIdle()

    override fun mapView(mapView: MKMapView, viewForAnnotation: MKAnnotationProtocol): MKAnnotationView? =
        (viewForAnnotation as? ObjectAnnotation)?.let(engine::viewFor)

    override fun mapView(mapView: MKMapView, rendererForOverlay: MKOverlayProtocol): MKOverlayRenderer =
        engine.rendererFor(rendererForOverlay)

    override fun mapView(mapView: MKMapView, didSelectAnnotationView: MKAnnotationView) {
        (didSelectAnnotationView.annotation as? ObjectAnnotation)?.let(engine::onMarkerSelected)
    }
}
