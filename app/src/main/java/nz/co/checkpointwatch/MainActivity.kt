package nz.co.checkpointwatch

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.delay
import nz.co.checkpointwatch.ads.InterstitialManager
import nz.co.checkpointwatch.permissions.PermissionManager
import nz.co.checkpointwatch.ui.components.DriverSafetyDialog
import nz.co.checkpointwatch.ui.screens.AboutScreen
import nz.co.checkpointwatch.ui.screens.AccountScreen
import nz.co.checkpointwatch.ui.screens.AddCheckpointScreen
import nz.co.checkpointwatch.ui.screens.KillGateScreen
import nz.co.checkpointwatch.ui.screens.LocationGateScreen
import nz.co.checkpointwatch.ui.screens.MapPickerScreen
import nz.co.checkpointwatch.ui.screens.MapScreen
import nz.co.checkpointwatch.ui.screens.ReportCheckpointScreen
import nz.co.checkpointwatch.ui.screens.SettingsScreen
import nz.co.checkpointwatch.ui.screens.isLocationEnabled
import nz.co.checkpointwatch.ui.theme.CheckpointWatchTheme
import nz.co.checkpointwatch.ui.theme.*
import nz.co.checkpointwatch.viewmodel.CheckpointViewModel
import nz.co.checkpointwatch.telemetry.TelemetryReporter
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

class MainActivity : ComponentActivity() {

    private lateinit var permissionManager: PermissionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        permissionManager = PermissionManager(this)
        permissionManager.requestPermissions()

        setContent {
            CheckpointWatchTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MainNavHost(coldStart = savedInstanceState == null)
                }
            }
        }
    }
}

@Composable
fun MainNavHost(coldStart: Boolean = false) {
    val viewModel: CheckpointViewModel = viewModel()
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    // Coroutine scope for fire-and-forget telemetry/report logging.
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    // Driver-safety disclaimer: shown once, only on a cold start (app launched
    // from closed, not merely resumed from background). User must tap "I Agree".
    var showDriverDisclaimer by remember { mutableStateOf(coldStart) }
    // Increments when the user taps "Alerts active" on the map; Settings uses
    // it to scroll the Geofence Alerts section into view.
    var geofenceScrollRequest by remember { mutableIntStateOf(0) }

    // Launch-time location gate: the app is centred on the user's position,
    // so if location is off the app is unusable. Block the UI until it's on.
    var locationEnabled by remember { mutableStateOf(isLocationEnabled(context)) }

    // Remote kill switch: if the publisher has disabled the app, block the
    // entire UI with a full-screen gate (takes precedence over everything).
    val uiKillMessage by viewModel.uiState.collectAsStateWithLifecycle()

    // Preload interstitial ad on launch
    LaunchedEffect(Unit) {
        activity?.let { InterstitialManager.load(it) }
    }

    // Re-check the remote kill switch periodically so the publisher can
    // disable/enable the app while it's open (in addition to the launch check).
    LaunchedEffect(Unit) {
        while (true) {
            viewModel.checkKillSwitch(context)
            delay(5 * 60 * 1000L)
        }
    }

    // Show interstitial after a checkpoint is saved + log the report location
    LaunchedEffect(Unit) {
        viewModel.checkpointSavedEvent.collect { (lat, lng) ->
            activity?.let { act ->
                // Preload next interstitial while showing current one
                InterstitialManager.show(act) {
                    InterstitialManager.load(act)
                }
            }
            // Log the report location to the admin panel (source = report)
            TelemetryReporter.logReport(context, scope, lat, lng)
        }
    }

    // ── Telemetry ─────────────────────────────────────────────────────────
    // Report device state: on launch, whenever the active tab changes, and
    // mark the app as closed when it goes to background (onStop).
    LaunchedEffect(selectedTab) {
        val screen = when (selectedTab) {
            0 -> "Map"
            1 -> "Settings" 
            2 -> "Account"  // Changed from "About" to "Account"
            3 -> "About"  // Shifted "About" to position 3
            else -> "Map"
        }
        TelemetryReporter.report(context, scope, screen, appOpen = true)
    }
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                TelemetryReporter.report(context, scope, "background", appOpen = false)
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }

    // Remote kill switch takes precedence: if the publisher has disabled
    // the app, block the ENTIRE UI (including the location gate) with a
    // full-screen gate.
    uiKillMessage.killMessage?.let { msg ->
        KillGateScreen(message = msg)
        return
    }

    // If location is off at launch, show the full-screen gate instead of the app.
    if (!locationEnabled) {
        LocationGateScreen(
            onLocationEnabled = { locationEnabled = true }
        )
        return
    }

    // Driver-safety disclaimer — shown once on cold start only. It must be
    // acknowledged before the app is usable.
    if (showDriverDisclaimer) {
        DriverSafetyDialog(
            onAgree = { showDriverDisclaimer = false }
        )
    }

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = DarkSurface,
                contentColor = TextPrimary
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Map, contentDescription = "Map") },
                    label = { Text("Map") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.AccountCircle, contentDescription = "Account") },
                    label = { Text("Account") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Info, contentDescription = "About") },
                    label = { Text("About") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (selectedTab) {
                0 -> MapNavHost(
                    viewModel = viewModel,
                    onOpenGeofenceSettings = {
                        // Switch to Settings and bring the Geofence Alerts
                        // section into view.
                        selectedTab = 1
                        geofenceScrollRequest++
                    }
                )
                1 -> SettingsScreen(
                    viewModel = viewModel,
                    geofenceScrollRequest = geofenceScrollRequest
                )
                2 -> AccountScreen(viewModel = viewModel)  // Account tab
                3 -> AboutScreen(
                    viewModel = viewModel
                )    // About tab
            }
        }
    }
}

