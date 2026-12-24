package com.dauvalter.mapflare.compose

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapEngine
import com.dauvalter.mapflare.core.MapEngineListener
import com.dauvalter.mapflare.core.MapPadding
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.SceneReconciler
import kotlinx.coroutines.launch

/**
 * A map drawn by [provider].
 *
 * ```
 * MapView(provider = GoogleMaps, camera = rememberCameraState(LatLng(52.52, 13.40))) {
 *     Marker(id = "berlin", position = LatLng(52.52, 13.40), title = "Berlin")
 * }
 * ```
 *
 * @param contentPadding The edges that something else covers, such as a sheet. The map still fills
 * its whole size, but the camera looks at the middle of the rest, bounds are fitted into it, and the
 * logo and the compass stay visible. A change ends a running camera animation.
 * @param onReady Called with the live map. Cast it to the provider's engine, such as `GoogleMapEngine`, to reach its `nativeMap`.
 */
@Composable
public fun MapView(
    provider: MapProvider,
    camera: CameraState,
    modifier: Modifier = Modifier,
    settings: MapSettings = MapSettings(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onMapClick: (LatLng) -> Unit = {},
    onMapLongClick: (LatLng) -> Unit = {},
    onReady: (MapEngine) -> Unit = {},
    content: @Composable MapScope.() -> Unit = {},
) {
    key(provider, camera) {
        val scene = remember { MapScene() }
        val coroutineScope = rememberCoroutineScope()
        val scope = remember { MapScope(scene, camera, coroutineScope) }
        var engine by remember { mutableStateOf<MapEngine?>(null) }
        val haptics = LocalHapticFeedback.current
        val density = LocalDensity.current
        val padding = contentPadding.toMapPadding(LocalLayoutDirection.current)
        SideEffect { camera.setPadding(padding) }
        val currentOnMapClick by rememberUpdatedState(onMapClick)
        val currentOnMapLongClick by rememberUpdatedState(onMapLongClick)
        val currentOnReady by rememberUpdatedState(onReady)

        Layout(
            content = {
                provider.Host(camera.position, Modifier) { engine = it }
                scope.content()
            },
            modifier = modifier.onSizeChanged { size ->
                camera.viewportSize = with(density) { DpSize(size.width.toDp(), size.height.toDp()) }
            },
        ) { measurables, constraints ->
            // The map comes first. After it come callouts, as large as the map, and what prepares
            // marker icons, which takes no space.
            val map = measurables.first().measure(constraints)
            val others = measurables.drop(1).map {
                it.measure(if (it.parentData === OverMap) Constraints.fixed(map.width, map.height) else Constraints())
            }
            layout(map.width, map.height) {
                map.place(0, 0)
                others.forEach { it.place(0, 0) }
            }
        }

        engine?.let { ready ->
            LaunchedEffect(ready, settings) { ready.applySettings(settings) }
            DisposableEffect(ready) {
                ready.setListener(
                    object : MapEngineListener {
                        override fun onCameraMoveStarted(byGesture: Boolean) = camera.onMoveStarted(byGesture)

                        override fun onCameraMove(position: CameraPosition) = camera.onMove(position)

                        override fun onCameraIdle(position: CameraPosition) = camera.onIdle(position)

                        override fun onMapClick(position: LatLng) {
                            if (!scene.mapClick(position, camera.position.zoom)) currentOnMapClick(position)
                        }

                        override fun onMapLongClick(position: LatLng) = currentOnMapLongClick(position)

                        override fun onObjectClick(id: String) = scene.click(id)

                        override fun onMarkerDragStart(id: String) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            scene.dragStart(id)
                        }

                        override fun onMarkerDrag(id: String, position: LatLng) = scene.drag(id, position)

                        override fun onMarkerDragEnd(id: String, position: LatLng) {
                            val release = scene.dragEnd(id, position)
                            coroutineScope.launch {
                                // The first frame recomposes with the new position, the second shows it.
                                repeat(2) { withFrameNanos {} }
                                release()
                            }
                        }
                    },
                )
                camera.attach(ready)
                currentOnReady(ready)
                onDispose {
                    camera.detach()
                    ready.setListener(null)
                }
            }
            LaunchedEffect(ready) {
                val reconciler = SceneReconciler(ready)
                scene.version.collect { reconciler.apply(scene.objects) }
            }
        }
    }
}

private fun PaddingValues.toMapPadding(direction: LayoutDirection) = MapPadding(
    left = calculateLeftPadding(direction).value.toDouble(),
    top = calculateTopPadding().value.toDouble(),
    right = calculateRightPadding(direction).value.toDouble(),
    bottom = calculateBottomPadding().value.toDouble(),
)
