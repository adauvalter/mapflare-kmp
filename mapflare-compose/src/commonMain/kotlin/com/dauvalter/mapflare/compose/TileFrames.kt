package com.dauvalter.mapflare.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.dauvalter.mapflare.core.MapObject

/**
 * Tiles that change over time, such as rain radar or clouds of the last days: one [TileLayer] per frame,
 * of which only [frame] is shown.
 *
 * ```
 * val animation = rememberFrameAnimation(frames.size)
 * MapView(provider, camera) {
 *     TileFrames("radar", frames, animation.frame, maxZoom = 7, alpha = 0.7f)
 * }
 * Button(onClick = { animation.isPlaying = !animation.isPlaying }) { Text("Play") }
 * ```
 *
 * The next [preload] frames are on the map already, but invisible, so that their tiles are there when
 * they are shown and nothing blinks. When they are all frames, as by default for a dozen, the whole loop
 * stays loaded and plays smoothly from the second time on; the first time a frame may come too late
 * from a slow server. More frames take more memory and network. A frame stays loaded while its url stays
 * in [urls], so a list that gets new frames at the end keeps the others.
 *
 * @param urls One template per frame, with `{z}`, `{x}` and `{y}`, see [TileLayer].
 */
@Composable
public fun MapScope.TileFrames(
    id: String,
    urls: List<String>,
    frame: Int,
    minZoom: Int = 0,
    maxZoom: Int = 22,
    alpha: Float = 1f,
    zIndex: Float = 0f,
    preload: Int = 11,
) {
    if (urls.isEmpty()) return
    val shown = frame.mod(urls.size)
    val loaded = (0..preload.coerceIn(0, urls.size - 1)).map { (shown + it) % urls.size }
    for (index in loaded) {
        val url = urls[index]
        key(url) {
            MapNode(
                MapObject.Tiles(
                    "$id/$url",
                    url,
                    minZoom,
                    maxZoom,
                    alpha = if (index == shown) alpha else 0f,
                    zIndex = zIndex,
                ),
                MapActions(onClick = null),
            )
        }
    }
}

/**
 * Steps through [count] frames while [isPlaying], for [TileFrames]. After the last one it waits a little
 * and starts again.
 */
@Composable
public fun rememberFrameAnimation(count: Int, framesPerSecond: Float = 2f, isPlaying: Boolean = true): FrameAnimation {
    val animation = remember { FrameAnimation(isPlaying) }
    animation.count = count
    animation.framesPerSecond = framesPerSecond
    LaunchedEffect(animation, animation.isPlaying) {
        if (!animation.isPlaying) return@LaunchedEffect
        var last = withFrameNanos { it }
        var waited = 0.0
        while (true) {
            val now = withFrameNanos { it }
            waited += (now - last) / 1e9
            last = now
            val step = 1 / animation.framesPerSecond.coerceAtLeast(0.01f)
            // The newest frame stays a little longer, so that one sees where the loop ends.
            val wait = if (animation.frame == animation.count - 1) step * LAST_FRAME_STEPS else step
            if (waited >= wait) {
                waited = 0.0
                animation.frame = if (animation.count == 0) 0 else (animation.frame + 1) % animation.count
            }
        }
    }
    return animation
}

/** Which frame of a [TileFrames] to show. Change [frame] to go to one, for example with a slider. */
@Stable
public class FrameAnimation internal constructor(isPlaying: Boolean) {
    public var frame: Int by mutableIntStateOf(0)
    public var isPlaying: Boolean by mutableStateOf(isPlaying)
    public var count: Int by mutableIntStateOf(0)
        internal set
    internal var framesPerSecond: Float by mutableFloatStateOf(2f)
}

private const val LAST_FRAME_STEPS = 3
