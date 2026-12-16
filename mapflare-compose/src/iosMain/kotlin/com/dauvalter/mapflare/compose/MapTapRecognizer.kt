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
import platform.UIKit.UILongPressGestureRecognizer
import platform.UIKit.UITapGestureRecognizer
import platform.UIKit.UIView
import platform.darwin.NSObject

/**
 * For provider authors: reports single taps and long presses on a map [view] whose SDK does not, next
 * to the SDK's own gestures. UIKit holds it weakly, so keep a reference as long as the map lives.
 *
 * @param ignore Points where the SDK handles the touch itself.
 */
public class MapTapRecognizer(
    private val view: UIView,
    private val ignore: (ScreenPoint) -> Boolean,
    private val onTap: (ScreenPoint) -> Unit,
    private val onLongPress: (ScreenPoint) -> Unit,
) : NSObject(),
    UIGestureRecognizerDelegateProtocol {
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
        val point = recognizer.point()
        if (!ignore(point)) onTap(point)
    }

    @ObjCAction
    public fun handleLongPress(recognizer: UILongPressGestureRecognizer) {
        if (recognizer.state != UIGestureRecognizerStateBegan) return
        val point = recognizer.point()
        if (!ignore(point)) onLongPress(point)
    }

    private fun UIGestureRecognizer.point() = locationInView(view).useContents { ScreenPoint(x, y) }

    @ObjCSignatureOverride
    override fun gestureRecognizer(
        gestureRecognizer: UIGestureRecognizer,
        shouldRecognizeSimultaneouslyWithGestureRecognizer: UIGestureRecognizer,
    ): Boolean = true
}
