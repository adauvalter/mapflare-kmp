package com.dauvalter.unimap.sample

import androidx.compose.ui.window.ComposeUIViewController
import com.dauvalter.unimap.apple.AppleMaps
import com.dauvalter.unimap.compose.MapProvider
import com.dauvalter.unimap.google.GoogleMaps
import com.dauvalter.unimap.maplibre.MapLibreMaps
import platform.Foundation.NSBundle

actual val mapProviders: Map<String, MapProvider> =
    mapOf("MapLibre" to MapLibreMaps(), "Apple" to AppleMaps, "Google" to GoogleMaps)

fun mainViewController() = ComposeUIViewController {
    App()
}.also {
    GoogleMaps.provideApiKey(NSBundle.mainBundle.objectForInfoDictionaryKey("MapsApiKey") as String)
}
