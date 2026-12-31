package com.handhero.data

import com.handhero.engine.Bag
import com.handhero.engine.BlockResult
import com.handhero.engine.Kind
import com.handhero.engine.LightWeek
import com.handhero.engine.Program
import com.handhero.engine.Progress
import com.handhero.engine.Progression
import com.handhero.engine.Rating
import com.handhero.engine.SessionBuilder
import com.handhero.engine.SessionPlan
import com.handhero.engine.TestResult
import com.handhero.engine.WeekPlanner
import com.handhero.engine.weekStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

@Serializable
data class BlockLog(val title: String, val bpm: Int, val gear: String, val rating: Rating? = null, val tense: Boolean = false)

@Serializable
data class SessionLog(
    val date: Long,
    val kind: Kind,
    val phase: Int,
    val light: Boolean,
    val complete: Boolean,
    val pain: Boolean,
    val blocks: List<BlockLog>,
) {
    val strained: Boolean get() = pain || blocks.any { it.tense || it.rating == Rating.BROKEN }
}

@Serializable
data class TestLog(val date: Long, val result: TestResult)

/** A session under way, saved after every block so a dead phone loses nothing. */
@Serializable
data class LiveSnapshot(val plan: SessionPlan, val index: Int, val results: Map<Int, BlockResult>, val date: Long)

@Serializable
data class AppData(
    val onboarded: Boolean = false,
    /** The day the plan was made: nothing before it counts as missed. */
    val startedOn: Long = 0,
    val feetRest: List<Int> = listOf(0, 4),
    val week: String = WeekPlanner.encode(WeekPlanner.recommend(setOf(0, 4))),
    /** Single weeks changed by hand: Monday (epoch day) → plan. */
    val weekChanges: Map<Long, String> = emptyMap(),
    val bag: Bag = Bag(),
    val leftHanded: Boolean = false,
    val voice: Boolean = true,
    val subdivisions: Boolean = false,
    val programStart: Long = 0,
    /** Mondays of the weeks made light. */
    val lightWeeks: List<Long> = emptyList(),
    /** Sessions in the history when a light week was last offered and answered. */
    val lightAnsweredAt: Int = 0,
    val tests: List<TestLog> = emptyList(),
    val progress: Progress = Progress(),
    val history: List<SessionLog> = emptyList(),
    val live: LiveSnapshot? = null,
) {
    val program: Program get() = Program(LocalDate.ofEpochDay(programStart), lightWeeks.map { LocalDate.ofEpochDay(it) }.toSet())
    val test: TestResult get() = tests.lastOrNull()?.result ?: TestResult.DEFAULT

    fun weekPlan(date: LocalDate): Map<Int, Kind> = WeekPlanner.decode(weekChanges[date.weekStart().toEpochDay()] ?: week)

    fun build(kind: Kind, date: LocalDate): SessionPlan =
        SessionBuilder.build(kind, program.phase(date), program.isLight(date), test, progress, bag, leftHanded)

    private fun inWeek(day: Long, date: LocalDate): Boolean = LocalDate.ofEpochDay(day).weekStart() == date.weekStart()
    fun doneInWeek(date: LocalDate): Map<Kind, SessionLog> = history.filter { inWeek(it.date, date) }.associateBy { it.kind }

    /** The first test, and the one every six weeks, until it is done. Never in a light week. */
    fun testDue(date: LocalDate): Boolean = tests.isEmpty() ||
        !program.isLight(date) && program.latestTestWeek(date)?.let { w -> tests.none { it.date >= w.toEpochDay() } } == true

    /** The week to offer as light, after three strained sessions since the last answer. */
    fun lightOffer(today: LocalDate): LocalDate? = LightWeek.target(today).takeIf { w ->
        LightWeek.suggest(history.drop(lightAnsweredAt).filter { !it.light }.map { it.strained }) && !program.isLight(today) && !program.isLight(w)
    }

    fun withLight(week: LocalDate, on: Boolean): AppData {
        val monday = week.weekStart().toEpochDay()
        return copy(lightWeeks = if (on) (lightWeeks + monday).distinct() else lightWeeks - monday, lightAnsweredAt = history.size)
    }
}

/** All the app's data in one small JSON file, replaced as a whole on every change. */
@OptIn(ExperimentalCoroutinesApi::class)
class Store(dir: File, private val scope: CoroutineScope) {
    private val file = File(dir, "handhero.json")
    private val temp = File(dir, "handhero.json.tmp")
    private val writer = Dispatchers.IO.limitedParallelism(1)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; allowStructuredMapKeys = true }

    private val _data = MutableStateFlow(load())
    val data: StateFlow<AppData> = _data
    val now: AppData get() = _data.value

    private fun load(): AppData {
        if (!file.exists()) return AppData()
        return runCatching { json.decodeFromString<AppData>(file.readText()) }.getOrElse {
            // Never overwrite a file that can't be read: keep it aside.
            file.copyTo(File(file.parentFile, "handhero-unreadable.json"), overwrite = true)
            AppData()
        }
    }

    fun update(f: (AppData) -> AppData) {
        val next = f(_data.value)
        if (next == _data.value) return
        _data.value = next
        scope.launch(writer) {
            // Several quick changes: only the latest needs writing.
            if (_data.value !== next) return@launch
            temp.writeText(json.encodeToString(next))
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
                temp.delete()
            }
        }
    }

    /** Files a session, complete or not, and moves the tempos. Nothing is kept of a session without a rated or finished block. */
    fun finish(plan: SessionPlan, results: Map<Int, BlockResult>, blocksDone: Int, pain: Boolean, date: LocalDate) = update { d ->
        if (blocksDone == 0 && !pain) return@update d.copy(live = null)
        val log = SessionLog(
            date.toEpochDay(), plan.kind, plan.phase, plan.light,
            complete = blocksDone >= plan.blocks.size, pain = pain,
            blocks = plan.blocks.take(blocksDone).withIndex().filter { it.value.track != null }.map { (i, b) ->
                BlockLog(b.title, b.bpm, b.gear.title, results[i]?.rating, results[i]?.tense == true)
            },
        )
        d.copy(live = null, history = d.history + log, progress = Progression.apply(d.progress, plan, results, pain))
    }

    fun addTest(result: TestResult, date: LocalDate) = update { d ->
        d.copy(tests = d.tests + TestLog(date.toEpochDay(), result), progress = Progression.retest(d.progress, result))
    }
}
