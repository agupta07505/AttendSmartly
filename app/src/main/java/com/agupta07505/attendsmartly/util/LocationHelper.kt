/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

object LocationHelper {

    private const val LOCATION_REQUEST_TIMEOUT_MS = 10_000L
    private const val ADAPTIVE_CAMPUS_GPS_ESCALATION_BUFFER_METERS = 250f

    fun hasFineLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasCoarseLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasLocationPermission(context: Context): Boolean {
        return hasFineLocationPermission(context) || hasCoarseLocationPermission(context)
    }

    fun hasBackgroundLocationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            hasLocationPermission(context)
        }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
                pm.isIgnoringBatteryOptimizations(context.packageName)
            } else {
                true
            }
        } catch (_: Throwable) {
            true
        }
    }

    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Float {
        val earthRadius = 6371000.0 // meters
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLng / 2) * Math.sin(dLng / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        return (earthRadius * c).toFloat()
    }

    fun isWithinRange(
        userLat: Double,
        userLng: Double,
        targetLat: Double,
        targetLng: Double,
        radiusMeters: Int
    ): Boolean {
        return distanceMeters(userLat, userLng, targetLat, targetLng) <= radiusMeters
    }

    fun formatCoordinates(lat: Double, lng: Double): String {
        val latDir = if (lat >= 0) "N" else "S"
        val lngDir = if (lng >= 0) "E" else "W"
        return String.format(Locale.US, "%.5f° %s, %.5f° %s", Math.abs(lat), latDir, Math.abs(lng), lngDir)
    }

    fun isGooglePlayServicesAvailable(context: Context): Boolean {
        return try {
            val availability = com.google.android.gms.common.GoogleApiAvailability.getInstance()
            val resultCode = availability.isGooglePlayServicesAvailable(context)
            resultCode == com.google.android.gms.common.ConnectionResult.SUCCESS
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Used by interactive UI pickers to obtain an accurate fresh location fix.
     */
    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(context: Context): Location? {
        if (!hasLocationPermission(context)) return null
        val priority = if (hasFineLocationPermission(context)) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }
        return fetchSingleLocation(context, priority)
            ?: getLastKnownLocationFromAnyProvider(context, maxAgeMillis = 5 * 60_000L)
    }

    /**
     * Battery-aware location fetch for auto-attendance checks:
     * 1. Reuses a fresh cached fix (<= 45s old) with adequate accuracy to avoid radio wakeups.
     * 2. In ADAPTIVE mode, checks low-power Wi-Fi/cell first; only wakes high-power GPS when near target.
     * 3. In POWER_SAVER mode, never requests high-power GPS.
     */
    @SuppressLint("MissingPermission")
    suspend fun getLocationForAutoAttendance(
        context: Context,
        batteryMode: String = "ADAPTIVE",
        targetLat: Double? = null,
        targetLng: Double? = null,
        targetRadiusMeters: Int = 50
    ): Location? {
        if (!hasLocationPermission(context)) return null

        val maxAcceptableAccuracy = maxOf(targetRadiusMeters.toFloat(), 25f)
        val freshCacheMaxAge = if (batteryMode == "HIGH_ACCURACY") 15_000L else 45_000L
        val cached = getLastKnownLocationFromAnyProvider(
            context = context,
            maxAgeMillis = freshCacheMaxAge,
            maxAccuracyMeters = maxAcceptableAccuracy
        )
        if (cached != null) return cached

        if (batteryMode == "HIGH_ACCURACY" && hasFineLocationPermission(context)) {
            return fetchSingleLocation(context, Priority.PRIORITY_HIGH_ACCURACY)
                ?: getLastKnownLocationFromAnyProvider(context, maxAgeMillis = 2 * 60_000L)
        }

        // Low-power balanced check (Wi-Fi / cell towers)
        val balancedLoc = fetchSingleLocation(context, Priority.PRIORITY_BALANCED_POWER_ACCURACY)
        if (batteryMode == "POWER_SAVER" || !hasFineLocationPermission(context)) {
            return balancedLoc ?: getLastKnownLocationFromAnyProvider(context, maxAgeMillis = 3 * 60_000L)
        }

        // In ADAPTIVE mode: if balanced location is clearly far from campus or already definitively inside,
        // skip high-power GPS completely to save battery.
        if (balancedLoc != null && targetLat != null && targetLng != null) {
            val distance = distanceMeters(balancedLoc.latitude, balancedLoc.longitude, targetLat, targetLng)
            val definitelyInside = distance <= targetRadiusMeters && balancedLoc.accuracy <= targetRadiusMeters.toFloat()
            val clearlyFarOutside = distance > (targetRadiusMeters + balancedLoc.accuracy + ADAPTIVE_CAMPUS_GPS_ESCALATION_BUFFER_METERS)
            if (definitelyInside || clearlyFarOutside) {
                return balancedLoc
            }
        }

        // Escalate to GPS only when student is near the classroom radius or balanced fix was unavailable/ambiguous
        return fetchSingleLocation(context, Priority.PRIORITY_HIGH_ACCURACY)
            ?: balancedLoc
            ?: getLastKnownLocationFromAnyProvider(context, maxAgeMillis = 2 * 60_000L)
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchSingleLocation(context: Context, priority: Int): Location? {
        if (!isGooglePlayServicesAvailable(context)) {
            return getLocationFromManager(context)
        }
        val cts = CancellationTokenSource()
        return try {
            withTimeoutOrNull(LOCATION_REQUEST_TIMEOUT_MS) {
                suspendCancellableCoroutine { continuation ->
                    try {
                        val fusedClient = LocationServices.getFusedLocationProviderClient(context)
                        continuation.invokeOnCancellation {
                            try { cts.cancel() } catch (_: Throwable) {}
                        }
                        fusedClient.getCurrentLocation(priority, cts.token)
                            .addOnSuccessListener { location ->
                                if (continuation.isActive) continuation.resume(location)
                            }
                            .addOnFailureListener {
                                if (continuation.isActive) continuation.resume(null)
                            }
                    } catch (_: Throwable) {
                        if (continuation.isActive) continuation.resume(null)
                    }
                }
            }
        } catch (_: Throwable) {
            null
        } finally {
            try { cts.cancel() } catch (_: Throwable) {}
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun getLastKnownLocationFromAnyProvider(
        context: Context,
        maxAgeMillis: Long,
        maxAccuracyMeters: Float? = null
    ): Location? {
        val now = System.currentTimeMillis()
        var best: Location? = null

        if (isGooglePlayServicesAvailable(context)) {
            val fusedLast = withTimeoutOrNull(2_000L) {
                suspendCancellableCoroutine<Location?> { cont ->
                    try {
                        LocationServices.getFusedLocationProviderClient(context).lastLocation
                            .addOnSuccessListener { loc -> if (cont.isActive) cont.resume(loc) }
                            .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                    } catch (_: Throwable) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
            if (isLocationAcceptable(fusedLast, now, maxAgeMillis, maxAccuracyMeters)) {
                best = fusedLast
            }
        }

        val lmLoc = getLocationFromManager(context)
        if (isLocationAcceptable(lmLoc, now, maxAgeMillis, maxAccuracyMeters)) {
            if (best == null || (lmLoc != null && lmLoc.accuracy < best.accuracy)) {
                best = lmLoc
            }
        }
        return best
    }

    private fun isLocationAcceptable(
        location: Location?,
        nowMillis: Long,
        maxAgeMillis: Long,
        maxAccuracyMeters: Float?
    ): Boolean {
        if (location == null) return false
        val age = nowMillis - location.time
        if (age < 0 || age > maxAgeMillis) return false
        if (maxAccuracyMeters != null && location.accuracy > maxAccuracyMeters) return false
        return true
    }

    @SuppressLint("MissingPermission")
    private fun getLocationFromManager(context: Context): Location? {
        if (!hasLocationPermission(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = try { lm.getProviders(true) } catch (_: Exception) { emptyList() }
        var bestLocation: Location? = null
        for (provider in providers) {
            try {
                val l = lm.getLastKnownLocation(provider) ?: continue
                if (bestLocation == null || l.accuracy < bestLocation.accuracy) {
                    bestLocation = l
                }
            } catch (_: Exception) {}
        }
        return bestLocation
    }
}
