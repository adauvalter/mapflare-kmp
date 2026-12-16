package com.dauvalter.mapflare.compose

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LatLngBounds
import com.dauvalter.mapflare.core.MapCapability
import com.dauvalter.mapflare.core.MapEngine
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MapPadding
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.MapSnapshot
import com.dauvalter.mapflare.core.MapType
import com.dauvalter.mapflare.testing.FakeMapEngine
import com.dauvalter.mapflare.testing.FakeMapProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class MapViewTest {
    private val berlin = LatLng(52.52, 13.40)
    private val munich = LatLng(48.14, 11.58)
    private val provider = FakeMapProvider()
    private val camera = CameraState(CameraPosition(berlin))

    private fun ComposeUiTest.engine(): FakeMapEngine {
        waitForIdle()
        return checkNotNull(provider.engine)
    }

    @Test
    fun movingAMarkerUpdatesItInPlace() = runComposeUiTest {
        var position by mutableStateOf(berlin)
        setContent { MapView(provider, camera) { Marker("bus", position) } }
        assertEquals(listOf("add bus"), engine().changes)

        position = munich
        assertEquals(listOf("add bus", "update bus"), engine().changes)
    }

    @Test
    fun aDraggedMarkerStaysWhereTheAppPutsIt() = runComposeUiTest {
        var kept by mutableStateOf(berlin)
        val stops = mutableListOf<LatLng>()
        setContent {
            MapView(provider, camera) {
                Marker("kept", kept, onDrag = { stops += it }, onDragEnd = { kept = it })
                Marker("returns", berlin, onDragEnd = {})
                Marker("fixed", berlin)
            }
        }

        fun position(id: String) = (engine().objects.getValue(id) as MapObject.Marker).position
        val halfway = LatLng(50.0, 12.0)
        for (id in listOf("kept", "returns", "fixed")) engine().drag(id, halfway, munich)
        assertEquals(listOf(halfway, munich), stops)
        assertEquals(munich, position("kept"))
        assertEquals(berlin, position("returns"))
        assertEquals(berlin, position("fixed"))
    }

    @Test
    fun snapshotKeepsColorsAndRows() = runComposeUiTest {
        lateinit var scope: CoroutineScope
        setContent {
            scope = rememberCoroutineScope()
            MapView(provider, camera)
        }
        val colors = listOf(0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFFFF, 0xFF000000, 0xFF123456).map { it.toInt() }
        engine().picture = MapSnapshot(colors.toIntArray(), width = 2, height = 3, density = 1f)
        var image: ImageBitmap? = null
        scope.launch { image = camera.snapshot() }
        // Made in the background.
        waitUntil(timeoutMillis = 10_000) { image != null }
        val pixels = checkNotNull(image).toPixelMap()
        assertEquals(colors, List(6) { pixels[it % 2, it / 2].toArgb() })
    }

    @Test
    fun reorderingAListWithoutKeysRecreatesNothing() = runComposeUiTest {
        var ids by mutableStateOf(listOf("a", "b", "c"))
        setContent { MapView(provider, camera) { ids.forEach { Marker(it, berlin) } } }
        assertEquals(listOf("add a", "add b", "add c"), engine().changes)

        ids = listOf("c", "a")
        assertEquals(listOf("add a", "add b", "add c", "remove b"), engine().changes)
        assertEquals(setOf("a", "c"), engine().objects.keys)
    }

    @Test
    fun paddingReachesTheMapBeforeTheCameraAndOnlyWhenItChanges() = runComposeUiTest {
        var padding by mutableStateOf(PaddingValues(start = 10.dp, bottom = 200.dp))
        var label by mutableStateOf("first")
        val berlinToMunich = LatLngBounds.of(listOf(berlin, munich))
        camera.moveTo(berlinToMunich)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MapView(provider, camera, contentPadding = padding) { Marker("a", berlin, title = label) }
            }
        }
        assertEquals(MapPadding(right = 10.0, bottom = 200.0), engine().padding)
        assertEquals(CameraUpdate.Fit(berlinToMunich), engine().lastCameraUpdate)

        padding = PaddingValues(start = 10.dp, bottom = 200.dp)
        label = "second"
        assertEquals(1, engine().paddingChanges)
        padding = PaddingValues(0.dp)
        assertEquals(MapPadding.Zero, engine().padding)
        assertEquals(2, engine().paddingChanges)
    }

    /** The map reports where it is when it gets its padding, which is not yet where it should be. */
    @Test
    fun paddingDoesNotReplaceTheInitialCamera() = runComposeUiTest {
        val elsewhere = object : MapProvider by provider {
            @Composable
            override fun Host(initialCamera: CameraPosition, modifier: Modifier, onReady: (MapEngine) -> Unit) =
                provider.Host(CameraPosition(LatLng(0.0, 0.0), zoom = 1.0), modifier, onReady)
        }
        setContent { MapView(elsewhere, camera, contentPadding = PaddingValues(bottom = 200.dp)) }
        assertEquals(CameraPosition(berlin), engine().cameraPosition)
        assertEquals(CameraPosition(berlin), camera.position)
    }

    @Test
    fun clickCallsTheLatestHandlerWithoutTouchingTheMap() = runComposeUiTest {
        var label by mutableStateOf("first")
        val clicks = mutableListOf<String>()
        setContent {
            val current = label
            MapView(provider, camera) { Marker("a", berlin, onClick = { clicks += current }) }
        }
        engine().click("a")
        label = "second"
        engine().click("a")
        assertEquals(listOf("first", "second"), clicks)
        assertEquals(listOf("add a"), engine().changes)
    }

    @Test
    fun cameraMovedBeforeTheMapExistsIsApplied() = runComposeUiTest {
        val bounds = LatLngBounds.of(listOf(berlin, munich))
        camera.moveTo(bounds, padding = 16.dp)
        setContent { MapView(provider, camera) }
        assertEquals<CameraUpdate?>(CameraUpdate.Fit(bounds, 16.0), engine().lastCameraUpdate)
        assertEquals(bounds.center, camera.position.target)
    }

    @Test
    fun animateToKeepsZoomByDefault() = runComposeUiTest {
        lateinit var scope: CoroutineScope
        setContent {
            scope = rememberCoroutineScope()
            MapView(provider, camera)
        }
        waitForIdle()
        scope.launch { camera.animateTo(munich) }
        waitForIdle()
        assertEquals(CameraPosition(munich, zoom = 12.0), camera.position)
    }

    @Test
    fun settingsReachTheEngine() = runComposeUiTest {
        var settings by mutableStateOf(MapSettings())
        setContent { MapView(provider, camera, settings = settings) }
        assertEquals(MapSettings(), engine().settings)
        settings = MapSettings(mapType = MapType.Satellite)
        assertEquals(settings, engine().settings)
    }

    @Test
    fun leavingTheCompositionReleasesTheCamera() = runComposeUiTest {
        var shown by mutableStateOf(true)
        setContent { if (shown) MapView(provider, camera) }
        val first = engine()
        shown = false
        waitForIdle()
        assertNull(first.listener)
        shown = true
        waitForIdle()
        camera.moveTo(CameraPosition(munich))
        assertEquals(munich, engine().cameraPosition.target)
    }

    @Test
    fun animationEndsWithItsMap() = runComposeUiTest {
        val endless = object : MapProvider {
            override val capabilities = emptySet<MapCapability>()

            @Composable
            override fun Host(initialCamera: CameraPosition, modifier: Modifier, onReady: (MapEngine) -> Unit) {
                LaunchedEffect(Unit) {
                    val engine = FakeMapEngine(initialCamera)
                    onReady(
                        object : MapEngine by engine {
                            override suspend fun animateCamera(update: CameraUpdate, durationMillis: Int) =
                                awaitCancellation()
                        },
                    )
                }
                Layout { _, _ -> layout(0, 0) {} }
            }
        }
        var current by mutableStateOf<MapProvider>(endless)
        var isDone = false
        lateinit var scope: CoroutineScope
        setContent {
            scope = rememberCoroutineScope()
            MapView(current, camera)
        }
        waitForIdle()
        scope.launch {
            camera.animateTo(munich)
            isDone = true
        }
        waitForIdle()
        assertFalse(isDone)

        current = provider
        waitForIdle()
        assertTrue(isDone)
        scope.launch { camera.animateTo(munich) }
        assertEquals(munich, engine().cameraPosition.target)
    }

    @Test
    fun duplicateIdsFailLoudly() {
        assertFailsWith<IllegalStateException> {
            runComposeUiTest {
                setContent {
                    MapView(provider, camera) {
                        Marker("same", berlin)
                        Marker("same", munich)
                    }
                }
                waitForIdle()
            }
        }
    }
}
