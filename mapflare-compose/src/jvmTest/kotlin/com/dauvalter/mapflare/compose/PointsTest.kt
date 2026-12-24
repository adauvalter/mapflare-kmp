package com.dauvalter.mapflare.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapColor
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.testing.FakeMapProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

@OptIn(ExperimentalTestApi::class)
class PointsTest {
    private data class Scooter(val name: String, val position: LatLng, val battery: Double)

    private val scooters =
        List(1000) { Scooter("s$it", LatLng(52.5 + it % 40 * 0.001, 13.4 + it / 40 * 0.001), it / 1000.0) }

    @Test
    fun aTapNearADotGivesItsItemAndOthersGoToTheMap() = runComposeUiTest {
        val provider = FakeMapProvider()
        val camera = CameraState(CameraPosition(scooters[0].position, zoom = 16.0))
        val tapped = mutableListOf<Scooter>()
        val mapTaps = mutableListOf<LatLng>()
        setContent {
            Box(Modifier.size(400.dp, 400.dp)) {
                MapView(provider, camera, Modifier.fillMaxSize(), onMapClick = { mapTaps += it }) {
                    Points("scooters", scooters, position = { it.position }, color = {
                        if (it.battery < 0.5) Color.Red else Color.Green
                    }) { tapped += it }
                }
            }
        }
        waitForIdle()
        val engine = checkNotNull(provider.engine)
        val points = engine.objects.getValue("scooters") as MapObject.Points
        assertEquals(1000, points.data.points.size)
        assertEquals(MapColor(Color.Red.toArgbInt()), points.data.colors?.first())

        engine.tap(LatLng(52.50001, 13.40001))
        runOnIdle { assertEquals(listOf(scooters[0]), tapped) }
        val far = LatLng(52.0, 13.0)
        engine.tap(far)
        runOnIdle { assertEquals(listOf(far), mapTaps) }
    }

    @Test
    fun theDotsArePreparedAgainOnlyForNewItems() = runComposeUiTest {
        val provider = FakeMapProvider()
        var items by mutableStateOf(scooters)
        var radius by mutableStateOf(4.dp)
        setContent {
            MapView(provider, CameraState(CameraPosition(scooters[0].position, zoom = 16.0))) {
                Points("scooters", items, position = { it.position }, radius = radius)
            }
        }
        waitForIdle()
        fun data() = (checkNotNull(provider.engine).objects.getValue("scooters") as MapObject.Points).data
        val first = data()
        radius = 6.dp
        waitForIdle()
        assertSame(first, data())
        items = scooters.take(10)
        waitForIdle()
        assertNotSame(first, data())
        assertEquals(10, data().points.size)
    }

    private fun Color.toArgbInt() = toMapColor().argb
}
