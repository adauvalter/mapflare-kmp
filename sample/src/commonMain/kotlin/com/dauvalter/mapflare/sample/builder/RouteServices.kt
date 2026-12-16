package com.dauvalter.mapflare.sample.builder

import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.sample.decodePolyline
import com.dauvalter.mapflare.sample.httpGet
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** What the route builder asks the internet for. Both throw when there is no answer. */
internal interface RouteServices {
    /** The way along streets and paths, including both ends as close as they come to them. */
    suspend fun walk(from: LatLng, to: LatLng): List<LatLng>

    /** Metres above the sea for every point. */
    suspend fun elevations(points: List<LatLng>): List<Double>
}

/**
 * Free public servers, fine for a demo: OSRM run by FOSSGIS with OpenStreetMap data, and Open-Meteo.
 * An app with users needs servers of its own.
 */
internal object PublicRouteServices : RouteServices {
    override suspend fun walk(from: LatLng, to: LatLng): List<LatLng> {
        val ends = listOf(from, to).joinToString(";") { "${it.longitude},${it.latitude}" }
        val answer = httpGet("$ROUTER/$ends?overview=full&geometries=polyline")
        val route = Json.parseToJsonElement(answer).jsonObject.getValue("routes").jsonArray.first().jsonObject
        return decodePolyline(route.getValue("geometry").jsonPrimitive.content)
    }

    override suspend fun elevations(points: List<LatLng>): List<Double> {
        val latitudes = points.joinToString(",") { "${it.latitude}" }
        val longitudes = points.joinToString(",") { "${it.longitude}" }
        val answer = httpGet("$ELEVATIONS?latitude=$latitudes&longitude=$longitudes")
        return Json.parseToJsonElement(answer).jsonObject.getValue("elevation").jsonArray.map {
            it.jsonPrimitive.double
        }
    }

    private const val ROUTER = "https://routing.openstreetmap.de/routed-foot/route/v1/foot"
    private const val ELEVATIONS = "https://api.open-meteo.com/v1/elevation"
}
