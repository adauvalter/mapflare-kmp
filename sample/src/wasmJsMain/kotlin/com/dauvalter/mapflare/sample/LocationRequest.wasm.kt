@file:OptIn(ExperimentalWasmJsInterop::class)

package com.dauvalter.mapflare.sample

import androidx.compose.runtime.Composable
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.js

@Composable
actual fun rememberLocationRequest(): () -> Unit = ::askForLocation

private fun askForLocation(): Unit = js("{ navigator.geolocation.getCurrentPosition(() => {}, () => {}); }")
