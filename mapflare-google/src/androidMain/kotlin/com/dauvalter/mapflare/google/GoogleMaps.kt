package com.dauvalter.mapflare.google

import android.os.Bundle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import com.dauvalter.mapflare.compose.MapProvider
import com.dauvalter.mapflare.compose.NativeMapHost
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.MapCapability
import com.dauvalter.mapflare.core.MapEngine
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.MapView

public actual object GoogleMaps : MapProvider {
    actual override val capabilities: Set<MapCapability> =
        setOf(MapCapability.Terrain, MapCapability.Satellite, MapCapability.Traffic, MapCapability.HiddenLabels)

    @Composable
    actual override fun Host(initialCamera: CameraPosition, modifier: Modifier, onReady: (MapEngine) -> Unit): Unit =
        GoogleMapView(initialCamera, GoogleMapStyles(), isSystemInDarkTheme(), modifier, onReady)
}

@Composable
internal actual fun GoogleMapView(
    initialCamera: CameraPosition,
    styles: GoogleMapStyles,
    isSystemDark: Boolean,
    modifier: Modifier,
    onReady: (MapEngine) -> Unit,
) {
    var engine by remember { mutableStateOf<GoogleMapEngine?>(null) }
    engine?.let { SideEffect { it.isSystemDark = isSystemDark } }
    NativeMapHost(
        createView = { MapView(it, GoogleMapOptions().camera(initialCamera.toGoogle())) },
        onLifecycle = MapView::onLifecycle,
        createEngine = { view, onCreated ->
            view.getMapAsync {
                onCreated(GoogleMapEngine(it, view.resources.displayMetrics.density, styles, isSystemDark))
            }
        },
        onReady = {
            engine = it
            onReady(it)
        },
        modifier = modifier,
    )
}

private fun MapView.onLifecycle(event: Lifecycle.Event) {
    when (event) {
        Lifecycle.Event.ON_CREATE -> onCreate(Bundle())
        Lifecycle.Event.ON_START -> onStart()
        Lifecycle.Event.ON_RESUME -> onResume()
        Lifecycle.Event.ON_PAUSE -> onPause()
        Lifecycle.Event.ON_STOP -> onStop()
        Lifecycle.Event.ON_DESTROY -> onDestroy()
        Lifecycle.Event.ON_ANY -> Unit
    }
}
