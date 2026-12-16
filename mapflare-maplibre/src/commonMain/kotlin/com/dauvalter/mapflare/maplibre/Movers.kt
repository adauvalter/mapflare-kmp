package com.dauvalter.mapflare.maplibre

/**
 * Finds the markers that move in every frame. They must be shown at once, or they tremble against a
 * camera that moves with them. That costs time for every marker in the source, so the others stay
 * in a source that is prepared in the background.
 */
internal class Movers {
    private val changed = HashSet<String>()

    /** In how many batches in a row a marker has changed. */
    private var streaks: Map<String, Int> = emptyMap()

    /** Until they are removed, because a marker that rests is likely to move again. */
    private val movers = HashSet<String>()
    private var isCrowded = false

    fun onChange(id: String) {
        changed += id
    }

    fun onRemove(id: String) {
        changed -= id
        movers -= id
    }

    fun onFlush() {
        streaks = changed.associateWith { (streaks[it] ?: 0) + 1 }
        changed.clear()
        for ((id, streak) in streaks) if (streak >= MIN_STREAK) movers += id
    }

    /** The moving markers with all that lie above them, and the rest. */
    fun split(markers: Collection<StyledMarker>): Pair<List<StyledMarker>, List<StyledMarker>> {
        val lowest = markers.filter { it.marker.id in movers }.minOfOrNull { it.marker.zIndex }
            ?: return emptyList<StyledMarker>() to markers.toList()
        val (moving, still) = markers.partition { it.marker.id in movers || it.marker.zIndex > lowest }
        // Not back and forth around the limit.
        isCrowded = moving.size > if (isCrowded) MAX_MOVING / 2 else MAX_MOVING
        return if (isCrowded) emptyList<StyledMarker>() to markers.toList() else moving to still
    }

    internal companion object {
        const val MIN_STREAK = 3
        const val MAX_MOVING = 24
    }
}
