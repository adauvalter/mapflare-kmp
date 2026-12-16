package com.dauvalter.mapflare.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TileRequestTest {
    private val tiles = MapObject.Tiles("t", "https://tiles.test/{z}/{x}/{y}.png", minZoom = 2, maxZoom = 8)

    @Test
    fun zoomsOfTheServerAreAskedForDirectly() {
        assertEquals(TileRequest("https://tiles.test/5/16/10.png"), tiles.request(16, 10, 5))
        assertNull(tiles.request(1, 1, 1))
        assertNull(tiles.request(0, 32, 5))
        assertEquals("https://tiles.test/5/31/0.png", tiles.request(-1, 0, 5)?.url)
    }

    @Test
    fun closerUpAPartOfTheLastTileIsLeft() {
        assertEquals(
            TileRequest("https://tiles.test/8/137/83.png", 4, 2, 3),
            tiles.request(137 * 4 + 2, 83 * 4 + 3, 10),
        )
        assertNull(tiles.request(0, 0, 16))
    }

    @Test
    fun tilesLieBelowEverythingElse() {
        val line = MapObject.Polyline("l", emptyList(), MapColor(0), 1.0, zIndex = -5f)
        assertTrue(line.isAbove(tiles.copy(zIndex = 9f)))
        assertFalse(tiles.copy(zIndex = 9f).isAbove(line))
        assertTrue(tiles.copy(zIndex = 9f).isAbove(tiles))
    }

    @Test
    fun theUrlNeedsAllPlaceholders() {
        assertFailsWith<IllegalArgumentException> { tiles.copy(url = "https://tiles.test/{z}/{x}.png") }
        assertFailsWith<IllegalArgumentException> { tiles.copy(minZoom = 9) }
    }
}
