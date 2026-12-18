package com.dauvalter.mapflare.maplibre

import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.testing.MapEngineContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopMapLibrePlatformTest {
    private val platforms = mutableListOf<DesktopMapLibrePlatform>()

    private val contract = MapEngineContract { width, height ->
        val start = CameraPosition(LatLng(0.0, 0.0), zoom = 3.0)
        val platform = runBlocking {
            DesktopMapLibrePlatform.create(CoroutineScope(Dispatchers.Default), width, height, density = 1f, start)
        }
        platforms += platform
        MapLibreEngine(platform, MapLibreStyles.OpenFreeMap) {
            MarkerIcon.Image(IntArray(1), width = 1, height = 1, density = 1f)
        }
    }

    @AfterTest
    fun closeMaps() = platforms.forEach { it.close() }

    /** Leaves the picture in build/pictures, to see how the map looks on every system that runs the tests. */
    @Test
    fun drawsTheMap() {
        val start = CameraPosition(LatLng(52.52, 13.40), zoom = 12.0)
        val platform = runBlocking {
            DesktopMapLibrePlatform.create(CoroutineScope(Dispatchers.Default), 480.0, 320.0, density = 1f, start)
        }
        platforms += platform
        MapLibreEngine(platform, MapLibreStyles.OpenFreeMap) {
            MarkerIcon.Image(IntArray(1), width = 1, height = 1, density = 1f)
        }.applySettings(MapSettings())
        var picture: Image? = null
        var colors = 0
        // The style and the tiles come over the network.
        val end = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < end && colors < ENOUGH_COLORS) {
            picture = platform.draw() ?: picture
            colors = picture?.let(::countColors) ?: 0
            Thread.sleep(50)
        }
        // A little longer for the last tiles and names.
        repeat(40) {
            picture = platform.draw() ?: picture
            Thread.sleep(50)
        }
        val drawn = checkNotNull(picture) { "MapLibre drew nothing" }
        val system = System.getProperty("os.name").lowercase().substringBefore(' ')
        File("build/pictures").mkdirs()
        File("build/pictures/desktop-$system-${System.getProperty("os.arch")}.png")
            .writeBytes(checkNotNull(drawn.encodeToData(EncodedImageFormat.PNG)).bytes)
        assertTrue(countColors(drawn) >= ENOUGH_COLORS, "Only ${countColors(drawn)} colors, so no map")
    }

    private fun countColors(picture: Image): Int {
        val bitmap = Bitmap().apply { allocPixels(picture.imageInfo) }
        picture.readPixels(bitmap)
        val bytes = bitmap.readPixels() ?: return 0
        bitmap.close()
        return (bytes.indices step 4 * 7).map { at ->
            (bytes[at].toInt() and 0xFF shl 16) or (bytes[at + 1].toInt() and 0xFF shl 8) or
                (bytes[at + 2].toInt() and 0xFF)
        }.toSet().size
    }

    @Test
    fun readsTheLinksInCredits() {
        val html = """<a href="https://openfreemap.org" target="_blank">OpenFreeMap</a> &copy; <a href='x'>Me</a>"""
        assertEquals(listOf("OpenFreeMap" to "https://openfreemap.org", " © " to null, "Me" to null), readLinks(html))
    }

    @Test
    fun zoomHasTheWebMercatorScale() = contract.zoomHasTheWebMercatorScale()

    @Test
    fun cameraPositionRoundTrips() = contract.cameraPositionRoundTrips()

    @Test
    fun fitShowsTheWholeBounds() = contract.fitShowsTheWholeBounds()

    @Test
    fun fitCrossesTheAntimeridian() = contract.fitCrossesTheAntimeridian()

    @Test
    fun paddingMovesTheTarget() = contract.paddingMovesTheTarget()

    @Test
    fun changingThePaddingKeepsTheCameraPosition() = contract.changingThePaddingKeepsTheCameraPosition()

    @Test
    fun fitStaysInsideThePadding() = contract.fitStaysInsideThePadding()

    @Test
    fun limitsHoldTheCamera() = contract.limitsHoldTheCamera()

    @Test
    fun screenPointsRoundTrip() = contract.screenPointsRoundTrip()

    private companion object {
        /** A map of a city has many more, a blank picture one. */
        const val ENOUGH_COLORS = 50
    }
}
