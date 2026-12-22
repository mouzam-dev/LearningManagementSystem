package com.mujassir.daura.feature.qaida

import com.mujassir.daura.core.audio.mic.MicrophoneUnavailable
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QaidaAttempt
import com.mujassir.daura.core.data.lessons.QaidaItemOutcome
import com.mujassir.daura.core.data.lessons.QaidaItemResult
import com.mujassir.daura.core.data.lessons.QaidaLessonPlan
import com.mujassir.daura.core.data.lessons.QaidaUnfinished
import com.mujassir.daura.core.media.LessonCamera
import com.mujassir.daura.reciteengine.Likeness
import com.mujassir.daura.recitemodel.ModelMissing
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What a lesson needs of the phone: the teacher's voice, the microphone, the checker, the camera and the store. */
internal interface LessonStage {
    /** Plays the item once, to the end of the voice. Gives the moment it ended. */
    suspend fun play(mark: QaidaMark, speed: Double): Long
    /** Before the first item, and after a pause. */
    suspend fun open()
    suspend fun listen(length: Double, from: Long): Heard?
    /** Sound off, microphone off, camera off. */
    fun rest()
    /** Whether a try at it can be checked. Downloads what that needs. */
    suspend fun canCheck(mark: QaidaMark): Boolean
    suspend fun prepare(mark: QaidaMark)
    suspend fun judge(sound: FloatArray, mark: QaidaMark): Likeness

    /** Turns the camera on. Gives why it cannot, or null. */
    suspend fun openCamera(): CameraTrouble?
    fun closeCamera()
    fun film()
    suspend fun filmed(): LessonCamera.Clip?

    /** Writes the best try of an item into its attempt's folder. */
    suspend fun keep(attempt: UUID, index: Int, best: Best): Kept
    fun drop(clip: LessonCamera.Clip)

    fun quizBegun(lesson: UUID)
    fun save(unfinished: QaidaUnfinished, lesson: UUID)
    fun finish(attempt: QaidaAttempt, lesson: UUID)

    /** On the clock of [System.nanoTime]. */
    fun nanos(): Long
}

internal enum class CameraTrouble { Missing, Refused }
internal class Kept(val recording: String? = null, val clip: String? = null, val clipStart: Double? = null)
/** The best try so far. Of two equally good ones, the later. */
internal class Best(val result: QaidaItemResult, val sound: FloatArray, val start: Long, val clip: LessonCamera.Clip?)

/**
 * Practises a lesson: plays each item, listens to the child, checks the try and scores it. Every item done is saved, so that
 * a lesson closed before its end goes on from there. It pauses when told to, and never goes on by itself.
 */
