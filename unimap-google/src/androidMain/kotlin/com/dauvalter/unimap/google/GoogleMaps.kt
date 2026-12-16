package com.dauvalter.unimap.google

import android.os.Bundle
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dauvalter.unimap.compose.MapProvider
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
        val context = LocalContext.current
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val currentOnReady by rememberUpdatedState(onReady)
        val mapView = remember { MapView(context, GoogleMapOptions().camera(initialCamera.toGoogle())) }

        AndroidView(factory = { mapView }, modifier = modifier)

        DisposableEffect(lifecycle, mapView) {
            val driver = LifecycleDriver(mapView)
            lifecycle.addObserver(driver)
            onDispose {
                lifecycle.removeObserver(driver)
                driver.destroy()
            }
        }
        DisposableEffect(mapView) {
            var disposed = false
            mapView.getMapAsync { map ->
                // Fitting bounds fails until the view has a size.
                mapView.whenLaidOut {
                    if (!disposed) currentOnReady(GoogleMapEngine(map, mapView.resources.displayMetrics.density))
                }
            }
            onDispose { disposed = true }
        }
    }
}

private fun View.whenLaidOut(action: () -> Unit) {
    if (width > 0 && height > 0) return action()
    addOnLayoutChangeListener(
        object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                view: View,
                left: Int,
                top: Int,
                right: Int,
                bottom: Int,
                oldLeft: Int,
                oldTop: Int,
                oldRight: Int,
                oldBottom: Int,
            ) {
                if (right > left && bottom > top) {
                    view.removeOnLayoutChangeListener(this)
                    action()
                }
            }
        },
    )
}

/** Forwards lifecycle events and winds the view down when it leaves the composition early. */
private class LifecycleDriver(private val mapView: MapView) : LifecycleEventObserver {
    private var state = Lifecycle.State.INITIALIZED

    override fun onStateChanged(source: androidx.lifecycle.LifecycleOwner, event: Lifecycle.Event) {
        when (event) {
            Lifecycle.Event.ON_CREATE -> mapView.onCreate(Bundle())
            Lifecycle.Event.ON_START -> mapView.onStart()
            Lifecycle.Event.ON_RESUME -> mapView.onResume()
            Lifecycle.Event.ON_PAUSE -> mapView.onPause()
            Lifecycle.Event.ON_STOP -> mapView.onStop()
            Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
            Lifecycle.Event.ON_ANY -> return
        }
        state = event.targetState
    }

    fun destroy() {
        if (state == Lifecycle.State.RESUMED) mapView.onPause()
        if (state >= Lifecycle.State.STARTED) mapView.onStop()
        if (state >= Lifecycle.State.CREATED) mapView.onDestroy()
        state = Lifecycle.State.DESTROYED
    }
}
