package com.dauvalter.mapflare.maplibre

import com.dauvalter.mapflare.core.HeatData
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.core.cutIntoDashes
import kotlin.math.round

internal const val EMPTY_GEO_JSON = """{"type":"FeatureCollection","features":[]}"""

/**
 * Dashes are lines of their own, cut for [zoom]. The SDK can draw dashes too, but stretches them up
 * to twice between zoom levels.
 */
internal fun MapObject.Polyline.toGeoJson(zoom: Double): String {
    if (points.size < 2) return EMPTY_GEO_JSON
    val dash = dash
    return buildString {
        // The SDKs measure the way along a single line only, and a gradient needs that.
        if (dash == null) {
            appendFeature("LineString") { appendPoints(points) }
        } else {
            appendFeature("MultiLineString") { appendLines(cutIntoDashes(points, dash, zoom)) }
        }
    }
}

/** Rings are closed here, as GeoJSON wants it. */
internal fun MapObject.Polygon.toGeoJson(): String {
    if (points.size < 3) return EMPTY_GEO_JSON
    val outline = points.longitudes(near = points.first().longitude)
    // Where the outline counts on past the antimeridian, its holes must do the same.
    val middle = (outline.min() + outline.max()) / 2
    return buildString {
        appendFeature("Polygon") {
            append('[')
            appendPoints(points + points.first(), near = points.first().longitude)
            for (hole in holes) {
                if (hole.size < 3) continue
                append(',')
                appendPoints(hole + hole.first(), near = middle)
            }
            append(']')
        }
    }
}

internal fun HeatData.toGeoJson(): String = buildString {
    append("""{"type":"FeatureCollection","features":[""")
    points.forEachIndexed { i, (point, weight) ->
        if (i > 0) append(',')
        append("""{"type":"Feature","properties":{"${MarkerProperty.WEIGHT}":$weight},""")
        append(""""geometry":{"type":"Point","coordinates":""")
        appendPoint(point)
        append("}}")
    }
    append("]}")
}

internal fun MapObject.Points.toGeoJson(): String = buildString {
    append("""{"type":"FeatureCollection","features":[""")
    val colors = data.colors
    data.points.forEachIndexed { i, point ->
        if (i > 0) append(',')
        val c = colors?.get(i) ?: color
        append(
            """{"type":"Feature","properties":{"${MarkerProperty.COLOR}":"rgba(${c.red},${c.green},${c.blue},${c.alpha / 255.0})"},""",
        )
        append(""""geometry":{"type":"Point","coordinates":""")
        appendPoint(point)
        append("}}")
    }
    append("]}")
}

/** A marker as the marker layer needs it. [image] is the name of its picture in the style. */
internal class StyledMarker(val marker: MapObject.Marker, val image: String, val icon: MarkerIcon.Image) {
    /** Pins stand upright, although they are pictures here. */
    val canTurn: Boolean get() = marker.icon is MarkerIcon.Image
    val isFlat: Boolean get() = canTurn && marker.isFlat
    val rotation: Float get() = if (canTurn) marker.rotation else 0f
}

/** Image names come from this library, so nothing here needs escaping. */
internal fun Collection<StyledMarker>.toGeoJson(): String = buildString {
    append("""{"type":"FeatureCollection","features":[""")
    this@toGeoJson.forEachIndexed { i, styled ->
        if (i > 0) append(',')
        val icon = styled.icon
        // The layer centres pictures on their point. Offsets are in dp, down and to the right.
        val x = (0.5 - icon.anchor.x) * icon.width / icon.density
        val y = (0.5 - icon.anchor.y) * icon.height / icon.density
        append("""{"type":"Feature","geometry":{"type":"Point","coordinates":""")
        appendPoint(styled.marker.position)
        append("""},"properties":{"${MarkerProperty.IMAGE}":"${styled.image}",""")
        append(""""${MarkerProperty.OPACITY}":${styled.marker.alpha},""")
        append(""""${MarkerProperty.ORDER}":${styled.marker.zIndex},""")
        append(""""${MarkerProperty.ROTATION}":${styled.rotation},""")
        append(""""${MarkerProperty.FLAT}":${styled.isFlat},""")
        append(""""${MarkerProperty.OFFSET}":[$x,$y]}}""")
    }
    append("]}")
}

private inline fun StringBuilder.appendFeature(type: String, coordinates: StringBuilder.() -> Unit) {
    append("""{"type":"Feature","properties":{},"geometry":{"type":"$type","coordinates":""")
    coordinates()
    append("}}")
}

private fun StringBuilder.appendLines(lines: List<List<LatLng>>) {
    append('[')
    lines.forEachIndexed { i, line ->
        if (i > 0) append(',')
        appendPoints(line)
    }
    append(']')
}

private fun StringBuilder.appendPoints(points: List<LatLng>, near: Double? = points.firstOrNull()?.longitude) {
    val longitudes = points.longitudes(near ?: 0.0)
    append('[')
    points.forEachIndexed { i, point ->
        if (i > 0) append(',')
        appendPoint(point.latitude, longitudes[i])
    }
    append(']')
}

/**
 * Each on the short way from the one before, the first one from [near]. They count on past the
 * antimeridian, because the SDKs take longitudes as they are.
 */
private fun List<LatLng>.longitudes(near: Double): List<Double> {
    var last = near
    return map { point -> (point.longitude - 360 * round((point.longitude - last) / 360)).also { last = it } }
}

private fun StringBuilder.appendPoint(point: LatLng) = appendPoint(point.latitude, point.longitude)

private fun StringBuilder.appendPoint(latitude: Double, longitude: Double) {
    append('[').append(longitude).append(',').append(latitude).append(']')
}
