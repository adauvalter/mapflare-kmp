package com.dauvalter.mapflare.location

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import com.dauvalter.mapflare.core.UserLocation

@Composable
public actual fun rememberUserLocation(): State<UserLocation?> {
    val context = LocalContext.current.applicationContext
    val view = LocalView.current
    val tracker = remember(context, view) { LocationTracker(context) { view.display?.rotation ?: 0 } }
    LifecycleStartEffect(tracker) {
        tracker.start()
        onStopOrDispose { tracker.stop() }
    }
    // The permission dialog only pauses the app, so look again when it is gone.
    LifecycleResumeEffect(tracker) {
        tracker.start()
        onPauseOrDispose {}
    }
    return tracker.location
}
