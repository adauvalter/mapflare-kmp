package com.dauvalter.unimap.maplibre

import com.dauvalter.unimap.core.CameraPosition
import com.dauvalter.unimap.core.CameraUpdate
import com.dauvalter.unimap.core.LatLng
import com.dauvalter.unimap.core.LineDash
import com.dauvalter.unimap.core.MapColor
import com.dauvalter.unimap.core.MapSettings
import com.dauvalter.unimap.core.MarkerIcon
import com.dauvalter.unimap.core.ScreenPoint

/**
 * The little that differs between the MapLibre SDKs. Sources, layers and images belong to the
 * loaded style: they may be touched only after [Listener.onStyleLoaded] and vanish with the style.
 */
internal interface MapLibrePlatform {
    var listener: Listener?

    val cameraPosition: CameraPosition

    fun applyGestures(settings: MapSettings)

    fun moveCamera(update: CameraUpdate)

    suspend fun animateCamera(update: CameraUpdate, durationMillis: Int)

    fun toScreen(position: LatLng): ScreenPoint?

    fun toLatLng(point: ScreenPoint): LatLng?

    fun loadStyle(url: String)

    fun addSource(id: String, geoJson: String)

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

        fun onLongPress(point: ScreenPoint)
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
        val dash: LineDash? = null,
    ) : StyleLayer {
        /** The style language measures dashes in line widths. Null for a solid line. */
        val dashArray: List<Double>?
            get() = dash?.takeIf { width > 0 }?.let { listOf(it.length / width, it.gap / width) }
    }

    data class Fill(override val id: String, override val source: String, val color: MapColor) : StyleLayer

    /** One icon per point. The points carry the properties named in [MarkerProperty]. */
    data class Markers(override val id: String, override val source: String) : StyleLayer
}

internal object MarkerProperty {
    const val IMAGE = "image"
    const val OPACITY = "opacity"
    const val ORDER = "order"
    const val OFFSET = "offset"

    const val IMAGE_EXPRESSION = """["get","$IMAGE"]"""
    const val OPACITY_EXPRESSION = """["get","$OPACITY"]"""
    const val ORDER_EXPRESSION = """["get","$ORDER"]"""
    const val OFFSET_EXPRESSION = """["array","number",2,["get","$OFFSET"]]"""
}
