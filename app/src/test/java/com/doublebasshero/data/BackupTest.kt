package com.doublebasshero.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.doublebasshero.engine.Exercise
import com.doublebasshero.engine.FormRating
import com.doublebasshero.engine.SetResult
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

// A plain Application: the app's own would open the database first.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var db: DbhDatabase? = null

    private fun open() = DbhDatabase.create(context).also { db = it }

    @After fun close() {
        db?.close()
        context.deleteDatabase("dbh.db")
    }

    private val today = LocalDate.of(2026, 12, 27)
    private val sets = mapOf(Exercise.FLOOR_HIP to listOf(SetResult(112, FormRating.CLEAN, 2), SetResult(114, FormRating.SHAKY)))
    private val profile = ProfileEntity(onboarded = true, trueBpm = 117, programStart = today.epoch() - 60, cycleStart = today.epoch() - 20, oneFoot = true, noPedals = true)
    private fun session(date: Long, status: String = SessionStatus.COMPLETE) = SessionEntity(
        date = date, slot = "SPEED", dayType = "SPEED", level = 4, deload = false, status = status, startedAt = 1, updatedAt = 2, setsJson = encodeSets(sets),
    )

    private suspend fun fill(dao: TrainingDao) {
        dao.saveProfile(profile)
        dao.saveStartBpms(listOf(StartBpmEntity("FLOOR_HIP", "SPEED", 118, 1)))
        dao.saveSession(session(today.epoch() - 3))
        dao.saveSession(session(today.epoch() - 2, SessionStatus.PARTIAL))
        dao.saveSession(session(today.epoch(), SessionStatus.IN_PROGRESS))
        dao.saveOverride(WeekOverrideEntity(today.epoch() - 6, skipped = "${today.epoch() - 1}"))
        dao.addLevelEvent(LevelEventEntity(date = today.epoch() - 30, fromLevel = 3, toLevel = 4, trueBpm = 110))
        dao.saveRestRoutine(RestRoutineEntity(today.epoch() - 4, "A", "3,3", "30,25"))
    }

    @Test fun `updating from version 9 keeps the data`() = runBlocking {
        val schema = json.parseToJsonElement(File("schemas/com.doublebasshero.data.DbhDatabase/9.json").readText()).jsonObject.getValue("database").jsonObject
        val file = context.getDatabasePath("dbh.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            schema.getValue("entities").jsonArray.map { it.jsonObject }.forEach {
                old.execSQL(it.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", it.getValue("tableName").jsonPrimitive.content))
            }
            schema.getValue("setupQueries").jsonArray.forEach { old.execSQL(it.jsonPrimitive.content) }
            old.execSQL(
                "INSERT INTO profile (id, onboarded, trueBpm, restDay1, restDay2, programStart, cycleStart, benchmarkUnlocked, prioritizeWeak, lastProcessedWeek, " +
                    "pendingReviewWeek, reminderMinutes, missedMinutes, disabledNotifications, restCue, voicePrompts, notice, startRule, oneFoot) " +
                    "VALUES (0, 1, 117, 3, 6, 20000, 20000, 0, 1, 20000, -1, '1080,1080,1080,1080,1080,1080,1080', 1260, 'MISSED_SESSION,REST_DAY,CYCLE', 1, 1, '', 3, 1)",
            )
            old.execSQL("INSERT INTO start_bpm VALUES ('FLOOR_HIP', 'SPEED', 118, 1)")
            old.execSQL(
                "INSERT INTO session (date, slot, dayType, level, deload, status, startedAt, updatedAt, setsJson) VALUES (20440, 'SPEED', 'SPEED', 4, 0, 'COMPLETE', 1, 2, ?)",
                arrayOf(encodeSets(sets)),
            )
            old.version = 9
        }
        val dao = open().dao()
        val p = dao.profileNow()!!
        assertEquals(117, p.trueBpm)
        assertTrue(p.oneFoot)
        assertTrue(p.routineRestDays && p.routineAfterWorkouts)
        assertEquals("MISSED_SESSION,CYCLE", p.disabledNotifications, "only the rest-day reminder goes on")
        assertEquals(listOf(StartBpmEntity("FLOOR_HIP", "SPEED", 118, 1)), dao.startBpmsNow())
        assertEquals(sets, decodeSets(dao.sessionsNow().single().setsJson))
        assertEquals(emptyList(), dao.restRoutinesNow())
        dao.saveRestRoutine(RestRoutineEntity(20450, "A", "3,3"))
        assertEquals(1, dao.restRoutinesNow().size)
    }

    @Test fun `a backup brings everything back`() = runBlocking {
        val dao = open().dao()
        fill(dao)
        val saved = Backups.create(dao, today)
        val text = Backups.encode(saved)
        assertEquals(2, saved.sessions.size, "the session in progress is left out")
        // Something else on the phone, which the import replaces.
        dao.saveProfile(profile.copy(trueBpm = 60))
        dao.saveSession(session(today.epoch() - 10))
        dao.saveStartBpms(listOf(StartBpmEntity("PEDAL_NORMAL", "HYBRID", 60)))
        dao.saveRestRoutine(RestRoutineEntity(today.epoch(), "B", ""))
        dao.restore(Backups.decode(text))
        assertEquals(saved, Backups.create(dao, today))
        assertEquals(null, dao.inProgressNow())
    }

    @Test fun `wrong files are refused`() = runBlocking {
        val dao = open().dao()
        fill(dao)
        val b = Backups.create(dao, today)
        fun refused(text: String) = assertFailsWith<BackupException> { Backups.decode(text) }
        refused("")
        refused("{}")
        refused(Backups.encode(b).dropLast(40))
        refused(Backups.encode(b.copy(app = "other")))
        refused(Backups.encode(b.copy(version = DbhDatabase.VERSION + 1)))
        refused(Backups.encode(b.copy(startBpms = listOf(StartBpmEntity("NOPE", "SPEED", 100)))))
        refused(Backups.encode(b.copy(sessions = listOf(session(1).copy(setsJson = "nope")))))
        refused(Backups.encode(b.copy(profile = profile.copy(reminderMinutes = "1"))))
        Unit
    }
}
