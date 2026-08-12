package nz.co.checkpointwatch.notifications

import android.app.NotificationManager
import android.content.Context

/**
 * Central helper for notification-side effects shared across the app,
 * the FCM service, and the geofence service.
 */
object NotificationHelper {

    /**
     * Cancels every notification this app has posted (FCM push channel,
     * geofence alerts, foreground service). Used when the app is disabled
     * via the remote kill switch so no stale alerts remain.
     */
    fun cancelAll(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
                as? NotificationManager ?: return
        manager.cancelAll()
    }
}