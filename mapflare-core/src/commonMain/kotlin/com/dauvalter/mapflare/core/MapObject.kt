package com.dauvalter.mapflare.core

import kotlin.jvm.JvmInline

/** A colour packed as 0xAARRGGBB. */
@JvmInline
public value class MapColor(public val argb: Int) {
    public val alpha: Int get() = argb ushr 24
    public val red: Int get() = argb shr 16 and 0xFF
    public val green: Int get() = argb shr 8 and 0xFF
    public val blue: Int get() = argb and 0xFF
}

/**
 * Something drawn on the map. [id] is its identity: a new value with a known id updates the
 * native object in place, so ids must be stable and unique within a map.
 */
public sealed interface MapObject {
    public val id: String
    public val zIndex: Float
    public val clickable: Boolean

    /**
     * Pins always stand upright, so [rotation] and [isFlat] matter only for a [MarkerIcon.Image].
     *
     * @property rotation Turns the picture around its anchor, in degrees clockwise.
     * @property isFlat Whether the marker lies on the map. It then turns and tilts with the map, and its
     * [rotation] counts from north. Otherwise it faces the viewer, and [rotation] counts from the top
     * of the view.
     * @property isDraggable Whether a long press picks the marker up, so that it follows the finger.
     */
    public data class Marker(
        override val id: String,
        val position: LatLng,
        val title: String? = null,
        val snippet: String? = null,
        val icon: MarkerIcon = MarkerIcon.Pin(),
        val alpha: Float = 1f,
        override val zIndex: Float = 0f,
        override val clickable: Boolean = false,
        val rotation: Float = 0f,
        val isFlat: Boolean = false,
        val isDraggable: Boolean = false,
    ) : MapObject

    /**
     * @property width Line width in dp.
     * @property colors One for every point, in place of [color]. Between the points they blend. Not
     * possible together with [dash].
     */
    public data class Polyline(
        override val id: String,
        val points: List<LatLng>,
        val color: MapColor,
        val width: Double,
        val dash: LineDash? = null,
        override val zIndex: Float = 0f,
        override val clickable: Boolean = false,
        val colors: List<MapColor>? = null,
    ) : MapObject {
        init {
            require(colors == null || colors.size == points.size) {
                "line $id has ${points.size} points but ${colors?.size} colors"
            }
            require(colors == null || dash == null) { "line $id cannot have both colors and dashes" }
        }
    }

    /** @property strokeWidth Outline width in dp. */
    public data class Polygon(
        override val id: String,
        val points: List<LatLng>,
        val holes: List<List<LatLng>> = emptyList(),
        val fillColor: MapColor,
        val strokeColor: MapColor,
        val strokeWidth: Double,
        override val zIndex: Float = 0f,
        override val clickable: Boolean = false,
    ) : MapObject

    /**
     * Pictures from a server over the map, but below all other objects.
     *
     * @property url With `{z}`, `{x}` and `{y}` for the zoom, the column and the row from the north.
     * @property minZoom The first zoom that the server has. Nothing is shown before it.
     * @property maxZoom The last zoom that the server has. Closer up its tiles are enlarged.
     */
    public data class Tiles(
        override val id: String,
        val url: String,
        val minZoom: Int = 0,
        val maxZoom: Int = 22,
        val alpha: Float = 1f,
        override val zIndex: Float = 0f,
    ) : MapObject {
        override val clickable: Boolean get() = false

        init {
            require(PLACEHOLDERS.all { it in url }) { "the tile url needs {z}, {x} and {y}, was $url" }
            require(minZoom in 0..maxZoom) { "minZoom must be in 0..maxZoom ($maxZoom), was $minZoom" }
        }

        private companion object {
            val PLACEHOLDERS = listOf("{z}", "{x}", "{y}")
        }
    }

    /**
     * Very many points as small discs, such as all scooters of a city. Faster than markers, but the points
     * have no pictures, and a tap finds the point by its place, see [PointData.nearest].
     *
     * @property radius In dp, with the [strokeWidth] inside it.
     */
    public data class Points(
        override val id: String,
        val data: PointData,
        val color: MapColor,
        val radius: Double = 4.0,
        val strokeColor: MapColor = MapColor(0xFFFFFFFF.toInt()),
        val strokeWidth: Double = 1.0,
        override val zIndex: Float = 0f,
    ) : MapObject {
        override val clickable: Boolean get() = false

        init {
            require(radius > 0) { "the radius must be positive, was $radius" }
            require(strokeWidth >= 0) { "the stroke width must not be negative, was $strokeWidth" }
        }
    }

    /**
     * Shows where many points are close together. Lies over [Tiles] and below all other objects.
     *
     * @property colors From cold to hot, at even distances. The first one should be transparent.
     */
    public data class HeatMap(
        override val id: String,
        val data: HeatData,
        val colors: List<MapColor>,
        val alpha: Float = 1f,
        override val zIndex: Float = 0f,
    ) : MapObject {
        override val clickable: Boolean get() = false

        init {
            require(colors.size >= 2) { "a heat map needs at least two colors" }
        }
    }
}

/** For provider authors: whether the object is drawn over [other]. Among equals the later one is. */
public fun MapObject.isAbove(other: MapObject): Boolean =
    if (level == other.level) zIndex > other.zIndex else level > other.level

private val MapObject.level: Int
    get() = when (this) {
        is MapObject.Tiles -> 0
        is MapObject.HeatMap -> 1
        else -> 2
    }

/** Lengths in dp. */
public data class LineDash(val length: Double, val gap: Double) {
    init {
        require(length > 0 && gap > 0) { "dash length and gap must be positive" }
    }
}
