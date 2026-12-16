package com.dauvalter.mapflare.google

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.dauvalter.mapflare.compose.MapProvider
import com.dauvalter.mapflare.compose.NativeMapHost
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.MapCapability
import com.dauvalter.mapflare.core.MapEngine
import kotlinx.cinterop.ExperimentalForeignApi
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSMapView
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSMapViewOptions
import swiftPMImport.com.dauvalter.mapflare.mapflare.google.GMSServices

@OptIn(ExperimentalForeignApi::class)
public actual object GoogleMaps : MapProvider {
    private var hasApiKey = false

    actual override val capabilities: Set<MapCapability> =
        MapCapability.entries.toSet()

    /**
     * Call it on the main thread before the first map is shown, for example when the app starts.
     * The SDK keeps the first key it gets, so later calls change nothing.
     */
    public fun provideApiKey(key: String) {
        require(key.isNotBlank()) { "The Google Maps API key is blank" }
        if (hasApiKey) return
        // False means that other code in the app has already set a key, which is fine.
        GMSServices.provideAPIKey(key)
        hasApiKey = true
    }

    @Composable
    actual override fun Host(initialCamera: CameraPosition, modifier: Modifier, onReady: (MapEngine) -> Unit) {
        // Without this check the SDK ends the app with an Objective-C exception.
        check(hasApiKey) { "Call GoogleMaps.provideApiKey(key) before showing a Google map on iOS" }
        NativeMapHost(
            createView = { GMSMapView(GMSMapViewOptions().apply { camera = initialCamera.toGoogle() }) },
            createEngine = ::GoogleMapEngine,
            release = {
                it.delegate = null
                it.clear()
            },
            onReady = onReady,
            modifier = modifier,
        )
    }
}
