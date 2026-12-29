package com.doublebasshero.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** Single-row user profile and settings. */
@Serializable
@Entity(tableName = "profile")
data class ProfileEntity(
    @PrimaryKey val id: Int = 0,
    val onboarded: Boolean = false,
    val trueBpm: Int = 100,
    val restDay1: Int = 3,
    val restDay2: Int = 6,
    val programStart: Long = 0,
    val cycleStart: Long = 0,
    val benchmarkUnlocked: Boolean = false,
    val prioritizeWeak: Boolean = true,
    /** Monday (epoch day) of the last week whose end was processed. */
    val lastProcessedWeek: Long = 0,
    /** Monday (epoch day) of the ended week whose review waits for the user, or -1. */
    val pendingReviewWeek: Long = -1,
    /** Reminder minute-of-day per weekday, comma separated, Monday first. */
    val reminderMinutes: String = "1080,1080,1080,1080,1080,1080,1080",
    val missedMinutes: Int = 1260,
    /** Disabled notification types, comma separated. */
    val disabledNotifications: String = "",
    /** No longer used (it switched the end-of-rest cue, gone now that rests start the next set by themselves); kept so the schema stays the same. */
    val restCue: Boolean = true,
    val voicePrompts: Boolean = true,
    /** One-time message shown on Today (e.g. an interrupted session saved as partial). */
    val notice: String = "",
    /** Floor exercises only, for periods without pedals. */
    @ColumnInfo(defaultValue = "0") val noPedals: Boolean = false,
    /** Return date (epoch day) from which the mode is off by itself, or -1. */
    @ColumnInfo(defaultValue = "-1") val noPedalsUntil: Long = -1,
    /** RIGHT, LEFT or NONE: the weaker foot gets an extra Solo Leg pass in the warm-up. */
    /** No longer used (it gave the weaker foot an extra Solo Leg pass); kept so the schema stays the same. */
    @ColumnInfo(defaultValue = "NONE") val weakFoot: String = "NONE",
    /**
     * How saved start BPMs were computed: 1 = below the True BPM so the ramp ended
     * on it (before v0.3), 2 = starting at the True BPM. Rows from rule 1 are
     * shifted once on startup.
     */
    @ColumnInfo(defaultValue = "1") val startRule: Int = 3,
    /** Exercises moved back on their own, encoded by StepBacks.encode (§3.11c). */
    @ColumnInfo(defaultValue = "") val stepBacks: String = "",
    /** In no-pedals mode, one foot at a time (§3.13c). */
    @ColumnInfo(defaultValue = "0") val oneFoot: Boolean = false,
    /** Deload weeks are full rest instead of light sessions (§3.12). */
    @ColumnInfo(defaultValue = "0") val deloadRest: Boolean = false,
    /** Monday (epoch day) the current cycle's deload was moved to, or -1. */
    @ColumnInfo(defaultValue = "-1") val movedDeload: Long = -1,
    /** Mondays (epoch days) of the past deload weeks that were full rest, comma separated. */
    @ColumnInfo(defaultValue = "") val restWeeks: String = "",
    /** Offer the full-body routine (§3.15) on rest days, and after a complete session. */
    @ColumnInfo(defaultValue = "1") val routineRestDays: Boolean = true,
    @ColumnInfo(defaultValue = "1") val routineAfterWorkouts: Boolean = true,
)

@Serializable
@Entity(tableName = "start_bpm", primaryKeys = ["exercise", "dayType"])
data class StartBpmEntity(
    val exercise: String,
    val dayType: String,
    val bpm: Int,
    /** At the cap: how much harder it is played (§3.9b). Reset with the start BPM. */
    @ColumnInfo(defaultValue = "0") val capStage: Int = 0,
)

object SessionStatus {
    const val IN_PROGRESS = "IN_PROGRESS"
    const val COMPLETE = "COMPLETE"
    const val PARTIAL = "PARTIAL"
}

