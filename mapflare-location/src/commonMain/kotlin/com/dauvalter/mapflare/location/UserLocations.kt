package com.dauvalter.mapflare.location

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import com.dauvalter.mapflare.core.UserLocation

/**
 * Where the user is, from the sensors of the device. Null until the first fix.
 *
 * The app asks for the permission itself. Until it has one the value stays null, and it starts to
 * change soon after the user agrees. An app needs
 * - on Android `ACCESS_COARSE_LOCATION` in its manifest, and `ACCESS_FINE_LOCATION` for an exact location,
 * - on iOS `NSLocationWhenInUseUsageDescription` in its Info.plist,
 * - on the web a page that came over HTTPS.
 * On the desktop the value stays null.
 *
 * The sensors run only while this is in the composition and, on Android, while the app is visible.
 */
@Composable
public expect fun rememberUserLocation(): State<UserLocation?>
