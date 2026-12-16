package com.dauvalter.mapflare.google

import android.graphics.Bitmap
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.heatRamp
import com.google.android.gms.maps.model.Tile
import com.google.android.gms.maps.model.TileProvider
import java.io.ByteArrayOutputStream

/** The SDK calls it on threads of its own. */
internal class HeatTileProvider(heatMap: MapObject.HeatMap) : TileProvider {
    private val data = heatMap.data
    private val ramp = heatRamp(heatMap.colors)

    override fun getTile(x: Int, y: Int, zoom: Int): Tile {
        val pixels = data.tile(x, y, zoom, ramp) ?: return TileProvider.NO_TILE
        val bitmap = Bitmap.createBitmap(pixels, SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Tile(SIZE, SIZE, png.toByteArray())
    }

    private companion object {
        const val SIZE = 256
    }
}
