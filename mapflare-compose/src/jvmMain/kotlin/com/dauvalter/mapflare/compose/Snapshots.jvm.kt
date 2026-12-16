package com.dauvalter.mapflare.compose

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import com.dauvalter.mapflare.core.MapSnapshot
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo

internal actual fun MapSnapshot.toImageBitmap(): ImageBitmap {
    val bytes = ByteArray(pixels.size * 4) { i -> (pixels[i / 4] ushr (i % 4 * 8)).toByte() }
    val bitmap = Bitmap()
    // 0xAARRGGBB from its lowest byte is blue, green, red, alpha.
    bitmap.installPixels(ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL), bytes, width * 4)
    bitmap.setImmutable()
    return bitmap.asComposeImageBitmap()
}
