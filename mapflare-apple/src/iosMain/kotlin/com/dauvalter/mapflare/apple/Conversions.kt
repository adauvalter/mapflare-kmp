@file:OptIn(ExperimentalForeignApi::class)

package com.dauvalter.mapflare.apple

import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LatLngBounds
import com.dauvalter.mapflare.core.MapColor
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.useContents
import platform.CoreLocation.CLLocationCoordinate2D
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.MapKit.MKMapPointForCoordinate
import platform.MapKit.MKMapRect
import platform.MapKit.MKMapRectMake
import platform.MapKit.MKMapSizeWorld
import platform.MapKit.MKMultiPolyline
import platform.MapKit.MKPolygon
import platform.MapKit.MKPolyline
import platform.UIKit.UIColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

private const val EARTH_CIRCUMFERENCE_METERS = 2 * PI * 6_378_137.0
private const val TILE_SIZE = 256.0

/** MapKit's camera sees this angle across the height of the view. */
private const val FIELD_OF_VIEW_DEGREES = 30.0

/** How far MapKit's camera must be from the ground to show [zoom] in a view [viewHeight] points high. */
internal fun zoomToDistance(zoom: Double, latitude: Double, viewHeight: Double): Double {
    val metersPerPoint = groundCircumference(latitude) / (TILE_SIZE * 2.0.pow(zoom))
    return viewHeight * metersPerPoint / 2 / tan(FIELD_OF_VIEW_DEGREES / 2 * PI / 180)
}

internal fun distanceToZoom(distance: Double, latitude: Double, viewHeight: Double): Double {
    val metersPerPoint = distance * 2 * tan(FIELD_OF_VIEW_DEGREES / 2 * PI / 180) / viewHeight
    return (ln(groundCircumference(latitude) / (TILE_SIZE * metersPerPoint)) / ln(2.0)).coerceAtLeast(0.0)
}

private fun groundCircumference(latitude: Double) = EARTH_CIRCUMFERENCE_METERS * cos(latitude * PI / 180)

internal fun LatLng.toApple(): CValue<CLLocationCoordinate2D> = CLLocationCoordinate2DMake(latitude, longitude)

/** Null for the invalid coordinates MapKit returns when a point misses the map. */
internal fun CValue<CLLocationCoordinate2D>.toCoreOrNull(): LatLng? = useContents {
    if (latitude in -90.0..90.0 && longitude in -180.0..180.0) LatLng(latitude, longitude) else null
}

internal fun LatLngBounds.toMapRect(): CValue<MKMapRect> {
    val (west, south) = MKMapPointForCoordinate(southwest.toApple()).useContents { x to y }
    val (east, north) = MKMapPointForCoordinate(northeast.toApple()).useContents { x to y }
    val worldWidth = if (crossesAntimeridian) MKMapSizeWorld.width else 0.0
    return MKMapRectMake(west, north, east + worldWidth - west, south - north)
}

internal fun MapColor.toUIColor(): UIColor =
    UIColor(red = red / 255.0, green = green / 255.0, blue = blue / 255.0, alpha = alpha / 255.0)

internal fun List<LatLng>.toPolyline(): MKPolyline = memScoped {
    MKPolyline.polylineWithCoordinates(toNativeArray(this), size.toULong())
}

internal fun List<List<LatLng>>.toMultiPolyline(): MKMultiPolyline = MKMultiPolyline(map { it.toPolyline() })

internal fun List<LatLng>.toPolygon(holes: List<List<LatLng>> = emptyList()): MKPolygon = memScoped {
    MKPolygon.polygonWithCoordinates(toNativeArray(this), size.toULong(), holes.map { it.toPolygon() })
}

private fun List<LatLng>.toNativeArray(scope: kotlinx.cinterop.MemScope) =
    scope.allocArray<CLLocationCoordinate2D>(size).also { array ->
        forEachIndexed { i, point ->
            array[i].latitude = point.latitude
            array[i].longitude = point.longitude
        }
    }
