@file:OptIn(ExperimentalWasmJsInterop::class)

package com.dauvalter.mapflare.location

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.UserLocation
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.js

@Composable
public actual fun rememberUserLocation(): State<UserLocation?> {
    val location = remember { mutableStateOf<UserLocation?>(null) }
    DisposableEffect(Unit) {
        val stop = watchLocation { latitude, longitude, accuracy, heading ->
            location.value = UserLocation(
                position = LatLng(latitude, longitude),
                accuracy = accuracy,
                heading = heading.takeIf { it.isFinite() }?.mod(360.0),
            )
        }
        onDispose { call(stop) }
    }
    return location
}

/**
 * Starts only once the user has agreed, because the browser would ask them otherwise, and that is up to the app.
 * The heading is NaN while the user stands still. Returns the function that stops it.
 */
private fun watchLocation(onLocation: (Double, Double, Double, Double) -> Unit): JsAny = js(
    """{
        let watch = null, status = null, isStopped = false;
        const update = () => {
            if (isStopped || !status) return;
            if (status.state === "granted" && watch === null) {
                watch = navigator.geolocation.watchPosition(({ coords }) => {
                    const heading = coords.heading === null ? NaN : coords.heading;
                    onLocation(coords.latitude, coords.longitude, coords.accuracy, heading);
                }, () => {}, { enableHighAccuracy: true });
            } else if (status.state !== "granted" && watch !== null) {
                navigator.geolocation.clearWatch(watch);
                watch = null;
            }
        };
        if (navigator.permissions && navigator.geolocation) {
            navigator.permissions.query({ name: "geolocation" }).then((it) => {
                status = it;
                status.onchange = update;
                update();
            }, () => {});
        }
        return () => {
            isStopped = true;
            if (status) status.onchange = null;
            if (watch !== null) navigator.geolocation.clearWatch(watch);
        };
    }""",
)

private fun call(action: JsAny): Unit = js("{ action(); }")
