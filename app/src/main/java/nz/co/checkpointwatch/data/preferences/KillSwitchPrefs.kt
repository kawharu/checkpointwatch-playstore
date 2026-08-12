package nz.co.checkpointwatch.data.preferences

import android.content.Context
import android.content.SharedPreferences

/**
 * Stores the remote kill-switch state locally so background services
 * (FCM listener, geofence service) can check it without a network call.
 *
 * When the publisher disables the app, MainActivity persists
 * [KEY_KILLED] = true and clears notifications; the services then refuse
 * to post any new alerts while it stays true.
 */
class KillSwitchPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isKilled(): Boolean = prefs.getBoolean(KEY_KILLED, false)

    fun setKilled(killed: Boolean) {
        prefs.edit().putBoolean(KEY_KILLED, killed).apply()
    }

    companion object {
        private const val PREFS_NAME = "kill_switch_prefs"
        private const val KEY_KILLED = "killed"

        @Volatile
        private var INSTANCE: KillSwitchPrefs? = null

        fun getInstance(context: Context): KillSwitchPrefs {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: KillSwitchPrefs(context.applicationContext)
                    .also { INSTANCE = it }
            }
        }
    }
}