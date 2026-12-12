package com.example.telemetry

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.model.GeoPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

class GpsTelemetryTracker(private val context: Context) {

    private val locationManager: LocationManager? =
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val _speedKmh = MutableStateFlow<Int?>(null)
    val speedKmh: StateFlow<Int?> = _speedKmh.asStateFlow()

    private val _traveledMeters = MutableStateFlow(0)
    val traveledMeters: StateFlow<Int> = _traveledMeters.asStateFlow()

    private val _currentLocation = MutableStateFlow<GeoPoint?>(null)
    val currentLocation: StateFlow<GeoPoint?> = _currentLocation.asStateFlow()

    private val _bearingDegrees = MutableStateFlow<Float?>(null)
    val bearingDegrees: StateFlow<Float?> = _bearingDegrees.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private var lastLocation: Location? = null
    private var totalDistanceMeters: Float = 0f

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun seedLastKnownLocation(): GeoPoint? {
        if (!hasLocationPermission()) return null
        val lm = locationManager ?: return null
        val best = runCatching {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .maxByOrNull { it.time }
        }.getOrNull()
        if (best != null) {
            val pt = GeoPoint(best.latitude, best.longitude)
            _currentLocation.value = pt
            return pt
        }
        return _currentLocation.value
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val prev = lastLocation
            if (prev != null && location.accuracy <= 45f) {
                val delta = prev.distanceTo(location)
                if (delta in 1.5f..180f) {
                    totalDistanceMeters += delta
                    _traveledMeters.value = totalDistanceMeters.roundToInt()
                }
            }
            lastLocation = location
            _currentLocation.value = GeoPoint(location.latitude, location.longitude)
            if (location.hasBearing() && location.bearing != 0f) {
                _bearingDegrees.value = location.bearing
            }
            if (location.hasSpeed()) {
                val kmh = (location.speed * 3.6f).roundToInt().coerceAtLeast(0)
                _speedKmh.value = kmh
            }
        }

        @Deprecated("Deprecated in API 29")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (!hasLocationPermission()) return
        seedLastKnownLocation()
        if (_isRunning.value) return
        val lm = locationManager ?: return
        runCatching {
            var requested = false
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1000L,
                    1.5f,
                    locationListener,
                    Looper.getMainLooper()
                )
                requested = true
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    2500L,
                    5f,
                    locationListener,
                    Looper.getMainLooper()
                )
                requested = true
            }
            if (requested) _isRunning.value = true
        }
    }

    fun stop() {
        if (!_isRunning.value) return
        runCatching { locationManager?.removeUpdates(locationListener) }
        _isRunning.value = false
        _speedKmh.value = null
    }

    fun resetOdometer() {
        totalDistanceMeters = 0f
        lastLocation = null
        _traveledMeters.value = 0
    }
}
