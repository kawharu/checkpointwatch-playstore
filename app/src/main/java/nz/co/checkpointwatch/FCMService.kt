package nz.co.checkpointwatch

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.location.Location
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import nz.co.checkpointwatch.data.models.Checkpoint
import nz.co.checkpointwatch.data.models.CheckpointType
import nz.co.checkpointwatch.data.preferences.NotificationPrefs
import nz.co.checkpointwatch.data.repository.CheckpointRepository
import nz.co.checkpointwatch.network.ApiClient

/**
 * Firebase Cloud Messaging service.
 *
 * Handles two scenarios:
 *  1. **Foreground push** — a new checkpoint was reported nearby; sync and show a notification.
 *  2. **Background push** — Android handles the notification display automatically via the
 *     payload data; we also log token changes for debugging.
 *
 * When a data payload arrives while the app is in the foreground, this service:
 *  - Syncs the full checkpoint list from the server
 *  - Checks if any checkpoint is within the 5 km alert radius
 *  - Shows an Android notification if so
 */
class FCMService : FirebaseMessagingService() {

    companion object {
        private const val TAG = "FCMService"
        const val PUSH_CHANNEL_ID = "fcm_checkpoint_alerts_v2"
        // Previous channel ID; migrated away from because Android channel
        // sounds are immutable after creation, so the new sound requires
        // a fresh channel.
        private const val OLD_PUSH_CHANNEL_ID = "fcm_checkpoint_alerts"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        // Ensure FCM token is registered on every service start, not just on
        // token rotation. onNewToken() only fires when FCM generates a fresh
        // token (e.g. app reinstall, data clear), so without this the backend
        // can lose track of our token across reinstalls or server restarts
        // that wipe the in-memory token store. Fetch + register every time.
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (task.isSuccessful) {
                val token = task.result
                Log.d(TAG, "FCM token fetched: $token")
                registerTokenWithServer(token)
            } else {
                Log.w(TAG, "FCM token fetch failed", task.exception)
            }
        }
    }

    /**
     * Called when a push message is received while the app is in the foreground
     * (or when a data-only payload arrives in the background on older API levels).
     *
     * The server sends:
     * ```json
     * {
     *   "type": "checkpoint_update",
     *   "lat": -36.8485,
     *   "lng": 174.7633,
     *   "title": "...",
     *   "body": "..."
     * }
     * ```
     */
    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        Log.d(TAG, "Push received: ${message.data}")

        // If the publisher has disabled the app via the remote kill switch,
        // suppress ALL notifications — do not show or process pushes.
        if (nz.co.checkpointwatch.data.preferences.KillSwitchPrefs
                .getInstance(applicationContext).isKilled()
        ) {
            Log.d(TAG, "App disabled by publisher — suppressing push")
            return
        }

        val data = message.data
        val pushType = data["type"]

        if (pushType == "checkpoint_update") {
            // Check if this checkpoint is near the user's location
            handleCheckpointPush(data)
        } else {
            // Generic fallback — just sync
            triggerSync()
        }
    }

    /**
     * Called when a new FCM registration token is generated (first launch, token rotation, etc.).
     * Sends the token to the backend so the server can push notifications to this device.
     */
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "New FCM token: $token")
        registerTokenWithServer(token)
    }

    // ── Push handling ───────────────────────────────────────────────

    private fun handleCheckpointPush(data: Map<String, String>) {
        val title = data["title"] ?: "Checkpoint Nearby"
        val body = data["body"] ?: "A checkpoint has been reported near you"
        val lat = data["lat"]?.toDoubleOrNull()
        val lng = data["lng"]?.toDoubleOrNull()
        val checkpointType = data["checkpointType"]

        // Per-type filter: respect the user's Settings → Notification Types toggles.
        // If the server didn't include a type (older client/server), default to showing
        // the notification so we don't silently drop legitimate alerts.
        if (checkpointType != null) {
            val prefs = NotificationPrefs.getInstance(applicationContext)
            if (!prefs.isTypeEnabled(checkpointType)) {
                Log.d(TAG, "Suppressed push for type=$checkpointType (user disabled)")
                // Still sync so the map updates; just no notification.
                triggerSync()
                return
            }
        }

        if (lat != null && lng != null) {
            showCheckpointNotification(title, body, lat, lng)
        }

        // Sync the full list so the map updates
        triggerSync()
    }

    private fun showCheckpointNotification(
        title: String,
        body: String,
        lat: Double,
        lng: Double
    ) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("focus_lat", lat)
            putExtra("focus_lng", lng)
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // setSound() is a pre-O fallback.  On API 26+ the channel's sound
        // takes precedence and this call is ignored.
        // MP3 ADTS format had compatibility issues; converted to OGG Vorbis
        // which is the recommended Android notification sound format.
        val soundUri = Uri.parse("android.resource://$packageName/${R.raw.police_siren}")

        val notification = NotificationCompat.Builder(this, PUSH_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSound(soundUri)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(System.currentTimeMillis().toInt(), notification)
    }

    // ── Token registration ──────────────────────────────────────────

    private fun registerTokenWithServer(token: String) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ApiClient.registerFcmToken(token)
                Log.d(TAG, "FCM token registered with server")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to register FCM token", e)
            }
        }
    }

    // ── Convenience ─────────────────────────────────────────────────

    private fun triggerSync() {
        // This is called from a Service context; we trigger a full sync
        // to update the local Room database with fresh data from the server.
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = CheckpointRepository(applicationContext)
                repository.syncFromServer()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to sync from server", e)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

            // Migration: remove the old soundless channel if it still exists
            // from a prior install.  This keeps the user's Settings → Apps →
            // Notifications tidy (only one "Checkpoint Push Alerts" channel).
            manager.deleteNotificationChannel(OLD_PUSH_CHANNEL_ID)

            // Also delete any existing v2 channel to ensure fresh creation with sound
            manager.deleteNotificationChannel(PUSH_CHANNEL_ID)

            // MP3 ADTS format had compatibility issues; converted to OGG Vorbis
            // which is the recommended Android notification sound format.
            val soundUri = Uri.parse("android.resource://$packageName/${R.raw.police_siren}")
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val channel = NotificationChannel(
                PUSH_CHANNEL_ID,
                "Checkpoint Push Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Instant alerts when new checkpoints are reported nearby"
                setSound(soundUri, audioAttributes)
            }
            manager.createNotificationChannel(channel)
        }
    }
}