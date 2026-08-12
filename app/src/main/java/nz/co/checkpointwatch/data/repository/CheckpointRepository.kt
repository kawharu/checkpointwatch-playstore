package nz.co.checkpointwatch.data.repository

import android.content.Context
import kotlinx.coroutines.flow.Flow
import nz.co.checkpointwatch.data.db.CheckpointDatabase
import nz.co.checkpointwatch.data.models.Checkpoint
import nz.co.checkpointwatch.network.ApiClient
import nz.co.checkpointwatch.network.CheckpointApi

class CheckpointRepository(
    context: Context,
    private val api: CheckpointApi = ApiClient
) {
    private val dao = CheckpointDatabase.getInstance(context).checkpointDao()

    /**
     * Hard cap on the number of active checkpoints kept locally. Prevents
     * the Room database from growing unbounded (was a P2 backlog item).
     * When exceeded, the oldest checkpoints are soft-deleted (deactivated)
     * rather than removed, so the UI stays lean while history is preserved.
     */
    companion object {
        const val MAX_LOCAL_CHECKPOINTS = 500
    }

    val activeCheckpoints: Flow<List<Checkpoint>> = dao.getActiveCheckpoints()

    suspend fun getActiveCheckpointsList(): List<Checkpoint> {
        return dao.getActiveCheckpointsList()
    }

    /**
     * Adds a checkpoint locally, then syncs to the server.
     *
     * Returns the local Room ID of the newly inserted checkpoint wrapped in
     * a [Result]. The server sync is fire-and-forget — the server assigns
     * its own ID — so a network failure here does not roll back the local
     * insert, but it is surfaced so the caller can inform the user.
     *
     * If the server blocks the submission (integrity gate), the local insert
     * is rolled back and the failure (an [IntegrityGateException]) is returned.
     */
    suspend fun addCheckpoint(checkpoint: Checkpoint, deviceId: String?): Result<Long> {
        return try {
            val localId = dao.insert(checkpoint)
            // Sync to server (fire-and-forget — the server will assign its own ID).
            val result = api.reportCheckpoint(
                type = checkpoint.type,
                latitude = checkpoint.latitude,
                longitude = checkpoint.longitude,
                description = checkpoint.description,
                deviceId = deviceId
            )
            result.exceptionOrNull()?.let { e ->
                // Roll back the local insert if the server rejected the report
                // (integrity gate) so we don't keep a phantom local checkpoint.
                dao.deleteById(localId)
                return Result.failure(e)
            }
            Result.success(localId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun removeCheckpoint(id: Long): Result<Unit> {
        return try {
            dao.deleteById(id)
            api.removeCheckpoint(id)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Syncs from the server, matching checkpoints by (lat, lng, type)
     * rather than by ID, because the server and local Room databases
     * use independent auto-increment sequences.
     *
     * Strategy:
     * 1. Fetch all active checkpoints from the server.
     * 2. For each server checkpoint, check if a matching local checkpoint
     *    exists (same lat/lng/type within a reasonable tolerance).
     * 3. Insert new ones; deactivate local ones that no longer exist on the server.
     *
     * Returns a [Result] so the ViewModel can surface sync failures instead
     * of silently swallowing them. A transient network/HTTP/parse error
     * returns `Result.failure` and does NOT wipe the local cache.
     */
    suspend fun syncFromServer(): Result<Unit> {
        // Pull from server; skip reconcile on network/HTTP/parse error so
        // a transient failure doesn't wipe the local cache.
        val serverCheckpoints = api.getCheckpoints().getOrElse { return Result.failure(it) }

        return try {
            val localCheckpoints = dao.getActiveCheckpointsList()

            // Index local checkpoints by (lat, lng, type) for fast lookup.
            val localByKey = mutableMapOf<String, MutableList<Checkpoint>>()
            for (cp in localCheckpoints) {
                val key = locationKey(cp.latitude, cp.longitude, cp.type)
                localByKey.getOrPut(key) { mutableListOf() }.add(cp)
            }

            val matchedLocalIds = mutableSetOf<Long>()

            for (serverCp in serverCheckpoints) {
                val key = locationKey(serverCp.latitude, serverCp.longitude, serverCp.type)
                val candidates = localByKey[key]

                val existing = candidates?.firstOrNull { localCp ->
                    // Match by approximate time (within 5 minutes) to avoid
                    // false positives when multiple reports exist at the same location.
                    val timeDiff = localCp.createdAt - serverCp.createdAt
                    kotlin.math.abs(timeDiff) <= 300_000L
                }

                if (existing == null) {
                    // New checkpoint from the server — insert locally.
                    dao.insert(serverCp)
                } else {
                    matchedLocalIds.add(existing.id)
                    // Update the server's description if it's richer.
                    if (serverCp.description.isNotEmpty() && existing.description != serverCp.description) {
                        dao.update(
                            existing.copy(
                                description = serverCp.description,
                                degraded = serverCp.degraded
                            )
                        )
                    }
                }
            }

            // Hard delete local checkpoints that no longer exist on the server.
            for (local in localCheckpoints) {
                if (local.id !in matchedLocalIds) {
                    dao.deleteById(local.id)
                }
            }

            // Retention cap: keep the newest MAX_LOCAL_CHECKPOINTS active,
            // soft-deactivate the oldest so the DB doesn't grow unbounded.
            enforceRetentionCap()

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Builds a stable key for matching checkpoints by location + type. */
    private fun locationKey(lat: Double, lng: Double, type: String): String {
        // Round to 3 decimal places (~110 m precision) to absorb tiny GPS
        // differences between the reporting device and the server's record.
        val roundedLat = "%.3f".format(lat)
        val roundedLng = "%.3f".format(lng)
        return "$roundedLat,$roundedLng,$type"
    }

    /**
     * Keeps the local DB bounded: if active checkpoints exceed
     * [MAX_LOCAL_CHECKPOINTS], deactivates the oldest ones (by createdAt)
     * until the cap is satisfied. Deactivation is soft — data is preserved
     * in the DB, just filtered out of the active query.
     */
    private suspend fun enforceRetentionCap() {
        val count = dao.getActiveCount()
        if (count <= MAX_LOCAL_CHECKPOINTS) return
        // Deactivate the oldest (count - cap) checkpoints.
        dao.deactivateOldest(count - MAX_LOCAL_CHECKPOINTS)
    }
}