package com.dauvalter.mapflare.google

import android.graphics.Bitmap
import com.dauvalter.mapflare.core.MapObject
import com.google.android.gms.maps.model.Tile
import com.google.android.gms.maps.model.TileProvider
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/** Draws the dots with as many pixels as the screen has, so that they stay sharp. The SDK calls it on threads of its own. */
internal class PointTileProvider(private val points: MapObject.Points, private val density: Float) : TileProvider {
    // The SDK enlarges the tiles of a whole zoom until the next one, so they are made for the middle between.
    override fun getTile(x: Int, y: Int, zoom: Int): Tile {
        val pixels =
            with(points) {
                data.tile(x, y, zoom, density, color, radius, strokeColor, strokeWidth, shownAt = zoom + 0.5)
            }
                ?: return TileProvider.NO_TILE
        val size = (SIZE * density).roundToInt()
        val bitmap = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return Tile(size, size, png.toByteArray())
    }

    private companion object {
        const val SIZE = 256
    }
}
