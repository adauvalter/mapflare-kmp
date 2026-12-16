package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.MapCapability
import com.dauvalter.mapflare.core.MapEngine

/** A map SDK that [MapView] can show. */
@Stable
public interface MapProvider {
    public val capabilities: Set<MapCapability>

    /**
     * Shows the native map and calls [onReady] once, on the main thread, when the map has a size
     * and accepts camera updates. Releases the native map when it leaves the composition.
     */
    @Composable
    public fun Host(initialCamera: CameraPosition, modifier: Modifier, onReady: (MapEngine) -> Unit)
}
