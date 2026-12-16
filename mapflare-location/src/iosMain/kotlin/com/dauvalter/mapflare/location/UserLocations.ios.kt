package com.dauvalter.mapflare.location

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.UserLocation
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreLocation.CLDeviceOrientationLandscapeLeft
import platform.CoreLocation.CLDeviceOrientationLandscapeRight
import platform.CoreLocation.CLDeviceOrientationPortrait
import platform.CoreLocation.CLDeviceOrientationPortraitUpsideDown
import platform.CoreLocation.CLHeading
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLLocationAccuracyBest
import platform.Foundation.NSError
import platform.UIKit.UIApplication
import platform.UIKit.UIInterfaceOrientationLandscapeLeft
import platform.UIKit.UIInterfaceOrientationLandscapeRight
import platform.UIKit.UIInterfaceOrientationPortraitUpsideDown
import platform.UIKit.UIWindowScene
import platform.darwin.NSObject

@Composable
public actual fun rememberUserLocation(): State<UserLocation?> {
    val tracker = remember { LocationTracker() }
    DisposableEffect(tracker) {
        tracker.start()
        onDispose { tracker.stop() }
    }
    return tracker.location
}

/** Use it on the main thread, where it also gets its answers. */
@OptIn(ExperimentalForeignApi::class)
private class LocationTracker {
    private val manager = CLLocationManager()
    private val mutableLocation = mutableStateOf<UserLocation?>(null)

    private var fix: CLLocation? = null
    private var compassHeading: Double? = null

    val location: State<UserLocation?> get() = mutableLocation

    // The manager does not keep its delegate.
    private val delegate = object : NSObject(), CLLocationManagerDelegateProtocol {
        // Also called right after the delegate is set.
        override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) = update()

        override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
            fix = (didUpdateLocations.lastOrNull() as? CLLocation)?.takeIf { it.horizontalAccuracy >= 0 } ?: return
            publish()
        }

        override fun locationManager(manager: CLLocationManager, didUpdateHeading: CLHeading) =
            onHeading(didUpdateHeading)

        // Without this the SDK may stop the app. It goes on trying by itself.
        override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) = Unit
    }

    fun start() {
        manager.desiredAccuracy = kCLLocationAccuracyBest
        manager.delegate = delegate
    }

    fun stop() {
        manager.delegate = null
        manager.stopUpdatingLocation()
        manager.stopUpdatingHeading()
    }

    private fun update() {
        val status = manager.authorizationStatus
        if (status == kCLAuthorizationStatusAuthorizedWhenInUse || status == kCLAuthorizationStatusAuthorizedAlways) {
            manager.startUpdatingLocation()
            if (CLLocationManager.headingAvailable()) manager.startUpdatingHeading()
        } else {
            manager.stopUpdatingLocation()
            manager.stopUpdatingHeading()
            fix = null
            compassHeading = null
            mutableLocation.value = null
        }
    }

    private fun onHeading(new: CLHeading) {
        manager.headingOrientation = interfaceOrientation()
        if (new.headingAccuracy < 0) return
        // The true heading needs a location first.
        val degrees = if (new.trueHeading >= 0) new.trueHeading else new.magneticHeading
        val heading = steadyHeading(compassHeading, degrees)
        if (heading == compassHeading) return
        compassHeading = heading
        publish()
    }

    private fun publish() {
        val fix = fix ?: return
        // Without a compass the direction of the movement is the best guess.
        val course = fix.course.takeIf { it >= 0 && fix.speed > MIN_COURSE_SPEED }
        mutableLocation.value = UserLocation(
            position = fix.coordinate.useContents { LatLng(latitude, longitude) },
            accuracy = fix.horizontalAccuracy,
            heading = compassHeading ?: course,
        )
    }

    /** The names are swapped: turning the device to the left turns the interface to the right. */
    private fun interfaceOrientation(): Int {
        val scene = UIApplication.sharedApplication.connectedScenes.firstNotNullOfOrNull { it as? UIWindowScene }
        return when (scene?.interfaceOrientation) {
            UIInterfaceOrientationLandscapeLeft -> CLDeviceOrientationLandscapeRight
            UIInterfaceOrientationLandscapeRight -> CLDeviceOrientationLandscapeLeft
            UIInterfaceOrientationPortraitUpsideDown -> CLDeviceOrientationPortraitUpsideDown
            else -> CLDeviceOrientationPortrait
        }
    }
}

/** Metres per second. Below it the direction of the movement is noise. */
private const val MIN_COURSE_SPEED = 1.0
