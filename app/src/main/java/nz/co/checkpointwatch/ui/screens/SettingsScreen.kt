package nz.co.checkpointwatch.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import nz.co.checkpointwatch.data.models.CheckpointType
import nz.co.checkpointwatch.ui.theme.*
import nz.co.checkpointwatch.viewmodel.CheckpointViewModel
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: CheckpointViewModel,
    geofenceScrollRequest: Int = 0
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()

    // When the user taps "Alerts active" on the map, scroll the Geofence
    // Alerts section into view.
    LaunchedEffect(geofenceScrollRequest) {
        if (geofenceScrollRequest > 0) {
            scrollState.animateScrollTo(0)
        }
    }

    // ── Permission flow state ──────────────────────────────────────
    // showPermissionDialog: dialog is currently visible
    // pendingGeofenceEnable: user wants to enable geofence but went to settings;
    //                        we'll retry the toggle on next ON_RESUME if they
    //                        granted the permission in the meantime.
    var showPermissionDialog by remember { mutableStateOf(false) }
    var pendingGeofenceEnable by remember { mutableStateOf(false) }

    // Re-check location permission on every ON_RESUME. If the user went to
    // settings to grant "All the time" and came back, finish the toggle.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && pendingGeofenceEnable) {
                pendingGeofenceEnable = false
                if (hasBackgroundLocationPermission(context)) {
                    viewModel.toggleGeofence()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Sync from server — manual refresh of checkpoints
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.syncFromServer() }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Sync,
                    contentDescription = null,
                    tint = AccentCyan,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Sync from server",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (uiState.isSyncing)
                            "Syncing…"
                        else
                            "Pull the latest checkpoint reports now.",
                        color = if (uiState.isSyncing) AccentCyan else TextSecondary,
                        fontSize = 12.sp
                    )
                }
                if (uiState.isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = AccentCyan
                    )
                }
            }
        }

        // Geofence alerts toggle with per-type geofence alert types
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Geofence Alerts",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = TextPrimary
                    )
                    Switch(
                        checked = uiState.geofenceEnabled,
                        onCheckedChange = { wantsEnabled ->
                            if (!wantsEnabled) {
                                // Turning off: no permission needed, just do it.
                                viewModel.toggleGeofence()
                            } else {
                                // Turning on: need "All the time" location.
                                if (hasBackgroundLocationPermission(context)) {
                                    viewModel.toggleGeofence()
                                } else {
                                    showPermissionDialog = true
                                }
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = NZBlack,
                            checkedTrackColor = AccentGreen,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = DarkSurface
                        )
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (uiState.geofenceEnabled)
                        "Active — you'll be notified when entering a checkpoint zone."
                    else
                        "Off — enable to get proximity alerts near checkpoints.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "How it works:",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "• Polls your location every " + uiState.geofencePollMinutes + " minutes\n" +
                    "• Checks for checkpoints within 5 km of where you are\n" +
                    "• Plays a siren alert the first time you enter a zone\n" +
                    "• Requires \"All the time\" location access so it works while the app is closed",
                    color = TextSecondary,
                    fontSize = 12.sp
                )

                // Geofence polling interval slider (5/4/3/2/1 min)
                Spacer(Modifier.height(16.dp))
                Text(
                    "Polling Interval",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = TextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "How often to check your location for nearby checkpoints. Shorter = faster alerts, more battery.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                // Slider maps 1..5 minutes directly; thumb at left = 1 min, right = 5 min.
                val pollLabel = when (uiState.geofencePollMinutes) {
                    1 -> "1 min"
                    2 -> "2 min"
                    3 -> "3 min"
                    4 -> "4 min"
                    else -> "5 min"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("1", color = TextSecondary, fontSize = 12.sp)
                    Slider(
                        value = uiState.geofencePollMinutes.toFloat(),
                        onValueChange = { v ->
                            viewModel.setGeofencePollMinutes(v.roundToInt().coerceIn(1, 5))
                        },
                        valueRange = 1f..5f,
                        steps = 3,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = AccentGreen,
                            activeTrackColor = AccentGreen,
                            inactiveTrackColor = DarkSurface
                        )
                    )
                    Text("5", color = TextSecondary, fontSize = 12.sp)
                }
                Text(
                    "Polling: $pollLabel",
                    color = AccentGreen,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )

                // Geofence alert types (per-type toggles)
                if (uiState.geofenceEnabled) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Geofence Alert Types",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Choose which checkpoint types trigger geofence proximity alerts.",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    CheckpointType.values().forEach { type ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(type.emoji, fontSize = 18.sp)
                                Spacer(Modifier.width(12.dp))
                                Text(type.label, color = TextPrimary, fontSize = 13.sp)
                            }
                            Switch(
                                checked = type.name in uiState.enabledGeofenceTypes,
                                onCheckedChange = { viewModel.setGeofenceTypeEnabled(type, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = NZBlack,
                                    checkedTrackColor = AccentGreen,
                                    uncheckedThumbColor = TextSecondary,
                                    uncheckedTrackColor = DarkSurface
                                )
                            )
                        }
                    }
                }
            }
        }

        // Push Notifications (FCM) - per-type toggles
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "Push Notifications",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Choose which checkpoint types send push notifications (via FCM).",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                CheckpointType.values().forEach { type ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(type.emoji, fontSize = 20.sp)
                            Spacer(Modifier.width(12.dp))
                            Text(type.label, color = TextPrimary, fontSize = 14.sp)
                        }
                        Switch(
                            checked = type.name in uiState.enabledPushTypes,
                            onCheckedChange = { viewModel.setPushTypeEnabled(type, it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = NZBlack,
                                checkedTrackColor = AccentGreen,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = DarkSurface
                            )
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(32.dp))
    }

    // ── "All the time" location permission dialog ───────────────────
    // Shown when the user toggles geofence ON but hasn't granted the
    // background location permission. Explains why we need it and
    // hands off to the system settings page.
    if (showPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionDialog = false },
            title = {
                Text("Location Permission Required", fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "Checkpoint Watch needs \u201cAllow all the time\u201d location access " +
                    "to monitor for nearby checkpoints, even when the app is closed.\n\n" +
                    "Without this permission, geofence alerts won\u2019t fire while the app " +
                    "is in the background or your screen is off.\n\n" +
                    "Tap \u201cOpen Settings\u201d to grant the permission, then come back \u2014 " +
                    "geofence will turn on automatically."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showPermissionDialog = false
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(intent)
                    // Remember the user's intent so we can finish the toggle on resume.
                    pendingGeofenceEnable = true
                }) {
                    Text("Open Settings", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/** Returns true if the app has been granted "Allow all the time" location access. */
private fun hasBackgroundLocationPermission(context: android.content.Context): Boolean {
    return ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_BACKGROUND_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
}
