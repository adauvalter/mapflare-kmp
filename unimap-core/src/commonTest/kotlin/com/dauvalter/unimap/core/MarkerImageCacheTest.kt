package com.dauvalter.unimap.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class MarkerImageCacheTest {
    private var created = 0
    private val cache = MarkerImageCache {
        created++
        Any()
    }

    private fun image() = MarkerIcon.Image(IntArray(1), width = 1, height = 1, density = 1f)

    @Test
    fun markersWithOneImageShareOneNativePicture() {
        val image = image()
        val first = cache.acquire(image)
        repeat(1000) { assertSame(first, cache.acquire(image)) }
        assertEquals(1, created)
    }

    @Test
    fun pictureGoesAwayWithItsLastMarker() {
        val image = image()
        val first = cache.acquire(image)
        cache.acquire(image)
        cache.release(image)
        assertSame(first, cache.acquire(image))
        cache.release(image)
        cache.release(image)
        assertNotSame(first, cache.acquire(image))
    }

    @Test
    fun imageMustMatchItsPixels() {
        assertFailsWith<IllegalArgumentException> { MarkerIcon.Image(IntArray(3), width = 2, height = 2, density = 1f) }
        assertFailsWith<IllegalArgumentException> { MarkerIcon.Image(IntArray(0), width = 0, height = 0, density = 1f) }
    }
}
