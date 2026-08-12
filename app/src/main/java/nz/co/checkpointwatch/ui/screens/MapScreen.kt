package nz.co.checkpointwatch.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.location.Location
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.gson.JsonPrimitive
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.MapInitOptions
import com.mapbox.maps.MapView
import com.mapbox.maps.Style
import com.mapbox.maps.dsl.cameraOptions
import com.mapbox.bindgen.Value
import com.mapbox.maps.plugin.animation.MapAnimationOptions
import com.mapbox.maps.plugin.animation.flyTo
import com.mapbox.maps.plugin.annotation.annotations
import com.mapbox.maps.plugin.annotation.generated.PointAnnotationManager
import com.mapbox.maps.plugin.annotation.generated.PointAnnotationOptions
import com.mapbox.maps.plugin.annotation.generated.createPointAnnotationManager
import com.mapbox.maps.plugin.gestures.addOnMapLongClickListener
import com.mapbox.maps.plugin.scalebar.scalebar
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import nz.co.checkpointwatch.data.models.Checkpoint
import nz.co.checkpointwatch.data.models.CheckpointType
import nz.co.checkpointwatch.ui.theme.*
import nz.co.checkpointwatch.viewmodel.CheckpointViewModel
import java.text.SimpleDateFormat
import java.util.*

