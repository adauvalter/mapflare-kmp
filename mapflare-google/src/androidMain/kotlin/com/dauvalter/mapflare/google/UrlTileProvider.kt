package com.dauvalter.mapflare.google

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.TileRequest
import com.dauvalter.mapflare.core.request
import com.google.android.gms.maps.model.Tile
import com.google.android.gms.maps.model.TileProvider
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** The SDK calls it on threads of its own. */
internal class UrlTileProvider(private val tiles: MapObject.Tiles) : TileProvider {
    /** Closer up than the server goes, many tiles are parts of one picture. */
    private val enlarged = LruCache<String, Bitmap>(8)

    /** Null makes the SDK ask again later. */
    override fun getTile(x: Int, y: Int, zoom: Int): Tile? {
        val request = tiles.request(x, y, zoom) ?: return TileProvider.NO_TILE
        return try {
            if (request.parts == 1) {
                load(request.url)?.let { Tile(TILE_SIZE, TILE_SIZE, it) } ?: TileProvider.NO_TILE
            } else {
                picture(request.url)?.let { Tile(TILE_SIZE, TILE_SIZE, it.cut(request)) } ?: TileProvider.NO_TILE
            }
        } catch (_: IOException) {
            null
        }
    }

    private fun picture(url: String): Bitmap? = enlarged[url]
        ?: load(url)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.also { enlarged.put(url, it) }

    /** Null if the server has no such tile. */
    private fun load(url: String): ByteArray? {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MILLIS
        connection.readTimeout = TIMEOUT_MILLIS
        try {
            val status = connection.responseCode
            if (status >= 500) throw IOException("$url answers $status")
            return if (status == 200) connection.inputStream.use { it.readBytes() } else null
        } finally {
            connection.disconnect()
        }
    }

    private fun Bitmap.cut(request: TileRequest): ByteArray {
        val left = width * request.column / request.parts
        val top = height * request.row / request.parts
        val partWidth = (width / request.parts).coerceAtLeast(1)
        val partHeight = (height / request.parts).coerceAtLeast(1)
        val part = Bitmap.createBitmap(this, left, top, partWidth, partHeight)
        val tile = Bitmap.createScaledBitmap(part, TILE_SIZE, TILE_SIZE, true)
        return ByteArrayOutputStream().also { tile.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private companion object {
        const val TILE_SIZE = 256
        const val TIMEOUT_MILLIS = 15_000
    }
}
