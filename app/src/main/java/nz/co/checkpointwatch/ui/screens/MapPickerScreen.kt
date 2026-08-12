package nz.co.checkpointwatch.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.location.LocationServices
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.MapInitOptions
import com.mapbox.maps.MapView
import com.mapbox.maps.Style
import com.mapbox.maps.plugin.animation.MapAnimationOptions
import com.mapbox.maps.plugin.animation.flyTo
import nz.co.checkpointwatch.ui.theme.*
import nz.co.checkpointwatch.util.ReverseGeocoder
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapPickerScreen(
    initialLatitude: Double,
    initialLongitude: Double,
    onLocationSelected: (Double, Double, String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    // State for the selected location and address
    var selectedLat by remember { mutableStateOf(initialLatitude) }
    var selectedLng by remember { mutableStateOf(initialLongitude) }
    var selectedAddress by remember { mutableStateOf("") }
    var mapView by remember { mutableStateOf<MapView?>(null) }
    var mapReady by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    // Debounce the reverse-geocode lookup so dragging the map doesn't spam the geocoder.
    val geocodeJob = remember { mutableStateOf<Job?>(null) }

    // Get user's current location for distance validation
    val currentLocation = remember {
        mutableStateOf<Pair<Double, Double>?>(null)
    }

    // Load initial address for the starting location
    LaunchedEffect(initialLatitude, initialLongitude) {
        val address = ReverseGeocoder.getAddressFromCoordinates(
            context,
            initialLatitude,
            initialLongitude
        )
        selectedAddress = address ?: ""

        // Get current location for validation
        try {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                val fusedClient = LocationServices.getFusedLocationProviderClient(context)
                fusedClient.lastLocation.addOnSuccessListener { location ->
                    if (location != null) {
                        currentLocation.value = Pair(location.latitude, location.longitude)
                    }
                }
            }
        } catch (_: SecurityException) { }
    }

    // MapView lifecycle
    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView?.onStart()
                Lifecycle.Event.ON_STOP -> mapView?.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView?.onDestroy()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Center map on initial location when ready
    LaunchedEffect(mapReady) {
        if (mapReady) {
            mapView?.mapboxMap?.flyTo(
                CameraOptions.Builder()
                    .center(Point.fromLngLat(initialLongitude, initialLatitude))
                    .zoom(16.0)
                    .build(),
                MapAnimationOptions.Builder().duration(1000L).build()
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Select Location", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DarkBackground,
                    titleContentColor = TextPrimary,
                    navigationIconContentColor = TextPrimary
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    // Validate the pinned location is within 5km of the user.
                    val cur = currentLocation.value
                    if (cur != null) {
                        val (curLat, curLng) = cur
                        val distance = calculateDistance(curLat, curLng, selectedLat, selectedLng)
                        if (distance > 5000) {
                            // Too far: fail the pick and tell the user why.
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    "Location too far (${distance.toInt()}m). Must be within 5km of your current location."
                                )
                            }
                            return@FloatingActionButton
                        }
                    }
                    // Within range (or no current location to validate against) — confirm.
                    onLocationSelected(selectedLat, selectedLng, selectedAddress)
                },
                containerColor = AccentGreen,
                contentColor = NZBlack,
                shape = CircleShape
            ) {
                Icon(
                    Icons.Default.Done,
                    contentDescription = "Confirm Location",
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier
            .fillMaxSize()
            .padding(padding)) {

            // Map View
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    MapView(ctx, MapInitOptions(ctx, styleUri = Style.STANDARD)).apply {
                        mapboxMap.getStyle { style ->
                            // Apply warm theme
                            try {
                                style.setStyleImportConfigProperty(
                                    "basemap",
                                    "theme",
                                    com.mapbox.bindgen.Value.valueOf("warm")
                                )
                            } catch (e: Exception) {
                                android.util.Log.w("MapPicker", "Warm theme rejected: ${e.message}")
                            }

                            // Center on initial location
                            mapboxMap.setCamera(
                                CameraOptions.Builder()
                                    .center(Point.fromLngLat(initialLongitude, initialLatitude))
                                    .zoom(16.0)
                                    .build()
                            )

                            // The pinned location = the map center. Update the selected
                            // location whenever the camera moves (user drags the map).
                            mapboxMap.addOnCameraChangeListener {
                                val center = mapboxMap.cameraState.center
                                val lat = center.latitude()
                                val lng = center.longitude()
                                if (lat != selectedLat || lng != selectedLng) {
                                    selectedLat = lat
                                    selectedLng = lng
                                    // Debounced reverse-geocode: cancel any in-flight lookup
                                    // and start a fresh one after the user pauses moving.
                                    geocodeJob.value?.cancel()
                                    geocodeJob.value = scope.launch {
                                        delay(400)
                                        val newAddress = ReverseGeocoder.getAddressFromCoordinates(ctx, lat, lng)
                                        selectedAddress = newAddress ?: ""
                                    }
                                }
                            }

                            mapReady = true
                        }
                        mapView = this
                    }
                }
            )

            // Centered pin showing the location being selected.
            // Offset slightly upward so the pin point marks the exact spot.
            Icon(
                Icons.Default.Place,
                contentDescription = "Selected location",
                tint = AccentCyan,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = (-36).dp)
                    .size(56.dp)
            )

            // Distance validation indicator
            currentLocation.value?.let { (curLat, curLng) ->
                val distance = calculateDistance(curLat, curLng, selectedLat, selectedLng)
                val isWithinRange = distance <= 5000

                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp)
                        .background(DarkBackground.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                        .padding(8.dp)
                ) {
                    Text(
                        text = "Range: ${distance.toInt()}m",
                        color = if (isWithinRange) AccentGreen else PoliceRed,
                        fontSize = 12.sp
                    )
                    if (!isWithinRange) {
                        Text(
                            text = "Must be within 5km",
                            color = PoliceRed,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }
    }
}

/**
 * Calculates the distance between two coordinates in meters using Haversine formula
 */
private fun calculateDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val R = 6371000.0 // Earth's radius in meters

    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)

    val a = (sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2))

    val c = 2 * atan2(sqrt(a), sqrt(1 - a))

    return R * c
}