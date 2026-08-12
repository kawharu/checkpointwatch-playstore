package nz.co.checkpointwatch.network

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nz.co.checkpointwatch.data.models.Checkpoint
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

object ApiClient : CheckpointApi {
    private const val BASE_URL = "https://api.sevenkoapps.store"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()

    data class CheckpointsResponse(val checkpoints: List<Checkpoint>)
    data class CheckpointResponse(val checkpoint: Checkpoint)

    /** Structured error body returned by the backend (e.g. INTEGRITY_GATE). */
    data class ApiError(
        val error: String?,
        val code: String?,
        val integrity: Double?
    )

    data class StatusResponse(val status: String, val timestamp: Long)

    data class DebugResponse(
        val serverOnline: Boolean,
        val lastApiRequestHandlerTime: Long?,
        val lastApiSuccessTime: Long?,
        val lastApiError: String?,
        val checkpointCount: Int
    )

    // ── Integrity & identity response types ───────────────────────────────

    data class IntegrityResponse(
        val userId: Long?,
        val integrity: Double?,
        val authType: String?,
        val username: String?,
        val gate: Double?
    )

    data class IntegrityLedgerEntry(
        val id: Long?,
        val delta: Double?,
        val reason: String?,
        val checkpoint_id: Long?,
        val created_at: Long?
    )

    data class IntegrityHistoryResponse(
        val history: List<IntegrityLedgerEntry>?,
        val page: Int?,
        val pageSize: Int?,
        val total: Int?,
        val currentIntegrity: Double?
    )

    data class AuthResponse(
        val user: AuthUser?,
        val error: String?
    )

    data class AuthUser(
        val id: Long?,
        val username: String?,
        val integrity: Double?
    )

    data class FlagResponse(
        val flag: JsonObject?,
        val error: String?
    )

    /** Shared JSON response type for parsing the server response. */
    private val checkpointListType = object : TypeToken<List<Checkpoint>>() {}.type

