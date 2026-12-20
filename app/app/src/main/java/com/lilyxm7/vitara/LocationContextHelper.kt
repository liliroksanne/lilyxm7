package com.lilyxm7.vitara

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Obtiene la ubicación actual (GPS/Red) y la zona/colonia mediante Geocoder
 * para darle contexto geográfico no intrusivo a Alice (Gemini).
 */
object LocationContextHelper {
    @Volatile
    var currentLocationSummary: String = "sin permiso o sin señal GPS"
        private set

    @Volatile
    var lastLat: Double? = null
        private set

    @Volatile
    var lastLon: Double? = null
        private set

    @Volatile
    private var lastFetchMs: Long = 0L

    fun hasPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun refreshAsync(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastFetchMs < 90_000L) return
        if (!hasPermission(context)) {
            currentLocationSummary = "sin permiso de ubicación"
            return
        }
        lastFetchMs = now
        val appCtx = context.applicationContext
        thread(name = "LilyLocation") {
            runCatching {
                val lm = appCtx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                val providers = listOf(
                    LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER,
                    LocationManager.PASSIVE_PROVIDER
                )
                var best: Location? = null
                for (p in providers) {
                    val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
                    if (best == null || loc.time > best.time) best = loc
                }
                if (best != null) {
                    lastLat = best.latitude
                    lastLon = best.longitude
                    val coord = String.format(Locale.US, "%.4f, %.4f", best.latitude, best.longitude)
                    var zone = ""
                    runCatching {
                        @Suppress("DEPRECATION")
                        val list = Geocoder(appCtx, Locale("es", "MX")).getFromLocation(best.latitude, best.longitude, 1)
                        val addr = list?.firstOrNull()
                        if (addr != null) {
                            val parts = listOfNotNull(
                                addr.thoroughfare,
                                addr.subLocality,
                                addr.locality ?: addr.subAdminArea,
                                addr.adminArea
                            ).distinct()
                            zone = parts.take(3).joinToString(", ")
                        }
                    }
                    currentLocationSummary = if (zone.isNotBlank()) "$zone ($coord)" else coord
                } else {
                    currentLocationSummary = "esperando fix GPS"
                }
            }
        }
    }
}
