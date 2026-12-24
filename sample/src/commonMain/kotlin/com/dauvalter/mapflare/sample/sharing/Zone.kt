package com.dauvalter.mapflare.sample.sharing

import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.geojson.GeoJson
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Drawn by hand, roughly along the inner city. The holes are two parks where scooters must not stop. */
internal const val BERLIN_ZONE = """{
  "type": "Feature",
  "properties": { "name": "Berlin, inner city" },
  "geometry": {
    "type": "Polygon",
    "coordinates": [
        [[13.285,52.502],[13.283,52.515],[13.3,52.531],[13.328,52.537],[13.366,52.5425],
        [13.389,52.5495],[13.415,52.5495],[13.429,52.541],[13.455,52.528],[13.471,52.514],
        [13.474,52.503],[13.462,52.493],[13.455,52.474],[13.442,52.469],[13.414,52.467],
        [13.386,52.4705],[13.365,52.475],[13.342,52.4785],[13.329,52.48],[13.312,52.488],
        [13.291,52.495],[13.285,52.502]],
        [[13.389,52.479],[13.404,52.4805],[13.42,52.4775],[13.417,52.47],[13.396,52.4705],
        [13.389,52.479]],
        [[13.336,52.515],[13.35,52.5185],[13.369,52.518],[13.376,52.5155],[13.369,52.5095],
        [13.352,52.5095],[13.34,52.5115],[13.336,52.515]]
    ]
  }
}"""

/** [battery] in percent. */
internal data class Scooter(val number: Int, val position: LatLng, val battery: Int)

/** Spread over the zone, the same in every run. */
internal fun scootersIn(zone: GeoJson, count: Int = 2000): List<Scooter> {
    val bounds = checkNotNull(zone.bounds)
    val random = Random(7)
    return generateSequence {
        LatLng(
            random.nextDouble(bounds.southwest.latitude, bounds.northeast.latitude),
            random.nextDouble(bounds.southwest.longitude, bounds.northeast.longitude),
        )
    }.filter { place -> zone.areas.any { place in it } }.take(count)
        .mapIndexed { i, place ->
            Scooter(
                1000 + i,
                place,
                battery = (random.nextDouble() * random.nextDouble() * 100).toInt().let { 100 - it },
            )
        }
        .toList()
}

/** Made-up starts of trips, most of them around a few busy squares. */
internal fun demandIn(zone: GeoJson): List<LatLng> {
    val random = Random(11)
    val squares = listOf(
        LatLng(52.5219, 13.4132) to 900,
        LatLng(52.5050, 13.3320) to 700,
        LatLng(52.4992, 13.4180) to 800,
        LatLng(52.5251, 13.3694) to 500,
        LatLng(52.5096, 13.3759) to 400,
        LatLng(52.5055, 13.4490) to 600,
        LatLng(52.4870, 13.4250) to 400,
    )
    return squares.flatMap { (center, count) ->
        List(count) {
            val angle = random.nextDouble() * 2 * PI
            // Denser towards the middle.
            val distance = random.nextDouble() * random.nextDouble() * 0.022
            LatLng(center.latitude + distance * sin(angle), center.longitude + distance * 1.6 * cos(angle))
        }
    }.filter { place -> zone.areas.any { place in it } }
}
