@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.dauvalter.mapflare.compose

import com.dauvalter.mapflare.core.ScreenPoint
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.useContents
import platform.Foundation.NSSelectorFromString
import platform.UIKit.UIGestureRecognizer
import platform.UIKit.UIGestureRecognizerDelegateProtocol
import platform.UIKit.UIGestureRecognizerStateBegan
import platform.UIKit.UIGestureRecognizerStateChanged
import platform.UIKit.UILongPressGestureRecognizer
import platform.UIKit.UITapGestureRecognizer
import platform.UIKit.UIView
import platform.darwin.NSObject

/**
 * For provider authors: reports single taps and long presses on a map [view] whose SDK does not, next
 * to the SDK's own gestures. UIKit holds it weakly, so keep a reference as long as the map lives.
 *
 * @param onLongPress Returns whether it picks something up. Until the finger leaves, the map then
 * stands still and the finger is reported to [onDrag].
 */
public class MapTapRecognizer(
    private val view: UIView,
    private val onTap: (ScreenPoint) -> Unit,
    private val onLongPress: (ScreenPoint) -> Boolean,
    private val onDrag: (ScreenPoint) -> Unit,
    private val onDragEnd: () -> Unit,
) : NSObject(),
    UIGestureRecognizerDelegateProtocol {
    private var isDragging = false

    init {
        val doubleTap = UITapGestureRecognizer(this, null).apply { numberOfTapsRequired = 2u }
        val tap = UITapGestureRecognizer(this, NSSelectorFromString("handleTap:"))
        // A double tap zooms, so it must not count as a click.
        tap.requireGestureRecognizerToFail(doubleTap)
        val longPress = UILongPressGestureRecognizer(this, NSSelectorFromString("handleLongPress:"))
        for (recognizer in listOf(doubleTap, tap, longPress)) {
            recognizer.delegate = this
            recognizer.cancelsTouchesInView = false
            view.addGestureRecognizer(recognizer)
        }
    }

    @ObjCAction
    public fun handleTap(recognizer: UITapGestureRecognizer) {
        onTap(recognizer.point())
    }

    @ObjCAction
    public fun handleLongPress(recognizer: UILongPressGestureRecognizer) {
        when (recognizer.state) {
            UIGestureRecognizerStateBegan -> {
                isDragging = onLongPress(recognizer.point())
                if (isDragging) letGoOfTheMap(recognizer)
            }

            UIGestureRecognizerStateChanged -> if (isDragging) onDrag(recognizer.point())

            else -> if (isDragging) {
                isDragging = false
                onDragEnd()
            }
        }
    }

    /** A recognizer that is switched off and on again ignores the fingers that are already down. */
    private fun letGoOfTheMap(longPress: UIGestureRecognizer) {
        for (recognizer in view.allRecognizers()) {
            // Not ===, because one native object can have several Kotlin ones.
            if (recognizer == longPress || !recognizer.enabled) continue
            recognizer.enabled = false
            recognizer.enabled = true
        }
    }

    private fun UIView.allRecognizers(): List<UIGestureRecognizer> =
        gestureRecognizers.orEmpty().map { it as UIGestureRecognizer } +
            subviews.flatMap { (it as UIView).allRecognizers() }

    private fun UIGestureRecognizer.point() = locationInView(view).useContents { ScreenPoint(x, y) }

    @ObjCSignatureOverride
    override fun gestureRecognizer(
        gestureRecognizer: UIGestureRecognizer,
        shouldRecognizeSimultaneouslyWithGestureRecognizer: UIGestureRecognizer,
    ): Boolean = true
}
