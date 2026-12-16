package com.dauvalter.mapflare.location

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.UserLocation

/** Needs no Google Play services. Use it on the main thread. */
internal class LocationTracker(private val context: Context, private val displayRotation: () -> Int) {
    private val locations = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val mutableLocation = mutableStateOf<UserLocation?>(null)

    private var providers = emptyList<String>()
    private var fix: Location? = null
    private var compassHeading: Double? = null
    private var declination = 0f

    val location: State<UserLocation?> get() = mutableLocation

    /** Does nothing without permission or when nothing has changed since the last call. */
    @SuppressLint("MissingPermission")
    fun start() {
        val wanted = providers()
        if (wanted == providers) return
        stop()
        providers = wanted
        if (wanted.isEmpty()) return
        wanted.mapNotNull { locations.getLastKnownLocation(it) }.maxByOrNull { it.elapsedRealtimeNanos }
            ?.takeIf { it.ageMillis < MAX_OLD_FIX_MILLIS }?.let(::onFix)
        wanted.forEach(::requestUpdates)
        sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let {
            sensors.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestUpdates(provider: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Otherwise the fused provider saves power and leaves GPS off.
            val request =
                LocationRequest.Builder(INTERVAL_MILLIS).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
            locations.requestLocationUpdates(provider, request, context.mainExecutor, locationListener)
        } else {
            locations.requestLocationUpdates(provider, INTERVAL_MILLIS, 0f, locationListener, Looper.getMainLooper())
        }
    }

    fun stop() {
        if (providers.isEmpty()) return
        providers = emptyList()
        locations.removeUpdates(locationListener)
        sensors.unregisterListener(sensorListener)
        compassHeading = null
    }

    private fun providers(): List<String> {
        val fine = isGranted(ACCESS_FINE_LOCATION)
        if (!fine && !isGranted(ACCESS_COARSE_LOCATION)) return emptyList()
        val all = locations.allProviders
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && LocationManager.FUSED_PROVIDER in all) {
            return listOf(LocationManager.FUSED_PROVIDER)
        }
        return listOfNotNull(
            LocationManager.GPS_PROVIDER.takeIf { fine },
            LocationManager.NETWORK_PROVIDER,
        ).filter { it in all }
    }

    private fun isGranted(permission: String) = context.checkSelfPermission(permission) == PERMISSION_GRANTED

    private fun onFix(new: Location) {
        if (!isBetter(new, fix)) return
        fix = new
        declination = GeomagneticField(
            new.latitude.toFloat(),
            new.longitude.toFloat(),
            new.altitude.toFloat(),
            System.currentTimeMillis(),
        ).declination
        publish()
    }

    private fun publish() {
        val fix = fix ?: return
        // Without a compass the direction of the movement is the best guess.
        val course = fix.bearing.toDouble().takeIf { fix.hasBearing() && fix.speed > MIN_COURSE_SPEED }
        mutableLocation.value = UserLocation(
            position = LatLng(fix.latitude, fix.longitude),
            accuracy = fix.accuracy.toDouble().takeIf { fix.hasAccuracy() },
            heading = compassHeading ?: course,
        )
    }

    private fun onRotation(values: FloatArray) {
        val device = FloatArray(9)
        SensorManager.getRotationMatrixFromVector(device, values)
        val (x, y) = when (displayRotation()) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        val screen = FloatArray(9)
        SensorManager.remapCoordinateSystem(device, x, y, screen)
        val magnetic = Math.toDegrees(SensorManager.getOrientation(screen, FloatArray(3))[0].toDouble())
        val heading = steadyHeading(compassHeading, magnetic + declination)
        if (heading == compassHeading) return
        compassHeading = heading
        publish()
    }

    // An object rather than a lambda: before Android 11 the other methods have no default.
    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) = onFix(location)

        override fun onProviderEnabled(provider: String) = Unit

        override fun onProviderDisabled(provider: String) = Unit

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) = onRotation(event.values)

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }
}

private val Location.ageMillis get() = (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000

/** GPS and the network take turns. A rough fix must not replace an exact one that is still fresh. */
private fun isBetter(new: Location, old: Location?): Boolean = old == null ||
    new.provider == old.provider ||
    new.accuracy <= old.accuracy ||
    new.elapsedRealtimeNanos - old.elapsedRealtimeNanos > FRESH_NANOS

private const val INTERVAL_MILLIS = 1000L
private const val MAX_OLD_FIX_MILLIS = 5 * 60 * 1000L
private const val FRESH_NANOS = 10_000_000_000L

/** Metres per second. Below it the direction of the movement is noise. */
private const val MIN_COURSE_SPEED = 1f
