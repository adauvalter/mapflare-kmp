@file:OptIn(ExperimentalForeignApi::class)

package com.dauvalter.mapflare.compose

import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.TileRequest
import com.dauvalter.mapflare.core.request
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGImageCreateWithImageInRect
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.dataTaskWithURL
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage

/** For provider authors: fetches tiles for an SDK that does not enlarge the last ones itself. */
public class TileLoader(private val tiles: MapObject.Tiles) {
    public sealed interface Result {
        public class Picture(public val data: NSData) : Result

        /** The server has no tile there. */
        public data object Nothing : Result

        /** The network is down, for example. It may work later. */
        public data object Failure : Result
    }

    /** Calls [onResult] once, on any thread. */
    public fun load(x: Int, y: Int, zoom: Int, onResult: (Result) -> Unit) {
        val request = tiles.request(x, y, zoom)
        val url = request?.let { NSURL.URLWithString(it.url) } ?: return onResult(Result.Nothing)
        // The shared session keeps tiles as long as the server allows.
        NSURLSession.sharedSession.dataTaskWithURL(url) { data, response, _ ->
            val status = (response as? NSHTTPURLResponse)?.statusCode ?: 0
            onResult(
                when {
                    data == null || status >= 500 || status == 0L -> Result.Failure
                    status != 200L -> Result.Nothing
                    request.parts == 1 -> Result.Picture(data)
                    else -> data.cut(request)?.let { Result.Picture(it) } ?: Result.Nothing
                },
            )
        }.resume()
    }
}

private fun NSData.cut(request: TileRequest): NSData? {
    val image = UIImage.imageWithData(this)?.CGImage ?: return null
    val width = CGImageGetWidth(image).toDouble() / request.parts
    val height = CGImageGetHeight(image).toDouble() / request.parts
    val part =
        CGImageCreateWithImageInRect(image, CGRectMake(request.column * width, request.row * height, width, height))
            ?: return null
    val format = UIGraphicsImageRendererFormat().apply { scale = 1.0 }
    val enlarged = UIGraphicsImageRenderer(CGSizeMake(TILE_SIZE, TILE_SIZE), format).PNGDataWithActions {
        UIImage.imageWithCGImage(part).drawInRect(CGRectMake(0.0, 0.0, TILE_SIZE, TILE_SIZE))
    }
    CGImageRelease(part)
    return enlarged
}

private const val TILE_SIZE = 256.0
