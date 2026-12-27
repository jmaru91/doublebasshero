package com.doublebasshero.data

import com.doublebasshero.engine.DayType
import com.doublebasshero.engine.Exercise
import com.doublebasshero.engine.SetResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import java.time.LocalDate

/**
 * Everything the app stores, as one JSON file (§6.10). Only an unfinished session is left out.
 * Fields added by later versions get their defaults when an older file is read.
 */
@Serializable
data class Backup(
    val app: String,
    /** Database version that wrote the file. */
    val version: Int,
    /** Epoch day. */
    val exportedOn: Long,
    val profile: ProfileEntity,
    val startBpms: List<StartBpmEntity>,
    val sessions: List<SessionEntity>,
    val overrides: List<WeekOverrideEntity>,
    val levelEvents: List<LevelEventEntity>,
    val restRoutines: List<RestRoutineEntity> = emptyList(),
) {
    val date: LocalDate get() = day(exportedOn)
}

class BackupException(message: String) : Exception(message)

object Backups {
    private const val APP = "com.doublebasshero"
    private val setsSerializer = MapSerializer(Exercise.serializer(), ListSerializer(SetResult.serializer()))

    fun fileName(date: LocalDate): String = "double-bass-hero-$date.json"

    suspend fun create(dao: TrainingDao, today: LocalDate): Backup {
        val profile = dao.profileNow()?.takeIf { it.onboarded } ?: throw BackupException("There's nothing to save yet.")
        return Backup(
            app = APP, version = DbhDatabase.VERSION, exportedOn = today.epoch(), profile = profile,
            startBpms = dao.startBpmsNow(), sessions = dao.sessionsNow(), overrides = dao.overridesNow(),
            levelEvents = dao.levelEventsNow(), restRoutines = dao.restRoutinesNow(),
        )
    }

    fun encode(b: Backup): String = json.encodeToString(Backup.serializer(), b)

    /** Reads and checks a file completely, before anything on the phone is replaced. */
    fun decode(text: String): Backup {
        val b = runCatching { json.decodeFromString(Backup.serializer(), text) }.getOrNull()
        if (b == null || b.app != APP) throw BackupException("This isn't a Double Bass Hero backup, or the file is damaged.")
        if (b.version > DbhDatabase.VERSION) throw BackupException("This backup comes from a newer version of the app. Update the app first.")
        runCatching { check(b) }.onFailure { throw BackupException("The backup is damaged: nothing was changed.") }
        return b
    }

    /** Throws on values the app couldn't read back. */
    private fun check(b: Backup) {
        val p = b.profile
        require(p.id == 0 && p.onboarded && p.trueBpm in 30..400)
        require(p.restDay1 in 0..6 && p.restDay2 in 0..6 && p.restDay1 != p.restDay2)
        require(p.notificationPrefs().reminderTimes.size == 7)
        p.toProfile()
        b.startBpms.forEach { Exercise.valueOf(it.exercise); DayType.valueOf(it.dayType) }
        b.sessions.forEach {
            require(it.status == SessionStatus.COMPLETE || it.status == SessionStatus.PARTIAL)
            DayType.valueOf(it.slot)
            DayType.valueOf(it.dayType)
            json.decodeFromString(setsSerializer, it.setsJson)
        }
        b.overrides.forEach { o -> listOf(o.skipped, o.unavailable, o.makeupDays).forEach { csvDays(it) } }
    }
}
