@file:OptIn(ExperimentalForeignApi::class)

package com.dauvalter.mapflare.apple

import com.dauvalter.mapflare.compose.TileLoader
import com.dauvalter.mapflare.core.MapObject
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGBlendMode
import platform.CoreGraphics.CGContextRef
import platform.CoreLocation.CLLocationCoordinate2D
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.Foundation.NSCache
import platform.Foundation.NSLock
import platform.MapKit.MKMapRect
import platform.MapKit.MKMapRectMake
import platform.MapKit.MKMapRectWorld
import platform.MapKit.MKMapSizeWorld
import platform.MapKit.MKOverlayProtocol
import platform.MapKit.MKOverlayRenderer
import platform.UIKit.UIGraphicsPopContext
import platform.UIKit.UIGraphicsPushContext
import platform.UIKit.UIImage
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.roundToInt

/** Covers the world. */
internal class TileOverlay(val tiles: MapObject.Tiles) :
    NSObject(),
    MKOverlayProtocol {
    override fun coordinate(): CValue<CLLocationCoordinate2D> = CLLocationCoordinate2DMake(0.0, 0.0)

    override fun boundingMapRect(): CValue<MKMapRect> = MKMapRectWorld.readValue()
}

/**
 * Instead of MapKit's own one, which shows nothing closer up than the server goes and cannot be taught
 * otherwise from Kotlin. MapKit asks for pieces of the map on several threads at once.
 */
internal class TileRenderer(overlay: TileOverlay) : MKOverlayRenderer(overlay) {
    private data class Place(val x: Int, val y: Int, val zoom: Int)

    private val loader = TileLoader(overlay.tiles)

    /** MapKit leaves its own `alpha` to renderers that draw by themselves. */
    var opacity: Double = overlay.tiles.alpha.toDouble()
        set(value) {
            field = value
            setNeedsDisplay()
        }

    /** Forgets pictures by itself when memory gets short. */
    private val pictures = NSCache().apply { countLimit = 300u }
    private val lock = NSLock()
    private val loading = HashSet<Place>()

    override fun canDrawMapRect(mapRect: CValue<MKMapRect>, zoomScale: Double): Boolean {
        val missing = placesIn(mapRect, zoomScale).filter { pictures.objectForKey(it.key) == null }
        for (place in missing) load(place, zoomScale)
        return missing.isEmpty()
    }

    override fun drawMapRect(mapRect: CValue<MKMapRect>, zoomScale: Double, inContext: CGContextRef?) {
        UIGraphicsPushContext(inContext)
        for (place in placesIn(mapRect, zoomScale)) {
            val picture = pictures.objectForKey(place.key) as? UIImage ?: continue
            picture.drawInRect(rectForMapRect(place.mapRect()), CGBlendMode.kCGBlendModeNormal, opacity)
        }
        UIGraphicsPopContext()
    }

    private fun load(place: Place, zoomScale: Double) {
        lock.lock()
        val isNew = loading.add(place)
        lock.unlock()
        if (!isNew) return
        loader.load(place.x, place.y, place.zoom) { result ->
            val picture = when (result) {
                is TileLoader.Result.Picture -> UIImage.imageWithData(result.data) ?: NOTHING

                TileLoader.Result.Nothing -> NOTHING

                // Asked for again when the map moves.
                TileLoader.Result.Failure -> null
            }
            if (picture != null) pictures.setObject(picture, forKey = place.key)
            lock.lock()
            loading.remove(place)
            lock.unlock()
            if (picture != null) {
                // Of the tile rather than of the piece that asked first, because others may wait for it too.
                dispatch_async(dispatch_get_main_queue()) { setNeedsDisplayInMapRect(place.mapRect(), zoomScale) }
            }
        }
    }

    private fun placesIn(mapRect: CValue<MKMapRect>, zoomScale: Double): List<Place> {
        // At a scale of 1 a map point is a dp.
        val zoom = log2(MKMapSizeWorld.width / TILE_SIZE * zoomScale).roundToInt().coerceAtLeast(0)
        val count = 1 shl zoom
        val size = MKMapSizeWorld.width / count
        return mapRect.useContents {
            val columns = floor(origin.x / size + ROUNDING).toInt() until
                ceil((origin.x + this.size.width) / size - ROUNDING).toInt()
            val rows = floor(origin.y / size + ROUNDING).toInt() until
                ceil((origin.y + this.size.height) / size - ROUNDING).toInt()
            rows.filter { it in 0 until count }.flatMap { y -> columns.map { x -> Place(x, y, zoom) } }
        }
    }

    private val Place.key: String get() = "$zoom/$x/$y"

    private fun Place.mapRect(): CValue<MKMapRect> {
        val size = MKMapSizeWorld.width / (1 shl zoom)
        return MKMapRectMake(x * size, y * size, size, size)
    }
}

/** In dp. */
private const val TILE_SIZE = 256.0
private const val ROUNDING = 1e-6

/** In the cache for places where the server has no tile. Drawing it does nothing. */
private val NOTHING = UIImage()
