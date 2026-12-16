package com.dauvalter.mapflare.compose

import android.graphics.Bitmap
import android.util.DisplayMetrics
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.dauvalter.mapflare.core.MapSnapshot
import kotlin.math.roundToInt

internal actual fun MapSnapshot.toImageBitmap(): ImageBitmap {
    val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    bitmap.density = (density * DisplayMetrics.DENSITY_DEFAULT).roundToInt()
    return bitmap.asImageBitmap()
}

/** For provider authors: the same picture without Android's bitmap, which is not needed any more. */
public fun Bitmap.toMapSnapshot(density: Float): MapSnapshot {
    // Google's has translucent pixels where roads have soft edges, but a map lets nothing through.
    // Without the flag their colors would be changed as well.
    setHasAlpha(false)
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    for (i in pixels.indices) pixels[i] = pixels[i] or (0xFF shl 24)
    return MapSnapshot(pixels, width, height, density)
}
