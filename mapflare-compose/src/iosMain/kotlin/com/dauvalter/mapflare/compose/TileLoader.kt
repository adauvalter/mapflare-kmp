@file:OptIn(ExperimentalForeignApi::class)

package com.dauvalter.mapflare.compose

import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.core.TileRequest
import com.dauvalter.mapflare.core.heatRamp
import com.dauvalter.mapflare.core.request
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGImageCreateWithImageInRect
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.dataTaskWithURL
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import kotlin.math.roundToInt

/** For provider authors: where tiles come from, for an SDK that cannot get them itself. */
public fun interface TileLoader {
    public sealed interface Result {
        public class Picture(public val image: UIImage) : Result

        /** There is nothing to see in this place. */
        public data object Nothing : Result

        /** The network is down, for example. It may work later. */
        public data object Failure : Result
    }

    /** Calls [onResult] once, on any thread. */
    public fun load(x: Int, y: Int, zoom: Int, onResult: (Result) -> Unit)
}

/** Fetches tiles, and enlarges the last ones closer up than the server goes. */
public fun MapObject.Tiles.loader(): TileLoader = TileLoader { x, y, zoom, onResult ->
    val request = request(x, y, zoom)
    val url = request?.let { NSURL.URLWithString(it.url) } ?: return@TileLoader onResult(TileLoader.Result.Nothing)
    // The shared session keeps tiles as long as the server allows.
    NSURLSession.sharedSession.dataTaskWithURL(url) { data, response, _ ->
        val status = (response as? NSHTTPURLResponse)?.statusCode ?: 0
        onResult(
            if (data == null || status >= 500 || status == 0L) {
                TileLoader.Result.Failure
            } else {
                val image = if (status == 200L) UIImage.imageWithData(data) else null
                val part = if (image == null || request.parts == 1) image else image.cut(request)
                part?.let { TileLoader.Result.Picture(it) } ?: TileLoader.Result.Nothing
            },
        )
    }.resume()
}

/**
 * Draws tiles of a heat map.
 *
 * @param zoomAhead By how many zooms the tiles that the SDK asks for are ahead of the map on average.
 */
public fun MapObject.HeatMap.loader(zoomAhead: Double = 0.0): TileLoader {
    val ramp = heatRamp(colors)
    return TileLoader { x, y, zoom, onResult ->
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
            val pixels = if (y in
                0 until (1 shl zoom)
            ) {
                data.tile(x, y, zoom, ramp, shownAt = zoom - zoomAhead)
            } else {
                null
            }
            onResult(
                if (pixels == null) {
                    TileLoader.Result.Nothing
                } else {
                    val size = TILE_SIZE.toInt()
                    TileLoader.Result.Picture(MarkerIcon.Image(pixels, size, size, density = 1f).toUIImage())
                },
            )
        }
    }
}

/**
 * Draws tiles of dots with [density] pixels per dp, so that they stay sharp.
 *
 * @param zoomAhead By how many zooms the tiles that the SDK asks for are ahead of the map on average.
 */
public fun MapObject.Points.loader(density: Float, zoomAhead: Double = 0.0): TileLoader =
    TileLoader { x, y, zoom, onResult ->
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
            val pixels = if (y in 0 until (1 shl zoom)) {
                data.tile(x, y, zoom, density, color, radius, strokeColor, strokeWidth, shownAt = zoom - zoomAhead)
            } else {
                null
            }
            onResult(
                if (pixels == null) {
                    TileLoader.Result.Nothing
                } else {
                    val size = (TILE_SIZE * density).roundToInt()
                    TileLoader.Result.Picture(MarkerIcon.Image(pixels, size, size, density).toUIImage())
                },
            )
        }
    }

private fun UIImage.cut(request: TileRequest): UIImage? {
    val image = CGImage ?: return null
    val width = CGImageGetWidth(image).toDouble() / request.parts
    val height = CGImageGetHeight(image).toDouble() / request.parts
    val part =
        CGImageCreateWithImageInRect(image, CGRectMake(request.column * width, request.row * height, width, height))
            ?: return null
    val format = UIGraphicsImageRendererFormat().apply { scale = 1.0 }
    val enlarged = UIGraphicsImageRenderer(CGSizeMake(TILE_SIZE, TILE_SIZE), format).imageWithActions {
        UIImage.imageWithCGImage(part).drawInRect(CGRectMake(0.0, 0.0, TILE_SIZE, TILE_SIZE))
    }
    CGImageRelease(part)
    return enlarged
}

private const val TILE_SIZE = 256.0
