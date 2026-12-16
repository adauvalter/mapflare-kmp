package com.dauvalter.mapflare.geojson

import com.dauvalter.mapflare.core.Area
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LatLngBounds
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** The contents of a GeoJSON file. */
public data class GeoJson(val features: List<GeoJsonFeature>) {
    /** Every area of every feature, for example for a `Mask` that covers everything else. */
    public val areas: List<Area> get() = features.flatMap { it.areas }

    /** Around everything in the file, to point the camera at it. Null if there is nothing. */
    public val bounds: LatLngBounds?
        get() = features.flatMap { feature ->
            feature.points + feature.lines.flatten() + feature.areas.flatMap { it.outline }
        }.takeIf { it.isNotEmpty() }?.let(LatLngBounds::of)

    public companion object {
        /**
         * Reads a feature collection, a single feature or a bare geometry. Heights are left out. Files of
         * more than a few hundred kilobytes are better read on a background thread.
         *
         * @throws IllegalArgumentException if [text] is not GeoJSON.
         */
        public fun parse(text: String): GeoJson {
            val root = try {
                Json.parseToJsonElement(text)
            } catch (broken: SerializationException) {
                throw IllegalArgumentException("This is not JSON: ${broken.message}", broken)
            }
            return GeoJson(root.asObject("GeoJSON").readFeatures())
        }
    }
}

/**
 * One thing in a GeoJSON file. Its geometry is sorted by kind, because a feature may have many parts and
 * even different ones.
 *
 * @property id The id from the file, if it has one.
 * @property properties What the file says about it: strings, numbers as [Double], booleans, lists, maps and
 * nulls.
 */
public data class GeoJsonFeature(
    val id: String? = null,
    val points: List<LatLng> = emptyList(),
    val lines: List<List<LatLng>> = emptyList(),
    val areas: List<Area> = emptyList(),
    val properties: Map<String, Any?> = emptyMap(),
) {
    /** The text of a property. Null if there is none or if it is something else. */
    public fun string(name: String): String? = properties[name] as? String

    /** A property that is a number. Null if there is none or if it is something else. */
    public fun number(name: String): Double? = properties[name] as? Double
}

private fun JsonObject.readFeatures(): List<GeoJsonFeature> = when (val type = type()) {
    "FeatureCollection" -> list("features").map { it.asObject("a feature").readFeature() }
    "Feature" -> listOf(readFeature())
    else -> listOf(Parts().also { it.read(this, type) }.toFeature())
}

private fun JsonObject.readFeature(): GeoJsonFeature {
    require(type() == "Feature") { "expected a Feature, found ${type()}" }
    val parts = Parts()
    // A feature without a place is allowed.
    (get("geometry") as? JsonObject)?.let { parts.read(it, it.type()) }
    return parts.toFeature().copy(
        id = (get("id") as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content,
        properties = (get("properties") as? JsonObject)?.mapValues { it.value.toValue() }.orEmpty(),
    )
}

private class Parts {
    private val points = mutableListOf<LatLng>()
    private val lines = mutableListOf<List<LatLng>>()
    private val areas = mutableListOf<Area>()

    fun toFeature() = GeoJsonFeature(points = points, lines = lines, areas = areas)

    fun read(geometry: JsonObject, type: String) {
        when (type) {
            "Point" -> geometry.list("coordinates").takeIf { it.isNotEmpty() }?.let { points += it.toPosition() }

            "MultiPoint" -> points += geometry.list("coordinates").toLine()

            "LineString" -> lines += geometry.list("coordinates").toLine()

            "MultiLineString" -> geometry.list("coordinates").mapTo(lines) { it.asList().toLine() }

            "Polygon" -> geometry.list("coordinates").toArea()?.let { areas += it }

            "MultiPolygon" -> geometry.list("coordinates").mapNotNullTo(areas) { it.asList().toArea() }

            "GeometryCollection" -> for (part in geometry.list("geometries")) {
                part.asObject("a geometry").let { read(it, it.type()) }
            }

            else -> throw IllegalArgumentException("unknown GeoJSON type $type")
        }
    }
}

private fun JsonArray.toArea(): Area? {
    // GeoJSON repeats the first point at the end.
    val rings = map { it.asList().toLine() }.map { if (it.size > 1 && it.first() == it.last()) it.dropLast(1) else it }
    return rings.firstOrNull()?.let { Area(it, rings.drop(1)) }
}

private fun JsonArray.toLine(): List<LatLng> = map { it.asList().toPosition() }

/** Longitude comes first. Some files count on past the antimeridian. */
private fun JsonArray.toPosition(): LatLng {
    val longitude = getOrNull(0).toNumber()
    val latitude = getOrNull(1).toNumber()
    require(latitude in -90.0..90.0) { "latitude $latitude is not on earth. GeoJSON wants the longitude first." }
    val wrapped = if (longitude in -180.0..180.0) longitude else (longitude + 180).mod(360.0) - 180
    return LatLng(latitude, wrapped)
}

private fun JsonElement?.toNumber(): Double =
    requireNotNull((this as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }) {
        "expected a number, found $this"
    }

private fun JsonObject.type(): String =
    requireNotNull((get("type") as? JsonPrimitive)?.takeIf { it.isString }?.content) { "a GeoJSON object has no type" }

private fun JsonObject.list(name: String): JsonArray =
    requireNotNull(get(name) as? JsonArray) { "${type()} has no list of $name" }

private fun JsonElement.asList(): JsonArray = requireNotNull(this as? JsonArray) { "expected a list, found $this" }

private fun JsonElement.asObject(what: String): JsonObject =
    requireNotNull(this as? JsonObject) { "expected $what, found something else" }

private fun JsonElement.toValue(): Any? = when (this) {
    is JsonNull -> null
    is JsonPrimitive -> if (isString) content else booleanOrNull ?: doubleOrNull ?: content
    is JsonArray -> map { it.toValue() }
    is JsonObject -> mapValues { it.value.toValue() }
}
