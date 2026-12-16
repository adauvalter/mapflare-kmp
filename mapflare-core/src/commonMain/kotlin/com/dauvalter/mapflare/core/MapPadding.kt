package com.dauvalter.mapflare.core

/** The edges of the map that something else covers, such as a bar or a sheet. In dp. */
public data class MapPadding(
    val left: Double = 0.0,
    val top: Double = 0.0,
    val right: Double = 0.0,
    val bottom: Double = 0.0,
) {
    init {
        require(listOf(left, top, right, bottom).all { it.isFinite() && it >= 0 }) {
            "padding must not be negative, was $this"
        }
    }

    public companion object {
        public val Zero: MapPadding = MapPadding()
    }
}