@Serializable
@Entity(tableName = "session")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Epoch day. */
    val date: Long,
    val slot: String,
    val dayType: String,
    val level: Int,
    val deload: Boolean,
    val status: String,
    val startedAt: Long,
    val updatedAt: Long,
    /** Map<Exercise, List<SetResult>> as JSON. */
    val setsJson: String = "{}",
    /** RunnerState JSON while the session is in progress (crash-safe snapshot). */
    val snapshot: String? = null,
    val benchmarkBpm: Int? = null,
    val benchmarkPassed: Boolean? = null,
    /** Comeback tests played in this session: "FLOOR_HEEL_DOWN:1" passed, ":0" not passed; comma separated. */
    @ColumnInfo(defaultValue = "") val comeback: String = "",
    /** Played one foot at a time: left out of reviews, caps and form. */
    @ColumnInfo(defaultValue = "0") val oneFoot: Boolean = false,
)

@Serializable
@Entity(tableName = "week_override")
data class WeekOverrideEntity(
    @PrimaryKey val weekStart: Long,
    /** Epoch days, comma separated. */
    val skipped: String = "",
    val unavailable: String = "",
    /** -1 undecided, 0 declined, 1 accepted. */
    val makeup: Int = -1,
    /** Epoch days, comma separated: the make-up days [makeup] answered. Empty in answers saved before v6. */
    @ColumnInfo(defaultValue = "") val makeupDays: String = "",
)

@Serializable
@Entity(tableName = "level_event")
data class LevelEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: Long,
    val fromLevel: Int,
    val toLevel: Int,
    val trueBpm: Int,
)

/** A rest-day routine done (§3.15): one per day. */
@Serializable
@Entity(tableName = "rest_routine")
data class RestRoutineEntity(
    /** Epoch day. */
    @PrimaryKey val date: Long,
    val routine: String,
    /** Push-ups per round, comma separated; empty = not counted. */
    val pushUps: String,
    /** Seconds of plank per round, the same way. */
    @ColumnInfo(defaultValue = "") val plank: String = "",
)

@Dao
interface TrainingDao {
    @Query("SELECT * FROM profile WHERE id = 0")
    fun profile(): Flow<ProfileEntity?>

    @Query("SELECT * FROM profile WHERE id = 0")
    suspend fun profileNow(): ProfileEntity?

    @Upsert
    suspend fun saveProfile(p: ProfileEntity)

    @Query("SELECT * FROM start_bpm")
    fun startBpms(): Flow<List<StartBpmEntity>>

    @Query("SELECT * FROM start_bpm")
    suspend fun startBpmsNow(): List<StartBpmEntity>

    @Upsert
    suspend fun saveStartBpms(list: List<StartBpmEntity>)

    @Query("DELETE FROM start_bpm")
    suspend fun clearStartBpms()

