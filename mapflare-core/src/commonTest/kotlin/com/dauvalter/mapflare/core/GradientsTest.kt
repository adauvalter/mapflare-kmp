package com.dauvalter.mapflare.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GradientsTest {
    private val red = MapColor(0xFFFF0000.toInt())
    private val green = MapColor(0xFF00FF00.toInt())
    private val blue = MapColor(0xFF0000FF.toInt())

    private fun line(longitudes: List<Double>, colors: List<MapColor>?) =
        MapObject.Polyline("line", longitudes.map { LatLng(0.0, it) }, red, 4.0, colors = colors)

    @Test
    fun stopsFollowTheDistance() {
        val stops = line(listOf(0.0, 1.0, 4.0), listOf(red, green, blue)).colorStops()
        assertEquals(listOf(red, green, blue), stops.map { it.color })
        for ((expected, stop) in listOf(0.0, 0.25, 1.0).zip(stops)) assertEquals(expected, stop.fraction, 1e-9)
    }

    @Test
    fun sharpChangesStaySharp() {
        val stops = line(listOf(0.0, 1.0, 1.0001, 2.0), listOf(red, red, blue, blue)).colorStops()
        assertEquals(listOf(red, red, blue, blue), stops.map { it.color })
    }

    @Test
    fun fractionsGrowStrictlyAndAreLimited() {
        val longitudes = List(5000) { it / 2 * 0.001 }
        val stops = line(longitudes, longitudes.map { green }).colorStops(maxStops = 100)
        assertTrue(stops.size in 50..101)
        assertTrue(stops.zipWithNext().all { (a, b) -> a.fraction < b.fraction })
        assertEquals(1.0, stops.last().fraction)
    }

    @Test
    fun lineWithoutLengthOrColorsHasNoStops() {
        assertTrue(line(listOf(1.0, 1.0), listOf(red, blue)).colorStops().isEmpty())
        assertTrue(line(listOf(1.0), listOf(red)).colorStops().isEmpty())
        assertTrue(line(emptyList(), emptyList()).colorStops().isEmpty())
        assertTrue(line(listOf(1.0, 2.0), null).colorStops().isEmpty())
    }

    @Test
    fun everyPointNeedsAColor() {
        assertFailsWith<IllegalArgumentException> { line(listOf(1.0, 2.0), listOf(red)) }
    }
}
