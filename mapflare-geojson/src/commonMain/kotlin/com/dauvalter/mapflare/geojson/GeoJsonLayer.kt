package com.dauvalter.mapflare.geojson

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.compose.MapScope
import com.dauvalter.mapflare.compose.Marker
import com.dauvalter.mapflare.compose.Polygon
import com.dauvalter.mapflare.compose.Polyline
import com.dauvalter.mapflare.core.MarkerIcon

/**
 * How one feature looks.
 *
 * @property strokeColor Of lines and of the borders of areas.
 * @property markerColor Of the pins for points, unless there is an [icon].
 */
@Immutable
public data class GeoJsonStyle(
    val strokeColor: Color = Color(0xFF555555),
    val strokeWidth: Dp = 2.dp,
    val fillColor: Color = Color(0x99555555),
    val markerColor: Color = Color.Unspecified,
    val icon: MarkerIcon.Image? = null,
) {
    public companion object {
        /**
         * Reads the colors that editors such as geojson.io write into a file: `stroke`, `stroke-width`,
         * `stroke-opacity`, `fill`, `fill-opacity` and `marker-color`.
         */
        public fun of(feature: GeoJsonFeature): GeoJsonStyle {
            val default = GeoJsonStyle()
            val stroke = feature.color("stroke") ?: default.strokeColor
            val fill = feature.color("fill")
            return GeoJsonStyle(
                strokeColor = stroke.withOpacity(feature.number("stroke-opacity") ?: 1.0),
                strokeWidth = feature.number("stroke-width")?.dp ?: default.strokeWidth,
                fillColor = (fill ?: default.fillColor).withOpacity(feature.number("fill-opacity") ?: 0.6),
                markerColor = feature.color("marker-color") ?: default.markerColor,
            )
        }
    }
}

/**
 * Shows [data] with lines, areas and markers. Files with many thousands of features are too much for it.
 *
 * @param id Must be unique within the map, like the id of a marker.
 * @param style By default the colors from the file.
 */
@Composable
public fun MapScope.GeoJsonLayer(
    data: GeoJson,
    id: String = "geojson",
    zIndex: Float = 0f,
    style: (GeoJsonFeature) -> GeoJsonStyle = GeoJsonStyle::of,
    onClick: ((GeoJsonFeature) -> Unit)? = null,
) {
    data.features.forEachIndexed { i, feature ->
        key(i) { Feature(feature, "$id-$i", zIndex, style(feature), onClick) }
    }
}

@Composable
private fun MapScope.Feature(
    feature: GeoJsonFeature,
    id: String,
    zIndex: Float,
    style: GeoJsonStyle,
    onClick: ((GeoJsonFeature) -> Unit)?,
) {
    val click = remember(feature, onClick) { onClick?.let { { it(feature) } } }
    feature.areas.forEachIndexed { i, area ->
        key("area", i) {
            Polygon(
                id = "$id-area-$i",
                points = area.outline,
                holes = area.holes,
                fillColor = style.fillColor,
                strokeColor = style.strokeColor,
                strokeWidth = style.strokeWidth,
                zIndex = zIndex,
                onClick = click,
            )
        }
    }
    feature.lines.forEachIndexed { i, line ->
        key("line", i) {
            Polyline("$id-line-$i", line, style.strokeColor, style.strokeWidth, zIndex = zIndex, onClick = click)
        }
    }
    val icon = style.icon
    feature.points.forEachIndexed { i, point ->
        key("point", i) {
            if (icon == null) {
                Marker("$id-point-$i", point, color = style.markerColor, zIndex = zIndex, onClick = click)
            } else {
                Marker("$id-point-$i", point, icon, zIndex = zIndex, onClick = click)
            }
        }
    }
}

private fun Color.withOpacity(opacity: Double): Color = copy(alpha = opacity.toFloat().coerceIn(0f, 1f))

/** `#1a9` or `#11aa99`, with or without the sign. */
private fun GeoJsonFeature.color(name: String): Color? {
    val digits = string(name)?.removePrefix("#") ?: return null
    val long = if (digits.length == 3) digits.flatMap { listOf(it, it) }.joinToString("") else digits
    if (long.length != 6) return null
    return long.toLongOrNull(radix = 16)?.let { Color(0xFF000000 or it) }
}
