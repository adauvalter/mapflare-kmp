@file:OptIn(ExperimentalForeignApi::class)

package com.dauvalter.mapflare.compose

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import com.dauvalter.mapflare.core.MapSnapshot
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIView

internal actual fun MapSnapshot.toImageBitmap(): ImageBitmap {
    val bytes = ByteArray(pixels.size * 4) { i -> (pixels[i / 4] ushr (i % 4 * 8)).toByte() }
    val bitmap = Bitmap()
    // 0xAARRGGBB from its lowest byte is blue, green, red, alpha.
    bitmap.installPixels(ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL), bytes, width * 4)
    bitmap.setImmutable()
    return bitmap.asComposeImageBitmap()
}

/** For provider authors: what a map [this] shows now. Null unless it is in a window and has a size. */
public fun UIView.takeMapSnapshot(): MapSnapshot? {
    if (window == null || bounds.useContents { size.width < 1 || size.height < 1 }) return null
    var isDrawn = false
    // Also draws what the SDK draws with Metal, unlike rendering its layer.
    val picture = UIGraphicsImageRenderer(bounds).imageWithActions {
        isDrawn = drawViewHierarchyInRect(bounds, afterScreenUpdates = true)
    }
    val image = picture.CGImage
    if (!isDrawn || image == null) return null
    val width = CGImageGetWidth(image).toInt()
    val height = CGImageGetHeight(image).toInt()
    val pixels = IntArray(width * height)
    val colorSpace = CGColorSpaceCreateWithName(kCGColorSpaceSRGB)
    pixels.usePinned {
        // 0xAARRGGBB in a little-endian Int. A map is opaque, so nothing is premultiplied.
        val context = CGBitmapContextCreate(
            data = it.addressOf(0),
            width = width.toULong(),
            height = height.toULong(),
            bitsPerComponent = 8u,
            bytesPerRow = width.toULong() * 4u,
            space = colorSpace,
            bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little,
        )
        CGContextDrawImage(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), image)
        CGContextRelease(context)
    }
    CGColorSpaceRelease(colorSpace)
    return MapSnapshot(pixels, width, height, picture.scale.toFloat())
}
