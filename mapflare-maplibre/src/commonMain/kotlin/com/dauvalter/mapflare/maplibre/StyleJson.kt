package com.dauvalter.mapflare.maplibre

import com.dauvalter.mapflare.core.MapColor
import com.dauvalter.mapflare.core.MapObject

/** A layer as the style specification describes it, for SDKs that take that. All values are JSON. */
private class LayerSpec(
    val type: String,
    val paint: List<Pair<String, Any>>,
    val layout: List<Pair<String, Any>> = emptyList(),
    val filter: String? = null,
)

internal fun StyleLayer.toJson(): String {
    fun List<Pair<String, Any>>.toJson() = joinToString(",", "{", "}") { (name, value) -> "\"$name\":$value" }
    val spec = spec()
    val filterPart = if (spec.filter == null) "" else "\"filter\":${spec.filter},"
    return """{"id":"$id","type":"${spec.type}","source":"$source",$filterPart""" +
        """"paint":${spec.paint.toJson()},"layout":${spec.layout.toJson()}}"""
}

/** Everything that the layer says about its look, with values in JSON. */
internal fun StyleLayer.properties(): List<Pair<String, Any>> = spec().let { it.paint + it.layout }

private fun StyleLayer.spec(): LayerSpec = when (this) {
    is StyleLayer.Line -> LayerSpec(
        "line",
        paint = listOfNotNull(
            "line-color" to color.toJson(),
            "line-width" to width,
            gradientExpression?.let { "line-gradient" to it },
        ),
        layout = listOf("line-join" to "\"round\"", "line-cap" to if (hasRoundEnds) "\"round\"" else "\"butt\""),
    )

    // The outline has a layer of its own.
    is StyleLayer.Fill -> LayerSpec("fill", paint = listOf("fill-color" to color.toJson(), "fill-antialias" to false))

    is StyleLayer.Raster -> LayerSpec("raster", paint = listOf("raster-opacity" to alpha))

    is StyleLayer.Heat -> LayerSpec(
        "heatmap",
        paint = listOf(
            "heatmap-radius" to radius,
            "heatmap-weight" to MarkerProperty.WEIGHT_EXPRESSION,
            "heatmap-intensity" to intensityExpression,
            "heatmap-color" to colorExpression,
            "heatmap-opacity" to alpha,
        ),
    )

    is StyleLayer.Circles -> LayerSpec(
        "circle",
        paint = listOf(
            "circle-radius" to innerRadius,
            "circle-color" to MarkerProperty.COLOR_EXPRESSION,
            "circle-stroke-color" to strokeColor.toJson(),
            "circle-stroke-width" to strokeWidth,
        ),
    )

    is StyleLayer.Markers -> LayerSpec(
        "symbol",
        paint = listOf("icon-opacity" to MarkerProperty.OPACITY_EXPRESSION),
        layout = listOf(
            "icon-image" to MarkerProperty.IMAGE_EXPRESSION,
            "icon-offset" to MarkerProperty.OFFSET_EXPRESSION,
            "icon-rotate" to MarkerProperty.ROTATION_EXPRESSION,
            "icon-rotation-alignment" to "\"$alignment\"",
            "icon-pitch-alignment" to "\"$alignment\"",
            "symbol-sort-key" to MarkerProperty.ORDER_EXPRESSION,
            "icon-allow-overlap" to true,
            "icon-ignore-placement" to true,
        ),
        filter = filter,
    )
}

private fun MapColor.toJson() = "\"rgba($red,$green,$blue,${alpha / 255.0})\""

private fun String.quoted() = "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

internal fun MapObject.Tiles.toSourceJson(): String =
    """{"type":"raster","tiles":[${url.quoted()}],"tileSize":$TILE_SIZE,"minzoom":$minZoom,"maxzoom":$maxZoom}"""