// Animated police lightbar title in the style of the COPS TV intro: a bright
// light beam sweeps across the title, alternating red/blue, washing over the
// letters like a real police light sweeping the night.
@Composable
fun PoliceLightbarTitle(text: String) {
    val transition = rememberInfiniteTransition(label = "lightbar")
    // One full sweep left -> right (~1.2s), then it resets and repeats.
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep"
    )

    // Beam colour alternates: blue during the first half of the sweep, red during
    // the second — so it reads as a blue flash, then a red flash, sweeping across.
    val isBlue = sweep < 0.5f
    val beamColor = if (isBlue) LightbarBlue else LightbarRed
    // Fade the beam in/out at each end of its travel so it doesn't pop harshly.
    val beamAlpha = when {
        sweep < 0.15f -> sweep / 0.15f
        sweep > 0.85f -> (1f - sweep) / 0.15f
        else -> 1f
    }

    var boxWidth by remember { mutableIntStateOf(220) }
    val beamWidthPx = with(LocalDensity.current) { 150.dp.toPx() }
    // Beam travels from off the left edge to off the right edge.
    val beamX = -beamWidthPx + sweep * (boxWidth + beamWidthPx)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .onSizeChanged { boxWidth = it.width }
            .clip(RoundedCornerShape(12.dp))
            .background(DarkBackground.copy(alpha = 0.55f))
    ) {
        // Sweeping light beam — a bright core with a soft glow that trails over
        // the text. It translates across the box, smothering the letters as it goes.
        Box(
            modifier = Modifier
                .offset { IntOffset(beamX.roundToInt(), 0) }
                .size(width = 150.dp, height = 90.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            beamColor.copy(alpha = 1f * beamAlpha),
                            beamColor.copy(alpha = 0.45f * beamAlpha),
                            beamColor.copy(alpha = 0f)
                        )
                    )
                )
        )
        // A narrow bright core right at the beam centre for a hot, focused light.
        Box(
            modifier = Modifier
                .offset { IntOffset(beamX.roundToInt(), 0) }
                .size(width = 46.dp, height = 46.dp)
                .background(beamColor.copy(alpha = 1f * beamAlpha), CircleShape)
        )
        // The text sits on top of the glow — the light smothers the letters.
        Text(
            text,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    viewModel: CheckpointViewModel,
    onNavigateToAdd: (Double, Double) -> Unit,
    onOpenGeofenceSettings: () -> Unit,
    onReportCheckpoint: (Checkpoint) -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    // Refs scoped to the composition — no new allocations per recomposition.
    val mapView = remember { mutableStateOf<MapView?>(null) }
    val annotationManager = remember { mutableStateOf<PointAnnotationManager?>(null) }
    val mapReady = remember { mutableStateOf(false) }
    val iconImagesAdded = remember { mutableStateOf(false) }
    val lastSyncKey = remember { mutableStateOf("") }
    // Live references to the created markers — used to drive the pulsing glow.
    val markerAnnotations = remember { mutableStateListOf<com.mapbox.maps.plugin.annotation.generated.PointAnnotation>() }

    // Pulsing red glow: gently scale markers brighter/dimmer on a loop so the
    // red halo "breathes" (bright → fade → bright).
    LaunchedEffect(markerAnnotations.size) {
        val base = 1.0
        val peak = 1.18
        while (true) {
            // Scale up (brighten)
            for (i in 1..10) {
                val s = base + (peak - base) * (i / 10f)
                for (m in markerAnnotations) m.iconSize = s
                delay(50)
            }
            // Scale back down (dim)
            for (i in 10 downTo 1) {
                val s = base + (peak - base) * (i / 10f)
                for (m in markerAnnotations) m.iconSize = s
                delay(50)
            }
        }
    }

    // MapView lifecycle: forward Activity lifecycle events to the Mapbox map.
    DisposableEffect(lifecycleOwner, mapView.value) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.value?.onStart()
                Lifecycle.Event.ON_STOP -> mapView.value?.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.value?.onDestroy()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Track the user's location continuously and update the 📱 marker.
    // lastLocation can return null on cold start (fused provider purges its
    // cache on force-stop), so we request ongoing updates instead of relying
    // on a one-shot read.
    var locationCallback by remember { mutableStateOf<LocationCallback?>(null) }
    DisposableEffect(Unit) {
        val fusedClient = LocationServices.getFusedLocationProviderClient(context)
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                viewModel.setLastKnownLocation(loc.latitude, loc.longitude)
            }
        }
        locationCallback = callback
        try {
            val request = LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY,
                5000L // ~5s between GPS fixes
            )
                .setMinUpdateIntervalMillis(2000L)
                .setWaitForAccurateLocation(false)
                .build()
            fusedClient.requestLocationUpdates(request, callback, null)
        } catch (_: SecurityException) { }
        onDispose {
            try { fusedClient.removeLocationUpdates(callback) } catch (_: Exception) { }
        }
    }

    // Animate to the last known location once the map is actually ready.
    LaunchedEffect(mapReady.value) {
        if (mapReady.value) {
            val lat = uiState.lastKnownLat
            val lng = uiState.lastKnownLng
            if (lat != null && lng != null) {
                mapView.value?.mapboxMap?.flyTo(
                    CameraOptions.Builder()
                        .center(Point.fromLngLat(lng, lat))
                        // Default zoom shows ~5 km radius around the user's
                        // location (matches the geofence alert radius).
                        .zoom(13.0)
                        .build(),
                    MapAnimationOptions.Builder().duration(1000L).build()
                )
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // ── Map ──────────────────────────────────────────────────────
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                MapView(ctx, MapInitOptions(ctx, styleUri = Style.STANDARD)).apply {
                    mapboxMap.getStyle { style ->
                        // Mapbox Standard with the Warm color theme.
                        try {
                            style.setStyleImportConfigProperty(
                                "basemap",
                                "theme",
                                Value.valueOf("warm")
                            )
                        } catch (e: Exception) {
                            // Unknown theme value — fall back to default Standard.
                            android.util.Log.w("MapScreen", "Warm theme rejected: ${e.message}")
                        }

                        // Register one vibrant emoji marker icon per checkpoint type.
                        if (!iconImagesAdded.value) {
                            val density = ctx.resources.displayMetrics.density
                            val iconSize = (56 * density).toInt()
                            CheckpointType.values().forEach { type ->
                                style.addImage(
                                    "cp_${type.name}",
                                    createEmojiIcon(
                                        width = iconSize,
                                        height = iconSize,
                                        emoji = type.emoji,
                                        alpha = 0.95f
                                    )
                                )
                            }
                            
                            // Add user location marker icon
                            val userIconSize = (48 * density).toInt()
                            style.addImage(
                                "user_location",
                                createUserLocationIcon(userIconSize, userIconSize)
                            )
                            
                            iconImagesAdded.value = true
                        }

                        // Initial view: New Zealand, national overview.
                        mapboxMap.setCamera(
                            CameraOptions.Builder()
                                .center(Point.fromLngLat(174.8, -41.3))
                                .zoom(5.5)
                                .build()
                        )

                        // Scale bar.
                        this@apply.scalebar.enabled = true

                        // Long-press → add checkpoint at that spot.
                        mapboxMap.addOnMapLongClickListener { point ->
                            onNavigateToAdd(point.latitude(), point.longitude())
                            true
                        }

                        // Marker click → open the detail card.
                        val manager = this@apply.annotations.createPointAnnotationManager()
                        manager.addClickListener { annotation ->
                            val point = annotation.point
                            val cp = uiState.checkpoints.find {
                                abs(it.latitude - point.latitude()) < 1e-6 &&
                                    abs(it.longitude - point.longitude()) < 1e-6
                            }
                            if (cp != null) {
                                viewModel.selectCheckpoint(cp)
                            }
                            true
                        }
                        annotationManager.value = manager

                        mapReady.value = true
                    }
                    mapView.value = this
                }
            },
            update = { _ ->
                val manager = annotationManager.value
                if (manager != null) {
                    markerAnnotations.clear()
                    markerAnnotations.addAll(
                        syncMarkers(
                            manager,
                            uiState.checkpoints,
                            lastSyncKey.value,
                            { newKey -> lastSyncKey.value = newKey },
                            markerAnnotations
                        )
                    )
                }
                
                // Update user location marker
                if (mapReady.value) {
                    updateUserLocationMarker(
                        mapView.value,
                        uiState.lastKnownLat,
                        uiState.lastKnownLng
                    )
                }
            }
        )

        // ── Top bar ──────────────────────────────────────────────────
        TopAppBar(
            title = {
                PoliceLightbarTitle("Checkpoint Watch")
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = DarkBackground.copy(alpha = 0.85f),
                titleContentColor = TextPrimary
            ),
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // ── Top-left: Alerts Active indicator (only when geofence is on) ─
        //    Tapping it jumps to the Geofence Alerts section in Settings.
        if (uiState.geofenceEnabled) {
            Text(
                "Alerts Active",
                color = AccentGreen,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 80.dp, start = 16.dp)
                    .background(DarkBackground.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .clickable { onOpenGeofenceSettings() }
            )
        }

        // ── Bottom controls ──────────────────────────────────────────
        //   50dp bottom padding clears the AdMob banner (50dp default height).
        //   Geofence toggle has moved to Settings; only My Location and Add remain.
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 66.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.End
        ) {
            // My Location — top of the stack so it's never covered.
            SmallFloatingActionButton(
                onClick = {
                    val mv = mapView.value
                    if (mv == null) return@SmallFloatingActionButton

                    val lat = uiState.lastKnownLat
                    val lng = uiState.lastKnownLng
                    if (lat != null && lng != null) {
                        mv.mapboxMap.flyTo(
                            CameraOptions.Builder()
                                .center(Point.fromLngLat(lng, lat))
                                .zoom(16.0)
                                .build(),
                            MapAnimationOptions.Builder().duration(1000L).build()
                        )
                    } else {
                        // Request a fresh location immediately
                        try {
                            val fusedClient = LocationServices.getFusedLocationProviderClient(context)
                            fusedClient.lastLocation.addOnSuccessListener { loc: Location? ->
                                if (loc != null) {
                                    viewModel.setLastKnownLocation(loc.latitude, loc.longitude)
                                    mv.mapboxMap.flyTo(
                                        CameraOptions.Builder()
                                            .center(Point.fromLngLat(loc.longitude, loc.latitude))
                                            .zoom(16.0)
                                            .build(),
                                        MapAnimationOptions.Builder().duration(1000L).build()
                                    )
                                }
                            }
                        } catch (_: SecurityException) { }
                    }
                },
                containerColor = DarkSurface,
                contentColor = AccentCyan,
                shape = CircleShape
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = "My Location", modifier = Modifier.size(20.dp))
            }

            // Add Checkpoint button
            FloatingActionButton(
                onClick = {
                    val lat = uiState.lastKnownLat ?: -36.8485
                    val lng = uiState.lastKnownLng ?: 174.7633
                    onNavigateToAdd(lat, lng)
                },
                containerColor = AccentGreen,
                contentColor = NZBlack,
                shape = CircleShape,
                modifier = Modifier.size(56.dp)
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = "Add Checkpoint"
                )
            }
        }

        // ── AdMob banner removed for no-ads version ───────────

        // ── Checkpoint detail card ───────────────────────────────────
        uiState.selectedCheckpoint?.let { cp ->
            CheckpointDetailCard(
                checkpoint = cp,
                onDismiss = { viewModel.dismissCheckpointDetail() },
                onDelete = { viewModel.removeCheckpoint(cp.id) },
                onReport = { viewModel.dismissCheckpointDetail(); onReportCheckpoint(cp) }
            )
        }
    }
}

