package com.dauvalter.mapflare.core

/**
 * Where the camera may go, by hand and by code.
 *
 * @property bounds Holds the camera target. What lies outside can still be seen at the edges of the view.
 */
public data class CameraLimits(
    val minZoom: Double? = null,
    val maxZoom: Double? = null,
    val bounds: LatLngBounds? = null,
) {
    init {
        require(minZoom == null || (minZoom.isFinite() && minZoom >= 0)) {
            "minZoom must not be negative, was $minZoom"
        }
        require(maxZoom == null || (maxZoom.isFinite() && maxZoom >= (minZoom ?: 0.0))) {
            "maxZoom must not be below minZoom ($minZoom) or 0, was $maxZoom"
        }
    }

    /** The closest position within the limits. */
    public fun coerce(position: CameraPosition): CameraPosition = position.copy(
        target = bounds?.closestTo(position.target) ?: position.target,
        zoom = position.zoom.coerceIn(minZoom ?: 0.0, maxZoom ?: Double.MAX_VALUE),
    )

    /** For provider authors: [CameraUpdate.Fit] stays as it is, because only the SDK knows where it leads. */
    public fun coerce(update: CameraUpdate): CameraUpdate = when (update) {
        is CameraUpdate.To -> CameraUpdate.To(coerce(update.position))
        is CameraUpdate.Fit -> update
    }

    public companion object {
        public val None: CameraLimits = CameraLimits()
    }
}

private fun LatLngBounds.closestTo(point: LatLng): LatLng {
    if (point in this) return point
    val latitude = point.latitude.coerceIn(southwest.latitude, northeast.latitude)
    val isBetween = LatLng(latitude, point.longitude) in this
    val toWest = (southwest.longitude - point.longitude).mod(360.0)
    val toEast = (point.longitude - northeast.longitude).mod(360.0)
    val longitude = when {
        isBetween -> point.longitude
        toWest < toEast -> southwest.longitude
        else -> northeast.longitude
    }
    return LatLng(latitude, longitude)
}
