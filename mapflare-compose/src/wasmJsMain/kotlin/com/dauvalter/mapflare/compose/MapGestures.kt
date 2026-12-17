@file:OptIn(ExperimentalWasmJsInterop::class, ExperimentalComposeUiApi::class)

package com.dauvalter.mapflare.compose

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.dom.domEventOrNull
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import com.dauvalter.mapflare.core.ScreenPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.js

/**
 * For provider authors: what fingers and the mouse do on a map in the browser.
 *
 * The map gets mouse, wheel and touch events as if it lay on top, so that its own gestures work. Taps and
 * long presses come here instead. Both are in dp from the top left corner of the map.
 */
public interface MapGestures {
    /** One tap that is not the first of a double tap. */
    public fun onTap(point: ScreenPoint)

    /** Returns whether it picks something up. The map then stays where it is, and the finger moves that. */
    public fun onLongPress(point: ScreenPoint): Boolean

    public fun onDrag(point: ScreenPoint)

    public fun onDragEnd()
}

internal fun Modifier.mapGestures(element: HTMLElement, gestures: MapGestures): Modifier =
    pointerInput(element, gestures) {
        coroutineScope {
            val forwarder = Forwarder(element, gestures, density, viewConfiguration.touchSlop, this)
            awaitPointerEventScope { while (true) forwarder.handle(awaitPointerEvent()) }
        }
    }

private class Forwarder(
    private val element: HTMLElement,
    private val gestures: MapGestures,
    private val density: Float,
    private val slop: Float,
    private val scope: CoroutineScope,
) {
    /** Where the first finger went down, while this can still become a tap or a long press. */
    private var start: Offset? = null
    private var longPress: Job? = null
    private var firstTap: Job? = null
    private var firstTapAt = Offset.Zero
    private var isDragging = false
    private var lastFingers = ""

    fun handle(event: PointerEvent) {
        if (event.type == PointerEventType.Scroll) return scroll(event)
        val changes = event.changes
        val first = changes.first()
        if (changes.any { it.changedToDown() }) press(event, changes)
        val from = start
        if (from != null && (first.position - from).getDistance() > slop) forgetTap()

        if (isDragging) {
            if (first.pressed) gestures.onDrag(first.position.toScreen()) else endDrag()
        } else {
            forward(event)
        }
        if (changes.any { it.changedToUp() }) release(first)
        if (changes.any { it.pressed || it.previousPressed }) changes.forEach { it.consume() }
    }

    private fun press(event: PointerEvent, changes: List<PointerInputChange>) {
        val isFirst = changes.count { it.pressed } == 1
        forgetTap()
        if (!isFirst || event.buttons.isSecondaryPressed || event.keyboardModifiers.isCtrlPressed) return
        val at = changes.first { it.pressed }.position
        start = at
        longPress = scope.launch {
            delay(LONG_PRESS_MILLIS)
            start = null
            isDragging = gestures.onLongPress(at.toScreen())
            if (isDragging) letGo()
        }
    }

    private fun forgetTap() {
        start = null
        longPress?.cancel()
    }

    private fun release(change: PointerInputChange) {
        val at = start ?: return
        forgetTap()
        val previous = firstTap
        firstTap = null
        if (previous?.isActive == true && (at - firstTapAt).getDistance() < slop * 4) {
            previous.cancel()
            // For fingers the map finds double taps by itself.
            if (change.type == PointerType.Mouse) sendMouse(element, "dblclick", at.x.toCss(), at.y.toCss(), 0, 0, null)
            return
        }
        if (clickControl(element, at.x.toCss(), at.y.toCss())) return
        firstTapAt = at
        firstTap = scope.launch {
            delay(DOUBLE_TAP_MILLIS)
            gestures.onTap(at.toScreen())
        }
    }

    private fun forward(event: PointerEvent) {
        val changes = event.changes
        if (changes.first().type == PointerType.Mouse) {
            val type = when (event.type) {
                PointerEventType.Press -> "mousedown"
                PointerEventType.Move -> if (changes.first().pressed) "mousemove" else return
                PointerEventType.Release -> "mouseup"
                else -> return
            }
            val at = changes.first().position
            val buttons =
                (if (event.buttons.isPrimaryPressed) 1 else 0) + (if (event.buttons.isSecondaryPressed) 2 else 0)
            val button = if (event.button == PointerButton.Secondary) 2 else 0
            sendMouse(element, type, at.x.toCss(), at.y.toCss(), button, buttons, event.domEventOrNull)
            return
        }
        val type = when (event.type) {
            PointerEventType.Press -> "touchstart"
            PointerEventType.Move -> "touchmove"
            PointerEventType.Release -> "touchend"
            else -> return
        }
        sendTouches(type, changes)
    }

    /** As numbers in a row, because lists of Kotlin do not reach JavaScript: id, x, y, is down, has changed. */
    private fun sendTouches(type: String, changes: List<PointerInputChange>) {
        val fingers = changes.joinToString(",") { change ->
            val hasChanged = change.pressed != change.previousPressed || change.position != change.previousPosition
            val (x, y) = change.position
            "${change.id.value},${x.toCss()},${y.toCss()},${change.pressed.toInt()},${hasChanged.toInt()}"
        }
        lastFingers = fingers
        sendTouch(element, type, fingers)
    }

    /** The map has seen the finger go down, so without this it would wait for the rest. */
    private fun letGo() {
        sendMouse(element, "mouseup", 0.0, 0.0, 0, 0, null)
        sendTouch(element, "touchcancel", lastFingers)
    }

    private fun endDrag() {
        isDragging = false
        gestures.onDragEnd()
    }

    private fun scroll(event: PointerEvent) {
        val change = event.changes.first()
        if (change.isConsumed) return
        val at = change.position
        val native = event.domEventOrNull ?: return
        sendWheel(element, native, at.x.toCss(), at.y.toCss())
        change.consume()
    }

    private fun Float.toCss(): Double = (this / density).toDouble()

    private fun Offset.toScreen() = ScreenPoint(x.toCss(), y.toCss())
}

