package com.dauvalter.mapflare.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MarkerAnchor
import com.dauvalter.mapflare.testing.FakeMapProvider
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class CalloutTest {
    private val berlin = LatLng(52.52, 13.40)
    private val camera = CameraState(CameraPosition(berlin, zoom = 0.0))
    private var clicks = 0

    private fun ComposeUiTest.show(anchor: MarkerAnchor, offset: DpOffset = DpOffset.Zero) = setContent {
        Box(Modifier.size(400.dp, 600.dp)) {
            MapView(FakeMapProvider(), camera, Modifier.fillMaxSize()) {
                Callout(berlin, anchor, offset) {
                    Box(Modifier.size(100.dp, 50.dp).testTag("card").clickable { clicks++ })
                }
            }
        }
    }

    private fun ComposeUiTest.card(): DpRect {
        waitForIdle()
        return onNodeWithTag("card").getUnclippedBoundsInRoot()
    }

    @Test
    fun theAnchorLiesOnThePlaceAndMovesWithTheCamera() = runComposeUiTest {
        show(MarkerAnchor.BottomCenter)
        assertEquals(DpRect(150.dp, 250.dp, 250.dp, 300.dp), card())
        // At zoom 0 the world is 256 dp wide.
        camera.moveTo(CameraPosition(berlin.copy(longitude = berlin.longitude + 90), zoom = 0.0))
        assertEquals(DpRect(86.dp, 250.dp, 186.dp, 300.dp), card())
    }

    @Test
    fun theOffsetMovesItAwayAndItCanBeTouched() = runComposeUiTest {
        show(MarkerAnchor.Center, DpOffset(10.dp, (-40).dp))
        assertEquals(DpRect(160.dp, 235.dp, 260.dp, 285.dp), card())
        onNodeWithTag("card").performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun itIsCutOffAtTheEdgeOfTheMap() = runComposeUiTest {
        show(MarkerAnchor.Center)
        camera.moveTo(CameraPosition(berlin.copy(longitude = -100.0), zoom = 4.0))
        waitForIdle()
        onNodeWithTag("card").assertIsNotDisplayed()
    }
}
