package nz.co.checkpointwatch.permissions

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

/**
 * Centralises the app's runtime permission flow (foreground location,
 * background location, and notifications) so [MainActivity] stays thin.
 *
 * The flow is deliberately split into two launchers because Android 11+
 * silently ignores background location if it is requested together with
 * foreground location in the same dialog.
 */
class PermissionManager(private val activity: ComponentActivity) {

    /**
     * First dialog: foreground location (while using the app) + notifications.
     * On Android 11+ this is the only dialog that can be shown on first launch.
     */
    private val foregroundPermLauncher = activity.registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        // If foreground location was granted, request background ("all the time")
        val fineGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (fineGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            requestBackgroundLocation()
        }
    }

    /**
     * Second dialog (Android 10+ only): background location ("all the time").
     * Must be a separate launcher so it doesn't merge with the first dialog.
     */
    private val backgroundPermLauncher = activity.registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* user made their choice — nothing more to do */ }

    /** Requests whatever permissions are still needed, in the correct order. */
    fun requestPermissions() {
        val foregroundNeeded = mutableListOf<String>().apply {
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }

        if (foregroundNeeded.isNotEmpty()) {
            foregroundPermLauncher.launch(foregroundNeeded.toTypedArray())
        } else {
            // Already has foreground location — go straight to background request
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                requestBackgroundLocation()
            }
        }
    }

    /**
     * Requests "Allow all the time" background location on Android 10+.
     *
     * This must be called *after* foreground location is granted (Android 11+
     * silently ignores background location if requested together with foreground).
     *
     * On Android 11+ the system shows a dialog with three options:
     *   "Allow all the time" · "Allow while using the app" · "Deny"
     */
    private fun requestBackgroundLocation() {
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            backgroundPermLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }
}