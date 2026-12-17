package com.dauvalter.mapflare.maplibre

import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.testing.MapEngineContract
import kotlinx.browser.document
import kotlin.test.AfterTest
import kotlin.test.Test

class WebMapLibrePlatformTest {
    private val platforms = mutableListOf<WebMapLibrePlatform>()

    private val contract = MapEngineContract { width, height ->
        val element = createMapElement()
        element.style.width = "${width}px"
        element.style.height = "${height}px"
        checkNotNull(document.body).appendChild(element)
        val platform = WebMapLibrePlatform(element, CameraPosition(LatLng(0.0, 0.0), zoom = 3.0))
        platforms += platform
        MapLibreEngine(platform, MapLibreStyles.OpenFreeMap) {
            MarkerIcon.Image(IntArray(1), width = 1, height = 1, density = 1f)
        }
    }

    /** A browser keeps only a few maps alive at once. */
    @AfterTest
    fun removeMaps() = platforms.forEach { it.map.remove() }

    @Test
    fun zoomHasTheWebMercatorScale() = contract.zoomHasTheWebMercatorScale()

    @Test
    fun cameraPositionRoundTrips() = contract.cameraPositionRoundTrips()

    @Test
    fun fitShowsTheWholeBounds() = contract.fitShowsTheWholeBounds()

    @Test
    fun fitCrossesTheAntimeridian() = contract.fitCrossesTheAntimeridian()

    @Test
    fun paddingMovesTheTarget() = contract.paddingMovesTheTarget()

    @Test
    fun changingThePaddingKeepsTheCameraPosition() = contract.changingThePaddingKeepsTheCameraPosition()

    @Test
    fun fitStaysInsideThePadding() = contract.fitStaysInsideThePadding()

    @Test
    fun limitsHoldTheCamera() = contract.limitsHoldTheCamera()

    @Test
    fun screenPointsRoundTrip() = contract.screenPointsRoundTrip()
}
