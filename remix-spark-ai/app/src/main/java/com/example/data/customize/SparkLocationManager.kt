package com.example.data.customize

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class LocationShareState(
    val isShareEnabled: Boolean = false,
    val hasPermission: Boolean = false,
    val permissionDeniedNeedsSettings: Boolean = false,
    val resolvedCityLabel: String? = null
) {
    val isActiveForHub: Boolean
        get() = isShareEnabled && hasPermission
}

/**
 * Manages Spark AI's approximate Location setting:
 * - Default OFF (`false`).
 * - Requests `ACCESS_COARSE_LOCATION` only (approximate city-level area).
 * - Never stores, caches, or transmits raw GPS latitude/longitude coordinates.
 * - Attaches city-level area ONLY to location-relevant queries (`nearby`, `weather`, `local`, etc.).
 */
object SparkLocationManager {

    private const val TAG = "SparkLocationManager"
    private const val PREFS_NAME = "spark_customize_location_v1"
    private const val KEY_SHARE_ENABLED = "share_location_enabled"
    private const val KEY_DENIED_NEEDS_SETTINGS = "location_denied_needs_settings"

    private val _state = MutableStateFlow(LocationShareState())
    val state: StateFlow<LocationShareState> = _state.asStateFlow()

    @Volatile
    private var cachedCityLabel: String? = null
    @Volatile
    private var cachedCityTimestampMs: Long = 0L
    private const val CITY_MEMORY_TTL_MS = 10L * 60L * 1000L // In-memory only for 10 min

