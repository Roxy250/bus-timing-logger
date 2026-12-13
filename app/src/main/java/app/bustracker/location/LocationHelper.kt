package app.bustracker.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

enum class GpsStatus { GETTING, AVAILABLE, UNAVAILABLE }

data class GpsFix(val lat: Double, val lon: Double, val accuracy: Float?, val time: Long)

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
}