@Composable
private fun MapNavHost(
    viewModel: CheckpointViewModel,
    onOpenGeofenceSettings: () -> Unit
) {
    val navController = rememberNavController()

    NavHost(navController = navController, startDestination = "map") {
        composable("map") {
            MapScreen(
                viewModel = viewModel,
                onNavigateToAdd = { lat, lng ->
                    navController.navigate("add/$lat/$lng")
                },
                onOpenGeofenceSettings = onOpenGeofenceSettings,
                onReportCheckpoint = { cp ->
                    navController.navigate("report/${cp.id}")
                }
            )
        }

        composable("report/{id}") { backStackEntry ->
            val id = backStackEntry.arguments?.getString("id")?.toLongOrNull() ?: -1L
            val cp = viewModel.uiState.value.checkpoints.firstOrNull { it.id == id }
            if (cp == null) {
                // Checkpoint no longer present — just go back.
                LaunchedEffect(Unit) { navController.popBackStack() }
            } else {
                ReportCheckpointScreen(
                    viewModel = viewModel,
                    checkpoint = cp,
                    onBack = { navController.popBackStack() }
                )
            }
        }

        composable("add/{lat}/{lng}") { backStackEntry ->
            val lat = backStackEntry.arguments?.getString("lat")?.toDoubleOrNull() ?: 0.0
            val lng = backStackEntry.arguments?.getString("lng")?.toDoubleOrNull() ?: 0.0
            val currentBackStackEntry = backStackEntry
            AddCheckpointScreen(
                viewModel = viewModel,
                latitude = lat,
                longitude = lng,
                onBack = { navController.popBackStack() },
                onPickLocation = {
                    // Open the picker centered on the current add location.
                    val cur = viewModel.uiState.value.addState
                    val pLat = if (cur.latitude != 0.0) cur.latitude else lat
                    val pLng = if (cur.longitude != 0.0) cur.longitude else lng
                    navController.navigate("picker/$pLat/$pLng") {
                        // Keep the add screen underneath so back returns to it.
                        launchSingleTop = true
                    }
                }
            )
        }
        
        composable("picker/{lat}/{lng}") { backStackEntry ->
            val lat = backStackEntry.arguments?.getString("lat")?.toDoubleOrNull() ?: 0.0
            val lng = backStackEntry.arguments?.getString("lng")?.toDoubleOrNull() ?: 0.0
            MapPickerScreen(
                initialLatitude = lat,
                initialLongitude = lng,
                onLocationSelected = { selectedLat, selectedLng, address ->
                    // Update the add screen's location in place and return to it.
                    viewModel.updateAddLocation(selectedLat, selectedLng)
                    navController.popBackStack()
                },
                onBack = { navController.popBackStack() }
            )
        }
    }
}