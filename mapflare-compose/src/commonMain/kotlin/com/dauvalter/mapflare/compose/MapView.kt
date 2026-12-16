package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpSize
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.MapEngine
import com.dauvalter.mapflare.core.MapEngineListener
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.SceneReconciler

/**
 * A map drawn by [provider].
 *
 * ```
 * MapView(provider = GoogleMaps, camera = rememberCameraState(LatLng(52.52, 13.40))) {
 *     Marker(id = "berlin", position = LatLng(52.52, 13.40), title = "Berlin")
 * }
 * ```
 *
 * @param onReady Called with the live map. Cast it to the provider's engine, such as `GoogleMapEngine`, to reach its `nativeMap`.
 */
@Composable
public fun MapView(
    provider: MapProvider,
    camera: CameraState,
    modifier: Modifier = Modifier,
    settings: MapSettings = MapSettings(),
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
        val density = LocalDensity.current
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
            // The map comes first. Anything after it only prepares marker icons and takes no space.
            val map = measurables.first().measure(constraints)
            val others = measurables.drop(1).map { it.measure(Constraints()) }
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

                        override fun onMapClick(position: LatLng) = currentOnMapClick(position)

                        override fun onMapLongClick(position: LatLng) = currentOnMapLongClick(position)

                        override fun onObjectClick(id: String) = scene.click(id)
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
