package com.dauvalter.mapflare.maplibre

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.maplibre.nativeffi.MapHandle

/** The native map, for anything the common API does not cover. */
public val MapLibreEngine.nativeMap: MapHandle get() = (platform as DesktopMapLibrePlatform).map

@Composable
internal actual fun MapLibreView(
    initialCamera: CameraPosition,
    onCreated: (MapLibrePlatform) -> Unit,
    modifier: Modifier,
) {
    val density = LocalDensity.current.density
    var size by remember { mutableStateOf(IntSize.Zero) }
    Box(modifier.onSizeChanged { size = it }) {
        // On a screen with another density the map starts again.
        key(density) {
            val scope = rememberCoroutineScope()
            val currentOnCreated by rememberUpdatedState(onCreated)
            var platform by remember { mutableStateOf<DesktopMapLibrePlatform?>(null) }
            LaunchedEffect(Unit) {
                val (width, height) = snapshotFlow { size }.first { it.width > 0 && it.height > 0 }
                val created = DesktopMapLibrePlatform.create(
                    scope,
                    (width / density).toDouble(),
                    (height / density).toDouble(),
                    density,
                    initialCamera,
                )
                platform = created
                currentOnCreated(created)
            }
            DisposableEffect(Unit) { onDispose { platform?.close() } }
            platform?.let { MapPicture(it, size, density) }
        }
    }
}

@Composable
private fun BoxScope.MapPicture(platform: DesktopMapLibrePlatform, size: IntSize, density: Float) {
    LaunchedEffect(platform, size) {
        if (size.width > 0 && size.height > 0) {
            platform.resize((size.width / density).toDouble(), (size.height / density).toDouble())
        }
    }
    Canvas(Modifier.fillMaxSize().mapGestures(platform)) {
        val picture = platform.draw() ?: return@Canvas
        drawIntoCanvas { it.nativeCanvas.drawImage(picture, 0f, 0f) }
    }
    val padding = with(platform.edges) { PaddingValues.Absolute(left.dp, top.dp, right.dp, bottom.dp) }
    Box(Modifier.matchParentSize().padding(padding)) {
        if (platform.gestures.isCompassEnabled) Compass(platform, Modifier.align(Alignment.TopEnd))
        Credits(platform.credits, Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun Compass(platform: DesktopMapLibrePlatform, modifier: Modifier) {
    val bearing by remember(platform) { derivedStateOf { platform.shownPosition.bearing } }
    if (bearing == 0.0) return
    val scope = rememberCoroutineScope()
    Canvas(
        modifier.padding(10.dp).shadow(2.dp, CircleShape).clip(CircleShape).background(Color.White).clickable {
            val north = platform.cameraPosition.copy(bearing = 0.0, tilt = 0.0)
            scope.launch { platform.animateCamera(CameraUpdate.To(north), 300) }
        }.padding(8.dp).size(20.dp).rotate(-bearing.toFloat()),
    ) {
        for ((color, tip) in listOf(Color(0xFFE53935) to 0f, Color(0xFFB0B6C3) to size.height)) {
            val needle = Path().apply {
                moveTo(center.x, tip)
                lineTo(center.x + size.width * 0.2f, center.y)
                lineTo(center.x - size.width * 0.2f, center.y)
                close()
            }
            drawPath(needle, color)
        }
    }
}

/** Those who made the map want to be named on it. */
@Composable
private fun Credits(credits: List<String>, modifier: Modifier) {
    val text = remember(credits) {
        buildAnnotatedString {
            credits.forEachIndexed { i, html ->
                if (i > 0) append(' ')
                for ((words, url) in readLinks(html)) {
                    if (url == null) append(words) else withLink(LinkAnnotation.Url(url)) { append(words) }
                }
            }
        }
    }
    if (text.isEmpty()) return
    BasicText(
        text,
        modifier.padding(6.dp).background(Color.White.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        style = TextStyle(Color(0xFF333333), fontSize = 11.sp),
    )
}

/** The text of simple HTML in pieces, with the address where it links to one. */
internal fun readLinks(html: String): List<Pair<String, String?>> {
    val pieces = mutableListOf<Pair<String, String?>>()
    var from = 0
    for (link in LINK.findAll(html)) {
        pieces += html.substring(from, link.range.first).toPlainText() to null
        val url = link.groupValues[1].ifEmpty { link.groupValues[2] }
        pieces += link.groupValues[3].toPlainText() to url.takeIf { it.startsWith("http") }
        from = link.range.last + 1
    }
    pieces += html.substring(from).toPlainText() to null
    return pieces.filter { it.first.isNotEmpty() }
}

private fun String.toPlainText() = replace(TAG, "").replace("&copy;", "©").replace("&amp;", "&").replace("&nbsp;", " ")

private val LINK =
    Regex("""<a\s[^>]*?href=(?:"([^"]*)"|'([^']*)')[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
private val TAG = Regex("<[^>]*>")
