package com.mujassir.daura.core.data.lessons

import android.util.Log
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.db.DocDao
import com.mujassir.daura.core.data.db.DocEntity
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.db.Docs
import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.json.decodeKeeping
import com.mujassir.daura.core.data.json.encodeKeeping
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.PeopleListener
import com.mujassir.daura.core.data.people.Stage
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** The key of what is kept without a child. */
const val NOBODY = "none"
fun trackId(child: UUID?, stage: Stage) = "${child?.key ?: NOBODY}:${stage.key}"

/** Rows as they are in the database, read once for both stores. */
@Singleton
class LessonRows @Inject constructor(dao: DocDao, @AppScope scope: CoroutineScope) {
    class Rows(val lessons: List<Pair<DocEntity, JsonObject>>, val attempts: Map<String?, List<DocEntity>>, val others: List<DocEntity>)

    internal val all: Deferred<Rows?> = scope.async {
        runCatching {
            val rows = dao.all(listOf(Docs.LESSON, Docs.ATTEMPT, Docs.TRACK, Docs.UNFINISHED, Docs.QUIZ, TURNS))
            Rows(
                rows.filter { it.type == Docs.LESSON }.mapNotNull { row -> json(row)?.let { row to it } },
                rows.filter { it.type == Docs.ATTEMPT }.groupBy { it.parent },
                rows.filter { it.type != Docs.LESSON && it.type != Docs.ATTEMPT },
            )
        }.onFailure { Log.e("Daura", "The lessons could not be read", it) }.getOrNull()
    }

    companion object {
        /** How many times a Qaida quiz was begun here. Its id is the lesson's. */
        const val TURNS = "turns"

        /** One record. One that cannot be read stays in the database, and harms no other. */
        internal fun json(row: DocEntity): JsonObject? = runCatching { DauraJson.parseToJsonElement(row.json) as JsonObject }
            .onFailure { Log.w("Daura", "Unreadable ${row.type} ${row.id}") }.getOrNull()

        /** A Qur'an lesson says which practice it is of; a Qaida lesson does not. */
        internal fun isQuran(json: JsonObject) = json["practice"]?.jsonPrimitive?.contentOrNull != null
    }
}

/**
 * The Noorani Qaida's lessons, results and tracks. Changes are visible at once and saved behind. Whoever may not plan
 * cannot change anything a parent made, also when a screen lets them try. Changes are made one at a time, since a screen and
 * the family sync can make them at the same moment.
 */
