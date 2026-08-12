package nz.co.checkpointwatch.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import nz.co.checkpointwatch.data.models.Checkpoint

@Dao
interface CheckpointDao {
    @Query("SELECT * FROM checkpoints WHERE isActive = 1 ORDER BY createdAt DESC")
    fun getActiveCheckpoints(): Flow<List<Checkpoint>>

    @Query("SELECT * FROM checkpoints WHERE id = :id")
    suspend fun getById(id: Long): Checkpoint?

    @Insert
    suspend fun insert(checkpoint: Checkpoint): Long

    @Update
    suspend fun update(checkpoint: Checkpoint)

    @Query("UPDATE checkpoints SET isActive = 0 WHERE id = :id")
    suspend fun deactivate(id: Long)

    @Query("DELETE FROM checkpoints WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM checkpoints WHERE isActive = 1 ORDER BY createdAt DESC")
    suspend fun getActiveCheckpointsList(): List<Checkpoint>

    @Query("SELECT COUNT(*) FROM checkpoints WHERE isActive = 1")
    suspend fun getActiveCount(): Int

    /** Deactivates the [limit] oldest active checkpoints (by createdAt). */
    @Query("UPDATE checkpoints SET isActive = 0 WHERE id IN (SELECT id FROM checkpoints WHERE isActive = 1 ORDER BY createdAt ASC LIMIT :limit)")
    suspend fun deactivateOldest(limit: Int)

    @Query("DELETE FROM checkpoints")
    suspend fun deleteAll()
}