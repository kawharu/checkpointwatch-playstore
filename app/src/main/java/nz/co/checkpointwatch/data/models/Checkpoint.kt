package nz.co.checkpointwatch.data.models

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class CheckpointType(val label: String, val emoji: String) {
    POLICE("Checkpoint", "\uD83D\uDEA8"),
    HAZARD("Road Hazard", "\u26A0\uFE0F"),
    RADAR("Speed Camera / Laser", "\uD83D\uDE94"),
    NZTA("NZTA Trailer", "\uD83D\uDCF8");

    companion object {
        /**
         * Decodes persisted/server values while preserving legacy fallback.
         * Legacy "RBT" (drug swab) was merged into POLICE — checkpoint covers it.
         */
        fun fromNameOrDefault(name: String): CheckpointType =
            if (name == "RBT") POLICE
            else entries.firstOrNull { it.name == name } ?: POLICE
    }
}

@Entity(tableName = "checkpoints")
data class Checkpoint(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val type: String = CheckpointType.POLICE.name,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val isActive: Boolean = true,
    val degraded: Boolean = false,
    /**
     * Integrity score (0–5) of the submitter, fetched from the server.
     * Shown on the pin card as a trust indicator — never reveals identity.
     * Null when the checkpoint predates the integrity system or the field
     * is absent from the server response.
     */
    val submitterIntegrity: Double? = null
) {
    /**
     * Client-side expiry check: checkpoints expire 60 min after creation.
     * This ensures expired checkpoints don't show even if sync is delayed.
     */
    fun isExpired(): Boolean {
        val EXPIRE_AFTER_MS = 60 * 60 * 1000L
        return (System.currentTimeMillis() - createdAt) > EXPIRE_AFTER_MS
    }

    /**
     * Client-side degraded check: checkpoints degrade 30 min after creation.
     * Used as a fallback if server degraded flag is out of sync.
     * Renamed from isDegraded() to avoid conflict with Kotlin's auto-generated getter.
     */
    fun checkDegraded(): Boolean {
        val DEGRADE_AFTER_MS = 30 * 60 * 1000L
        return (System.currentTimeMillis() - createdAt) > DEGRADE_AFTER_MS
    }
}