@Singleton
class QaidaLessonStore @Inject constructor(
    rows: LessonRows, private val writer: DocWriter, private val people: People, val recordings: Recordings, @AppScope scope: CoroutineScope,
) : PeopleListener {
    data class State(val lessons: List<QaidaLessonPlan> = emptyList(), val tracks: Map<String, QaidaTrack> = emptyMap(), val loaded: Boolean = false) {
        private val byId = lessons.associateBy { it.id }
        fun lesson(id: UUID) = byId[id]
        fun track(child: UUID?) = tracks[trackId(child, Stage.Qaida)] ?: QaidaTrack()
        /** An untouched track is not shared. */
        fun hasTrack(child: UUID) = trackId(child, Stage.Qaida) in tracks
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    val now: State get() = _state.value

    private val loading = scope.async {
        val all = rows.all.await() ?: return@async false
        val started = all.others.filter { it.type == Docs.UNFINISHED }.associate { row ->
            row.id to runCatching { DauraJson.decodeFromString(QaidaUnfinished.serializer(), row.json) }.getOrNull()
        }
        val turns = all.others.filter { it.type == LessonRows.TURNS }.associate { it.id to (it.json.toIntOrNull() ?: 0) }
        val lessons = all.lessons.filter { !LessonRows.isQuran(it.second) }.mapNotNull { (row, json) ->
            val plan = runCatching { decodeKeeping(QaidaLessonPlan.serializer(), json) }.getOrNull() ?: return@mapNotNull null
            val attempts = all.attempts[row.id].orEmpty().mapNotNull { attempt ->
                LessonRows.json(attempt)?.let { runCatching { decodeKeeping(QaidaAttempt.serializer(), it) }.getOrNull() }
            }.sortedBy { it.date }
            plan.copy(attempts = attempts, started = started[row.id], turns = turns[row.id] ?: 0)
        }
        val tracks = all.others.filter { it.type == Docs.TRACK && it.id.endsWith(":${Stage.Qaida.key}") }.mapNotNull { row ->
            LessonRows.json(row)?.let { runCatching { row.id to decodeKeeping(QaidaTrack.serializer(), it) }.getOrNull() }
        }.toMap()
        synchronized(this@QaidaLessonStore) {
            // Nothing is changed before this: every change waits for `loaded`.
            _state.value = State(lessons.sortedBy { it.created }, tracks, loaded = true)
        }
        removeExpired()
        true
    }

    init { people.listen(this) }

    /** false: the lessons could not be read, and must not be taken for deleted. */
    suspend fun awaitLoaded(): Boolean = loading.await()

    // Writing. A lesson's row is the lesson without its results, which have rows of their own.

    private fun row(lesson: QaidaLessonPlan) =
        DocEntity(Docs.LESSON, lesson.id.key, null, encodeKeeping(QaidaLessonPlan.serializer(), lesson.copy(attempts = emptyList())).toString())
    private fun row(attempt: QaidaAttempt, lesson: UUID) =
        DocEntity(Docs.ATTEMPT, attempt.id.key, lesson.key, encodeKeeping(QaidaAttempt.serializer(), attempt).toString())
    private fun row(track: QaidaTrack, id: String) = DocEntity(Docs.TRACK, id, null, encodeKeeping(QaidaTrack.serializer(), track).toString())

    private fun update(edit: (State) -> State): State = synchronized(this) {
        check(_state.value.loaded) { "The lessons are not read yet" }
        edit(_state.value).also { _state.value = it }
    }

    private fun put(changed: List<QaidaLessonPlan>, local: Boolean = true) {
        if (changed.isEmpty()) return
        val byId = changed.associateBy { it.id }
        update { state ->
            val known = state.lessons.map { it.id }.toSet()
            state.copy(lessons = state.lessons.map { byId[it.id] ?: it } + changed.filter { it.id !in known })
        }
        writer.write(puts = changed.map(::row), local = local)
    }

    private fun putTrack(child: UUID?, edit: (QaidaTrack) -> QaidaTrack) {
        val id = trackId(child, Stage.Qaida)
        val track = edit(now.track(child))
        update { it.copy(tracks = it.tracks + (id to track)) }
        writer.write(puts = listOf(row(track, id)), local = true)
    }

    // Lessons

    @Synchronized fun save(lesson: QaidaLessonPlan) = save(listOf(lesson))
    @Synchronized fun save(lessons: List<QaidaLessonPlan>) { if (people.now.canPlan) put(lessons) }

    /**
     * A quick practice, made by whoever practises. Those begun and never finished are dropped, as is one with the same
     * items, which is used again.
     */
    @Synchronized fun quick(plan: QaidaLessonPlan): QaidaLessonPlan {
        now.lessons.firstOrNull { it.quick == plan.quick && it.chosen == plan.chosen && it.childID == plan.childID && it.attempts.isNotEmpty() }?.let { return it }
        drop(now.lessons.filter { it.quick != null && it.attempts.isEmpty() }, local = true)
        put(listOf(plan))
        return plan
    }

    @Synchronized fun delete(id: UUID) {
        if (people.now.canPlan) drop(listOfNotNull(now.lesson(id)), local = true)
    }

    private fun drop(lessons: List<QaidaLessonPlan>, local: Boolean) {
        if (lessons.isEmpty()) return
        val ids = lessons.map { it.id }.toSet()
        update { state -> state.copy(lessons = state.lessons.filter { it.id !in ids }) }
        lessons.forEach { lesson -> (lesson.attempts.map { it.id } + listOfNotNull(lesson.started?.id)).forEach(recordings::delete) }
        // What goes with a lesson is not sent on its own.
        writer.write(deletes = lessons.flatMap { lesson ->
            lesson.attempts.map { Docs.ATTEMPT to it.id.key } + (Docs.UNFINISHED to lesson.id.key) + (LessonRows.TURNS to lesson.id.key)
        }, local = false)
        writer.write(deletes = lessons.map { Docs.LESSON to it.id.key }, local = local)
    }

    // Attempts

    /** A finished attempt. An unfinished one left from before is out of date. */
    @Synchronized fun add(attempt: QaidaAttempt, to: UUID) {
        val lesson = now.lesson(to) ?: return
        lesson.started?.let { if (it.id != attempt.id) recordings.delete(it.id) }
        put(lesson.copy(attempts = (lesson.attempts.filter { it.id != attempt.id } + attempt), started = null))
        writer.write(puts = listOf(row(attempt, to)), local = true)
        writer.write(deletes = listOf(Docs.UNFINISHED to to.key), local = false)
    }

    /** Changes a lesson in memory only: what changed has a row of its own. */
    private fun put(lesson: QaidaLessonPlan) = update { state -> state.copy(lessons = state.lessons.map { if (it.id == lesson.id) lesson else it }) }

    /** Keeps how far an attempt has come, to go on with later. It takes the place of one left from before. */
    @Synchronized fun keep(unfinished: QaidaUnfinished, of: UUID) {
        val lesson = now.lesson(of) ?: return
        lesson.started?.let { if (it.id != unfinished.id) recordings.delete(it.id) }
        put(lesson.copy(started = unfinished))
        writer.write(puts = listOf(DocEntity(Docs.UNFINISHED, of.key, null, DauraJson.encodeToString(QaidaUnfinished.serializer(), unfinished))), local = false)
    }

    /** Only a parent discards an unfinished lesson (agreed rule A6), except a quick practice, which is never kept. */
    @Synchronized fun discard(of: UUID) {
        val lesson = now.lesson(of) ?: return
        val started = lesson.started ?: return
        if (!people.now.canPlan && lesson.quick == null) return
        recordings.delete(started.id)
        put(lesson.copy(started = null))
        writer.write(deletes = listOf(Docs.UNFINISHED to of.key), local = false)
    }

    /** A new set of questions is on the screen: that is one turn of the quiz (agreed rule A7). */
    @Synchronized fun quizBegun(id: UUID) {
        val lesson = now.lesson(id) ?: return
        val turns = maxOf(lesson.turns, lesson.fullAttempts.size) + 1
        put(lesson.copy(turns = turns))
        writer.write(puts = listOf(DocEntity(LessonRows.TURNS, id.key, null, turns.toString())), local = false)
    }

    /** Deletes an attempt with its results and recordings, and the missed ones practised to complete it. */
    @Synchronized fun deleteAttempt(attempt: UUID, of: UUID) {
        if (!people.now.canPlan) return
        val lesson = now.lesson(of) ?: return
        val first = lesson.attempts.firstOrNull { it.id == attempt } ?: return
        if (lesson.started?.kind == PracticeKind.Missed && lesson.fullAttempts.lastOrNull()?.id == attempt) discard(of)
        val gone = (listOf(first) + lesson.rounds(first)).map { it.id }
        gone.forEach(recordings::delete)
        val left = now.lesson(of) ?: return
        put(left.copy(attempts = left.attempts.filter { it.id !in gone }))
        writer.write(deletes = gone.map { Docs.ATTEMPT to it.key }, local = true)
    }

    /** Deletes the recordings on this device and keeps the results. Only a parent does (agreed rule A6). */
    @Synchronized fun deleteRecordings(of: UUID, attempt: UUID? = null) {
        if (!people.now.canPlan) return
        val lesson = now.lesson(of) ?: return
        val changed = lesson.attempts.map { one ->
            if (attempt != null && one.id != attempt) return@map one
            recordings.delete(one.id)
            one.copy(items = one.items.map { it.copy(recording = null, clip = null, clipStart = null) })
        }
        put(lesson.copy(attempts = changed))
        // Never told to the other devices, which keep theirs.
        writer.write(puts = changed.map { row(it, of) }, local = false)
        if (attempt == null) discard(of)
    }

    private fun removeExpired() {
        for (lesson in now.lessons) {
            val started = lesson.started ?: continue
            if (started.expires > Instant.now()) continue
            recordings.delete(started.id)
            put(lesson.copy(started = null))
            writer.write(deletes = listOf(Docs.UNFINISHED to lesson.id.key), local = false)
        }
    }

    // Tracks

    /** The page that is open. A child changes it too. */
    @Synchronized fun remember(page: Int, child: UUID?) { if (now.loaded && now.track(child).page != page) putTrack(child) { it.copy(page = page) } }

    @Synchronized fun setStart(mark: String, page: Int?, child: UUID?) {
        if (people.now.canPlan) putTrack(child) { it.copy(start = mark, startSet = Instant.now(), page = page ?: it.page) }
    }

    /** Marks a book lesson complete by hand, or takes that back. */
    @Synchronized fun mark(number: Int, complete: Boolean, child: UUID?) {
        if (people.now.canPlan) putTrack(child) { it.copy(marked = if (complete) it.marked + (number to Instant.now()) else it.marked - number) }
    }

    /** Adds the lessons of a plan, and remembers how it was made for the next one. */
    @Synchronized fun assign(new: List<QaidaLessonPlan>, amount: Int, daysOff: Set<Int>, child: UUID?) {
        if (!people.now.canPlan) return
        put(new)
        putTrack(child) { it.copy(amount = amount, daysOff = daysOff.sorted()) }
    }

    // Moving the plan

    /** The lessons with a day that are not passed yet, earliest first. */
    fun planned(child: UUID?): List<QaidaLessonPlan> =
        now.lessons.filter { it.quick == null && !it.isQuiz && it.childID == child && it.due != null && !it.passed }.sortedBy { it.due }

    /** A day off: its lesson and those after it each move on to the next day. */
    @Synchronized fun takeOff(day: LocalDate, child: UUID?) =
        move(planned(child).filter { day == LocalDate.now() || it.due!!.day() >= day }, day, including = false, child)

    /** Behind: the first open lesson moves to today, and the others follow. */
    @Synchronized fun catchUp(child: UUID?) = move(planned(child), LocalDate.now(), including = true, child)

    private fun move(moving: List<QaidaLessonPlan>, day: LocalDate, including: Boolean, child: UUID?) {
        if (!people.now.canPlan) return
        val slots = LessonPlanner.slots(moving.size, day, including, moving.map { it.due!!.day() }, now.track(child).daysOff.orEmpty().toSet())
        put(moving.zip(slots) { lesson, slot -> lesson.copy(due = slot.noon()) })
    }

    // People

    @Synchronized override fun renamed(child: Child) = whenLoaded { put(now.lessons.filter { it.childID == child.id && it.child != child.name }.map { it.copy(child = child.name) }, local = false) }

    /** The track and the quick practices go. Lessons made for the child stay and show under Myself. */
    @Synchronized override fun removed(child: Child, local: Boolean) = whenLoaded {
        drop(now.lessons.filter { it.childID == child.id && it.quick != null }, local = false)
        val id = trackId(child.id, Stage.Qaida)
        update { it.copy(tracks = it.tracks - id) }
        writer.write(deletes = listOf(Docs.TRACK to id), local = false)
    }

    private inline fun whenLoaded(work: () -> Unit) { if (now.loaded) work() }

    // The family

    /** Takes in what changed on another device. Attempts, recordings and an unfinished attempt here stay. */
    @Synchronized fun merge(
        changed: List<QaidaLessonPlan>, removed: Set<UUID>, added: List<Pair<UUID, QaidaAttempt>>, removedAttempts: Set<UUID>, tracks: Map<UUID, QaidaTrack>,
    ) {
        drop(now.lessons.filter { it.id in removed }, local = false)
        put(changed.map { lesson ->
            val here = now.lesson(lesson.id)
            lesson.copy(attempts = here?.attempts.orEmpty(), started = here?.started, turns = here?.turns ?: 0)
        }, local = false)
        val longer = added.groupBy({ it.first }, { it.second }).mapNotNull { (id, news) ->
            val lesson = now.lesson(id) ?: return@mapNotNull null
            val known = lesson.attempts.map { it.id }.toSet()
            val fresh = news.filter { it.id !in known }.distinctBy { it.id }
            writer.write(puts = fresh.map { row(it, id) }, local = false)
            lesson.copy(attempts = (lesson.attempts + fresh).sortedBy { it.date })
        }.associateBy { it.id }
        if (longer.isNotEmpty()) update { state -> state.copy(lessons = state.lessons.map { longer[it.id] ?: it }) }
        if (removedAttempts.isNotEmpty()) {
            removedAttempts.forEach(recordings::delete)
            update { state ->
                state.copy(lessons = state.lessons.map { lesson ->
                    if (lesson.attempts.any { it.id in removedAttempts }) lesson.copy(attempts = lesson.attempts.filter { it.id !in removedAttempts }) else lesson
                })
            }
            writer.write(deletes = removedAttempts.map { Docs.ATTEMPT to it.key }, local = false)
        }
        if (tracks.isNotEmpty()) {
            val rows = tracks.mapKeys { trackId(it.key, Stage.Qaida) }
            update { it.copy(tracks = it.tracks + rows) }
            writer.write(puts = rows.map { row(it.value, it.key) }, local = false)
        }
    }
}

/** The lessons, results, tracks and quizzes of Nazra and Hifz. The same rules as [QaidaLessonStore]. */
@Singleton
class QuranLessonStore @Inject constructor(
    rows: LessonRows, private val writer: DocWriter, private val people: People, val recordings: Recordings, @AppScope scope: CoroutineScope,
) : PeopleListener {
    data class State(
        val lessons: List<QuranLessonPlan> = emptyList(), val tracks: Map<String, QuranTrack> = emptyMap(), val quizzes: List<QuranQuiz> = emptyList(),
        val loaded: Boolean = false,
    ) {
        private val byId = lessons.associateBy { it.id }
        fun lesson(id: UUID) = byId[id]
        fun quiz(id: UUID) = quizzes.firstOrNull { it.id == id }
        fun track(practice: QuranPractice, child: UUID?) = tracks[trackId(child, practice.stage)] ?: QuranTrack()
        fun hasTrack(practice: QuranPractice, child: UUID) = trackId(child, practice.stage) in tracks

        /** The words recited right of all the words asked. A question left unanswered counts as wrong. */
        fun score(take: QuranQuiz.Take): Double {
            val words = take.parts.sumOf { it.words }
            val right = take.parts.sumOf { lesson(it.lesson)?.attempts?.lastOrNull()?.correct ?: 0 }
            return if (words == 0) 0.0 else minOf(1.0, right.toDouble() / words)
        }
        fun best(quiz: QuranQuiz): Double? = quiz.takes.maxOfOrNull(::score)
        fun passed(quiz: QuranQuiz) = (best(quiz) ?: -1.0) >= quiz.minimum - SCORE_SLACK
        /** How many times it can still be taken. A turn is used when the questions are shown (agreed rule A7). */
        fun left(quiz: QuranQuiz) = if (passed(quiz)) 0 else maxOf(0, 1 + quiz.retries - maxOf(quiz.turns, quiz.takes.size))
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    val now: State get() = _state.value

    private val loading = scope.async {
        val all = rows.all.await() ?: return@async false
        val lessons = all.lessons.filter { LessonRows.isQuran(it.second) }.mapNotNull { (row, json) ->
            val plan = runCatching { decodeKeeping(QuranLessonPlan.serializer(), json) }.getOrNull() ?: return@mapNotNull null
            plan.copy(attempts = all.attempts[row.id].orEmpty().mapNotNull { attempt ->
                LessonRows.json(attempt)?.let { runCatching { decodeKeeping(QuranAttempt.serializer(), it) }.getOrNull() }
            }.sortedBy { it.date })
        }
        val tracks = all.others.filter { it.type == Docs.TRACK && !it.id.endsWith(":${Stage.Qaida.key}") }.mapNotNull { row ->
            LessonRows.json(row)?.let { runCatching { row.id to decodeKeeping(QuranTrack.serializer(), it) }.getOrNull() }
        }.toMap()
        val quizzes = all.others.filter { it.type == Docs.QUIZ }.mapNotNull { row ->
            runCatching { DauraJson.decodeFromString(QuranQuiz.serializer(), row.json) }.getOrNull()
        }
        synchronized(this@QuranLessonStore) { _state.value = State(lessons.sortedBy { it.created }, tracks, quizzes, loaded = true) }
        true
    }

    init { people.listen(this) }

    /** false: the lessons could not be read, and must not be taken for deleted. */
    suspend fun awaitLoaded(): Boolean = loading.await()

    private fun row(lesson: QuranLessonPlan) =
        DocEntity(Docs.LESSON, lesson.id.key, null, encodeKeeping(QuranLessonPlan.serializer(), lesson.copy(attempts = emptyList())).toString())
    private fun row(attempt: QuranAttempt, lesson: UUID) =
        DocEntity(Docs.ATTEMPT, attempt.id.key, lesson.key, encodeKeeping(QuranAttempt.serializer(), attempt).toString())
    private fun row(track: QuranTrack, id: String) = DocEntity(Docs.TRACK, id, null, encodeKeeping(QuranTrack.serializer(), track).toString())

    private fun update(edit: (State) -> State): State = synchronized(this) {
        check(_state.value.loaded) { "The lessons are not read yet" }
        edit(_state.value).also { _state.value = it }
    }

    /** The questions of a quiz stay on this device, so the sync hears nothing of them. */
    private fun put(changed: List<QuranLessonPlan>, local: Boolean = true) {
        if (changed.isEmpty()) return
        val byId = changed.associateBy { it.id }
        update { state ->
            val known = state.lessons.map { it.id }.toSet()
            state.copy(lessons = state.lessons.map { byId[it.id] ?: it } + changed.filter { it.id !in known })
        }
        val (questions, shared) = changed.partition { it.quiz != null }
        writer.write(puts = shared.map(::row), local = local)
        writer.write(puts = questions.map(::row), local = false)
    }

    private fun replace(lesson: QuranLessonPlan) = update { state -> state.copy(lessons = state.lessons.map { if (it.id == lesson.id) lesson else it }) }

    private fun putTrack(practice: QuranPractice, child: UUID?, edit: (QuranTrack) -> QuranTrack) {
        val id = trackId(child, practice.stage)
        val track = edit(now.track(practice, child))
        update { it.copy(tracks = it.tracks + (id to track)) }
        writer.write(puts = listOf(row(track, id)), local = true)
    }

    // Lessons and attempts

    @Synchronized fun save(lesson: QuranLessonPlan) = save(listOf(lesson))
    /** The questions of a quiz are made when it is taken, by a child too. */
    @Synchronized fun save(lessons: List<QuranLessonPlan>) = put(lessons.filter { people.now.canPlan || it.quiz != null })

    @Synchronized fun add(attempt: QuranAttempt, to: UUID) {
        val lesson = now.lesson(to) ?: return
        replace(lesson.copy(attempts = lesson.attempts.filter { it.id != attempt.id } + attempt))
        writer.write(puts = listOf(row(attempt, to)), local = lesson.quiz == null)
    }

    @Synchronized fun delete(id: UUID) { if (people.now.canPlan) drop(listOfNotNull(now.lesson(id)), local = true) }

    private fun drop(lessons: List<QuranLessonPlan>, local: Boolean) {
        if (lessons.isEmpty()) return
        val ids = lessons.map { it.id }.toSet()
        update { state -> state.copy(lessons = state.lessons.filter { it.id !in ids }) }
        lessons.forEach { lesson -> lesson.attempts.forEach { recordings.delete(it.id) } }
        writer.write(deletes = lessons.flatMap { lesson -> lesson.attempts.map { Docs.ATTEMPT to it.id.key } }, local = false)
        writer.write(deletes = lessons.map { Docs.LESSON to it.id.key }, local = local)
    }

    @Synchronized fun deleteAttempt(attempt: UUID, of: UUID) {
        if (!people.now.canPlan) return
        val lesson = now.lesson(of) ?: return
        val first = lesson.attempts.firstOrNull { it.id == attempt } ?: return
        val gone = (listOf(first) + lesson.rounds(first)).map { it.id }
        gone.forEach(recordings::delete)
        replace(lesson.copy(attempts = lesson.attempts.filter { it.id !in gone }))
        writer.write(deletes = gone.map { Docs.ATTEMPT to it.key }, local = lesson.quiz == null)
    }

    // Tracks and the plan

    @Synchronized fun setStart(practice: QuranPractice, surah: Int, ayah: Int, child: UUID?) {
        if (people.now.canPlan) putTrack(practice, child) { it.copy(surah = surah, ayah = ayah, startSet = Instant.now()) }
    }

    @Synchronized fun assign(new: List<QuranLessonPlan>, practice: QuranPractice, amount: Int, daysOff: Set<Int>, setup: QuranLessonSetup, child: UUID?) {
        if (!people.now.canPlan) return
        put(new)
        putTrack(practice, child) { it.copy(amount = amount, daysOff = daysOff.sorted(), setup = setup) }
    }

    fun planned(practice: QuranPractice, child: UUID?): List<QuranLessonPlan> =
        now.lessons.filter { it.practice == practice && it.quiz == null && it.childID == child && it.due != null && !it.passed }.sortedBy { it.due }

    @Synchronized fun takeOff(day: LocalDate, practice: QuranPractice, child: UUID?) =
        move(planned(practice, child).filter { day == LocalDate.now() || it.due!!.day() >= day }, day, including = false, practice, child)

    @Synchronized fun catchUp(practice: QuranPractice, child: UUID?) = move(planned(practice, child), LocalDate.now(), including = true, practice, child)

    private fun move(moving: List<QuranLessonPlan>, day: LocalDate, including: Boolean, practice: QuranPractice, child: UUID?) {
        if (!people.now.canPlan) return
        val slots = LessonPlanner.slots(moving.size, day, including, moving.map { it.due!!.day() }, now.track(practice, child).daysOff.orEmpty().toSet())
        put(moving.zip(slots) { lesson, slot -> lesson.copy(due = slot.noon()) })
    }

    // Quizzes

    @Synchronized fun save(quiz: QuranQuiz) { if (people.now.canPlan) putQuiz(quiz) }

    private fun putQuiz(quiz: QuranQuiz) {
        update { state -> state.copy(quizzes = if (state.quiz(quiz.id) == null) state.quizzes + quiz else state.quizzes.map { if (it.id == quiz.id) quiz else it }) }
        writer.write(puts = listOf(DocEntity(Docs.QUIZ, quiz.id.key, null, DauraJson.encodeToString(QuranQuiz.serializer(), quiz))), local = false)
    }

    /** The questions are on the screen: one turn is used. */
    @Synchronized fun quizBegun(id: UUID) { now.quiz(id)?.let { putQuiz(it.copy(turns = maxOf(it.turns, it.takes.size) + 1)) } }
    /** Keeps a quiz that was taken to its end. Its questions were saved as lessons. */
    @Synchronized fun add(take: QuranQuiz.Take, to: UUID) { now.quiz(to)?.let { putQuiz(it.copy(takes = it.takes + take)) } }
    /** The questions of a quiz that was stopped, with their results and recordings. */
    @Synchronized fun deleteQuestions(ids: List<UUID>) = drop(now.lessons.filter { it.id in ids && it.quiz != null }, local = false)

    @Synchronized fun deleteTake(take: UUID, of: UUID) {
        if (!people.now.canPlan) return
        val quiz = now.quiz(of) ?: return
        val gone = quiz.takes.firstOrNull { it.id == take } ?: return
        putQuiz(quiz.copy(takes = quiz.takes - gone, turns = maxOf(quiz.turns, quiz.takes.size)))
        deleteQuestions(gone.parts.map { it.lesson })
    }

    @Synchronized fun deleteQuiz(id: UUID) {
        if (!people.now.canPlan) return
        val quiz = now.quiz(id) ?: return
        update { state -> state.copy(quizzes = state.quizzes.filter { it.id != id }) }
        writer.write(deletes = listOf(Docs.QUIZ to id.key), local = false)
        deleteQuestions(quiz.takes.flatMap { take -> take.parts.map { it.lesson } })
    }

    // People and the family

    @Synchronized override fun renamed(child: Child) {
        if (now.loaded) put(now.lessons.filter { it.childID == child.id && it.child != child.name }.map { it.copy(child = child.name) }, local = false)
    }

    @Synchronized override fun removed(child: Child, local: Boolean) {
        if (!now.loaded) return
        val ids = QuranPractice.entries.map { trackId(child.id, it.stage) }
        update { it.copy(tracks = it.tracks - ids.toSet()) }
        writer.write(deletes = ids.map { Docs.TRACK to it }, local = false)
    }

    @Synchronized fun merge(
        changed: List<QuranLessonPlan>, removed: Set<UUID>, added: List<Pair<UUID, QuranAttempt>>, removedAttempts: Set<UUID>,
        tracks: Map<Pair<QuranPractice, UUID>, QuranTrack>,
    ) {
        drop(now.lessons.filter { it.id in removed }, local = false)
        put(changed.map { it.copy(attempts = now.lesson(it.id)?.attempts.orEmpty()) }, local = false)
        val longer = added.groupBy({ it.first }, { it.second }).mapNotNull { (id, news) ->
            val lesson = now.lesson(id) ?: return@mapNotNull null
            val known = lesson.attempts.map { it.id }.toSet()
            val fresh = news.filter { it.id !in known }.distinctBy { it.id }
            writer.write(puts = fresh.map { row(it, id) }, local = false)
            lesson.copy(attempts = (lesson.attempts + fresh).sortedBy { it.date })
        }.associateBy { it.id }
        if (longer.isNotEmpty()) update { state -> state.copy(lessons = state.lessons.map { longer[it.id] ?: it }) }
        if (removedAttempts.isNotEmpty()) {
            removedAttempts.forEach(recordings::delete)
            update { state ->
                state.copy(lessons = state.lessons.map { lesson ->
                    if (lesson.attempts.any { it.id in removedAttempts }) lesson.copy(attempts = lesson.attempts.filter { it.id !in removedAttempts }) else lesson
                })
            }
            writer.write(deletes = removedAttempts.map { Docs.ATTEMPT to it.key }, local = false)
        }
        if (tracks.isNotEmpty()) {
            val rows = tracks.mapKeys { trackId(it.key.second, it.key.first.stage) }
            update { it.copy(tracks = it.tracks + rows) }
            writer.write(puts = rows.map { row(it.value, it.key) }, local = false)
        }
    }
}