// ── Marker sync ──────────────────────────────────────────────────────────────

/**
 * Efficiently synchronises Mapbox point annotations with the current
 * checkpoint list. Rebuilds markers only when the set (id + position +
 * type + degraded flag) actually changes, avoiding churn on recomposition.
 */
private fun syncMarkers(
    manager: PointAnnotationManager,
    checkpoints: List<Checkpoint>,
    lastKey: String,
    onKeyChange: (String) -> Unit,
    markerAnnotations: MutableList<com.mapbox.maps.plugin.annotation.generated.PointAnnotation>
): List<com.mapbox.maps.plugin.annotation.generated.PointAnnotation> {
    // Filter: must be active AND not expired (client-side check as fallback)
    val active = checkpoints.filter { it.isActive && !it.isExpired() }

    val key = active.joinToString("|") {
        "${it.id}:${it.latitude},${it.longitude}:${it.type}:${it.degraded}"
    }
    if (key == lastKey) return markerAnnotations

    manager.deleteAll()

    val newAnnotations = mutableListOf<com.mapbox.maps.plugin.annotation.generated.PointAnnotation>()
    active.forEach { cp ->
        val type = CheckpointType.fromNameOrDefault(cp.type)
        val options = PointAnnotationOptions()
            .withPoint(Point.fromLngLat(cp.longitude, cp.latitude))
            .withIconImage("cp_${type.name}")
            .withIconOpacity(if (cp.degraded) 0.5 else 1.0)
            .withData(JsonPrimitive(cp.id))
        val annotation = manager.create(options)
        newAnnotations.add(annotation)
    }

    onKeyChange(key)
    return newAnnotations
}

