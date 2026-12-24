package com.dauvalter.mapflare.maplibre

import com.dauvalter.mapflare.core.CameraLimits
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.ColorStop
import com.dauvalter.mapflare.core.HeatData
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapColor
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MapPadding
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.MapSnapshot
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.core.ScreenPoint

/**
 * The little that differs between the MapLibre SDKs. Sources, layers and images belong to the
 * loaded style: they may be touched only after [Listener.onStyleLoaded] and vanish with the style.
 */
internal interface MapLibrePlatform {
    var listener: Listener?

    val cameraPosition: CameraPosition

    fun applyGestures(settings: MapSettings)

    /** Holds the fingers. Moves by code are within the limits already, except for [CameraUpdate.Fit]. */
    fun setLimits(limits: CameraLimits)

    fun setPadding(padding: MapPadding)

    fun moveCamera(update: CameraUpdate)

    suspend fun animateCamera(update: CameraUpdate, durationMillis: Int)

    fun toScreen(position: LatLng): ScreenPoint?

    fun toLatLng(point: ScreenPoint): LatLng?

    suspend fun snapshot(): MapSnapshot?

    fun loadStyle(url: String)

    /** The layers that the loaded style shows by itself. Called before anything is added to it. */
    fun baseLayers(): List<BaseLayer>

    fun setVisible(layerId: String, isVisible: Boolean)

    /**
     * @param isImmediate Whether changes are shown in the next frame. Otherwise the SDK prepares them in
     * the background, some frames late, which is better for much data.
     * @param hasGradient Whether a layer needs to know how far along the line it is.
     */
    fun addSource(id: String, geoJson: String, isImmediate: Boolean, hasGradient: Boolean)

    fun addTileSource(id: String, tiles: MapObject.Tiles)

    fun setSource(id: String, geoJson: String)

    fun removeSource(id: String)

    /** Puts [layer] under the layer [below], or on top. */
    fun addLayer(layer: StyleLayer, below: String?)

    /** Restyles the layer with the same id. */
    fun setLayer(layer: StyleLayer)

    fun removeLayer(id: String)

    fun addImage(id: String, image: MarkerIcon.Image)

    fun removeImage(id: String)

    interface Listener {
        fun onStyleLoaded()

        fun onCameraMoveStarted(byGesture: Boolean)

        fun onCameraMove()

        fun onCameraIdle()

        fun onTap(point: ScreenPoint)

        /** Returns whether it picks up a marker. [onDrag] and [onDragEnd] then get the finger, not the map. */
        fun onLongPress(point: ScreenPoint): Boolean

        fun onDrag(point: ScreenPoint)

        fun onDragEnd()
    }
}

/** A layer of the map itself. [sourceLayer] names the kind of things in it, as the server calls it. */
internal data class BaseLayer(val id: String, val sourceLayer: String, val isSymbol: Boolean) {
    private val isTransit: Boolean
        get() = TRANSIT.any { it in sourceLayer } || (sourceLayer.startsWith("poi") && TRANSIT.any { it in id })

    fun isShown(settings: MapSettings): Boolean = when {
        // One-way arrows on the streets are symbols too.
        isSymbol && !settings.areLabelsEnabled && sourceLayer != "transportation" -> false

        isTransit -> settings.isTransitEnabled && settings.areLabelsEnabled

        sourceLayer.startsWith("poi") -> settings.isPoiEnabled && settings.areLabelsEnabled

        else -> true
    }

    private companion object {
        /** In the tiles of OpenMapTiles, Shortbread, Protomaps and others, and in the ids of their styles. */
        val TRANSIT = listOf("transit", "public_transport", "station", "bus")
    }
}

internal sealed interface StyleLayer {
    val id: String
    val source: String

    data class Line(
        override val id: String,
        override val source: String,
        val color: MapColor,
        val width: Double,
        val hasRoundEnds: Boolean = true,
        val gradient: List<ColorStop> = emptyList(),
    ) : StyleLayer {
        /** Null for a plain line. */
        val gradientExpression: String?
            get() {
                if (gradient.isEmpty()) return null
                val stops = gradient.joinToString(",") { (fraction, color) ->
                    with(color) { """$fraction,["rgba",$red,$green,$blue,${alpha / 255.0}]""" }
                }
                return """["interpolate",["linear"],["line-progress"],$stops]"""
            }
    }

    data class Raster(override val id: String, override val source: String, val alpha: Float) : StyleLayer

    /** The points carry [MarkerProperty.WEIGHT]. */
    data class Heat(
        override val id: String,
        override val source: String,
        val data: HeatData,
        val colors: List<MapColor>,
        val alpha: Float,
    ) : StyleLayer {
        val radius: Double get() = data.radius

        val colorExpression: String
            get() {
                val stops = colors.withIndex().joinToString(",") { (i, color) ->
                    with(color) { """${i.toDouble() / colors.lastIndex},["rgba",$red,$green,$blue,${alpha / 255.0}]""" }
                }
                return """["interpolate",["linear"],["heatmap-density"],$stops]"""
            }

        /** MapLibre's bell is this high in the middle, ours is 1 high. */
        val intensityExpression: String
            get() {
                val stops = (0..MAX_HEAT_ZOOM).joinToString(",") { zoom ->
                    "$zoom,${data.intensity(zoom + ZOOM_OFFSET) / BELL_HEIGHT}"
                }
                return """["interpolate",["linear"],["zoom"],$stops]"""
            }

        private companion object {
            const val MAX_HEAT_ZOOM = 21
            const val BELL_HEIGHT = 0.3989422804014327
        }
    }

    data class Fill(override val id: String, override val source: String, val color: MapColor) : StyleLayer

    /**
     * A disc per point, in the color of its [MarkerProperty.COLOR]. MapLibre draws the stroke outside the
     * radius, [MapObject.Points] has it inside, so [innerRadius] is what MapLibre takes as the radius.
     */
    data class Circles(
        override val id: String,
        override val source: String,
        val radius: Double,
        val strokeColor: MapColor,
        val strokeWidth: Double,
    ) : StyleLayer {
        val innerRadius: Double get() = (radius - strokeWidth).coerceAtLeast(0.0)
    }

    /**
     * One icon per point. The points carry the properties named in [MarkerProperty]. Whether icons
     * lie on the map holds for a whole layer, so it shows only those points where it is [isFlat].
     */
    data class Markers(override val id: String, override val source: String, val isFlat: Boolean) : StyleLayer {
        val filter: String get() = """["==",["get","${MarkerProperty.FLAT}"],$isFlat]"""
        val alignment: String get() = if (isFlat) "map" else "viewport"
    }
}

internal object MarkerProperty {
    const val IMAGE = "image"
    const val OPACITY = "opacity"
    const val ORDER = "order"
    const val OFFSET = "offset"
    const val ROTATION = "rotation"
    const val FLAT = "flat"
    const val WEIGHT = "weight"
    const val COLOR = "color"

    const val IMAGE_EXPRESSION = """["get","$IMAGE"]"""
    const val COLOR_EXPRESSION = """["to-color",["get","$COLOR"]]"""
    const val OPACITY_EXPRESSION = """["get","$OPACITY"]"""
    const val ORDER_EXPRESSION = """["get","$ORDER"]"""
    const val WEIGHT_EXPRESSION = """["get","$WEIGHT"]"""
    const val ROTATION_EXPRESSION = """["get","$ROTATION"]"""
    const val OFFSET_EXPRESSION = """["array","number",2,["get","$OFFSET"]]"""
}
