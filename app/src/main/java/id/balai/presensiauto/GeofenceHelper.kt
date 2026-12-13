package id.balai.presensiauto

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

object GeofenceHelper {
    private const val GEOFENCE_ID = "balai_bahasa_jatim"

    fun hasBackgroundLocation(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!fine) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun geofencePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, GeofenceReceiver::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // GeofencingEvent extras are populated by Play Services, so Android 12+ requires MUTABLE.
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, 2001, intent, flags)
    }

    @SuppressLint("MissingPermission")
    fun syncGeofence(context: Context, onResult: ((Boolean, String) -> Unit)? = null) {
        val prefs = Prefs(context)
        val client = LocationServices.getGeofencingClient(context)
        val pi = geofencePendingIntent(context)

        if (!prefs.automationEnabled) {
            client.removeGeofences(pi)
            onResult?.invoke(true, "Geofence dimatikan.")
            return
        }

        if (!hasBackgroundLocation(context)) {
            onResult?.invoke(false, "Izin lokasi sepanjang waktu belum aktif.")
            return
        }

        val geofence = Geofence.Builder()
            .setRequestId(GEOFENCE_ID)
            .setCircularRegion(prefs.officeLat, prefs.officeLng, prefs.radiusMeters)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_DWELL)
            .setLoiteringDelay(5_000)
            .build()

        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofence(geofence)
            .build()

        client.removeGeofences(pi).addOnCompleteListener {
            client.addGeofences(request, pi)
                .addOnSuccessListener {
                    onResult?.invoke(true, "Geofence aktif (${prefs.radiusMeters.toInt()} m).")
                }
                .addOnFailureListener { err ->
                    onResult?.invoke(false, "Gagal daftar geofence: ${err.localizedMessage ?: "unknown"}")
                }
        }
    }
}
