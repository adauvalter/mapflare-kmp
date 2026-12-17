package com.dauvalter.mapflare.compose

import com.dauvalter.mapflare.core.LatLng

/** On the straight line between two places, the short way around the world. */
internal fun between(from: LatLng, to: LatLng, progress: Double): LatLng {
    if (progress >= 1) return to
    val longitude = from.longitude + turn(from.longitude, to.longitude) * progress
    return LatLng(
        latitude = from.latitude + (to.latitude - from.latitude) * progress,
        longitude = if (longitude > 180) {
            longitude - 360
        } else if (longitude < -180) {
            longitude + 360
        } else {
            longitude
        },
    )
}

/** The short way from one angle to another, -180..180. */
internal fun turn(from: Double, to: Double): Double = (to - from + 180).mod(360.0) - 180
