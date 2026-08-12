package nz.co.checkpointwatch.data.preferences

import android.content.Context
import android.content.SharedPreferences

/**
 * Manages account-related preferences including username, password, and trust score.
 */
class AccountPrefs private constructor(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "account_prefs"
        private const val KEY_HAS_ACCOUNT = "has_account"
        private const val KEY_USERNAME = "username"
        private const val KEY_PASSWORD = "password"
        private const val KEY_TRUST_SCORE = "trust_score"
        private const val KEY_REPORT_COUNT = "report_count"
        private const val KEY_LAST_ACTIVE = "last_active"
        
        private var INSTANCE: AccountPrefs? = null

        fun getInstance(context: Context): AccountPrefs {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AccountPrefs(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    fun setHasAccount(hasAccount: Boolean) {
        prefs.edit().putBoolean(KEY_HAS_ACCOUNT, hasAccount).apply()
    }

    fun hasAccount(): Boolean {
        return prefs.getBoolean(KEY_HAS_ACCOUNT, false)
    }

    fun setUsername(username: String) {
        prefs.edit().putString(KEY_USERNAME, username).apply()
    }

    fun getUsername(): String? {
        return prefs.getString(KEY_USERNAME, null)
    }

    fun setPassword(password: String) {
        prefs.edit().putString(KEY_PASSWORD, password).apply()
    }

    fun getPassword(): String? {
        return prefs.getString(KEY_PASSWORD, null)
    }

    fun setTrustScore(score: Float) {
        prefs.edit().putFloat(KEY_TRUST_SCORE, score).apply()
    }

    fun getTrustScore(): Float {
        return prefs.getFloat(KEY_TRUST_SCORE, if (hasAccount()) 3.0f else 2.0f) // Default 3 for registered, 2 for device-only
    }

    fun incrementReportCount() {
        val current = prefs.getInt(KEY_REPORT_COUNT, 0)
        prefs.edit().putInt(KEY_REPORT_COUNT, current + 1).apply()
    }

    fun getReportCount(): Int {
        return prefs.getInt(KEY_REPORT_COUNT, 0)
    }

    fun updateLastActive() {
        prefs.edit().putLong(KEY_LAST_ACTIVE, System.currentTimeMillis()).apply()
    }

    fun getLastActive(): Long {
        return prefs.getLong(KEY_LAST_ACTIVE, 0L)
    }

    fun clearAccount() {
        prefs.edit()
            .remove(KEY_HAS_ACCOUNT)
            .remove(KEY_USERNAME)
            .remove(KEY_PASSWORD)
            .remove(KEY_TRUST_SCORE)
            .remove(KEY_REPORT_COUNT)
            .remove(KEY_LAST_ACTIVE)
            .apply()
    }
}