package com.dauvalter.mapflare.core

/** How a marker looks. */
public sealed interface MarkerIcon {
    /**
     * The SDK's own pin.
     *
     * @property color Null for the SDK's default. Without [MapCapability.ExactMarkerColor] only its hue counts.
     */
    public data class Pin(val color: MapColor? = null) : MarkerIcon

    /**
     * A picture. Compared by identity: give many markers the same instance and the SDK gets it once.
     *
     * @property pixels Rows from the top, each pixel as 0xAARRGGBB without premultiplied alpha. Must not change.
     * @property density Pixels per dp.
     * @property anchor The point of the picture that lies on the marker's position.
     */
    public class Image(
        public val pixels: IntArray,
        public val width: Int,
        public val height: Int,
        public val density: Float,
        public val anchor: MarkerAnchor = MarkerAnchor.BottomCenter,
    ) : MarkerIcon {
        init {
            require(width > 0 && height > 0) { "a marker image must not be empty, was $width x $height" }
            require(pixels.size == width * height) { "expected ${width * height} pixels, got ${pixels.size}" }
            require(density > 0) { "density must be positive, was $density" }
        }
    }
}

/** A point of a picture as fractions of its size, from the top-left corner. */
public data class MarkerAnchor(val x: Float, val y: Float) {
    public companion object {
        public val Center: MarkerAnchor = MarkerAnchor(0.5f, 0.5f)
        public val BottomCenter: MarkerAnchor = MarkerAnchor(0.5f, 1f)
    }
}

/**
 * For provider authors: the native pictures of the markers on one map. Markers with the same image
 * share one native picture, which goes away with the last of them.
 */
public class MarkerImageCache<N : Any>(
    private val onRemoved: (N) -> Unit = {},
    private val create: (MarkerIcon.Image) -> N,
) {
    private class Entry<N>(val native: N, var users: Int)

    private val entries = HashMap<MarkerIcon.Image, Entry<N>>()

    /** Pair every call with a [release]. When a marker changes its icon, acquire the new one first. */
    public fun acquire(image: MarkerIcon.Image): N {
        val entry = entries.getOrPut(image) { Entry(create(image), users = 0) }
        entry.users++
        return entry.native
    }

    public fun release(image: MarkerIcon.Image) {
        val entry = checkNotNull(entries[image]) { "released an image that was not acquired" }
        if (--entry.users > 0) return
        entries.remove(image)
        onRemoved(entry.native)
    }
}
