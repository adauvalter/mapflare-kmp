@file:OptIn(ExperimentalForeignApi::class)

package com.dauvalter.mapflare.maplibre

import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.testing.MapEngineContract
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import kotlin.test.Test

class IosMapLibrePlatformTest {
    private val contract = MapEngineContract { width, height ->
        val view = createMapView().apply {
            setFrame(CGRectMake(0.0, 0.0, width, height))
            layoutIfNeeded()
        }
        MapLibreEngine(IosMapLibrePlatform(view), MapLibreStyles.OpenFreeMap) {
            MarkerIcon.Image(IntArray(1), width = 1, height = 1, density = 1f)
        }
    }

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
