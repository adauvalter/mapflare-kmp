package com.dauvalter.mapflare.core

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DashesTest {
    /** At zoom 0 the world is 256 dp wide, so this is one degree per dp. */
    private val degreesPerDp = 360.0 / 256

    private fun equator(dp: Double) = LatLng(0.0, dp * degreesPerDp)

    private fun assertNear(expected: LatLng, actual: LatLng) = assertTrue(
        abs(expected.latitude - actual.latitude) < 1e-9 && abs(expected.longitude - actual.longitude) < 1e-9,
        "expected $expected but was $actual",
    )

    @Test
    fun dashesAndGapsHaveTheGivenLength() {
        val dashes = cutIntoDashes(listOf(equator(0.0), equator(25.0)), LineDash(8.0, 6.0), zoom = 0.0)
        assertEquals(2, dashes.size)
        assertNear(equator(0.0), dashes[0].first())
        assertNear(equator(8.0), dashes[0].last())
        assertNear(equator(14.0), dashes[1].first())
        assertNear(equator(22.0), dashes[1].last())
    }

    @Test
    fun dashesGoAroundCorners() {
        val corner = equator(5.0)
        val end = LatLng(60.0, corner.longitude)
        val first = cutIntoDashes(listOf(equator(0.0), corner, end), LineDash(8.0, 6.0), zoom = 0.0).first()
        assertEquals(3, first.size)
        assertNear(corner, first[1])
        assertTrue(first[2].latitude > 0)
    }

    @Test
    fun zoomingInMakesMoreDashes() {
        val line = listOf(equator(0.0), equator(28.0))
        assertEquals(2, cutIntoDashes(line, LineDash(8.0, 6.0), zoom = 0.0).size)
        assertEquals(4, cutIntoDashes(line, LineDash(8.0, 6.0), zoom = 1.0).size)
    }

    @Test
    fun theNumberOfDashesIsLimited() {
        val line = listOf(equator(0.0), equator(100.0))
        assertTrue(cutIntoDashes(line, LineDash(1.0, 1.0), zoom = 20.0, maxDashes = 50).size in 49..51)
    }

    @Test
    fun emptyAndSinglePointLinesHaveNoDashes() {
        assertEquals(emptyList(), cutIntoDashes(emptyList(), LineDash(1.0, 1.0), zoom = 1.0))
        assertEquals(emptyList(), cutIntoDashes(listOf(equator(0.0)), LineDash(1.0, 1.0), zoom = 1.0))
    }
}
