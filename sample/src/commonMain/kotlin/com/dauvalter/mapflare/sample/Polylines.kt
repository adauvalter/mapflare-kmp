package com.dauvalter.mapflare.sample

import com.dauvalter.mapflare.core.LatLng

/** Reads Google's compact text format for lines, which routing servers speak too. */
internal fun decodePolyline(encoded: String): List<LatLng> {
    var i = 0

    fun next(): Int {
        var result = 0
        var shift = 0
        do {
            val bits = encoded[i++].code - 63
            result = result or ((bits and 0x1F) shl shift)
            shift += 5
        } while (bits >= 0x20)
        return if (result and 1 != 0) (result shr 1).inv() else result shr 1
    }

    var latitude = 0
    var longitude = 0
    return buildList {
        while (i < encoded.length) {
            latitude += next()
            longitude += next()
            add(LatLng(latitude / 1e5, longitude / 1e5))
        }
    }
}
