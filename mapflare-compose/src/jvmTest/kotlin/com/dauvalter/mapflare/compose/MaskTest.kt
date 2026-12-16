package com.dauvalter.mapflare.compose

import com.dauvalter.mapflare.core.LatLng
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MaskTest {
    private val west = WORLD.first()
    private val east = WORLD.last()

    private fun square(west: Double, east: Double) =
        listOf(LatLng(10.0, west), LatLng(10.0, east), LatLng(20.0, east), LatLng(20.0, west))

    private fun List<List<LatLng>>.sides() = map { ring -> ring.minOf { it.longitude } to ring.maxOf { it.longitude } }

    @Test
    fun anAreaInOnePartStaysAsItIs() {
        for (ring in listOf(square(13.0, 14.0), square(100.0, 179.0))) {
            assertEquals(listOf(ring), east.cut(ring))
            assertTrue(west.cut(ring).isEmpty())
        }
        val ring = square(-100.0, -90.0)
        assertEquals(listOf(ring), west.cut(ring))
        assertTrue(east.cut(ring).isEmpty())
    }

    @Test
    fun anAreaAcrossASeamIsCut() {
        for ((ring, cuts) in listOf(
            square(-40.0, -20.0) to ((-40.0 to -30.0) to (-30.0 to -20.0)),
            // Across the antimeridian, written either way around.
            square(176.0, -178.0) to ((-180.0 to -178.0) to (176.0 to 180.0)),
            square(176.0, -178.0).let { it.drop(1) + it.first() } to ((-180.0 to -178.0) to (176.0 to 180.0)),
        )) {
            for ((part, expected) in listOf(west to cuts.first, east to cuts.second)) {
                val (from, to) = part.cut(ring).sides().single()
                assertEquals(expected.first, from, 1e-5)
                assertEquals(expected.second, to, 1e-5)
            }
        }
    }

    @Test
    fun nothingIsLeftOfAnEmptyArea() {
        for (part in WORLD) assertTrue(part.cut(emptyList()).isEmpty())
    }
}
