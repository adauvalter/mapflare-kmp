package com.dauvalter.mapflare.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.testing.FakeMapProvider
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TileFramesTest {
    private val urls = List(5) { "https://radar.test/$it/{z}/{x}/{y}.png" }
    private val camera = CameraState(CameraPosition(LatLng(52.52, 13.40), zoom = 6.0))

    private fun FakeMapProvider.frames() = checkNotNull(engine).objects.values.filterIsInstance<MapObject.Tiles>()
        .associate { it.url.substringAfter("radar.test/").substringBefore('/').toInt() to it.alpha }

    @Test
    fun onlyTheFrameIsShownAndTheNextOnesWait() = runComposeUiTest {
        val provider = FakeMapProvider()
        var frame by mutableIntStateOf(0)
        setContent {
            MapView(provider, camera) { TileFrames("radar", urls, frame, alpha = 0.7f, preload = 2) }
        }
        waitForIdle()
        assertEquals(mapOf(0 to 0.7f, 1 to 0f, 2 to 0f), provider.frames())
        frame = 4
        waitForIdle()
        // After the last frame come the first ones.
        assertEquals(mapOf(4 to 0.7f, 0 to 0f, 1 to 0f), provider.frames())
    }

    @Test
    fun byDefaultAFewFramesAllStayLoaded() = runComposeUiTest {
        val provider = FakeMapProvider()
        setContent { MapView(provider, camera) { TileFrames("radar", urls, frame = 3) } }
        waitForIdle()
        assertEquals(mapOf(3 to 1f, 4 to 0f, 0 to 0f, 1 to 0f, 2 to 0f), provider.frames())
    }

    @Test
    fun theAnimationStepsAndWaitsAtTheEnd() = runComposeUiTest {
        mainClock.autoAdvance = false
        lateinit var animation: FrameAnimation
        setContent { animation = rememberFrameAnimation(count = 3, framesPerSecond = 2f) }
        mainClock.advanceTimeBy(100)
        assertEquals(0, animation.frame)
        mainClock.advanceTimeBy(500)
        assertEquals(1, animation.frame)
        mainClock.advanceTimeBy(500)
        assertEquals(2, animation.frame)
        // The last one stays three steps.
        mainClock.advanceTimeBy(1000)
        assertEquals(2, animation.frame)
        mainClock.advanceTimeBy(600)
        assertEquals(0, animation.frame)
        animation.isPlaying = false
        mainClock.advanceTimeBy(2000)
        assertEquals(0, animation.frame)
    }
}
