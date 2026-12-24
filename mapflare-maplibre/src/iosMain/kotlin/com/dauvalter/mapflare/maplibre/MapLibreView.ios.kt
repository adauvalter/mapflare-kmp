@file:OptIn(ExperimentalForeignApi::class)

package com.dauvalter.mapflare.maplibre

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.dauvalter.mapflare.compose.MapTapRecognizer
import com.dauvalter.mapflare.compose.NativeMapHost
import com.dauvalter.mapflare.compose.takeMapSnapshot
import com.dauvalter.mapflare.compose.toUIImage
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
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectZero
import platform.CoreLocation.CLLocationCoordinate2D
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.Foundation.NSExpression
import platform.Foundation.NSJSONSerialization
import platform.Foundation.NSPredicate
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.UIKit.UIColor
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UIGestureRecognizer
import platform.UIKit.UIGestureRecognizerStateBegan
import platform.UIKit.UIGestureRecognizerStateChanged
import platform.darwin.NSObject
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNAltitudeForZoomLevel
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNCameraChangeReason
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNCircleStyleLayer
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNCoordinateBoundsMake
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNFillStyleLayer
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNHeatmapStyleLayer
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNLineStyleLayer
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNMapCamera
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNMapView
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNMapViewDelegateProtocol
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNRasterStyleLayer
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNRasterTileSource
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNShape
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNShapeSource
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNShapeSourceOptionLineDistanceMetrics
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNShapeSourceOptionSynchronousUpdate
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNStyle
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNStyleLayer
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNSymbolStyleLayer
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNTileSourceOptionMaximumZoomLevel
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNTileSourceOptionMinimumZoomLevel
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNTileSourceOptionTileSize
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.MLNVectorStyleLayer
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.expressionWithMLNJSONObject
import swiftPMImport.com.dauvalter.mapflare.mapflare.maplibre.predicateWithMLNJSONObject
import kotlin.coroutines.resume

/** The native map, for anything the common API does not cover. Its delegate is taken. */
public val MapLibreEngine.nativeMap: MLNMapView get() = (platform as IosMapLibrePlatform).mapView

@Composable
internal actual fun MapLibreView(
    initialCamera: CameraPosition,
    onCreated: (MapLibrePlatform) -> Unit,
    modifier: Modifier,
) {
    NativeMapHost(
        createView = ::createMapView,
        createEngine = ::IosMapLibrePlatform,
        release = { it.delegate = null },
        onReady = onCreated,
        modifier = modifier,
    )
}

/** Starts with an empty style. The SDK would otherwise load its demo map first. */
internal fun createMapView(): MLNMapView = MLNMapView(CGRectZero.readValue(), styleJSON = EMPTY_STYLE).apply {
    // Otherwise the safe area moves the camera target away from the centre of the view.
    automaticallyAdjustsContentInset = false
    contentInset = UIEdgeInsetsMake(0.0, 0.0, 0.0, 0.0)
}

private const val EMPTY_STYLE = """{"version":8,"sources":{},"layers":[]}"""

internal class IosMapLibrePlatform(val mapView: MLNMapView) : MapLibrePlatform {
    override var listener: MapLibrePlatform.Listener? = null
    private var style: MLNStyle? = null
    private var limits = CameraLimits.None
    private val widestZoom = mapView.minimumZoomLevel
    private val closestZoom = mapView.maximumZoomLevel

    private val loadedStyle: MLNStyle get() = checkNotNull(style) { "The style has not loaded yet" }

    // The map and UIKit hold both weakly.
    private val delegate = MapDelegate(this)
    private val gestures = MapTapRecognizer(
        view = mapView,
        onTap = { listener?.onTap(it) },
        onLongPress = { listener?.onLongPress(it) ?: false },
        onDrag = { listener?.onDrag(it) },
        onDragEnd = { listener?.onDragEnd() },
    )

    init {
        mapView.delegate = delegate
    }

    override val cameraPosition: CameraPosition
        get() = CameraPosition(
            target = mapView.centerCoordinate.toCoreOrNull() ?: LatLng(0.0, 0.0),
            zoom = (mapView.zoomLevel + ZOOM_OFFSET).coerceAtLeast(0.0),
            bearing = mapView.direction,
            tilt = mapView.camera.pitch.coerceIn(0.0, 90.0),
        )