// ── Checkpoint detail card ───────────────────────────────────────────────────

@Composable
private fun CheckpointDetailCard(
    checkpoint: Checkpoint,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onReport: () -> Unit
) {
    val type = CheckpointType.fromNameOrDefault(checkpoint.type)

    val timeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(type.emoji, fontSize = 24.sp)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            type.label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            "Reported ${timeFormat.format(Date(checkpoint.createdAt))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
                Row {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, "Delete", tint = PoliceRed)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, "Close", tint = TextSecondary)
                    }
                }
            }

            if (checkpoint.description.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    checkpoint.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            // Submitter integrity — score only, never identity.
            checkpoint.submitterIntegrity?.let { score ->
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = RadarAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        "Submitter integrity: %.1f/5.0".format(score),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            // Report link — opens the prefilled report form.
            Spacer(Modifier.height(10.dp))
            TextButton(
                onClick = onReport,
                modifier = Modifier.align(Alignment.Start)
            ) {
                Icon(
                    Icons.Default.Report,
                    contentDescription = null,
                    tint = PoliceRed,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Report", color = PoliceRed)
            }

            if (checkpoint.degraded) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = RadarAmber.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        "⚠️ Reported over 30 min ago — may no longer be active",
                        style = MaterialTheme.typography.bodySmall,
                        color = RadarAmber,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
        }
    }
}

