package com.dauvalter.mapflare.core

import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Reads the compact text for lines in which Google, OSRM, Valhalla and others send routes.
 *
 * @param precision The decimal places of a coordinate. Google uses 5, Valhalla and "polyline6" of OSRM use 6.
 * @throws IllegalArgumentException if [encoded] is no such text or leads off the earth, which is also what
 * a wrong [precision] can cause.
 */
public fun decodePolyline(encoded: String, precision: Int = 5): List<LatLng> {
    val factor = factorOf(precision)
    var i = 0

    fun next(): Long {
        var result = 0L
        var shift = 0
        do {
            require(i < encoded.length) { "the encoded line ends in the middle of a coordinate" }
            val bits = encoded[i].code - 63
            require(bits in 0..63 && shift <= 35) { "this is not an encoded line, see character $i" }
            i++
            result = result or ((bits and 0x1F).toLong() shl shift)
            shift += 5
        } while (bits >= 0x20)
        return if (result and 1L != 0L) (result shr 1).inv() else result shr 1
    }

    var latitude = 0L
    var longitude = 0L
    return buildList {
        while (i < encoded.length) {
            latitude += next()
            longitude += next()
            add(LatLng(latitude / factor, longitude / factor))
        }
    }
}

/** Writes a line as the compact text that [decodePolyline] reads. Coordinates are rounded to [precision] places. */
public fun encodePolyline(points: List<LatLng>, precision: Int = 5): String {
    val factor = factorOf(precision)
    var latitude = 0L
    var longitude = 0L
    return buildString {
        for (point in points) {
            val nextLatitude = (point.latitude * factor).roundToLong()
            val nextLongitude = (point.longitude * factor).roundToLong()
            appendNumber(nextLatitude - latitude)
            appendNumber(nextLongitude - longitude)
            latitude = nextLatitude
            longitude = nextLongitude
        }
    }
}

private fun StringBuilder.appendNumber(number: Long) {
    var rest = if (number < 0) (number shl 1).inv() else number shl 1
    while (rest >= 0x20) {
        append(((rest and 0x1F or 0x20) + 63).toInt().toChar())
        rest = rest shr 5
    }
    append((rest + 63).toInt().toChar())
}

private fun factorOf(precision: Int): Double {
    require(precision in 1..7) { "precision must be in 1..7, was $precision" }
    return 10.0.pow(precision)
}
