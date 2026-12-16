package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LatLngBounds
import com.dauvalter.mapflare.core.MapCapability
import com.dauvalter.mapflare.core.MapEngine
import com.dauvalter.mapflare.core.MapSettings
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
    fun reorderingAListWithoutKeysRecreatesNothing() = runComposeUiTest {
        var ids by mutableStateOf(listOf("a", "b", "c"))
        setContent { MapView(provider, camera) { ids.forEach { Marker(it, berlin) } } }
        assertEquals(listOf("add a", "add b", "add c"), engine().changes)

        ids = listOf("c", "a")
        assertEquals(listOf("add a", "add b", "add c", "remove b"), engine().changes)
        assertEquals(setOf("a", "c"), engine().objects.keys)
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