    override fun applyGestures(settings: MapSettings) {
        mapView.compassView.hidden = !settings.isCompassEnabled
        mapView.scrollEnabled = settings.isScrollEnabled
        mapView.zoomEnabled = settings.isZoomEnabled
        mapView.rotateEnabled = settings.isRotateEnabled
        mapView.pitchEnabled = settings.isTiltEnabled
    }

    override fun setLimits(limits: CameraLimits) {
        // In this order the closest is never below the widest.
        mapView.minimumZoomLevel = widestZoom
        mapView.maximumZoomLevel = limits.maxZoom?.let { it - ZOOM_OFFSET }?.coerceAtLeast(0.0) ?: closestZoom
        mapView.minimumZoomLevel = limits.minZoom?.let { it - ZOOM_OFFSET }?.coerceAtLeast(0.0) ?: widestZoom
        this.limits = limits
    }

    /**
     * The SDK can keep the edges of the screen within bounds, but not the camera target. Returns
     * whether the fingers may move the camera to [next]. Otherwise it goes along the edge.
     */
    fun mayMoveTo(next: MLNMapCamera): Boolean {
        val target = next.centerCoordinate.toCoreOrNull() ?: return true
        val allowed = limits.coerce(CameraPosition(target)).target
        if (allowed == target) return true
        val along = next.copy() as MLNMapCamera
        along.centerCoordinate = allowed.toMapLibre()
        mapView.setCamera(along, animated = !isFingerDown())
        return false
    }

    /** Without one the map glides on, to a place far ahead. */
    private fun isFingerDown() = mapView.gestureRecognizers.orEmpty().any {
        val state = (it as UIGestureRecognizer).state
        state == UIGestureRecognizerStateBegan || state == UIGestureRecognizerStateChanged
    }

    override fun setPadding(padding: MapPadding) {
        mapView.contentInset = with(padding) { UIEdgeInsetsMake(top, left, bottom, right) }
    }

    override fun moveCamera(update: CameraUpdate) = mapView.setCamera(update.toCamera(), animated = false)

    override suspend fun animateCamera(update: CameraUpdate, durationMillis: Int) {
        suspendCancellableCoroutine { continuation ->
            mapView.setCamera(
                update.toCamera(),
                withDuration = durationMillis / 1000.0,
                animationTimingFunction = null,
                completionHandler = { if (continuation.isActive) continuation.resume(Unit) },
            )
            continuation.invokeOnCancellation { mapView.setCamera(mapView.camera, animated = false) }
        }
    }

    private fun CameraUpdate.toCamera(): MLNMapCamera = when (this) {
        is CameraUpdate.To -> MLNMapCamera.cameraLookingAtCenterCoordinate(
            centerCoordinate = position.target.toMapLibre(),
            altitude = MLNAltitudeForZoomLevel(
                zoomLevel = position.zoom - ZOOM_OFFSET,
                pitch = position.tilt,
                latitude = position.target.latitude,
                size = mapView.bounds.useContents { size.readValue() },
            ),
            pitch = position.tilt,
            heading = position.bearing,
        )

        is CameraUpdate.Fit -> {
            // Straight down and north up, whatever the camera does now.
            val flat = MLNMapCamera.camera()
            mapView.camera(
                flat,
                fittingCoordinateBounds = MLNCoordinateBoundsMake(
                    bounds.southwest.toMapLibre(),
                    bounds.northeast.let { CLLocationCoordinate2DMake(it.latitude, eastLongitude()) },
                ),
                edgePadding = UIEdgeInsetsMake(padding, padding, padding, padding),
            ).apply {
                val target = centerCoordinate.toCoreOrNull() ?: return@apply
                centerCoordinate = limits.coerce(CameraPosition(target)).target.toMapLibre()
            }
        }
    }

    private fun CameraUpdate.Fit.eastLongitude() =
        bounds.northeast.longitude + if (bounds.crossesAntimeridian) 360.0 else 0.0

    override suspend fun snapshot(): MapSnapshot? = mapView.takeMapSnapshot()

    override fun toScreen(position: LatLng): ScreenPoint? =
        mapView.convertCoordinate(position.toMapLibre(), toPointToView = mapView).useContents {
            if (x.isFinite() && y.isFinite()) ScreenPoint(x, y) else null
        }

    override fun toLatLng(point: ScreenPoint): LatLng? =
        mapView.convertPoint(CGPointMake(point.x, point.y), toCoordinateFromView = mapView).toCoreOrNull()

