package com.dauvalter.unimap.google

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.dauvalter.unimap.compose.MapProvider
import com.dauvalter.unimap.core.CameraPosition
import com.dauvalter.unimap.core.MapCapability
import com.dauvalter.unimap.core.MapEngine

/**
 * Google Maps. It needs an API key:
 * - Android: the `com.google.android.geo.API_KEY` metadata in the app's manifest.
 * - iOS: `GoogleMaps.provideApiKey(key)` before the first map is shown.
 */
public expect object GoogleMaps : MapProvider {
    override val capabilities: Set<MapCapability>

    @Composable
    override fun Host(initialCamera: CameraPosition, modifier: Modifier, onReady: (MapEngine) -> Unit)
}
