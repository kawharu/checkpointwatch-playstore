package nz.co.checkpointwatch.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import nz.co.checkpointwatch.data.models.Checkpoint

@Database(entities = [Checkpoint::class], version = 3, exportSchema = false)
abstract class CheckpointDatabase : RoomDatabase() {
    abstract fun checkpointDao(): CheckpointDao

    companion object {
        @Volatile
        private var INSTANCE: CheckpointDatabase? = null

        /**
         * Migration from v1 → v2: adds the `degraded` column introduced in V1.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE checkpoints ADD COLUMN degraded INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * Migration from v2 → v3: adds the `submitterIntegrity` column for the
         * community integrity system. Nullable — existing rows have no submitter
         * score until the next server sync populates it.
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE checkpoints ADD COLUMN submitterIntegrity REAL")
            }
        }

        fun getInstance(context: Context): CheckpointDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): CheckpointDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                CheckpointDatabase::class.java,
                "checkpointwatch_db"
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
        }
    }
}