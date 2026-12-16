package com.dauvalter.mapflare.core

/**
 * Where the user is.
 *
 * @property accuracy Radius in metres of the circle the user is probably in. Null if unknown.
 * @property heading Where the user faces, in degrees clockwise from true north. Null if unknown.
 */
public data class UserLocation(val position: LatLng, val accuracy: Double? = null, val heading: Double? = null) {
    init {
        require(accuracy == null || (accuracy.isFinite() && accuracy >= 0)) {
            "accuracy must not be negative, was $accuracy"
        }
        require(heading == null || heading.isFinite()) { "heading must be finite, was $heading" }
    }
}