// ── Icon helper ──────────────────────────────────────────────────────────────

/**
 * Renders a vibrant emoji marker onto a transparent bitmap with a red glow halo
 * behind it, so checkpoints are easy to spot on the map.
 *
 * @param glowScale 1.0 = full red halo, lower = dimmer halo (used for the pulse).
 */
fun createEmojiIcon(
    width: Int,
    height: Int,
    emoji: String,
    alpha: Float = 0.95f,
    glowScale: Float = 1.0f
): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val cx = width / 2f
    val cy = height / 2f

    // Red glowing halo behind the emoji — bright core fading outward.
    val haloAlpha = (alpha * 200 * glowScale.coerceIn(0.0f, 1.0f)).toInt()
    val haloRadius = (minOf(width, height) / 2f - 2f) * (0.8f + 0.15f * glowScale)
    val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = android.graphics.Color.argb(haloAlpha, 255, 51, 51)
        setShadowLayer(
            width * 0.16f * glowScale,
            0f,
            0f,
            android.graphics.Color.argb(220, 255, 20, 20)
        )
    }
    canvas.drawCircle(cx, cy, haloRadius, haloPaint)

    // Draw the emoji centered over the halo.
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = height * 0.62f
    }
    val baseline = cy - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText(emoji, cx, baseline, textPaint)

    return bitmap
}

/**
 * Creates a cellphone icon for user location marker
 */
fun createUserLocationIcon(width: Int, height: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val cx = width / 2f
    val cy = height / 2f

    // Draw a circle with blue fill for the background
    val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(220, 30, 144, 255) // Dodger blue
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, minOf(width, height) * 0.4f, backgroundPaint)

    // Draw a white border around the circle
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = width * 0.05f
    }
    canvas.drawCircle(cx, cy, minOf(width, height) * 0.4f, borderPaint)

    // Draw a cellphone emoji in the center
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = height * 0.45f
        color = android.graphics.Color.WHITE
    }
    val baseline = cy - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText("\uD83D\uDCF1", cx, baseline, textPaint) // 📱 cellphone emoji

    return bitmap
}

// ── Map user location marker ───────────────────────────────────────────────

/**
 * Adds or updates the user location marker on the map
 */
private fun updateUserLocationMarker(
    mapView: MapView?,
    lat: Double?,
    lng: Double?
) {
    if (lat == null || lng == null || mapView == null) return
    
    mapView.mapboxMap.getStyle { style ->
        try {
            // Remove any existing user location layer first
            try {
                style.removeStyleLayer("user_location_layer")
                style.removeStyleSource("user_location_source")
            } catch (_: Exception) { }

            // Add source for the user location marker (GeoJSON via core API)
            val point = Point.fromLngLat(lng, lat)
            val sourceJson =
                "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[$lng,$lat]}}"
            val sourceValue = com.mapbox.bindgen.Value.fromJson(sourceJson)
            if (sourceValue.isValue()) {
                style.addStyleSource("user_location_source", sourceValue.getValue()!!)
            }

            // Add symbol layer for the user location marker (core API)
            val layerJson =
                "{\"id\":\"user_location_layer\",\"type\":\"symbol\",\"source\":\"user_location_source\"," +
                    "\"layout\":{\"icon-image\":\"user_location\",\"icon-allow-overlap\":true,\"icon-ignore-placement\":true,\"icon-size\":1.0}}"
            val layerValue = com.mapbox.bindgen.Value.fromJson(layerJson)
            if (layerValue.isValue()) {
                style.addStyleLayer(
                    layerValue.getValue()!!,
                    com.mapbox.maps.LayerPosition(null, null, null)
                )
            }
        } catch (e: Exception) {
            android.util.Log.e("MapScreen", "Failed to add user location marker: ${'$'}{e.message}")
        }
    }
}
