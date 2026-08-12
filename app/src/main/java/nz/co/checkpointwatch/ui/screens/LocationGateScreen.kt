package nz.co.checkpointwatch.ui.screens

import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nz.co.checkpointwatch.ui.theme.DarkSurface
import nz.co.checkpointwatch.ui.theme.TextPrimary
import nz.co.checkpointwatch.ui.theme.TextSecondary

/**
 * Returns true when GPS or network location is currently enabled on the device.
 * Used by the launch-time gate to decide whether the app is usable.
 */
fun isLocationEnabled(context: Context): Boolean {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        ?: return false
    val gps = try {
        lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
    } catch (_: Exception) { false }
    val network = try {
        lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    } catch (_: Exception) { false }
    return gps || network
}

/**
 * Full-screen gate shown when location is OFF at launch.
 *
 * The app is centred around the user's position (map auto-centres, geofence
 * alerts fire against the current location), so without location it's
 * effectively unusable. We block the UI with a clear prompt and an
 * "Open Settings" button that jumps to the system location settings.
 */
@Composable
fun LocationGateScreen(
    onLocationEnabled: () -> Unit
) {
    val context = LocalContext.current

    // Re-check continuously while the gate is shown so the moment the user
    // enables location and returns, the gate dismisses itself.
    LaunchedEffect(Unit) {
        while (true) {
            if (isLocationEnabled(context)) {
                onLocationEnabled()
                break
            }
            kotlinx.coroutines.delay(500)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkSurface),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.LocationOff,
                contentDescription = null,
                tint = TextPrimary,
                modifier = Modifier.size(64.dp)
            )

            Spacer(Modifier.height(24.dp))

            Text(
                "Location Required",
                color = TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(12.dp))

            Text(
                "Checkpoint Watch needs your location to show nearby " +
                    "checkpoints on the map and fire geofence alerts.\n\n" +
                    "Your device location is currently turned off. " +
                    "Please enable it to continue.",
                color = TextSecondary,
                fontSize = 15.sp,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(28.dp))

            Button(
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                    )
                }
            ) {
                Text("Open Settings", fontWeight = FontWeight.Bold)
            }
        }
    }
}