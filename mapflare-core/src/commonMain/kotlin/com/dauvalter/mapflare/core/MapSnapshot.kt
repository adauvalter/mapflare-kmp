package com.dauvalter.mapflare.core

/**
 * A picture of a map.
 *
 * @property pixels Rows from the top, each pixel as 0xAARRGGBB without premultiplied alpha.
 * @property density Pixels per dp.
 */
public class MapSnapshot(
    public val pixels: IntArray,
    public val width: Int,
    public val height: Int,
    public val density: Float,
) {
    init {
        require(width > 0 && height > 0) { "a snapshot must not be empty, was $width x $height" }
        require(pixels.size == width * height) { "expected ${width * height} pixels, got ${pixels.size}" }
    }
}