    fun hasCoarseOrFinePermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
    }

    fun refreshState(context: Context): LocationShareState {
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prefEnabled = prefs.getBoolean(KEY_SHARE_ENABLED, false)
        val hasPerm = hasCoarseOrFinePermission(appCtx)
        val effectiveEnabled = prefEnabled && hasPerm
        if (prefEnabled && !hasPerm) {
            prefs.edit().putBoolean(KEY_SHARE_ENABLED, false).apply()
        }
        val deniedSettings = prefs.getBoolean(KEY_DENIED_NEEDS_SETTINGS, false) && !hasPerm
        val next = LocationShareState(
            isShareEnabled = effectiveEnabled,
            hasPermission = hasPerm,
            permissionDeniedNeedsSettings = deniedSettings,
            resolvedCityLabel = if (effectiveEnabled) cachedCityLabel else null
        )
        _state.value = next
        return next
    }

    fun setShareEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext ?: context
        val hasPerm = hasCoarseOrFinePermission(appCtx)
        val actualEnabled = enabled && hasPerm
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHARE_ENABLED, actualEnabled)
            .apply {
                if (actualEnabled) {
                    putBoolean(KEY_DENIED_NEEDS_SETTINGS, false)
                }
            }
            .apply()
        if (!actualEnabled) {
            cachedCityLabel = null
            cachedCityTimestampMs = 0L
        }
        refreshState(appCtx)
    }

    fun markPermissionDenied(context: Context, needsSettingsHint: Boolean) {
        val appCtx = context.applicationContext ?: context
        cachedCityLabel = null
        cachedCityTimestampMs = 0L
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHARE_ENABLED, false)
            .putBoolean(KEY_DENIED_NEEDS_SETTINGS, needsSettingsHint)
            .apply()
        refreshState(appCtx)
    }

    /**
     * Resolves ONLY city-level area (e.g., "Bengaluru, Karnataka") in memory.
     * Raw coordinates are never stored to disk, Firestore, or logs.
     */
    @SuppressLint("MissingPermission")
    suspend fun resolveApproximateCity(context: Context): String? = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        val current = refreshState(appCtx)
        if (!current.isActiveForHub) return@withContext null

        val now = System.currentTimeMillis()
        val existingCached = cachedCityLabel
        if (!existingCached.isNullOrBlank() && (now - cachedCityTimestampMs) < CITY_MEMORY_TTL_MS) {
            return@withContext existingCached
        }

        val loc = getBestLastKnownCoarseLocation(appCtx) ?: return@withContext null
        val cityLabel = reverseGeocodeCityOnly(appCtx, loc.latitude, loc.longitude)
        if (!cityLabel.isNullOrBlank()) {
            cachedCityLabel = cityLabel
            cachedCityTimestampMs = now
            _state.value = _state.value.copy(resolvedCityLabel = cityLabel)
        }
        cityLabel
    }

    /**
     * Returns true ONLY when the user prompt asks for local/weather/nearby info where city context helps.
     */
    fun isLocationRelevantQuery(rawQuery: String): Boolean {
        val lower = rawQuery.trim().lowercase(Locale.US)
        if (lower.isBlank()) return false
        val locationKeywords = listOf(
            "nearby",
            "near me",
            "around me",
            "around here",
            "close to me",
            "closest ",
            "nearest ",
            "weather",
            "forecast",
            "temperature",
            "rain ",
            "raining",
            "humidity",
            "aqi",
            "air quality",
            "sunrise",
            "sunset",
            "local ",
            "locally",
            "in my city",
            "my city",
            "my area",
            "current location",
            "traffic",
            "restaurants",
            "cafes",
            "coffee shops",
            "hospitals",
            "pharmacies",
            "atm ",
            "petrol pump",
            "gas station",
            "metro station",
            "mausam",
            "aaj ka mausam",
            "paas mein",
            "mere paas",
            "aas paas",
            "yahan ka"
        )
        return locationKeywords.any { lower.contains(it) }
    }

    /**
     * Returns a city-only prompt context block ONLY when:
     * 1. "Share my location" switch is ON
     * 2. Coarse/Fine location runtime permission is granted
     * 3. The user query is location-relevant
     */
    suspend fun buildLocationContextForPromptIfRelevant(
        context: Context,
        userQuery: String
    ): String? {
        if (!isLocationRelevantQuery(userQuery)) return null
        val city = resolveApproximateCity(context) ?: return null
        return "[USER_APPROXIMATE_LOCATION: $city (city-level only; do not ask for or claim exact street address)]"
    }

    @SuppressLint("MissingPermission")
    private fun getBestLastKnownCoarseLocation(context: Context): Location? {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = listOfNotNull(
                LocationManager.NETWORK_PROVIDER.takeIf { lm.isProviderEnabled(it) },
                LocationManager.PASSIVE_PROVIDER.takeIf { lm.isProviderEnabled(it) },
                LocationManager.GPS_PROVIDER.takeIf { lm.isProviderEnabled(it) }
            )
            var best: Location? = null
            for (provider in providers) {
                val candidate = try {
                    lm.getLastKnownLocation(provider)
                } catch (_: SecurityException) {
                    null
                } catch (_: Exception) {
                    null
                }
                if (candidate != null && (best == null || candidate.time > best.time)) {
                    best = candidate
                }
            }
            best
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query LocationManager", e)
            null
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun reverseGeocodeCityOnly(
        context: Context,
        latitude: Double,
        longitude: Double
    ): String? {
        if (!Geocoder.isPresent()) return null
        return withTimeoutOrNull(2500L) {
            try {
                val geocoder = Geocoder(context, Locale.getDefault())
                val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(latitude, longitude, 1) { addresses ->
                            if (cont.isActive) cont.resume(addresses.firstOrNull())
                        }
                    }
                } else {
                    geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull()
                }
                if (address == null) return@withTimeoutOrNull null
                val city = address.locality?.takeIf { it.isNotBlank() }
                    ?: address.subAdminArea?.takeIf { it.isNotBlank() }
                    ?: address.adminArea?.takeIf { it.isNotBlank() }
                    ?: return@withTimeoutOrNull null
                val region = address.adminArea?.takeIf { it.isNotBlank() && !it.equals(city, ignoreCase = true) }
                    ?: address.countryName?.takeIf { it.isNotBlank() }
                if (region != null) "$city, $region" else city
            } catch (_: Exception) {
                null
            }
        }
    }
}
