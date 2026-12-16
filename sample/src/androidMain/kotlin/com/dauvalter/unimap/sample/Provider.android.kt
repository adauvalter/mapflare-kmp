package com.dauvalter.unimap.sample

import com.dauvalter.unimap.compose.MapProvider
import com.dauvalter.unimap.google.GoogleMaps

actual val mapProviders: Map<String, MapProvider> = mapOf("Google" to GoogleMaps)