    @Query("SELECT * FROM session WHERE status != 'IN_PROGRESS' ORDER BY date")
    fun sessions(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM session WHERE status != 'IN_PROGRESS' ORDER BY date")
    suspend fun sessionsNow(): List<SessionEntity>

    @Query("SELECT * FROM session WHERE status = 'IN_PROGRESS' ORDER BY updatedAt DESC LIMIT 1")
    fun inProgress(): Flow<SessionEntity?>

    @Query("SELECT * FROM session WHERE status = 'IN_PROGRESS' ORDER BY updatedAt DESC LIMIT 1")
    suspend fun inProgressNow(): SessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSession(s: SessionEntity): Long

    @Query("DELETE FROM session WHERE id = :id")
    suspend fun deleteSession(id: Long)

    @Query("DELETE FROM session WHERE date = :date AND status != 'IN_PROGRESS'")
    suspend fun deleteSessionsOn(date: Long)

    @Query("SELECT * FROM week_override WHERE weekStart = :weekStart")
    fun override(weekStart: Long): Flow<WeekOverrideEntity?>

    @Query("SELECT * FROM week_override WHERE weekStart = :weekStart")
    suspend fun overrideNow(weekStart: Long): WeekOverrideEntity?

    @Upsert
    suspend fun saveOverride(o: WeekOverrideEntity)

    @Insert
    suspend fun addLevelEvent(e: LevelEventEntity)

    @Query("SELECT * FROM level_event ORDER BY date")
    fun levelEvents(): Flow<List<LevelEventEntity>>

    @Query("SELECT * FROM rest_routine ORDER BY date")
    fun restRoutines(): Flow<List<RestRoutineEntity>>

    @Query("SELECT * FROM rest_routine ORDER BY date")
    suspend fun restRoutinesNow(): List<RestRoutineEntity>

    @Upsert
    suspend fun saveRestRoutine(r: RestRoutineEntity)

    // ---------- backup ----------

    @Query("SELECT * FROM week_override ORDER BY weekStart")
    suspend fun overridesNow(): List<WeekOverrideEntity>

    @Query("SELECT * FROM level_event ORDER BY date")
    suspend fun levelEventsNow(): List<LevelEventEntity>

    @Query("DELETE FROM session")
    suspend fun clearSessions()

    @Query("DELETE FROM week_override")
    suspend fun clearOverrides()

    @Query("DELETE FROM level_event")
    suspend fun clearLevelEvents()

    @Query("DELETE FROM rest_routine")
    suspend fun clearRestRoutines()

    /** Replaces everything with [b], all or nothing. */
    @Transaction
    suspend fun restore(b: Backup) {
        clearStartBpms()
        clearSessions()
        clearOverrides()
        clearLevelEvents()
        clearRestRoutines()
        saveProfile(b.profile)
        saveStartBpms(b.startBpms)
        b.sessions.forEach { saveSession(it) }
        b.overrides.forEach { saveOverride(it) }
        b.levelEvents.forEach { addLevelEvent(it) }
        b.restRoutines.forEach { saveRestRoutine(it) }
    }
}

@Database(
    entities = [ProfileEntity::class, StartBpmEntity::class, SessionEntity::class, WeekOverrideEntity::class, LevelEventEntity::class, RestRoutineEntity::class],
    version = DbhDatabase.VERSION,
    exportSchema = true,
)
abstract class DbhDatabase : RoomDatabase() {
    abstract fun dao(): TrainingDao

    companion object {
        const val VERSION = 12

        /** v2: no-pedals mode. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profile ADD COLUMN noPedals INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE profile ADD COLUMN noPedalsUntil INTEGER NOT NULL DEFAULT -1")
            }
        }

        /** v3: weaker foot for the warm-up. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profile ADD COLUMN weakFoot TEXT NOT NULL DEFAULT 'NONE'")
            }
        }

        /** v4: start BPM rule version (existing rows were computed with rule 1). */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profile ADD COLUMN startRule INTEGER NOT NULL DEFAULT 1")
            }
        }

        /** v5: per-exercise step backs and comeback test results. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profile ADD COLUMN stepBacks TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE session ADD COLUMN comeback TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v6: the make-up days an answer was given for. */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE week_override ADD COLUMN makeupDays TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v7: cap stages next to the start BPMs. */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE start_bpm ADD COLUMN capStage INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v8: one foot at a time in no-pedals mode. */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profile ADD COLUMN oneFoot INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE session ADD COLUMN oneFoot INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v9: deload weeks as full rest, and moved to another week. */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profile ADD COLUMN deloadRest INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE profile ADD COLUMN movedDeload INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE profile ADD COLUMN restWeeks TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v10: rest-day routines done. */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `rest_routine` (`date` INTEGER NOT NULL, `routine` TEXT NOT NULL, `pushUps` TEXT NOT NULL, PRIMARY KEY(`date`))")
            }
        }

        /** v11: when to offer the routine. Its rest-day reminder, off until now, goes on with it. */
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profile ADD COLUMN routineRestDays INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE profile ADD COLUMN routineAfterWorkouts INTEGER NOT NULL DEFAULT 1")
                db.execSQL("UPDATE profile SET disabledNotifications = TRIM(REPLACE(',' || disabledNotifications || ',', ',REST_DAY,', ','), ',')")
            }
        }

        /** v12: seconds of plank held. */
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE rest_routine ADD COLUMN plank TEXT NOT NULL DEFAULT ''")
            }
        }

        fun create(context: Context): DbhDatabase =
            Room.databaseBuilder(context, DbhDatabase::class.java, "dbh.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12)
                .build()
    }
}
