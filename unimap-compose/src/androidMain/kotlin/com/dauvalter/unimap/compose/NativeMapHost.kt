package com.dauvalter.unimap.compose

import android.content.Context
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
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dauvalter.unimap.core.MapEngine

/**
 * For provider authors: shows a map that is a [View] with lifecycle methods.
 *
 * @param onLifecycle Forward each event to the view's method of that name. The view is wound down
 * in the same way when it leaves the composition early.
 * @param createEngine Make the engine and pass it on once the SDK has its map. The view has a size
 * by the time the engine is used.
 */
@Composable
public fun <V : View> NativeMapHost(
    createView: (Context) -> V,
    onLifecycle: (V, Lifecycle.Event) -> Unit,
    createEngine: (V, onCreated: (MapEngine) -> Unit) -> Unit,
    onReady: (MapEngine) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentOnReady by rememberUpdatedState(onReady)
    val mapView = remember { createView(context) }

    AndroidView(factory = { mapView }, modifier = modifier)

    DisposableEffect(lifecycle, mapView) {
        val driver = LifecycleDriver { onLifecycle(mapView, it) }
        lifecycle.addObserver(driver)
        onDispose {
            lifecycle.removeObserver(driver)
            driver.destroy()
        }
    }
    DisposableEffect(mapView) {
        var disposed = false
        createEngine(mapView) { engine ->
            // Fitting bounds fails until the view has a size.
            mapView.whenLaidOut { if (!disposed) currentOnReady(engine) }
        }
        onDispose { disposed = true }
    }
}

private class LifecycleDriver(private val send: (Lifecycle.Event) -> Unit) : LifecycleEventObserver {
    private var state = Lifecycle.State.INITIALIZED

    override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
        send(event)
        state = event.targetState
    }

    fun destroy() {
        if (state == Lifecycle.State.RESUMED) send(Lifecycle.Event.ON_PAUSE)
        if (state >= Lifecycle.State.STARTED) send(Lifecycle.Event.ON_STOP)
        if (state >= Lifecycle.State.CREATED) send(Lifecycle.Event.ON_DESTROY)
        state = Lifecycle.State.DESTROYED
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