    override fun loadStyle(url: String) {
        style = null
        mapView.styleURL = NSURL(string = url)
    }

    override fun baseLayers(): List<BaseLayer> = loadedStyle.layers
        .filterIsInstance<MLNVectorStyleLayer>()
        .filter { it.isVisible() && (it is MLNSymbolStyleLayer || it is MLNCircleStyleLayer) }
        .map { BaseLayer(it.identifier, it.sourceLayerIdentifier.orEmpty(), isSymbol = it is MLNSymbolStyleLayer) }

    override fun setVisible(layerId: String, isVisible: Boolean) {
        checkNotNull(loadedStyle.layerWithIdentifier(layerId)).setVisible(isVisible)
    }

    /** Also called for the empty first style, possibly late. */
    internal fun onStyleLoaded(loaded: MLNStyle) {
        if (loaded.layers.isEmpty()) return
        style = loaded
        // Otherwise a marker fades between its old and its new icon and shows both for a moment.
        loaded.performsPlacementTransitions = false
        listener?.onStyleLoaded()
    }

    override fun addSource(id: String, geoJson: String, isImmediate: Boolean, hasGradient: Boolean) {
        val options = mapOf<Any?, Any?>(
            MLNShapeSourceOptionSynchronousUpdate to isImmediate,
            MLNShapeSourceOptionLineDistanceMetrics to hasGradient,
        )
        loadedStyle.addSource(MLNShapeSource(id, shape = geoJson.toShape(), options = options))
    }

    override fun addTileSource(id: String, tiles: MapObject.Tiles) {
        val options = mapOf<Any?, Any?>(
            MLNTileSourceOptionMinimumZoomLevel to tiles.minZoom,
            MLNTileSourceOptionMaximumZoomLevel to tiles.maxZoom,
            MLNTileSourceOptionTileSize to TILE_SIZE,
        )
        loadedStyle.addSource(MLNRasterTileSource(id, tileURLTemplates = listOf(tiles.url), options = options))
    }

    override fun setSource(id: String, geoJson: String) {
        (loadedStyle.sourceWithIdentifier(id) as MLNShapeSource).shape = geoJson.toShape()
    }

    override fun removeSource(id: String) {
        loadedStyle.sourceWithIdentifier(id)?.let { loadedStyle.removeSource(it) }
    }

    override fun addLayer(layer: StyleLayer, below: String?) {
        val source = checkNotNull(loadedStyle.sourceWithIdentifier(layer.source))
        val native = when (layer) {
            is StyleLayer.Line -> MLNLineStyleLayer(layer.id, source)

            is StyleLayer.Fill -> MLNFillStyleLayer(layer.id, source)

            is StyleLayer.Raster -> MLNRasterStyleLayer(layer.id, source)

            is StyleLayer.Heat -> MLNHeatmapStyleLayer(layer.id, source)

            is StyleLayer.Circles -> MLNCircleStyleLayer(layer.id, source)

            is StyleLayer.Markers -> MLNSymbolStyleLayer(layer.id, source).apply {
                predicate = NSPredicate.predicateWithMLNJSONObject(layer.filter.toJson())
            }
        }
        native.set(layer)
        if (below == null) {
            loadedStyle.addLayer(native)
        } else {
            loadedStyle.insertLayer(native, belowLayer = checkNotNull(loadedStyle.layerWithIdentifier(below)))
        }
    }

    override fun setLayer(layer: StyleLayer) = checkNotNull(loadedStyle.layerWithIdentifier(layer.id)).set(layer)

    override fun removeLayer(id: String) {
        loadedStyle.layerWithIdentifier(id)?.let { loadedStyle.removeLayer(it) }
    }

    override fun addImage(id: String, image: MarkerIcon.Image) = loadedStyle.setImage(image.toUIImage(), forName = id)

    override fun removeImage(id: String) = loadedStyle.removeImageForName(id)

