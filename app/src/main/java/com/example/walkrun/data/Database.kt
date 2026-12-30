package com.example.walkrun.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkoutDao {
    @Insert
    suspend fun insertWorkout(workout: WorkoutEntity): Long

    @Insert
    suspend fun insertPoints(points: List<TrackPointEntity>)

    @Update
    suspend fun updateWorkout(workout: WorkoutEntity)

    @Update
    suspend fun updatePoints(points: List<TrackPointEntity>)

    @Query("SELECT * FROM workouts ORDER BY startTime DESC")
    fun observeAll(): Flow<List<WorkoutEntity>>

    @Query("SELECT * FROM workouts WHERE id = :id")
    suspend fun getWorkout(id: Long): WorkoutEntity?

    // Order of recording. The GPS time (column "time") can go backwards on some devices.
    @Query("SELECT * FROM track_points WHERE workoutId = :id ORDER BY id")
    suspend fun getPoints(id: Long): List<TrackPointEntity>

    /** Where the last [limit] workouts started. */
    @Query("SELECT * FROM track_points WHERE id IN (SELECT MIN(id) FROM track_points GROUP BY workoutId ORDER BY workoutId DESC LIMIT :limit)")
    suspend fun lastStarts(limit: Int): List<TrackPointEntity>

    @Query(
        "SELECT * FROM workouts WHERE type = :type AND id != :excludeId AND startTime < :before " +
            "AND distanceM >= :minM ORDER BY startTime DESC LIMIT 1"
    )
    suspend fun previousOfType(type: String, excludeId: Long, before: Long, minM: Double): WorkoutEntity?

    @Query(
        "SELECT * FROM workouts WHERE (id = :routeId OR routeId = :routeId) AND id != :excludeId " +
            "AND startTime < :before AND distanceM >= :minM ORDER BY startTime DESC LIMIT 1"
    )
    suspend fun previousOnRoute(routeId: Long, excludeId: Long, before: Long, minM: Double): WorkoutEntity?

    /** Workouts of one type that started in [from, before). Newest first. */
    @Query(
        "SELECT * FROM workouts WHERE type = :type AND startTime >= :from AND startTime < :before " +
            "ORDER BY startTime DESC"
    )
    suspend fun history(type: String, from: Long, before: Long): List<WorkoutEntity>

    @Query("SELECT * FROM workouts ORDER BY startTime")
    suspend fun allOnce(): List<WorkoutEntity>

    @Query("SELECT * FROM workouts WHERE type = :type")
    suspend fun ofType(type: String): List<WorkoutEntity>

    @Query("SELECT * FROM workouts WHERE bestsDone = 0")
    suspend fun withoutBests(): List<WorkoutEntity>

    /** All workouts that started in [from, before). Oldest first. */
    @Query("SELECT * FROM workouts WHERE startTime >= :from AND startTime < :before ORDER BY startTime")
    suspend fun between(from: Long, before: Long): List<WorkoutEntity>

    /** Sets the title of every workout on the route that starts with workout [rootId]. */
    @Query("UPDATE workouts SET title = :title WHERE id = :rootId OR routeId = :rootId")
    suspend fun setRouteTitle(rootId: Long, title: String?)

    @Query("DELETE FROM workouts WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert
    suspend fun insertSegment(s: SegmentEntity): Long

    @Query("SELECT * FROM route_segments ORDER BY createdAt")
    fun observeSegments(): Flow<List<SegmentEntity>>

    @Query("SELECT * FROM route_segments ORDER BY createdAt")
    suspend fun segmentsOnce(): List<SegmentEntity>

    @Query("DELETE FROM route_segments WHERE id = :id")
    suspend fun deleteSegment(id: Long)

    @Insert
    suspend fun insertShoe(s: ShoeEntity): Long

    @Update
    suspend fun updateShoe(s: ShoeEntity)

    @Query("SELECT * FROM shoes ORDER BY retired, addedAt DESC")
    fun observeShoes(): Flow<List<ShoeEntity>>

    @Query("SELECT * FROM shoes WHERE id = :id")
    suspend fun getShoe(id: Long): ShoeEntity?

    @Query("SELECT shoeId, SUM(distanceM) AS meters FROM workouts WHERE shoeId IS NOT NULL GROUP BY shoeId")
    fun observeShoeTotals(): Flow<List<ShoeTotal>>

    @Query("SELECT COALESCE(SUM(distanceM), 0) FROM workouts WHERE shoeId = :shoeId")
    suspend fun shoeMeters(shoeId: Long): Double

    @Query("UPDATE workouts SET shoeId = :shoeId WHERE id = :workoutId")
    suspend fun setWorkoutShoe(workoutId: Long, shoeId: Long?)

    @Query("UPDATE workouts SET shoeId = NULL WHERE shoeId = :shoeId")
    suspend fun clearShoe(shoeId: Long)

    @Query("DELETE FROM shoes WHERE id = :id")
    suspend fun deleteShoe(id: Long)

    @Insert
    suspend fun insertPlannedRoute(r: PlannedRouteEntity): Long

    @Query("SELECT * FROM planned_routes ORDER BY pinned DESC, createdAt DESC")
    fun observePlannedRoutes(): Flow<List<PlannedRouteEntity>>

    @Query("SELECT * FROM planned_routes WHERE id = :id")
    suspend fun getPlannedRoute(id: Long): PlannedRouteEntity?

    @Query("UPDATE planned_routes SET pinned = :pinned WHERE id = :id")
    suspend fun setPlannedRoutePinned(id: Long, pinned: Boolean)

    @Query("DELETE FROM planned_routes WHERE id = :id")
    suspend fun deletePlannedRoute(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putWeights(l: List<WeightEntity>)

    @Query("SELECT * FROM weights WHERE hidden = 0 ORDER BY day")
    fun observeWeights(): Flow<List<WeightEntity>>

    @Query("SELECT * FROM weights ORDER BY day")
    suspend fun allWeights(): List<WeightEntity>

    @Query("SELECT * FROM weights WHERE hidden = 0 ORDER BY day DESC LIMIT 1")
    suspend fun lastWeight(): WeightEntity?
}

@Database(
    entities = [WorkoutEntity::class, TrackPointEntity::class, SegmentEntity::class, ShoeEntity::class, PlannedRouteEntity::class,
        WeightEntity::class],
    version = 10,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun workoutDao(): WorkoutDao

    companion object {
        /** Version 2: route title. Existing workouts are kept. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE workouts ADD COLUMN title TEXT")
            }
        }

        /** Version 3: best times and personal records. The values are filled in later from the points. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("best1kMs", "best5kMs", "best10kMs", "bestHalfMs").forEach {
                    db.execSQL("ALTER TABLE workouts ADD COLUMN $it INTEGER")
                }
                db.execSQL("ALTER TABLE workouts ADD COLUMN bestsDone INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE workouts ADD COLUMN newRecords TEXT")
            }
        }

        /** Version 4: route segments (the times on them are calculated from the points, not stored). */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS route_segments (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, " +
                        "startLat REAL NOT NULL, startLon REAL NOT NULL, endLat REAL NOT NULL, endLon REAL NOT NULL, " +
                        "lengthM REAL NOT NULL, createdAt INTEGER NOT NULL)"
                )
            }
        }

        /** Version 5: shoes, and the shoe of each workout. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS shoes (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, limitKm REAL NOT NULL, " +
                        "retired INTEGER NOT NULL, addedAt INTEGER NOT NULL)"
                )
                db.execSQL("ALTER TABLE workouts ADD COLUMN shoeId INTEGER")
            }
        }

        /** Version 6: heart rate, and planned routes. */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE track_points ADD COLUMN heartRate INTEGER")
                db.execSQL("ALTER TABLE workouts ADD COLUMN avgHr INTEGER")
                db.execSQL("ALTER TABLE workouts ADD COLUMN maxHr INTEGER")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS planned_routes (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, pointsText TEXT NOT NULL, " +
                        "lengthM REAL NOT NULL, createdAt INTEGER NOT NULL)"
                )
            }
        }

        /** Version 7: weather at the start of the workout. Older workouts have none. */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE workouts ADD COLUMN tempC REAL")
                db.execSQL("ALTER TABLE workouts ADD COLUMN feelsC REAL")
                db.execSQL("ALTER TABLE workouts ADD COLUMN humidity INTEGER")
                db.execSQL("ALTER TABLE workouts ADD COLUMN windKmh REAL")
                db.execSQL("ALTER TABLE workouts ADD COLUMN weatherCode INTEGER")
            }
        }

        /** Version 8: a planned route can be pinned to the top of the list. */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE planned_routes ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Version 9: the stops and the destination of a planned route, to calculate a new way to them. */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE planned_routes ADD COLUMN targetsText TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE planned_routes ADD COLUMN onStreets INTEGER NOT NULL DEFAULT 1")
            }
        }

        /** Version 10: the weight log. */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS weights (" +
                        "day INTEGER NOT NULL, kg REAL NOT NULL, source TEXT, timeMs INTEGER NOT NULL, " +
                        "savedAt INTEGER NOT NULL, hidden INTEGER NOT NULL, PRIMARY KEY(day))"
                )
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "walkrun.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
                .build()
    }
}
