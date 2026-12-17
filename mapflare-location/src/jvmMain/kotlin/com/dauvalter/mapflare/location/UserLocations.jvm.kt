package com.dauvalter.mapflare.location

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.dauvalter.mapflare.core.UserLocation

/** Java does not know where a computer is, so there is never a location. */
@Composable
public actual fun rememberUserLocation(): State<UserLocation?> = remember { mutableStateOf(null) }
