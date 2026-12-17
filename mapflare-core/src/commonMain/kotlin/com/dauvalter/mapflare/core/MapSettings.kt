package com.dauvalter.mapflare.core

public enum class MapType { Standard, Satellite, Hybrid, Terrain }

public enum class MapColorScheme { System, Light, Dark }

/**
 * @property isPoiEnabled Whether the map shows places of its own, such as shops, restaurants and sights.
 * @property isTransitEnabled Whether the map shows stops and stations.
 * @property areLabelsEnabled Whether the map shows names, of streets and cities for example. Without them it
 * shows no places and no stops either. Not every map can do without, see [MapCapability.HiddenLabels].
 */
public data class MapSettings(
    val mapType: MapType = MapType.Standard,
    val colorScheme: MapColorScheme = MapColorScheme.System,
    val isTrafficEnabled: Boolean = false,
    val isCompassEnabled: Boolean = true,
    val isScrollEnabled: Boolean = true,
    val isZoomEnabled: Boolean = true,
    val isRotateEnabled: Boolean = true,
    val isTiltEnabled: Boolean = true,
    val cameraLimits: CameraLimits = CameraLimits.None,
    val isPoiEnabled: Boolean = true,
    val isTransitEnabled: Boolean = true,
    val areLabelsEnabled: Boolean = true,
)

/** What a provider can do beyond the features every provider must have. */
public enum class MapCapability {
    /** [MapType.Terrain]. Without it the map shows [MapType.Standard]. */
    Terrain,

    /** [MapType.Satellite] and [MapType.Hybrid]. Without it the map shows [MapType.Standard]. */
    Satellite,

    /** [MapSettings.isTrafficEnabled]. Without it nothing happens. */
    Traffic,

    /** Pins take the exact marker colour, not just its hue. */
    ExactMarkerColor,

    /** [MapSettings.areLabelsEnabled] can be turned off. Otherwise only places and stops vanish. */
    HiddenLabels,
}
