package nz.co.checkpointwatch

import android.app.Application
import com.mapbox.common.MapboxOptions
import nz.co.checkpointwatch.util.Analytics

class CheckpointWatchApp : Application() {
    override fun onCreate() {
        super.onCreate()

        // ── Mapbox Maps SDK ──────────────────────────────────────────
        // Public token (pk.…) — safe to embed in the app; read from
        // BuildConfig, which is populated from local.properties (gitignored)
        // or the MAPBOX_ACCESS_TOKEN env var at build time.
        MapboxOptions.accessToken = BuildConfig.MAPBOX_ACCESS_TOKEN
        // Privacy: this is a police-checkpoint alert app — don't send
        // telemetry/usage data to Mapbox.

        // ── Firebase Analytics + Crashlytics ────────────────────────
        // Wires up launch analytics (app_open, checkpoint_reported,
        // geofence_alert_triggered) + crash reporting.
        Analytics.init(this)

        // ── AdMob removed for the no-ads build ──────────────────────
    }
}
