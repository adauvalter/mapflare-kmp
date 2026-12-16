package com.dauvalter.mapflare.sample.sharing

import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.geojson.GeoJson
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

/** Spread over the zone, the same in every run. */
internal fun scootersIn(zone: GeoJson): List<LatLng> {
    val bounds = checkNotNull(zone.bounds)
    val random = Random(7)
    return generateSequence {
        LatLng(
            random.nextDouble(bounds.southwest.latitude, bounds.northeast.latitude),
            random.nextDouble(bounds.southwest.longitude, bounds.northeast.longitude),
        )
    }.filter { place -> zone.areas.any { place in it } }.take(40).toList()
}
