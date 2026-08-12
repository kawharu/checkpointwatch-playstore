package nz.co.checkpointwatch

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import nz.co.checkpointwatch.R
import nz.co.checkpointwatch.data.models.Checkpoint
import nz.co.checkpointwatch.data.models.CheckpointType
import nz.co.checkpointwatch.data.preferences.NotificationPrefs
import nz.co.checkpointwatch.network.ApiClient

class GeofenceService : Service() {

    companion object {
        // Bumped from "geofence_channel" to "geofence_channel_v2" because
        // Android channel sounds are immutable after creation — attaching
        // the new siren required a fresh channel id.
        const val CHANNEL_ID = "geofence_channel_v2"
        private const val OLD_CHANNEL_ID = "geofence_channel"
        const val NOTIFICATION_ID_SERVICE = 1
        const val GEOFENCE_RADIUS_KM = 5.0

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning

        private val _alertedCheckpointIds = LinkedHashSet<Long>(64)
        private const val MAX_ALERTED_IDS = 200
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var isChecking = false

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = com.google.android.gms.location.LocationServices
            .getFusedLocationProviderClient(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // If the publisher has disabled the app, stop monitoring entirely
        // rather than keep polling and posting the foreground notification.
        if (nz.co.checkpointwatch.data.preferences.KillSwitchPrefs
                .getInstance(this).isKilled()
        ) {
            stopSelf()
            return START_NOT_STICKY
        }

        _isRunning.value = true

        val notification = buildNotification()
        startForeground(NOTIFICATION_ID_SERVICE, notification)

        // Poll on a user-configurable interval (default 5 min) for location + nearby
        // checkpoint check. The interval is read from prefs each cycle so a change in
        // Settings takes effect on the next poll without a service restart.
        val pollMinutes = NotificationPrefs.getInstance(this).getGeofencePollMinutes()
        serviceScope.launch {
            while (true) {
                checkNearbyCheckpoints()
                delay(pollMinutes * 60 * 1000L)
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        _isRunning.value = false
        _alertedCheckpointIds.clear()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun checkNearbyCheckpoints() {
        if (ActivityCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) return

        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            if (location != null) {
                performProximityCheck(location)
            } else {
                requestFreshLocation()
            }
        }
    }

    private fun requestFreshLocation() {
        if (ActivityCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) return

        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_BALANCED_POWER_ACCURACY, 60_000
        ).setMinUpdateDistanceMeters(500f).build()

        fusedLocationClient.requestLocationUpdates(
            locationRequest,
            object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    val location = result.lastLocation
                    if (location != null) {
                        performProximityCheck(location)
                    }
                    fusedLocationClient.removeLocationUpdates(this)
                }
            },
            Looper.getMainLooper()
        )
    }

    private fun performProximityCheck(location: Location) {
        if (isChecking) return
        isChecking = true

        serviceScope.launch {
            try {
                val checkpoints = ApiClient.getCheckpoints(
                    lat = location.latitude,
                    lng = location.longitude,
                    radiusKm = GEOFENCE_RADIUS_KM
                ).getOrElse { emptyList() }

                for (cp in checkpoints) {
                    if (cp.id in _alertedCheckpointIds) continue

                    val results = FloatArray(1)
                    Location.distanceBetween(
                        location.latitude, location.longitude,
                        cp.latitude, cp.longitude,
                        results
                    )
                    val distanceKm = results[0] / 1000f

                    if (distanceKm <= GEOFENCE_RADIUS_KM) {
                        sendCheckpointAlert(cp, distanceKm)
                        // Fire launch analytics event for the killer feature.
                        nz.co.checkpointwatch.util.Analytics.geofenceAlertTriggered(cp.type)
                        _alertedCheckpointIds.add(cp.id)
                    }
                }

                // Trim ring buffer
                if (_alertedCheckpointIds.size > MAX_ALERTED_IDS) {
                    val overflow = _alertedCheckpointIds.size - MAX_ALERTED_IDS
                    val toEvict = _alertedCheckpointIds.take(overflow)
                    toEvict.forEach { _alertedCheckpointIds.remove(it) }
                }
            } catch (_: Exception) {
                // Silently handle transient errors
            } finally {
                isChecking = false
            }
        }
    }

    private fun sendCheckpointAlert(checkpoint: Checkpoint, distanceKm: Float) {
        // If the publisher has disabled the app via the remote kill switch,
        // suppress the alert entirely (no notification).
        if (nz.co.checkpointwatch.data.preferences.KillSwitchPrefs
                .getInstance(this).isKilled()
        ) {
            return
        }

        val type = CheckpointType.fromNameOrDefault(checkpoint.type)

        // Per-type filter: respect the user's Settings → Geofence Alert Types toggles.
        if (!NotificationPrefs.getInstance(this).isGeofenceTypeEnabled(type.name)) {
            // Still mark as alerted so we don't re-evaluate every poll — just no notification.
            return
        }

        val distanceStr = if (distanceKm < 1.0) {
            "${(distanceKm * 1000).toInt()}m"
        } else {
            String.format("%.1f km", distanceKm)
        }

        val title = "${type.emoji} ${type.label} Nearby"
        val body = "$distanceStr away — ${checkpoint.description.ifEmpty { "Tap to view on map" }}"

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, checkpoint.id.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(checkpoint.id.toInt(), notification)
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

        // Migration: delete the old soundless channel so the user sees a single
        // "Checkpoint Alerts" entry in Settings → Apps → Notifications.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.deleteNotificationChannel(OLD_CHANNEL_ID)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val soundUri = Uri.parse("android.resource://$packageName/${R.raw.police_siren}")
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val channel = NotificationChannel(
                CHANNEL_ID,
                "Checkpoint Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when you're near a reported checkpoint"
                setSound(soundUri, audioAttributes)
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("Checkpoint Watch")
            .setContentText("Monitoring for nearby checkpoints...")
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }
}
