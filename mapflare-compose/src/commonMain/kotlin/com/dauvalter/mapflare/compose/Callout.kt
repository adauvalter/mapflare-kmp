package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MarkerAnchor

/**
 * Any content over a place on the map, such as a card with a button. It is live, unlike the picture of
 * a marker: it can be touched, scrolled and animated. It moves with the map but keeps its size and
 * stands upright. Touches beside it go to the map.
 *
 * ```
 * Marker("cafe", cafe.position, onClick = { selected = cafe })
 * selected?.let { Callout(it.position, offset = DpOffset(0.dp, (-40).dp)) { CafeCard(it) } }
 * ```
 *
 * Callouts lie above all markers, the last one on top. Use few of them: for many places that only show
 * something, markers are much faster.
 *
 * The map and the content are drawn separately, so while the map moves fast, a callout can be a frame or
 * two behind.
 *
 * @param anchor The point of the content that lies on [position]. By default the content stands on it.
 * @param offset Moves the content away, for example up by the height of a marker.
 */
@Composable
public fun MapScope.Callout(
    position: LatLng,
    anchor: MarkerAnchor = MarkerAnchor.BottomCenter,
    offset: DpOffset = DpOffset.Zero,
    content: @Composable () -> Unit,
) {
    Layout(content, Modifier.then(OverMap).clipToBounds()) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            // Read here, so that a moving camera only places the content again.
            val point = camera.toScreen(position) ?: return@layout
            val place = Offset((point.x.dp + offset.x).toPx(), (point.y.dp + offset.y).toPx())
            for (placeable in placeables) {
                val corner = place - Offset(placeable.width * anchor.x, placeable.height * anchor.y)
                // A layer, so that moving it needs no drawing.
                placeable.placeWithLayer(corner.round())
            }
        }
    }
}

/** Marks content of a map that is as large as the map. All other content only prepares icons. */
internal object OverMap : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = OverMap
}
