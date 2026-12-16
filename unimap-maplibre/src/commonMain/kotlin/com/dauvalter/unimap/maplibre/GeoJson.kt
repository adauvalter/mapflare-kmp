package com.dauvalter.unimap.maplibre

import com.dauvalter.unimap.core.LatLng
import com.dauvalter.unimap.core.MapObject
import com.dauvalter.unimap.core.MarkerIcon

internal const val EMPTY_GEO_JSON = """{"type":"FeatureCollection","features":[]}"""

internal fun MapObject.Polyline.toGeoJson(): String =
    if (points.size < 2) EMPTY_GEO_JSON else buildString { appendFeature("LineString") { appendPoints(points) } }

/** Rings are closed here, as GeoJSON wants it. */
internal fun MapObject.Polygon.toGeoJson(): String {
    val rings = (listOf(points) + holes).filter { it.size >= 3 }
    if (points.size < 3) return EMPTY_GEO_JSON
    return buildString {
        appendFeature("Polygon") {
            append('[')
            rings.forEachIndexed { i, ring ->
                if (i > 0) append(',')
                appendPoints(ring + ring.first())
            }
            append(']')
        }
    }
}

/** A marker as the marker layer needs it. [image] is the name of its picture in the style. */
internal class StyledMarker(val marker: MapObject.Marker, val image: String, val icon: MarkerIcon.Image)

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
        append(""""${MarkerProperty.OFFSET}":[$x,$y]}}""")
    }
    append("]}")
}

private inline fun StringBuilder.appendFeature(type: String, coordinates: StringBuilder.() -> Unit) {
    append("""{"type":"Feature","properties":{},"geometry":{"type":"$type","coordinates":""")
    coordinates()
    append("}}")
}

private fun StringBuilder.appendPoints(points: List<LatLng>) {
    append('[')
    points.forEachIndexed { i, point ->
        if (i > 0) append(',')
        appendPoint(point)
    }
    append(']')
}

private fun StringBuilder.appendPoint(point: LatLng) {
    append('[').append(point.longitude).append(',').append(point.latitude).append(']')
}
