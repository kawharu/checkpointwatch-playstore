package nz.co.checkpointwatch.data.preferences

import android.content.Context
import android.content.SharedPreferences
import java.util.HashSet
import nz.co.checkpointwatch.data.models.CheckpointType

/**
 * SharedPreferences-backed store for per-type push notification and geofence alert toggles.
 *
 * Default state: ALL types enabled. Users opt out per-type from Settings.
 * The set is stored as a StringSet (SharedPreferences native type) so we
 * can do cheap membership checks at notification time.
 */
class NotificationPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Returns the set of CheckpointType names the user wants push notifications for. */
    fun getEnabledTypes(): Set<String> {
        val saved = prefs.getStringSet(KEY_ENABLED_PUSH_TYPES, null)
        if (saved != null) return saved
        // First run: default to all types enabled.
        return CheckpointType.values().map { it.name }.toSet()
    }

    fun setEnabledTypes(types: Set<String>) {
        // StringSet is stored by reference inside SharedPreferences; clone
        // to be safe across callers.
        prefs.edit().putStringSet(KEY_ENABLED_PUSH_TYPES, HashSet(types)).apply()
    }

    fun isTypeEnabled(type: String): Boolean = getEnabledTypes().contains(type)

    fun setTypeEnabled(type: String, enabled: Boolean) {
        val current = getEnabledTypes().toMutableSet()
        if (enabled) current.add(type) else current.remove(type)
        setEnabledTypes(current)
    }

    /** Returns the set of CheckpointType names the user wants geofence alerts for. */
    fun getEnabledGeofenceTypes(): Set<String> {
        val saved = prefs.getStringSet(KEY_ENABLED_GEOFENCE_TYPES, null)
        if (saved != null) return saved
        // First run: default to all types enabled.
        return CheckpointType.values().map { it.name }.toSet()
    }

    fun setEnabledGeofenceTypes(types: Set<String>) {
        prefs.edit().putStringSet(KEY_ENABLED_GEOFENCE_TYPES, HashSet(types)).apply()
    }

    fun isGeofenceTypeEnabled(type: String): Boolean = getEnabledGeofenceTypes().contains(type)

    fun setGeofenceTypeEnabled(type: String, enabled: Boolean) {
        val current = getEnabledGeofenceTypes().toMutableSet()
        if (enabled) current.add(type) else current.remove(type)
        setEnabledGeofenceTypes(current)
    }

    /** Returns the geofence polling interval in minutes. Default: 5. */
    fun getGeofencePollMinutes(): Int =
        prefs.getInt(KEY_GEOFENCE_POLL_MINUTES, DEFAULT_GEOFENCE_POLL_MINUTES)

    fun setGeofencePollMinutes(minutes: Int) {
        prefs.edit().putInt(KEY_GEOFENCE_POLL_MINUTES, minutes).apply()
    }

    companion object {
        private const val PREFS_NAME = "notification_prefs"
        private const val KEY_ENABLED_PUSH_TYPES = "enabled_push_types"
        private const val KEY_ENABLED_GEOFENCE_TYPES = "enabled_geofence_types"
        private const val KEY_GEOFENCE_POLL_MINUTES = "geofence_poll_minutes"
        private const val DEFAULT_GEOFENCE_POLL_MINUTES = 5

        @Volatile
        private var INSTANCE: NotificationPrefs? = null

        fun getInstance(context: Context): NotificationPrefs {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: NotificationPrefs(context.applicationContext)
                    .also { INSTANCE = it }
            }
        }
    }
}
