package com.dauvalter.mapflare.maplibre

import com.dauvalter.mapflare.core.MapCapability
import com.dauvalter.mapflare.core.MapType

/**
 * URLs of the style documents a map may show. MapLibre has no maps of its own: the style names the
 * server that does, along with its terms of use.
 *
 * @property dark Used for a dark colour scheme.
 * @property satellite Also [hybrid] and [terrain]: null if there is none, and then the map shows [standard].
 */
public data class MapLibreStyles(
    val standard: String,
    val dark: String = standard,
    val satellite: String? = null,
    val hybrid: String? = null,
    val terrain: String? = null,
) {
    internal val capabilities: Set<MapCapability>
        get() = buildSet {
            add(MapCapability.ExactMarkerColor)
            add(MapCapability.HiddenLabels)
            if (satellite != null && hybrid != null) add(MapCapability.Satellite)
            if (terrain != null) add(MapCapability.Terrain)
        }

    internal fun urlFor(type: MapType, isDark: Boolean): String {
        val special = when (type) {
            MapType.Standard -> null
            MapType.Satellite -> satellite
            MapType.Hybrid -> hybrid
            MapType.Terrain -> terrain
        }
        return special ?: if (isDark) dark else standard
    }

    public companion object {
        /** Free OpenStreetMap maps without a key, see https://openfreemap.org. */
        public val OpenFreeMap: MapLibreStyles = MapLibreStyles(
            standard = "https://tiles.openfreemap.org/styles/liberty",
            dark = "https://tiles.openfreemap.org/styles/dark",
        )
    }
}
