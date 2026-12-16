@file:OptIn(ExperimentalForeignApi::class)

package com.dauvalter.mapflare.compose

import com.dauvalter.mapflare.core.MarkerIcon
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFRelease
import platform.CoreGraphics.CGColorRenderingIntent
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGDataProviderCreateWithCFData
import platform.CoreGraphics.CGDataProviderRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageCreate
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.UIKit.UIImage
import platform.UIKit.UIImageOrientation

/** For provider authors: the same picture for UIKit, at its size in points. */
public fun MarkerIcon.Image.toUIImage(): UIImage {
    val data = pixels.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret(), pixels.size * 4L) }
    val provider = CGDataProviderCreateWithCFData(data)
    val colorSpace = CGColorSpaceCreateWithName(kCGColorSpaceSRGB)
    val image = CGImageCreate(
        width = width.toULong(),
        height = height.toULong(),
        bitsPerComponent = 8u,
        bitsPerPixel = 32u,
        bytesPerRow = width.toULong() * 4u,
        space = colorSpace,
        // 0xAARRGGBB in a little-endian Int.
        bitmapInfo = CGImageAlphaInfo.kCGImageAlphaFirst.value or kCGBitmapByteOrder32Little,
        provider = provider,
        decode = null,
        shouldInterpolate = true,
        intent = CGColorRenderingIntent.kCGRenderingIntentDefault,
    )
    val result =
        UIImage(cGImage = image, scale = density.toDouble(), orientation = UIImageOrientation.UIImageOrientationUp)
    CGImageRelease(image)
    CGColorSpaceRelease(colorSpace)
    CGDataProviderRelease(provider)
    CFRelease(data)
    return result
}
