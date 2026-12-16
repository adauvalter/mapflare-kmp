package com.dauvalter.mapflare.compose

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.testing.FakeMapEngine
import com.dauvalter.mapflare.testing.FakeMapProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ClusteringTest {
    private data class Bike(val id: String, val position: LatLng)

    private val berlin = LatLng(52.52, 13.40)
    private val provider = FakeMapProvider()
    private val camera = CameraState(CameraPosition(berlin, zoom = 10.0))
    private var bikes by mutableStateOf(listOf(bike("a"), bike("b", east = 0.01), bike("far", east = 5.0)))

    private fun bike(id: String, east: Double = 0.0) = Bike(id, berlin.copy(longitude = berlin.longitude + east))

    private fun ComposeUiTest.engine(): FakeMapEngine {
        waitForIdle()
        return checkNotNull(provider.engine)
    }

    private fun ComposeUiTest.showMap() = setContent {
        MapView(provider, camera, Modifier.size(400.dp)) {
            Clustered(bikes, id = { it.id }, position = { it.position }) { Marker(it.id, it.position) }
        }
    }

    @Test
    fun closeItemsBecomeOneMarkerAndFarOnesAreLeftOut() = runComposeUiTest {
        showMap()
        assertEquals(setOf("cluster:a"), engine().objects.keys)
    }

    /** With padding the target is not in the middle, so there is more to see on one side of it. */
    @Test
    fun itemsAtTheFarEdgeOfAPaddedMapAreShown() = runComposeUiTest {
        val degreesPerDp = 360.0 / (256 * 1024)
        bikes = listOf(bike("edge", east = -930 * degreesPerDp))
        var padding by mutableStateOf(PaddingValues(0.dp))
        setContent {
            MapView(provider, camera, Modifier.size(1000.dp, 400.dp), contentPadding = padding) {
                Clustered(bikes, id = { it.id }, position = { it.position }) { Marker(it.id, it.position) }
            }
        }
        assertEquals(emptySet(), engine().objects.keys)
        // Now the target is 950 dp away from the left edge.
        padding = PaddingValues(start = 900.dp)
        assertEquals(setOf("edge"), engine().objects.keys)
    }

    @Test
    fun clickZoomsInUntilTheClusterFallsApart() = runComposeUiTest {
        showMap()
        engine().click("cluster:a")
        assertEquals(setOf("a", "b"), engine().objects.keys)
        assertEquals(14.0, camera.position.zoom)
    }

    @Test
    fun movingWithinTheSurroundingsTouchesNothing() = runComposeUiTest {
        showMap()
        val changes = engine().changes.size
        camera.moveTo(CameraPosition(berlin.copy(longitude = 13.401), zoom = 10.4))
        assertEquals(changes, engine().changes.size)
    }

    @Test
    fun growingClusterKeepsItsMarker() = runComposeUiTest {
        showMap()
        engine()
        bikes = bikes + bike("c", east = 0.005)
        assertEquals(listOf("add cluster:a", "update cluster:a"), engine().changes)
    }

    @Test
    fun clustersOfOneSizeShareTheirPicture() = runComposeUiTest {
        bikes = listOf(bike("a"), bike("b"), bike("c", east = 0.2), bike("d", east = 0.2))
        showMap()
        val icons = engine().objects.values.map { (it as MapObject.Marker).icon }
        assertEquals(2, icons.size)
        assertSame(icons[0], icons[1])
    }

    @Test
    fun manyItemsAreGroupedInTheBackground() = runComposeUiTest {
        bikes = List(5000) { bike("$it", east = it * 1e-6) }
        showMap()
        waitUntil(timeoutMillis = 10_000) { provider.engine?.objects?.isNotEmpty() == true }
        assertEquals(setOf("cluster:0"), engine().objects.keys)
        assertTrue(engine().changes.size < 10)
    }

    @Test
    fun labelsAreRoundedDown() {
        assertEquals(
            listOf("2", "99", "100+", "900+", "1k+", "25k+"),
            listOf(2, 99, 100, 999, 1000, 25_999).map(::clusterLabel),
        )
    }
}
