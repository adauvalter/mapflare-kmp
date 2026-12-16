package com.dauvalter.unimap.google

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import com.dauvalter.unimap.compose.MapProvider
import com.dauvalter.unimap.compose.NativeMapHost
import com.dauvalter.unimap.core.CameraPosition
import com.dauvalter.unimap.core.MapCapability
import com.dauvalter.unimap.core.MapEngine
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.MapView

public actual object GoogleMaps : MapProvider {
    actual override val capabilities: Set<MapCapability> =
        setOf(MapCapability.Terrain, MapCapability.Satellite, MapCapability.Traffic)

    @Composable
    actual override fun Host(initialCamera: CameraPosition, modifier: Modifier, onReady: (MapEngine) -> Unit) {
        NativeMapHost(
            createView = { MapView(it, GoogleMapOptions().camera(initialCamera.toGoogle())) },
            onLifecycle = MapView::onLifecycle,
            createEngine = { view, onCreated ->
                view.getMapAsync { onCreated(GoogleMapEngine(it, view.resources.displayMetrics.density)) }
            },
            onReady = onReady,
            modifier = modifier,
        )
    }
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
