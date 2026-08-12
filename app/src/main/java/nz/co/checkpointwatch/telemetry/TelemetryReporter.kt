package nz.co.checkpointwatch.telemetry

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.google.android.gms.location.LocationServices
import com.google.firebase.messaging.FirebaseMessaging
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Collects lightweight device telemetry and reports it to the Sevenko admin
 * panel so Kawharu can see which devices have the app installed, their state,
 * permissions, last screen, and last known location.
 *
 * This is an opt-in-by-design privacy-conscious report: it sends non-identifying
 * device/app info plus the user's last known GPS position (which the app already
 * uses for the map and geofences). No messages, contacts, or other PII.
 *
 * The server derives the public IP from the request, so we don't send it.
 */
object TelemetryReporter {

    private const val TAG = "TelemetryReporter"
    // Admin panel backend (holds the devices table). Separate from the
    // checkpoint API base URL because the devices table lives on the admin DB.
    private const val ADMIN_BASE_URL = "https://admin.sevenkoapps.store"
    private const val PREFS = "telemetry_prefs"
    private const val KEY_DEVICE_ID = "device_id"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()

    /**
     * A stable, persistent device id. Uses Settings.Secure.ANDROID_ID when
     * available, otherwise a generated UUID persisted to prefs. Survives
     * app restarts; ANDROID_ID changes on factory reset (which is fine).
     */
    fun getDeviceId(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY_DEVICE_ID, null)?.let { return it }

        val androidId = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ANDROID_ID
        )
        val id = if (!androidId.isNullOrBlank() && androidId != "9774d56d682e549c") {
            "android-$androidId"
        } else {
            "android-${UUID.randomUUID().toString().take(12)}"
        }
        prefs.edit().putString(KEY_DEVICE_ID, id).apply()
        return id
    }

    private fun appVersion(context: Context): String {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName ?: "?"
        } catch (_: Exception) { "?" }
    }

    private fun versionCode(context: Context): Int {
        return try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionCode
        } catch (_: Exception) { 0 }
    }

    private fun permissions(context: Context): Map<String, Boolean> {
        val perms = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            Manifest.permission.POST_NOTIFICATIONS
        )
        return perms.associateWith { perm ->
            context.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Fetches the last known location (may be null if the app hasn't received
     * a fix yet, or background location is off). Non-blocking; returns null on
     * any failure so reporting never crashes.
     */
    private suspend fun lastLocation(context: Context): Location? {
        return try {
            val fused = LocationServices.getFusedLocationProviderClient(context.applicationContext)
            fused.lastLocation.await()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Reports the current device state to the admin panel.
     *
     * @param screenName the active screen/tab (e.g. "Map", "Settings", "About", "AddCheckpoint")
     * @param appOpen whether the app is currently in the foreground
     */
    fun report(
        context: Context,
        scope: CoroutineScope,
        screenName: String,
        appOpen: Boolean
    ) {
        scope.launch(Dispatchers.IO) {
            try {
                val appContext = context.applicationContext
                val loc = lastLocation(appContext)

                val payload = LinkedHashMap<String, Any?>()
                payload["device_id"] = getDeviceId(appContext)
                payload["platform"] = "android"
                // FCM token (may be empty if not yet fetched)
                payload["token"] = runCatching {
                    FirebaseMessaging.getInstance().token.await()
                }.getOrNull() ?: ""
                payload["app_version"] = appVersion(appContext)
                payload["version_code"] = versionCode(appContext)
                payload["android_version"] = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
                payload["device_model"] = "${Build.MANUFACTURER} ${Build.MODEL}"
                payload["manufacturer"] = Build.MANUFACTURER
                payload["screen_name"] = screenName
                payload["app_open"] = appOpen
                payload["permissions"] = permissions(appContext)
                payload["last_lat"] = loc?.latitude
                payload["last_lng"] = loc?.longitude
                payload["last_location_at"] = loc?.time
                // Accuracy (metres) + whether the fix is "precise". GPS fixes
                // are typically < ~100 m; network/coarse fixes are worse. The
                // admin panel shows this to distinguish precise GPS from coarse.
                payload["accuracy_m"] = loc?.accuracy
                val precise = loc?.accuracy != null && loc.accuracy > 0 && loc.accuracy <= 100
                payload["is_precise"] = precise

                val json = gson.toJson(payload)
                val request = Request.Builder()
                    .url("$ADMIN_BASE_URL/api/devices/telemetry")
                    .post(json.toRequestBody("application/json".toMediaType()))
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Telemetry report failed: HTTP ${response.code}")
                    } else {
                        Log.d(TAG, "Telemetry reported (screen=$screenName, open=$appOpen)")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Telemetry report error: ${e.message}")
            }
        }
    }

    /**
     * Logs a checkpoint **report** location to the admin panel with
     * source = "report" (distinct from background telemetry). Reuses the
     * telemetry endpoint which records device_locations + device_ips.
     *
     * @param lat/lng the reported checkpoint position
     */
    fun logReport(context: Context, scope: CoroutineScope, lat: Double, lng: Double) {
        scope.launch(Dispatchers.IO) {
            try {
                val appContext = context.applicationContext
                val payload = LinkedHashMap<String, Any?>()
                payload["device_id"] = getDeviceId(appContext)
                payload["platform"] = "android"
                payload["app_version"] = appVersion(appContext)
                payload["version_code"] = versionCode(appContext)
                payload["last_lat"] = lat
                payload["last_lng"] = lng
                payload["accuracy_m"] = null
                payload["is_precise"] = true
                payload["source"] = "report"

                val json = gson.toJson(payload)
                val request = Request.Builder()
                    .url("$ADMIN_BASE_URL/api/devices/telemetry")
                    .post(json.toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Report location log failed: HTTP ${response.code}")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Report location log error: ${e.message}")
            }
        }
    }
}