    private fun MLNStyleLayer.set(layer: StyleLayer) {
        when (layer) {
            is StyleLayer.Line -> with(this as MLNLineStyleLayer) {
                lineColor = constant(layer.color.toUIColor())
                lineWidth = constant(layer.width)
                lineJoin = constant("round")
                lineCap = constant(if (layer.hasRoundEnds) "round" else "butt")
                layer.gradientExpression?.let { lineGradient = json(it) }
            }

            is StyleLayer.Heat -> with(this as MLNHeatmapStyleLayer) {
                heatmapRadius = constant(layer.radius)
                heatmapWeight = json(MarkerProperty.WEIGHT_EXPRESSION)
                heatmapIntensity = json(layer.intensityExpression)
                heatmapColor = json(layer.colorExpression)
                heatmapOpacity = constant(layer.alpha)
            }

            is StyleLayer.Raster -> (this as MLNRasterStyleLayer).rasterOpacity = constant(layer.alpha)

            is StyleLayer.Circles -> with(this as MLNCircleStyleLayer) {
                circleRadius = constant(layer.innerRadius)
                circleColor = json(MarkerProperty.COLOR_EXPRESSION)
                circleStrokeColor = constant(layer.strokeColor.toUIColor())
                circleStrokeWidth = constant(layer.strokeWidth)
            }

            is StyleLayer.Fill -> with(this as MLNFillStyleLayer) {
                fillColor = constant(layer.color.toUIColor())
                // The outline has a layer of its own.
                fillAntialiased = constant(false)
            }

            is StyleLayer.Markers -> with(this as MLNSymbolStyleLayer) {
                iconImageName = json(MarkerProperty.IMAGE_EXPRESSION)
                iconOpacity = json(MarkerProperty.OPACITY_EXPRESSION)
                iconOffset = json(MarkerProperty.OFFSET_EXPRESSION)
                iconRotation = json(MarkerProperty.ROTATION_EXPRESSION)
                iconRotationAlignment = constant(layer.alignment)
                iconPitchAlignment = constant(layer.alignment)
                symbolSortKey = json(MarkerProperty.ORDER_EXPRESSION)
                iconAllowsOverlap = constant(true)
                iconIgnoresPlacement = constant(true)
            }
        }
    }
}

private fun constant(value: Any): NSExpression = NSExpression.expressionForConstantValue(value)

private fun json(expression: String): NSExpression = NSExpression.expressionWithMLNJSONObject(expression.toJson())

private fun String.toJson(): Any =
    checkNotNull(NSJSONSerialization.JSONObjectWithData(toData(), options = 0u, error = null))

@OptIn(BetaInteropApi::class)
private fun String.toData() = checkNotNull(NSString.create(string = this).dataUsingEncoding(NSUTF8StringEncoding))

private fun String.toShape(): MLNShape =
    checkNotNull(MLNShape.shapeWithData(toData(), encoding = NSUTF8StringEncoding, error = null))

private fun MapColor.toUIColor() =
    UIColor(red = red / 255.0, green = green / 255.0, blue = blue / 255.0, alpha = alpha / 255.0)

private fun LatLng.toMapLibre(): CValue<CLLocationCoordinate2D> = CLLocationCoordinate2DMake(latitude, longitude)

private fun CValue<CLLocationCoordinate2D>.toCoreOrNull(): LatLng? = useContents {
    if (latitude.isFinite() && longitude.isFinite()) {
        LatLng(latitude.coerceIn(-90.0, 90.0), wrapLongitude(longitude))
    } else {
        null
    }
}

private class MapDelegate(private val platform: IosMapLibrePlatform) :
    NSObject(),
    MLNMapViewDelegateProtocol {
    override fun mapView(mapView: MLNMapView, didFinishLoadingStyle: MLNStyle) =
        platform.onStyleLoaded(didFinishLoadingStyle)

    @ObjCSignatureOverride
    override fun mapView(mapView: MLNMapView, regionWillChangeWithReason: MLNCameraChangeReason, animated: Boolean) {
        platform.listener?.onCameraMoveStarted(byGesture = regionWillChangeWithReason and GESTURES != 0uL)
    }

    @ObjCSignatureOverride
    override fun mapView(mapView: MLNMapView, shouldChangeFromCamera: MLNMapCamera, toCamera: MLNMapCamera): Boolean =
        platform.mayMoveTo(toCamera)

    override fun mapViewRegionIsChanging(mapView: MLNMapView) {
        platform.listener?.onCameraMove()
    }

    @ObjCSignatureOverride
    override fun mapView(mapView: MLNMapView, regionDidChangeAnimated: Boolean) {
        platform.listener?.onCameraIdle()
    }
}

/** The bits of `MLNCameraChangeReasonGesture…`. */
private const val GESTURES: ULong = 0b1_1111_1100uL
