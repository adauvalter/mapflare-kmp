package com.dauvalter.mapflare.sample

import androidx.compose.runtime.Composable

/** There is no location on the desktop to ask for. */
@Composable
actual fun rememberLocationRequest(): () -> Unit = {}
