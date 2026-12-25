package com.example.data

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.widget.Toast
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPointData(
    val latitude: Double,
    val longitude: Double,
)

object LocationHelper {

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(context: Context): GeoPointData? {
        return try {
            val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
            val cts = CancellationTokenSource()
            val location = client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).await()
                ?: client.lastLocation.await()
            location?.let { GeoPointData(it.latitude, it.longitude) }
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    fun observeLocationUpdates(context: Context): Flow<GeoPointData> = callbackFlow {
        val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 4000L)
            .setMinUpdateDistanceMeters(10f)
            .setMinUpdateIntervalMillis(2500L)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                trySend(GeoPointData(loc.latitude, loc.longitude))
            }
        }

        try {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (e: Exception) {
            close(e)
            return@callbackFlow
        }

        awaitClose {
            client.removeLocationUpdates(callback)
        }
    }

    fun distanceMeters(
        lat1: Double,
        lng1: Double,
        lat2: Double,
        lng2: Double
    ): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        val c = 2 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return r * c
    }

    fun formatDistanceAndEta(meters: Double): Pair<String, String> {
        val distanceText = if (meters < 1000) {
            "${meters.toInt()} m"
        } else {
            String.format("%.1f km", meters / 1000.0)
        }
        // Estimate city motorbike delivery speed ~22 km/h (366 m/min) + 2 min prep buffer
        val etaMin = ((meters / 366.0) + 2.0).toInt().coerceIn(2, 60)
        return distanceText to "$etaMin min ETA"
    }

    fun launchWhatsApp(context: Context, phoneRaw: String, message: String) {
        val sanitized = phoneRaw.replace(Regex("[^0-9]"), "")
        if (sanitized.length < 7) {
            Toast.makeText(context, "Valid WhatsApp number not available.", Toast.LENGTH_SHORT).show()
            return
        }
        val encoded = URLEncoder.encode(message, StandardCharsets.UTF_8.name())
        val uri = Uri.parse("https://wa.me/$sanitized?text=$encoded")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No app available to open WhatsApp link.", Toast.LENGTH_SHORT).show()
        }
    }

    fun launchDialer(context: Context, phoneRaw: String) {
        val cleaned = phoneRaw.trim()
        if (cleaned.isEmpty()) return
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleaned")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Phone dialer not available.", Toast.LENGTH_SHORT).show()
        }
    }

    fun launchExternalMaps(context: Context, lat: Double, lng: Double, label: String) {
        val encodedLabel = URLEncoder.encode(label, StandardCharsets.UTF_8.name())
        val geoUri = Uri.parse("geo:$lat,$lng?q=$lat,$lng($encodedLabel)")
        val intent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            val webUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=$lat,$lng")
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, webUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, "Maps app not available.", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
