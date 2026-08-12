package nz.co.checkpointwatch.util

import android.content.Context
import android.util.Log
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Thin wrapper around Firebase Analytics + Crashlytics so the rest of the app
 * fires events without touching Firebase APIs directly.
 *
 * Fire-and-forget: none of these methods throw, and a local failure (e.g. no
 * Firebase config) is swallowed so it can never break the app.
 */
object Analytics {

    private const val TAG = "Analytics"

    // ── Lazily initialised; set once from the Application class ────────────
    @Volatile
    private var analytics: FirebaseAnalytics? = null

    /** Call once from Application.onCreate. Safe to call multiple times. */
    fun init(context: Context) {
        try {
            if (analytics == null) {
                analytics = FirebaseAnalytics.getInstance(context.applicationContext)
                // Crashlytics is enabled automatically once the SDK is on the classpath.
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Analytics init failed (non-fatal): ${t.message}")
        }
    }

    /** Record a custom event with optional params. */
    fun log(event: String, params: Map<String, Any?> = emptyMap()) {
        val a = analytics ?: return
        try {
            val bundle = android.os.Bundle()
            params.forEach { (k, v) ->
                when (v) {
                    is String -> bundle.putString(k, v)
                    is Int -> bundle.putInt(k, v)
                    is Long -> bundle.putLong(k, v)
                    is Double -> bundle.putDouble(k, v)
                    is Boolean -> bundle.putBoolean(k, v)
                    null -> bundle.putString(k, "null")
                }
            }
            a.logEvent(event, bundle)
        } catch (t: Throwable) {
            Log.w(TAG, "logEvent failed (non-fatal): ${t.message}")
        }
    }

    /** Convenience: log lifecycle/launch events. */
    fun appOpen() = log(FirebaseAnalytics.Event.APP_OPEN)

    fun checkpointReported(type: String) =
        log("checkpoint_reported", mapOf("checkpoint_type" to type))

    fun geofenceAlertTriggered(type: String) =
        log("geofence_alert_triggered", mapOf("checkpoint_type" to type))

    /** Route a non-fatal error to Crashlytics. */
    fun recordError(t: Throwable) {
        try {
            FirebaseCrashlytics.getInstance().recordException(t)
        } catch (ignored: Throwable) {
            // swallow
        }
    }
}