package com.dauvalter.mapflare.core

/**
 * @property zoom Web Mercator zoom: the world is `256 * 2^zoom` dp wide. Providers that count
 * zoom differently convert to this scale.
 * @property bearing Degrees clockwise from north.
 * @property tilt Degrees away from looking straight down.
 */
public data class CameraPosition(
    val target: LatLng,
    val zoom: Double = 12.0,
    val bearing: Double = 0.0,
    val tilt: Double = 0.0,
) {
    init {
        require(zoom.isFinite() && zoom >= 0.0) { "zoom must not be negative, was $zoom" }
        require(bearing.isFinite()) { "bearing must be finite, was $bearing" }
        require(tilt in 0.0..90.0) { "tilt must be in 0..90, was $tilt" }
    }
}

public sealed interface CameraUpdate {
    public data class To(val position: CameraPosition) : CameraUpdate

    /** Fits [bounds] into the view, facing north without tilt. [padding] is in dp. */
    public data class Fit(val bounds: LatLngBounds, val padding: Double = 0.0) : CameraUpdate
}
