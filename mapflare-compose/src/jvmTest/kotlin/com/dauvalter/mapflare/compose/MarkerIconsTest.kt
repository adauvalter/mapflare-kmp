package com.dauvalter.mapflare.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MarkerAnchor
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.testing.FakeMapEngine
import com.dauvalter.mapflare.testing.FakeMapProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class MarkerIconsTest {
    private val berlin = LatLng(52.52, 13.40)
    private val provider = FakeMapProvider()
    private val camera = CameraState(CameraPosition(berlin))

    private fun ComposeUiTest.engine(): FakeMapEngine {
        waitForIdle()
        return checkNotNull(provider.engine)
    }

    private fun FakeMapEngine.image(id: String) =
        assertIs<MarkerIcon.Image>((objects.getValue(id) as MapObject.Marker).icon)

    private fun assertFilled(color: Long, image: MarkerIcon.Image) =
        assertTrue(image.pixels.all { it == color.toInt() }, "unexpected pixels")

    @Test
    fun painterIsDrawnOnceAndShared() = runComposeUiTest {
        setContent {
            val icon = rememberMarkerIcon(ColorPainter(Color.Red), DpSize(10.dp, 6.dp), anchor = MarkerAnchor.Center)
            MapView(provider, camera) { repeat(3) { Marker("$it", berlin, icon) } }
        }
        val image = engine().image("0")
        assertEquals((10 * image.density).toInt() to (6 * image.density).toInt(), image.width to image.height)
        assertEquals(MarkerAnchor.Center, image.anchor)
        assertFilled(0xFFFF0000, image)
        assertSame(image, engine().image("2"))
    }

    @Test
    fun translucentColorsAreNotPremultiplied() = runComposeUiTest {
        setContent {
            val icon = rememberMarkerIcon(ColorPainter(Color(0x80FF0000)), DpSize(4.dp, 4.dp))
            MapView(provider, camera) { Marker("a", berlin, icon) }
        }
        assertFilled(0x80FF0000, engine().image("a"))
    }

    @Test
    fun contentBecomesAnIconAndFollowsItsState() = runComposeUiTest {
        var color by mutableStateOf(Color.Red)
        setContent {
            MapView(provider, camera) {
                val icon = rememberMarkerIcon { Box(Modifier.size(12.dp, 8.dp).background(color)) }
                if (icon != null) Marker("a", berlin, icon)
            }
        }
        assertFilled(0xFFFF0000, engine().image("a"))
        assertEquals(listOf("add a"), engine().changes)

        color = Color.Blue
        assertFilled(0xFF0000FF, engine().image("a"))
        assertEquals(listOf("add a", "update a"), engine().changes)
    }

    @Test
    fun redrawnMapDoesNotDrawTheIconsAgain() = runComposeUiTest {
        var background by mutableStateOf(Color.Red)
        var draws = 0
        setContent {
            Box(Modifier.size(100.dp).drawBehind { drawRect(background) }) {
                MapView(provider, camera) {
                    val icon =
                        rememberMarkerIcon { Box(Modifier.size(8.dp).drawBehind { draws++ }.background(Color.Green)) }
                    if (icon != null) Marker("a", berlin, icon)
                }
            }
        }
        engine()
        val before = draws
        assertTrue(before > 0)
        repeat(5) {
            background = if (background == Color.Red) Color.Blue else Color.Red
            waitForIdle()
        }
        assertEquals(before, draws)
    }

    @Test
    fun redrawThatLooksTheSameLeavesTheMarkerAlone() = runComposeUiTest {
        var color by mutableStateOf(Color.Red)
        setContent {
            MapView(provider, camera) {
                val icon = rememberMarkerIcon {
                    // Changes the drawing, but below something opaque.
                    Box(Modifier.size(8.dp).background(color).background(Color.Green))
                }
                if (icon != null) Marker("a", berlin, icon)
            }
        }
        engine()
        color = Color.Blue
        assertEquals(listOf("add a"), engine().changes)
    }
}
