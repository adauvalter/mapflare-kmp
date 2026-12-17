package com.dauvalter.mapflare.google

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.dauvalter.mapflare.compose.MapProvider
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.MapCapability
import com.dauvalter.mapflare.core.MapColorScheme
import com.dauvalter.mapflare.core.MapEngine
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.MapType

/**
 * Your own designs for Google Maps, as the JSON that Google describes at
 * https://developers.google.com/maps/documentation/android-sdk/style-reference. They change the colors of the
 * map or hide parts of it, and do not need a map id.
 *
 * @property light Null keeps Google's own look.
 * @property dark The same for a dark color scheme.
 */
public data class GoogleMapStyles(val light: String? = null, val dark: String? = light)

/**
 * Google Maps in your own design:
 *
 * ```
 * private val maps = GoogleMaps.styled(GoogleMapStyles(light = lightJson, dark = darkJson))
 * ```
 *
 * Keep the result and use it for every map, because a map with another provider starts anew.
 */
public fun GoogleMaps.styled(styles: GoogleMapStyles): MapProvider = StyledGoogleMaps(styles)

private data class StyledGoogleMaps(private val styles: GoogleMapStyles) : MapProvider {
    override val capabilities: Set<MapCapability> get() = GoogleMaps.capabilities

    @Composable
    override fun Host(initialCamera: CameraPosition, modifier: Modifier, onReady: (MapEngine) -> Unit): Unit =
        GoogleMapView(initialCamera, styles, isSystemInDarkTheme(), modifier, onReady)
}

@Composable
internal expect fun GoogleMapView(
    initialCamera: CameraPosition,
    styles: GoogleMapStyles,
    isSystemDark: Boolean,
    modifier: Modifier,
    onReady: (MapEngine) -> Unit,
)

/**
 * The design for these settings, with what they hide. Null if the map looks as Google made it. Pictures from
 * above have no design.
 */
internal fun GoogleMapStyles.jsonFor(settings: MapSettings, isSystemDark: Boolean): String? {
    val isDark = when (settings.colorScheme) {
        MapColorScheme.System -> isSystemDark
        MapColorScheme.Light -> false
        MapColorScheme.Dark -> true
    }
    val own = (if (isDark) dark else light)?.trim()?.removeSurrounding("[", "]")?.trim().orEmpty()
    val rules = buildList {
        if (own.isNotEmpty() && settings.mapType == MapType.Standard) add(own)
        if (!settings.isPoiEnabled) add("""{"featureType":"poi","elementType":"labels",$HIDDEN}""")
        if (!settings.isTransitEnabled) add("""{"featureType":"transit","elementType":"labels",$HIDDEN}""")
        if (!settings.areLabelsEnabled) {
            add("""{"elementType":"labels",$HIDDEN}""")
            // Alone the first rule leaves the numbers of some streets.
            add("""{"featureType":"road","elementType":"labels.icon",$HIDDEN}""")
        }
    }
    return if (rules.isEmpty()) null else rules.joinToString(",", "[", "]")
}

private const val HIDDEN = """"stylers":[{"visibility":"off"}]"""
