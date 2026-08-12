package nz.co.checkpointwatch.ads

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * No-op ad banner for the no-ads build variant.
 * Renders nothing — AdMob has been removed.
 */
@Composable
fun AdMobBanner(modifier: Modifier = Modifier) {
    // No-op: ads disabled in this build
}

/**
 * No-op interstitial manager for the no-ads build variant.
 */
object InterstitialManager {
    fun load(activity: android.app.Activity) {
        // No-op: ads disabled in this build
    }

    fun show(activity: android.app.Activity, onShown: () -> Unit = {}) {
        // No-op: ads disabled in this build; invoke callback so callers don't branch
        onShown()
    }
}
