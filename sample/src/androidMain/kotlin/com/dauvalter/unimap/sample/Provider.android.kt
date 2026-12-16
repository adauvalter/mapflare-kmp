package com.dauvalter.unimap.sample

import com.dauvalter.unimap.compose.MapProvider
import com.dauvalter.unimap.google.GoogleMaps
import com.dauvalter.unimap.maplibre.MapLibreMaps

actual val mapProviders: Map<String, MapProvider> = mapOf("MapLibre" to MapLibreMaps(), "Google" to GoogleMaps)
