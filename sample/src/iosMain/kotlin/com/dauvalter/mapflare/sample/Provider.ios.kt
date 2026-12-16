package com.dauvalter.mapflare.sample

import androidx.compose.ui.window.ComposeUIViewController
import com.dauvalter.mapflare.apple.AppleMaps
import com.dauvalter.mapflare.compose.MapProvider
import com.dauvalter.mapflare.google.GoogleMaps
import com.dauvalter.mapflare.maplibre.MapLibreMaps
import platform.Foundation.NSBundle

actual val mapProviders: Map<String, MapProvider> =
    mapOf("MapLibre" to MapLibreMaps(), "Apple" to AppleMaps, "Google" to GoogleMaps)

fun mainViewController() = ComposeUIViewController {
    App()
}.also {
    val key = NSBundle.mainBundle.objectForInfoDictionaryKey("MapsApiKey") as? String
    GoogleMaps.provideApiKey(key.orEmpty().ifBlank { "MISSING" })
}
