package com.dauvalter.mapflare.core

/**
 * One live native map. This is the contract a provider implements; apps normally use the Compose
 * API instead. Every member must be called on the main thread.
 */
public interface MapEngine {
    public val cameraPosition: CameraPosition

    /**
     * Whether fingers move the map right now. Needed only from SDKs whose gestures break off when the
     * camera is moved meanwhile: the camera then lets go of the user before it moves again.
     */
    public val isGestureActive: Boolean get() = false

    public fun setListener(listener: MapEngineListener?)

    public fun applySettings(settings: MapSettings)

    /**
     * Keeps the covered edges free of what matters: the camera target lies in the middle of the rest,
     * [CameraUpdate.Fit] fits into the rest, and the SDK's logo and compass move there. The map still
     * fills the whole view. A change moves the map so that the target stays the same, which ends a
     * running animation.
     */
    public fun setPadding(padding: MapPadding)

    /** Jumps to [update], ending any running animation. */
    public fun moveCamera(update: CameraUpdate)

    /**
     * Returns when the animation ends, including when a gesture or another camera call interrupts
     * it. Cancelling the coroutine stops the camera where it is.
     */
    public suspend fun animateCamera(update: CameraUpdate, durationMillis: Int)

    public fun addObject(obj: MapObject)

    /** [old] and [new] have the same id and the same type. */
    public fun updateObject(old: MapObject, new: MapObject)

    public fun removeObject(obj: MapObject)

    /** Ends a batch of object calls. An engine that draws many objects at once can wait for it. */
    public fun flush() {}

    /** The map as it looks now, with all objects. Null if the SDK cannot take a picture at the moment. */
    public suspend fun snapshot(): MapSnapshot? = null

    /** Null while the map cannot project the point. */
    public fun toScreen(position: LatLng): ScreenPoint?

    /** Null when the point does not hit the map. */
    public fun toLatLng(point: ScreenPoint): LatLng?
}

public interface MapEngineListener {
    public fun onCameraMoveStarted(byGesture: Boolean)

    public fun onCameraMove(position: CameraPosition)

    public fun onCameraIdle(position: CameraPosition)

    public fun onMapClick(position: LatLng)

    public fun onMapLongClick(position: LatLng)

    /** Called only for objects that are [MapObject.clickable]. */
    public fun onObjectClick(id: String)

    /** A finger has picked up a marker that is [MapObject.Marker.isDraggable]. */
    public fun onMarkerDragStart(id: String) {}

    /** [position] is where the marker belongs now. The engine need not show it there by itself. */
    public fun onMarkerDrag(id: String, position: LatLng) {}

    /** Also called when the SDK or the system breaks the gesture off. */
    public fun onMarkerDragEnd(id: String, position: LatLng) {}
}
