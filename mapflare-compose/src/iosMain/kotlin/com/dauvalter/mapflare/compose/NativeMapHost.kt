@file:OptIn(ExperimentalForeignApi::class)

package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectZero
import platform.UIKit.UIView

/**
 * For provider authors: shows a map that is a [UIView]. [createEngine] runs once the view has a
 * size, because camera maths needs one. [release] must detach the delegate.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
public fun <V : UIView, E> NativeMapHost(
    createView: () -> V,
    createEngine: (V) -> E,
    release: (V) -> Unit,
    onReady: (E) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnReady by rememberUpdatedState(onReady)
    UIKitView(
        factory = {
            val view = createView()
            MapContainer(view, onSized = { currentOnReady(createEngine(view)) }, onRelease = { release(view) })
        },
        modifier = modifier,
        onRelease = { it.release() },
        // The map handles all touches itself, without waiting for Compose to decline them.
        properties = UIKitInteropProperties(interactionMode = UIKitInteropInteractionMode.NonCooperative),
    )
}

private class MapContainer(
    private val mapView: UIView,
    private var onSized: (() -> Unit)?,
    private val onRelease: () -> Unit,
) : UIView(CGRectZero.readValue()) {
    init {
        addSubview(mapView)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        mapView.setFrame(bounds)
        if (bounds.useContents { size.width <= 0.0 || size.height <= 0.0 }) return
        onSized?.let { callback ->
            onSized = null
            // Some SDKs learn their size only from their own layout.
            mapView.layoutIfNeeded()
            callback()
        }
    }

    fun release() {
        onSized = null
        onRelease()
        mapView.removeFromSuperview()
    }
}
