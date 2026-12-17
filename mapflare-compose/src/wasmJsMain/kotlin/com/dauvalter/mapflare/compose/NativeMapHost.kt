@file:OptIn(ExperimentalWasmJsInterop::class, ExperimentalComposeUiApi::class)

package com.dauvalter.mapflare.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.HtmlElementView
import org.w3c.dom.HTMLElement
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.js

/**
 * For provider authors: shows a map that is an HTML element.
 *
 * The element lies below the canvas of Compose, which gets a hole there. This way panels, buttons and
 * callouts can lie over the map as on every other platform. The canvas then gets all touches, so the
 * element needs [MapGestures] to pass them on.
 *
 * @param createEngine Make the engine. The element is in the document and has a size by then.
 * @param onRelease Called when the map leaves the composition, if the engine was made.
 */
@Composable
public fun <E> NativeMapHost(
    createElement: () -> HTMLElement,
    createEngine: (HTMLElement) -> E,
    gestures: MapGestures,
    onReady: (E) -> Unit,
    onRelease: (E) -> Unit,
    modifier: Modifier = Modifier,
) {
    val element = remember { createElement() }
    val currentOnReady by rememberUpdatedState(onReady)
    val holder = remember { EngineHolder<E>() }

    Box(modifier) {
        HtmlElementView(
            factory = { element },
            modifier = Modifier.fillMaxSize(),
            onRelease = { holder.engine?.let(onRelease) },
        )
        Box(
            Modifier.fillMaxSize()
                .drawBehind { drawRect(Color.Transparent, blendMode = BlendMode.Clear) }
                .mapGestures(element, gestures),
        )
    }
    LaunchedEffect(element) {
        while (!element.isConnected || element.clientWidth == 0 || element.clientHeight == 0) withFrameNanos {}
        putBelowCanvas(element)
        val engine = createEngine(element)
        holder.engine = engine
        currentOnReady(engine)
    }
}

private class EngineHolder<E>(var engine: E? = null)

/**
 * Compose puts elements into a layer over its canvas. A negative order moves this one below, and the
 * isolation keeps it in front of whatever lies behind the whole app.
 */
private fun putBelowCanvas(element: HTMLElement): Unit = js(
    """{
        const wrapper = element.parentElement;
        wrapper.style.zIndex = "-1";
        wrapper.parentElement.parentElement.style.isolation = "isolate";
    }""",
)
