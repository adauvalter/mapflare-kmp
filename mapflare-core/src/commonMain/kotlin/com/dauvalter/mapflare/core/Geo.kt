package com.dauvalter.mapflare.core

/** A WGS-84 coordinate in degrees. Providers that use another datum convert at their boundary. */
public data class LatLng(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0) { "latitude must be in -90..90, was $latitude" }
        require(longitude in -180.0..180.0) { "longitude must be in -180..180, was $longitude" }
    }
}

/**
 * A rectangle of coordinates. When [southwest] lies east of [northeast], the rectangle crosses
 * the antimeridian.
 */
public data class LatLngBounds(val southwest: LatLng, val northeast: LatLng) {
    init {
        require(southwest.latitude <= northeast.latitude) {
            "southwest latitude ${southwest.latitude} is north of northeast latitude ${northeast.latitude}"
        }
    }

    public val crossesAntimeridian: Boolean get() = southwest.longitude > northeast.longitude

    public val center: LatLng
        get() {
            val east = northeast.longitude + if (crossesAntimeridian) 360.0 else 0.0
            val longitude = (southwest.longitude + east) / 2
            return LatLng(
                latitude = (southwest.latitude + northeast.latitude) / 2,
                longitude = if (longitude > 180.0) longitude - 360.0 else longitude,
            )
        }

    public operator fun contains(point: LatLng): Boolean {
        if (point.latitude !in southwest.latitude..northeast.latitude) return false
        return if (crossesAntimeridian) {
            point.longitude >= southwest.longitude || point.longitude <= northeast.longitude
        } else {
            point.longitude in southwest.longitude..northeast.longitude
        }
    }

    public companion object {
        /** The smallest bounds that contain every point, across the antimeridian if that is shorter. */
        public fun of(points: Collection<LatLng>): LatLngBounds {
            require(points.isNotEmpty()) { "bounds need at least one point" }
            val longitudes = points.map { it.longitude }.distinct().sorted()
            // The bounds are the complement of the widest empty gap between neighbouring longitudes.
            var west = longitudes.first()
            var east = longitudes.last()
            var widestGap = 360.0 - (east - west)
            for (i in 1 until longitudes.size) {
                val gap = longitudes[i] - longitudes[i - 1]
                if (gap > widestGap) {
                    widestGap = gap
                    west = longitudes[i]
                    east = longitudes[i - 1]
                }
            }
            return LatLngBounds(
                southwest = LatLng(points.minOf { it.latitude }, west),
                northeast = LatLng(points.maxOf { it.latitude }, east),
            )
        }
    }
}

/** A position inside the map view, in density-independent pixels from its top-left corner. */
public data class ScreenPoint(val x: Double, val y: Double)
