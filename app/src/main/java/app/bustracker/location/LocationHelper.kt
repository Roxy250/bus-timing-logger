package app.bustracker.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

enum class GpsStatus { GETTING, AVAILABLE, UNAVAILABLE }

/** [speed] is in metres per second when the device reports it. */
data class GpsFix(val lat: Double, val lon: Double, val accuracy: Float?, val time: Long, val speed: Float? = null)

fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
    val r = FloatArray(1)
    Location.distanceBetween(lat1, lon1, lat2, lon2, r)
    return r[0]
}

/**
 * One-shot location requests only (no continuous tracking, no background location).
 * Returns null instead of throwing, so callers can always save the record without GPS.
 */
class LocationHelper(context: Context) {
    private val app = context.applicationContext
    private val client = LocationServices.getFusedLocationProviderClient(app)
    private val _status = MutableStateFlow(GpsStatus.GETTING)
    val status: StateFlow<GpsStatus> = _status.asStateFlow()

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    suspend fun currentFix(timeoutMs: Long = 15_000): GpsFix? {
        if (!hasPermission()) {
            _status.value = GpsStatus.UNAVAILABLE
            return null
        }
        _status.value = GpsStatus.GETTING
        val loc = withTimeoutOrNull(timeoutMs) { fresh() } ?: recentLast()
        val fix = loc?.let {
            GpsFix(it.latitude, it.longitude, if (it.hasAccuracy()) it.accuracy else null, it.time)
        }
        _status.value = if (fix != null) GpsStatus.AVAILABLE else GpsStatus.UNAVAILABLE
        return fix
    }

    @SuppressLint("MissingPermission")
    private suspend fun fresh(): Location? = suspendCancellableCoroutine { cont ->
        val cts = CancellationTokenSource()
        cont.invokeOnCancellation { cts.cancel() }
        try {
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        } catch (e: SecurityException) {
            if (cont.isActive) cont.resume(null)
        }
    }

    /** Fallback: last known location, accepted only if less than two minutes old. */
    @SuppressLint("MissingPermission")
    private suspend fun recentLast(): Location? = suspendCancellableCoroutine { cont ->
        try {
            client.lastLocation
                .addOnSuccessListener { loc ->
                    val ok = loc != null && System.currentTimeMillis() - loc.time < 120_000
                    if (cont.isActive) cont.resume(if (ok) loc else null)
                }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        } catch (e: SecurityException) {
            if (cont.isActive) cont.resume(null)
        }
    }

    /**
     * Continuous updates, used ONLY while a journey is open and automatic stop detection is switched on.
     * Collecting starts the GPS request; cancelling the collector stops it.
     */
    @SuppressLint("MissingPermission")
    fun updates(intervalMs: Long = 3_000L): Flow<GpsFix> = callbackFlow {
        if (!hasPermission()) {
            close()
            return@callbackFlow
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs / 2)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val l = result.lastLocation ?: return
                _status.value = GpsStatus.AVAILABLE
                trySend(
                    GpsFix(
                        l.latitude, l.longitude,
                        if (l.hasAccuracy()) l.accuracy else null,
                        l.time,
                        if (l.hasSpeed()) l.speed else null
                    )
                )
            }
        }
        try {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            close()
        }
        awaitClose { client.removeLocationUpdates(callback) }
    }
}
