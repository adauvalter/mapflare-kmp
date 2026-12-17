package com.dauvalter.mapflare.sample

import com.dauvalter.mapflare.compose.MapProvider
import com.dauvalter.mapflare.maplibre.MapLibreMaps

actual val mapProviders: Map<String, MapProvider> = mapOf("MapLibre" to MapLibreMaps())