    override suspend fun healthCheck(): Boolean = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$BASE_URL/health")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Fetches checkpoints from the server.
     *
     * Handles two response formats: a raw JSON array `[...]` or a wrapped
     * object `{"checkpoints": [...]}` for backward compatibility.
     */
    override suspend fun getCheckpoints(
        lat: Double?,
        lng: Double?,
        radiusKm: Double?
    ): Result<List<Checkpoint>> = withContext(Dispatchers.IO) {
        try {
            val url = buildString {
                append("$BASE_URL/api/checkpoints")
                if (lat != null && lng != null && radiusKm != null) {
                    append("?lat=$lat&lng=$lng&radius=$radiusKm")
                }
            }
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(java.io.IOException("HTTP ${response.code}"))
                }
                val body = response.body?.string()
                    ?: return@withContext Result.success(emptyList())

                Result.success(parseCheckpoints(body))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Attempts to parse [body] as a wrapped object first, then falls back
     * to a raw JSON array.  Returns an empty list when neither works.
     */
    private fun parseCheckpoints(body: String): List<Checkpoint> {
        // Try wrapped object format: {"checkpoints": [...]}
        val wrapped = gson.fromJson(body, CheckpointsResponse::class.java)
        if (wrapped != null && wrapped.checkpoints.isNotEmpty()) {
            return wrapped.checkpoints
        }
        // Try raw array format: [...]
        val list: List<Checkpoint>? = gson.fromJson(body, checkpointListType)
        return list ?: emptyList()
    }

    override suspend fun reportCheckpoint(
        type: String,
        latitude: Double,
        longitude: Double,
        description: String,
        deviceId: String?
    ): Result<Checkpoint> = withContext(Dispatchers.IO) {
        try {
            val json = gson.toJson(mapOf(
                "type" to type,
                "latitude" to latitude,
                "longitude" to longitude,
                "description" to description,
                "deviceId" to deviceId
            ))
            val request = Request.Builder()
                .url("$BASE_URL/api/checkpoints")
                .post(json.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    // Surface the gate error (and any structured error) to the caller.
                    val apiError = runCatching { gson.fromJson(body, ApiError::class.java) }.getOrNull()
                    val message = apiError?.error
                        ?: "HTTP ${response.code}"
                    return@withContext Result.failure(
                        IntegrityGateException(message, apiError?.code, apiError?.integrity)
                    )
                }
                val parsed = runCatching {
                    gson.fromJson(body, CheckpointResponse::class.java).checkpoint
                }.getOrNull()
                    ?: return@withContext Result.failure(java.io.IOException("Invalid response"))
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun removeCheckpoint(id: Long): Boolean = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$BASE_URL/api/checkpoints/$id")
                .delete()
                .build()
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Fetches debug/status info from the server, including connection
     * status, last sync time, and error state.
     */
    override suspend fun getDebugInfo(): DebugResponse? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$BASE_URL/api/debug")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: return@withContext null
                gson.fromJson(body, DebugResponse::class.java)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Registers this device's FCM push token with the backend so the
     * server knows where to send checkpoint-created notifications.
     */
    override suspend fun registerFcmToken(token: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val json = gson.toJson(mapOf("token" to token))
            val request = Request.Builder()
                .url("$BASE_URL/api/fcm/register")
                .post(json.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        } catch (_: Exception) {
            false
        }
    }


    data class ConfigResponse(
        val killSwitch: Boolean,
        val features: Map<String, Boolean>,
        val message: String
    )

    override suspend fun getConfig(deviceId: String?): Result<ConfigResponse> = withContext(Dispatchers.IO) {
        try {
            val url = if (deviceId.isNullOrBlank()) {
                "$BASE_URL/api/config"
            } else {
                "$BASE_URL/api/config?device_id=${java.net.URLEncoder.encode(deviceId, "UTF-8")}"
            }
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(java.io.IOException("HTTP ${response.code}"))
                }
                val body = response.body?.string()
                    ?: return@withContext Result.failure(java.io.IOException("Empty body"))
                val config = gson.fromJson(body, ConfigResponse::class.java)
                Result.success(config)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ── Integrity & identity ─────────────────────────────────────────────

    override suspend fun getIntegrity(deviceId: String): Result<IntegrityResponse> =
        withContext(Dispatchers.IO) {
            try {
                val url = "$BASE_URL/api/integrity?device_id=${java.net.URLEncoder.encode(deviceId, "UTF-8")}"
                val request = Request.Builder().url(url).get().build()
                client.newCall(request).execute().use { response ->
                    val body = response.body?.string() ?: ""
                    if (!response.isSuccessful) {
                        val apiError = runCatching { gson.fromJson(body, ApiError::class.java) }.getOrNull()
                        return@withContext Result.failure(
                            java.io.IOException(apiError?.error ?: "HTTP ${response.code}")
                        )
                    }
                    val parsed = runCatching { gson.fromJson(body, IntegrityResponse::class.java) }.getOrNull()
                        ?: return@withContext Result.failure(java.io.IOException("Invalid response"))
                    Result.success(parsed)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun getIntegrityHistory(
        deviceId: String,
        page: Int,
        pageSize: Int
    ): Result<IntegrityHistoryResponse> = withContext(Dispatchers.IO) {
        try {
            val url = "$BASE_URL/api/integrity/history?device_id=${java.net.URLEncoder.encode(deviceId, "UTF-8")}" +
                "&page=$page&page_size=$pageSize"
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    val apiError = runCatching { gson.fromJson(body, ApiError::class.java) }.getOrNull()
                    return@withContext Result.failure(
                        java.io.IOException(apiError?.error ?: "HTTP ${response.code}")
                    )
                }
                val parsed = runCatching { gson.fromJson(body, IntegrityHistoryResponse::class.java) }.getOrNull()
                    ?: return@withContext Result.failure(java.io.IOException("Invalid response"))
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun registerAccount(
        username: String,
        password: String,
        deviceId: String?
    ): Result<AuthResponse> = withContext(Dispatchers.IO) {
        try {
            val json = gson.toJson(mapOf(
                "username" to username,
                "password" to password,
                "deviceId" to deviceId
            ))
            val request = Request.Builder()
                .url("$BASE_URL/api/auth/register")
                .post(json.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                val parsed = runCatching { gson.fromJson(body, AuthResponse::class.java) }.getOrNull()
                if (!response.isSuccessful) {
                    val message = parsed?.error ?: "HTTP ${response.code}"
                    return@withContext Result.failure(java.io.IOException(message))
                }
                Result.success(parsed ?: AuthResponse(null, "Invalid response"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun login(
        username: String,
        password: String
    ): Result<AuthResponse> = withContext(Dispatchers.IO) {
        try {
            val json = gson.toJson(mapOf(
                "username" to username,
                "password" to password
            ))
            val request = Request.Builder()
                .url("$BASE_URL/api/auth/login")
                .post(json.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                val parsed = runCatching { gson.fromJson(body, AuthResponse::class.java) }.getOrNull()
                if (!response.isSuccessful) {
                    val message = parsed?.error ?: "HTTP ${response.code}"
                    return@withContext Result.failure(java.io.IOException(message))
                }
                Result.success(parsed ?: AuthResponse(null, "Invalid response"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun flagCheckpoint(
        checkpointId: Long,
        reason: String,
        notes: String,
        deviceId: String
    ): Result<FlagResponse> = withContext(Dispatchers.IO) {
        try {
            val json = gson.toJson(mapOf(
                "reason" to reason,
                "notes" to notes,
                "deviceId" to deviceId
            ))
            val request = Request.Builder()
                .url("$BASE_URL/api/checkpoints/$checkpointId/flag")
                .post(json.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                val parsed = runCatching { gson.fromJson(body, FlagResponse::class.java) }.getOrNull()
                if (!response.isSuccessful) {
                    val message = parsed?.error ?: "HTTP ${response.code}"
                    return@withContext Result.failure(java.io.IOException(message))
                }
                Result.success(parsed ?: FlagResponse(null, "Invalid response"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

/**
 * Thrown when a checkpoint submission is blocked by the integrity gate
 * (integrity < 0.9). Carries the backend's error [code] and the caller's
 * current [integrity] so the UI can show a helpful message.
 */
class IntegrityGateException(
    message: String,
    val code: String? = null,
    val integrity: Double? = null
) : java.io.IOException(message)