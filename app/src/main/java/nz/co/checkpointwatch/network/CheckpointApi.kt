package nz.co.checkpointwatch.network

import nz.co.checkpointwatch.data.models.Checkpoint

/**
 * Contract for the Checkpoint Watch backend API.
 *
 * Extracted as an interface so the repository and ViewModel can be unit
 * tested against a fake implementation (no real network calls).
 */
interface CheckpointApi {

    suspend fun healthCheck(): Boolean

    /**
     * Fetches checkpoints from the server.
     *
     * Handles two response formats: a raw JSON array `[...]` or a wrapped
     * object `{"checkpoints": [...]}` for backward compatibility.
     */
    suspend fun getCheckpoints(
        lat: Double? = null,
        lng: Double? = null,
        radiusKm: Double? = null
    ): Result<List<Checkpoint>>

    suspend fun reportCheckpoint(
        type: String,
        latitude: Double,
        longitude: Double,
        description: String = "",
        deviceId: String? = null
    ): Result<Checkpoint>

    suspend fun removeCheckpoint(id: Long): Boolean

    /**
     * Fetches debug/status info from the server, including connection
     * status, last sync time, and error state.
     */
    suspend fun getDebugInfo(): ApiClient.DebugResponse?

    /**
     * Registers this device's FCM push token with the backend so the
     * server knows where to send checkpoint-created notifications.
     */
    suspend fun registerFcmToken(token: String): Boolean

    suspend fun getConfig(deviceId: String? = null): Result<ApiClient.ConfigResponse>

    // ── Integrity & identity ─────────────────────────────────────────────

    /**
     * Fetches the caller's integrity profile (score 0–5, auth type, gate).
     * [deviceId] is the device auto-auth identity.
     */
    suspend fun getIntegrity(deviceId: String): Result<ApiClient.IntegrityResponse>

    /**
     * Fetches the caller's integrity transaction history (paginated).
     */
    suspend fun getIntegrityHistory(
        deviceId: String,
        page: Int = 1,
        pageSize: Int = 20
    ): Result<ApiClient.IntegrityHistoryResponse>

    /**
     * Registers a username/password account, optionally upgrading the
     * device-auth user for [deviceId] (preserving its history).
     */
    suspend fun registerAccount(
        username: String,
        password: String,
        deviceId: String?
    ): Result<ApiClient.AuthResponse>

    /**
     * Logs in with username/password.
     */
    suspend fun login(
        username: String,
        password: String
    ): Result<ApiClient.AuthResponse>

    /**
     * Flags an existing active checkpoint as inaccurate/wrong so a human
     * can review it. The report is prefilled (checkpoint + reporter locked);
     * the user only supplies [reason] and [notes].
     */
    suspend fun flagCheckpoint(
        checkpointId: Long,
        reason: String,
        notes: String,
        deviceId: String
    ): Result<ApiClient.FlagResponse>
}