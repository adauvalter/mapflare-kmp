package com.dauvalter.mapflare.sample

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.CoreLocation.CLLocationManager

@Composable
actual fun rememberLocationRequest(): () -> Unit {
    val manager = remember { CLLocationManager() }
    return { manager.requestWhenInUseAuthorization() }
}
