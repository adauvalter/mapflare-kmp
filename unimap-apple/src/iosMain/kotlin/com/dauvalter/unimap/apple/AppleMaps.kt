package com.dauvalter.unimap.apple

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.dauvalter.unimap.compose.MapProvider
import com.dauvalter.unimap.compose.NativeMapHost
import com.dauvalter.unimap.core.CameraPosition
import com.dauvalter.unimap.core.MapCapability
import com.dauvalter.unimap.core.MapEngine
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import platform.CoreGraphics.CGRectZero
import platform.MapKit.MKMapView

/** Apple Maps (MapKit) on iOS. Needs no key. */
public object AppleMaps : MapProvider {
    override val capabilities: Set<MapCapability> =
        setOf(MapCapability.Satellite, MapCapability.Traffic, MapCapability.ExactMarkerColor)

    @OptIn(ExperimentalForeignApi::class)
    @Composable
    override fun Host(initialCamera: CameraPosition, modifier: Modifier, onReady: (MapEngine) -> Unit) {
        NativeMapHost(
            createView = { MKMapView(CGRectZero.readValue()) },
            createEngine = ::AppleMapEngine,
            release = { it.delegate = null },
            onReady = onReady,
            modifier = modifier,
        )
    }
}
