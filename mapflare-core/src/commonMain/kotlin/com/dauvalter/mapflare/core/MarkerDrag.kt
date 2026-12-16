package com.dauvalter.mapflare.core

/**
 * For provider authors: drags markers on an SDK that cannot do it itself. The provider finds the
 * marker under the finger and passes the touches on.
 */
public class MarkerDrag(private val engine: MapEngine) {
    private var id: String? = null
    private var position = LatLng(0.0, 0.0)

    /** From the finger to the position of the marker, so that the marker does not jump to the finger. */
    private var offsetX = 0.0
    private var offsetY = 0.0

    /** Returns whether [marker] can be dragged. If so, [move] and [end] follow. */
    public fun start(marker: MapObject.Marker, finger: ScreenPoint, listener: MapEngineListener?): Boolean {
        if (!marker.isDraggable) return false
        val point = engine.toScreen(marker.position) ?: return false
        id = marker.id
        position = marker.position
        offsetX = point.x - finger.x
        offsetY = point.y - finger.y
        listener?.onMarkerDragStart(marker.id)
        return true
    }

    /** Does nothing where the finger leaves the map. */
    public fun move(finger: ScreenPoint, listener: MapEngineListener?) {
        val id = id ?: return
        position = engine.toLatLng(ScreenPoint(finger.x + offsetX, finger.y + offsetY)) ?: return
        listener?.onMarkerDrag(id, position)
    }

    public fun end(listener: MapEngineListener?) {
        val id = id ?: return
        this.id = null
        listener?.onMarkerDragEnd(id, position)
    }
}