internal class QaidaRunner(
    private val book: QaidaBook, plan: QaidaLessonPlan, kind: PracticeKind, fresh: Boolean,
    private val stage: LessonStage, private val scope: CoroutineScope, private val random: Random = Random.Default,
) {
    sealed interface Phase {
        data object Ready : Phase
        /** A quiz downloads and checks what it needs before the first question. */
        data object Preparing : Phase
        data object Playing : Phase
        data object Listening : Phase
        data object Checking : Phase
        data class Verdict(val result: QaidaItemResult) : Phase
        data object Paused : Phase
        data object Finished : Phase
        val isRunning get() = this != Ready && this != Paused && this != Finished
    }

    data class State(
        val phase: Phase = Phase.Ready,
        /** Empty for a quiz until its questions are picked. */
        val items: List<QaidaMark> = emptyList(),
        val index: Int = 0,
        /** Tries used at this item. */
        val tryNumber: Int = 0,
        val problem: String? = null,
        val filming: Boolean = false,
        /** The speech checker has to be downloaded first. */
        val needsChecker: Boolean = false,
        val attempt: QaidaAttempt? = null,
        /** Items done since it was opened. */
        val new: Int = 0,
    ) {
        val current get() = items.getOrNull(index)
    }

    private val before = if (fresh) null else book.unfinished(plan)
    /** The lesson, with the setup an unfinished attempt began with. */
    val lesson: QaidaLessonPlan = before?.let { plan.with(it.setup) } ?: plan
    val kind: PracticeKind = before?.kind ?: kind
    val isContinued get() = before != null
    val attempt: UUID = before?.id ?: UUID.randomUUID()
    /** A quiz that has to be filmed: the camera cannot be turned off, and it does not start without it. */
    val cameraRequired get() = lesson.quiz?.camera == true
    /** A quick practice is not one of the lessons, and is not kept. */
    val canContinueLater get() = lesson.quick == null
    /** What it can ask, for a quiz whose questions are not picked yet. */
    val range: List<QaidaMark> = book.items(lesson)

    private val results = before?.items.orEmpty().toMutableList()
    private val _state = MutableStateFlow(State(
        items = before?.marks?.mapNotNull(book::mark) ?: if (lesson.isQuiz) emptyList() else if (kind == PracticeKind.Missed) book.missed(lesson) else range,
        index = results.size,
    ))
    val state: StateFlow<State> = _state

    private var job: Job? = null
    private var elapsed = before?.seconds ?: 0.0
    private var since: Long? = null
    private var cameraOff = false
    // The item being practised. A pause keeps the tries made at it.
    private var best: Best? = null
    private var recited = 0

    private var step: Job? = null
    private var skipped = false

    private val seconds get() = elapsed + (since?.let { (stage.nanos() - it) / 1e9 } ?: 0.0)

    /** Starts, or goes on after a pause. The screen has asked for the microphone, and a quiz for its camera. */
    fun start(microphone: Boolean = true) {
        val now = _state.value
        if (job?.isActive == true || now.phase == Phase.Finished || range.isEmpty()) return
        if (!microphone) { _state.update { it.copy(phase = Phase.Paused, problem = "Allow the microphone in Settings to practise a lesson.") }; return }
        _state.update { it.copy(problem = null, needsChecker = false) }
        since = stage.nanos()
        job = scope.launch {
            try {
                run()
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (reason: Throwable) {
                job = null
                halt()
                _state.update { it.copy(phase = Phase.Paused, problem = problem(reason), needsChecker = reason is ModelMissing) }
            }
        }
    }

    private class Stop(message: String) : Exception(message)

    private fun problem(reason: Throwable): String? = when (reason) {
        is ModelMissing -> null
        is Stop, is MicrophoneUnavailable -> reason.message
        is Unchecked -> "This try could not be checked, so it does not count. Press play to try again."
        else -> QaidaSounds.message(reason)
    }

    /** Stops where it is. */
    fun pause() {
        if (!_state.value.phase.isRunning) return
        halt()
        _state.update { it.copy(phase = Phase.Paused) }
    }

    private fun halt() {
        job?.cancel()
        job = null
        elapsed = seconds
        since = null
        stage.rest()
        _state.update { it.copy(filming = false) }
    }

    /** Moves on from the item. Its best try so far counts, or it is skipped. */
    fun skip() {
        if (_state.value.phase != Phase.Playing && _state.value.phase != Phase.Listening) return
        skipped = true
        step?.cancel()
    }

    /** Stops filming for the rest of this sitting. What was filmed so far is kept. */
    fun turnCameraOff() {
        if (cameraRequired) return
        cameraOff = true
        stage.closeCamera()
        _state.update { it.copy(filming = false) }
    }

    /** Runs something that Skip ends. null when it did. */
    private suspend fun <T : Any> untilSkipped(work: suspend () -> T): T? {
        if (skipped) return null
        return coroutineScope {
            val running = async { work() }
            step = running
            try {
                running.await()
            } catch (stopped: CancellationException) {
                currentCoroutineContext().ensureActive()
                if (skipped) null else throw stopped
            } finally { step = null }
        }
    }

    private fun show(phase: Phase) = _state.update { it.copy(phase = phase) }

    private suspend fun run() {
        skipped = false
        val quizStarts = lesson.isQuiz && _state.value.items.isEmpty()
        show(if (quizStarts) Phase.Preparing else if (lesson.isQuiz) Phase.Listening else Phase.Playing)
        if (lesson.quick == null && !cameraOff && (cameraRequired || lesson.camera == true)) {
            val trouble = stage.openCamera()
            _state.update { it.copy(filming = trouble == null) }
            if (trouble != null && cameraRequired) throw Stop(
                if (trouble == CameraTrouble.Missing) "This quiz has to be filmed, and there is no front camera here."
                else "This quiz has to be filmed. Allow the camera for Daura in Settings, then start again.")
        }
        val questions = if (quizStarts) pick() else null
        stage.open()
        if (questions != null) {
            _state.update { it.copy(items = questions) }
            // From here on the questions are known, which is a turn (agreed rule A7).
            stage.quizBegun(lesson.id)
        }
        while (true) {
            val mark = _state.value.current ?: break
            if (!stage.canCheck(mark)) { leaveOut(mark); continue }
            val outcome = practise(mark)
            results += outcome
            best = null
            recited = 0
            skipped = false
            _state.update { it.copy(index = it.index + 1, tryNumber = 0, new = it.new + 1) }
            val now = _state.value
            if (canContinueLater && now.index < now.items.size)
                stage.save(QaidaUnfinished(id = attempt, kind = kind, seconds = seconds, marks = now.items.map { it.id }, items = results.toList(), setup = lesson.setup), lesson.id)
        }
        if (results.isEmpty()) throw Stop("None of these can be checked by the phone. A parent can mark the lesson as complete in the track.")
        val done = QaidaAttempt(id = attempt, kind = kind, seconds = seconds, items = results.toList())
        job = null
        since = null
        stage.rest()
        stage.finish(done, lesson.id)
        _state.update { it.copy(phase = Phase.Finished, attempt = done, filming = false) }
    }

    /** The questions of a quiz: at random, and only those that can be checked, with everything they need on the phone. */
    private suspend fun pick(): List<QaidaMark> {
        val wanted = quizItems(range, lesson.quiz?.ask ?: range.size, random)
        val spare = (range - wanted.toSet()).shuffled(random).iterator()
        return wanted.mapNotNull { mark ->
            var one: QaidaMark? = mark
            while (one != null && !stage.canCheck(one)) one = if (spare.hasNext()) spare.next() else null
            one
        }.ifEmpty { throw Stop("None of these can be checked by the phone. Choose another range for the quiz.") }
    }

    /** An item whose own recording the checker cannot read is not asked, and never scored. */
    private fun leaveOut(mark: QaidaMark) = _state.update { now -> now.copy(items = now.items.filterIndexed { place, one -> place < now.index || one != mark }) }

    private class Unchecked : Exception()

    /** One item: plays it, listens, checks, and tries again while tries are left and it is not right yet. */
    private suspend fun practise(mark: QaidaMark): QaidaItemOutcome = coroutineScope {
        val ahead = launch { try { stage.prepare(mark) } catch (stopped: CancellationException) { throw stopped } catch (_: Exception) {} }
        while (_state.value.tryNumber < lesson.tries && best?.result != QaidaItemResult.Right && !skipped) {
            var ended = stage.nanos()
            // As many times as the lesson asks; after a wrong try, once more. A quiz asks without the teacher.
            val plays = if (lesson.isQuiz) 0 else if (_state.value.tryNumber == 0) maxOf(1, lesson.repeats) else 1
            for (play in 0 until plays) {
                show(Phase.Playing)
                ended = untilSkipped { if (play > 0) delay(600); stage.play(mark, lesson.speed.rate) } ?: break
            }
            if (skipped) break
            // Straight away: children answer the moment the teacher stops.
            show(Phase.Listening)
            val filming = _state.value.filming
            if (filming) stage.film()
            var silent = false
            val heard = untilSkipped { (stage.listen(mark.seconds / minOf(1.0, lesson.speed.rate), if (plays > 0) ended + LEAVING else ended)).also { silent = it == null } ?: SILENCE }
            val clip = if (filming) stage.filmed() else null
            if (heard == null) { clip?.let(stage::drop); break }
            val result = if (silent) QaidaItemResult.Skipped else {
                show(Phase.Checking)
                val likeness = try {
                    stage.judge(heard.sound, mark)
                } catch (stopped: CancellationException) { clip?.let(stage::drop); throw stopped } catch (missing: ModelMissing) { clip?.let(stage::drop); throw missing } catch (_: Exception) {
                    // Not the child's mistake: it is asked again.
                    clip?.let(stage::drop)
                    throw Unchecked()
                }
                recited++
                when (likeness) {
                    Likeness.Same -> QaidaItemResult.Right
                    Likeness.Close -> QaidaItemResult.Close
                    Likeness.Different, Likeness.Nothing -> QaidaItemResult.Missed
                }
            }
            val old = best
            if (old == null || result.rank >= old.result.rank) {
                old?.clip?.let(stage::drop)
                best = Best(result, if (silent) FloatArray(0) else heard.sound, heard.start, clip)
            } else clip?.let(stage::drop)
            _state.update { it.copy(phase = Phase.Verdict(result), tryNumber = it.tryNumber + 1) }
            delay(if (result == QaidaItemResult.Right) 900 else 1400)
        }
        ahead.cancel()
        val kept = best?.let { if (it.sound.isEmpty() || lesson.quick != null) { it.clip?.let(stage::drop); null } else stage.keep(attempt, results.size, it) } ?: Kept()
        QaidaItemOutcome(mark.id, best?.result ?: QaidaItemResult.Skipped, recited, kept.recording, clip = kept.clip, clipStart = kept.clipStart)
    }

    private companion object {
        /** The last of the teacher's voice is still leaving the speaker. */
        const val LEAVING = 50_000_000L
        val SILENCE = Heard(FloatArray(0), 0)
    }
}
