package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.Area
import com.dauvalter.mapflare.core.LatLng
import kotlin.math.round

/**
 * Covers the whole world except for [areas], for example to show where a service works:
 *
 * ```
 * Mask("zone", areas = listOf(berlin), color = Color.Black.copy(alpha = 0.4f), outlineColor = Color.Green)
 * ```
 *
 * Holes of an area are covered like the rest of the world. Areas may touch but should not overlap:
 * some SDKs cover what belongs to two of them. Use [Area.contains] to find out whether a place is in one.
 *
 * @param outlineColor Draws the borders of the areas and of their holes. Unspecified for none.
 */
@Composable
public fun MapScope.Mask(
    id: String,
    areas: List<Area>,
    color: Color = Color.Black.copy(alpha = 0.4f),
    outlineColor: Color = Color.Unspecified,
    outlineWidth: Dp = 2.dp,
    zIndex: Float = 0f,
) {
    for (part in WORLD) {
        key(part) {
            Polygon(
                id = "$id-world-${part.west}",
                points = part.outline,
                holes = remember(areas) { areas.flatMap { part.cut(it.outline) } },
                fillColor = color,
                strokeColor = Color.Transparent,
                strokeWidth = 0.dp,
                zIndex = zIndex,
            )
        }
    }
    areas.forEachIndexed { i, area ->
        key(i) {
            area.holes.forEachIndexed { j, hole ->
                key(j) {
                    Polygon("$id-hole-$i-$j", hole, emptyList(), color, Color.Transparent, 0.dp, zIndex)
                    if (outlineColor.isSpecified) {
                        Border(
                            "$id-hole-border-$i-$j",
                            hole,
                            outlineColor,
                            outlineWidth,
                            zIndex,
                        )
                    }
                }
            }
            if (outlineColor.isSpecified) Border("$id-border-$i", area.outline, outlineColor, outlineWidth, zIndex)
        }
    }
}

@Composable
private fun MapScope.Border(id: String, ring: List<LatLng>, color: Color, width: Dp, zIndex: Float) {
    val closed = remember(ring) { if (ring.firstOrNull() == ring.lastOrNull()) ring else ring + ring.first() }
    Polyline(id, closed, color, width, zIndex = zIndex)
}

/** The world between two meridians. */
internal data class WorldPart(val west: Int, val east: Int) {
    /** Web Mercator maps end at this latitude. In steps, because SDKs draw longer edges the other way around. */
    val outline: List<LatLng> = run {
        val longitudes = List(STEPS + 1) { west + (east - west) * it.toDouble() / STEPS }
        longitudes.map { LatLng(-85.05, it) } + longitudes.reversed().map { LatLng(85.05, it) }
    }

    /** What lies of [ring] in this part, not quite reaching its border, because a hole must not touch it. */
    fun cut(ring: List<LatLng>): List<List<LatLng>> {
        var last = ring.firstOrNull()?.longitude ?: return emptyList()
        val corners = ring.map { corner ->
            last = corner.longitude - 360 * round((corner.longitude - last) / 360)
            Corner(corner.latitude, last)
        }
        // The same ring lies in every copy of the world.
        return (-1..1).map { world -> corners.map { it.copy(longitude = it.longitude + 360 * world) } }
            .map { it.cutOff(west + INSET) { x, edge -> x >= edge }.cutOff(east - INSET) { x, edge -> x <= edge } }
            .filter { it.size >= 3 }
            .map { part -> part.map { LatLng(it.latitude, it.longitude) } }
    }

    private companion object {
        const val STEPS = 4
        const val INSET = 1e-6
    }
}

private data class Corner(val latitude: Double, val longitude: Double)

/** Keeps what lies on one side of a meridian. */
private fun List<Corner>.cutOff(edge: Double, isKept: (Double, Double) -> Boolean): List<Corner> {
    val kept = mutableListOf<Corner>()
    forEachIndexed { i, corner ->
        val previous = this[if (i == 0) lastIndex else i - 1]
        val isCornerKept = isKept(corner.longitude, edge)
        if (isKept(previous.longitude, edge) != isCornerKept) {
            val t = (edge - previous.longitude) / (corner.longitude - previous.longitude)
            kept += Corner(previous.latitude + (corner.latitude - previous.latitude) * t, edge)
        }
        if (isCornerKept) kept += corner
    }
    return kept
}

/**
 * In two parts, because Google Maps covers only half of a polygon as wide as the world. They meet in the
 * Atlantic Ocean, away from cities, and at the antimeridian, because a part that crosses it would lose its
 * holes on Apple and Google Maps.
 */
internal val WORLD: List<WorldPart> = listOf(WorldPart(-180, -30), WorldPart(-30, 180))