private fun Boolean.toInt() = if (this) 1 else 0

private const val LONG_PRESS_MILLIS = 500L
private const val DOUBLE_TAP_MILLIS = 250L

/** [x] and [y] count from the corner of the element. The keys held come from the event that caused this one. */
private fun sendMouse(
    element: HTMLElement,
    type: String,
    x: Double,
    y: Double,
    button: Int,
    buttons: Int,
    cause: Event?,
): Unit = js(
    """{
        const box = element.getBoundingClientRect();
        (element.querySelector("canvas") || element).dispatchEvent(new MouseEvent(type, {
            bubbles: true, cancelable: true, view: window,
            clientX: box.left + x, clientY: box.top + y, button: button, buttons: buttons,
            ctrlKey: !!cause && cause.ctrlKey, shiftKey: !!cause && cause.shiftKey,
        }));
    }""",
)

private fun sendWheel(element: HTMLElement, cause: Event, x: Double, y: Double): Unit = js(
    """{
        const box = element.getBoundingClientRect();
        (element.querySelector("canvas") || element).dispatchEvent(new WheelEvent("wheel", {
            bubbles: true, cancelable: true, view: window,
            clientX: box.left + x, clientY: box.top + y,
            deltaX: cause.deltaX, deltaY: cause.deltaY, deltaMode: cause.deltaMode,
            ctrlKey: cause.ctrlKey, shiftKey: cause.shiftKey,
        }));
    }""",
)

private fun sendTouch(element: HTMLElement, type: String, fingers: String): Unit = js(
    """{
        // Browsers without a touch screen may not know touches.
        if (typeof Touch === "undefined" || typeof TouchEvent === "undefined" || fingers === "") return;
        const target = (element.querySelector("canvas") || element);
        const box = element.getBoundingClientRect();
        const numbers = fingers.split(",").map(Number);
        const down = [], changed = [];
        for (let i = 0; i < numbers.length; i += 5) {
            const touch = new Touch({
                identifier: numbers[i], target: target,
                clientX: box.left + numbers[i + 1], clientY: box.top + numbers[i + 2],
            });
            if (numbers[i + 3]) down.push(touch);
            if (numbers[i + 4]) changed.push(touch);
        }
        target.dispatchEvent(new TouchEvent(type, {
            bubbles: true, cancelable: true, view: window,
            touches: down, targetTouches: down, changedTouches: changed,
        }));
    }""",
)

/** Clicks on a button or link of the SDK under the finger, such as its compass or credits. */
private fun clickControl(element: HTMLElement, x: Double, y: Double): Boolean = js(
    """{
        const box = element.getBoundingClientRect();
        const hit = element.getRootNode().elementsFromPoint(box.left + x, box.top + y)
            .filter((it) => element.contains(it)).map((it) => it.closest("a, button, summary"))
            .find((it) => it && element.contains(it));
        if (hit) hit.click();
        return !!hit;
    }""",
)
