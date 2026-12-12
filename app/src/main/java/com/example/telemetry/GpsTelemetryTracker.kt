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

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private var lastLocation: Location? = null
    private var totalDistanceMeters: Float = 0f

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val prev = lastLocation
            if (prev != null && location.accuracy <= 35f) {
                val delta = prev.distanceTo(location)
                if (delta in 1.5f..150f) {
                    totalDistanceMeters += delta
                    _traveledMeters.value = totalDistanceMeters.roundToInt()
                }
            }
            lastLocation = location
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
        if (_isRunning.value || !hasLocationPermission()) return
        val lm = locationManager ?: return
        runCatching {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1000L,
                    2f,
                    locationListener,
                    Looper.getMainLooper()
                )
            } else if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    2000L,
                    5f,
                    locationListener,
                    Looper.getMainLooper()
                )
            }
            _isRunning.value = true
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
