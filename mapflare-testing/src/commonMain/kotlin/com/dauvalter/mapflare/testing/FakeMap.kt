package com.dauvalter.mapflare.testing

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import com.dauvalter.mapflare.compose.MapProvider
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapCapability
import com.dauvalter.mapflare.core.MapEngine
import com.dauvalter.mapflare.core.MapEngineListener
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MapPadding
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.MapSnapshot
import com.dauvalter.mapflare.core.ScreenPoint
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

/** A provider for UI tests: shows nothing and records everything in [engine]. */
public class FakeMapProvider(override val capabilities: Set<MapCapability> = emptySet()) : MapProvider {
    /** The live map, or null before [Host] enters the composition. */
    public var engine: FakeMapEngine? by mutableStateOf(null)
        private set

    @Composable
    override fun Host(initialCamera: CameraPosition, modifier: Modifier, onReady: (MapEngine) -> Unit) {
        val density = LocalDensity.current
        var size by remember { mutableStateOf(IntSize.Zero) }
        Box(modifier.onSizeChanged { size = it })
        LaunchedEffect(Unit) { onReady(FakeMapEngine(initialCamera).also { engine = it }) }
        val viewSize = with(density) { size.toSize().toDpSize() }
        val current = engine
        SideEffect {
            current?.width = viewSize.width.value.toDouble()
            current?.height = viewSize.height.value.toDouble()
        }
    }
}

public class FakeMapEngine(initialCamera: CameraPosition) : MapEngine {
    private val mutableObjects = LinkedHashMap<String, MapObject>()
    private val mutableChanges = mutableListOf<String>()

    /** Objects now on the map, by id. */
    public val objects: Map<String, MapObject> get() = mutableObjects

    /** Every object call so far, as "add id", "update id" or "remove id". */
    public val changes: List<String> get() = mutableChanges

    public var listener: MapEngineListener? = null
        private set

    public var settings: MapSettings? = null
        private set

    public var padding: MapPadding = MapPadding.Zero
        private set

    /** How often the padding was set. */
    public var paddingChanges: Int = 0
        private set

    public var lastCameraUpdate: CameraUpdate? = null
        private set

    override var cameraPosition: CameraPosition = initialCamera
        private set

    /** The size of the view in dp. [FakeMapProvider] keeps it up to date. */
    public var width: Double by mutableStateOf(0.0)
    public var height: Double by mutableStateOf(0.0)

    /** What [snapshot] returns. */
    public var picture: MapSnapshot? = null

    override suspend fun snapshot(): MapSnapshot? = picture

    /** Set it to act like an SDK that tells about a gesture only when asked. */
    override var isGestureActive: Boolean = false

    override fun setListener(listener: MapEngineListener?) {
        this.listener = listener
    }

    override fun applySettings(settings: MapSettings) {
        this.settings = settings
        val position = settings.cameraLimits.coerce(cameraPosition)
        if (position != cameraPosition) moveCamera(CameraUpdate.To(position))
    }

    /** Reports a movement like a real map. Not a [lastCameraUpdate], because the position stays. */
    override fun setPadding(padding: MapPadding) {
        this.padding = padding
        paddingChanges++
        listener?.onCameraMoveStarted(byGesture = false)
        listener?.onCameraMove(cameraPosition)
        listener?.onCameraIdle(cameraPosition)
    }

    /** [CameraUpdate.Fit] centres on the bounds and keeps the zoom, as a fake has no size. */
    override fun moveCamera(update: CameraUpdate) {
        lastCameraUpdate = update
        listener?.onCameraMoveStarted(byGesture = false)
        cameraPosition = when (update) {
            is CameraUpdate.To -> update.position
            is CameraUpdate.Fit -> CameraPosition(update.bounds.center, cameraPosition.zoom)
        }.let { settings?.cameraLimits?.coerce(it) ?: it }
        listener?.onCameraMove(cameraPosition)
        listener?.onCameraIdle(cameraPosition)
    }

    /** Arrives at once. */
    override suspend fun animateCamera(update: CameraUpdate, durationMillis: Int): Unit = moveCamera(update)

    override fun addObject(obj: MapObject) {
        check(mutableObjects.put(obj.id, obj) == null) { "${obj.id} is already on the map" }
        mutableChanges += "add ${obj.id}"
    }

    override fun updateObject(old: MapObject, new: MapObject) {
        check(mutableObjects[old.id] == old) { "${old.id} is not on the map in its old state" }
        mutableObjects[new.id] = new
        mutableChanges += "update ${new.id}"
    }

    override fun removeObject(obj: MapObject) {
        check(mutableObjects.remove(obj.id) != null) { "${obj.id} is not on the map" }
        mutableChanges += "remove ${obj.id}"
    }

    /** In a view of [width] by [height] dp, ignoring bearing, tilt and padding. */
    override fun toScreen(position: LatLng): ScreenPoint? {
        val world = 256 * 2.0.pow(cameraPosition.zoom)
        val target = cameraPosition.target
        return ScreenPoint(
            x = width / 2 + (position.longitude - target.longitude) / 360 * world,
            y = height / 2 + (northing(target) - northing(position)) * world,
        )
    }

    private fun northing(position: LatLng) = ln(tan(PI / 4 + position.latitude * PI / 360)) / (2 * PI)

    override fun toLatLng(point: ScreenPoint): LatLng? {
        val world = 256 * 2.0.pow(cameraPosition.zoom)
        val target = cameraPosition.target
        val northing = northing(target) - (point.y - height / 2) / world
        val latitude = (2 * atan(exp(northing * 2 * PI)) - PI / 2) * 180 / PI
        val longitude = target.longitude + (point.x - width / 2) / world * 360
        return LatLng(latitude.coerceIn(-90.0, 90.0), (longitude + 180).mod(360.0) - 180)
    }

    /** Drags a marker through [path] the way a user would: nothing happens unless it is draggable. */
    public fun drag(id: String, vararg path: LatLng) {
        if ((mutableObjects.getValue(id) as? MapObject.Marker)?.isDraggable != true || path.isEmpty()) return
        listener?.onMarkerDragStart(id)
        for (position in path) listener?.onMarkerDrag(id, position)
        listener?.onMarkerDragEnd(id, path.last())
    }

    /** Taps the map at [position] the way a user would, where no clickable object is. */
    public fun tap(position: LatLng) {
        listener?.onMapClick(position)
    }

    /** Taps an object the way a user would: nothing happens unless it is clickable. */
    public fun click(id: String) {
        if (mutableObjects.getValue(id).clickable) listener?.onObjectClick(id)
    }
}
