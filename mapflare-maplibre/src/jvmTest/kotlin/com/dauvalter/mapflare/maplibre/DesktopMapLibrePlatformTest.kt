package com.dauvalter.mapflare.maplibre

import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.testing.MapEngineContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
