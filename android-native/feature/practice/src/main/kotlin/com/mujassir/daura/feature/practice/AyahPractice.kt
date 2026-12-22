package com.mujassir.daura.feature.practice

import com.mujassir.daura.core.audio.mic.Wave
import kotlin.math.max
import com.mujassir.daura.core.audio.LessonEnd
import com.mujassir.daura.core.audio.Recitation
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.data.json.toAppleSeconds
import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QuranAttempt
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.Recordings
import com.mujassir.daura.core.data.lessons.WordLevel
import com.mujassir.daura.reciteengine.Follower
import com.mujassir.daura.reciteengine.SurahSounds
import com.mujassir.daura.recitemodel.ModelMissing
import java.time.Instant
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where a teacher's lesson is: the reciter reads an ayah, the student repeats it, and the words take their colours. */
enum class AyahPhase { Setup, Listening, Reciting, Marked, Paused }

data class AyahState(
    val surah: Int = 1, val name: String = "", val arabic: String = "",
    /** The words of every ayah; empty while they load. */
    val words: List<List<String>> = emptyList(), val loadError: String? = null,
    val ayah: Int = 1, /** The ayat chosen; empty for all. */ val ticked: Set<Int> = emptySet(),
    val phase: AyahPhase = AyahPhase.Setup, /** The microphone is open. */ val hearing: Boolean = false, val heard: Map<Int, Mark> = emptyMap(),
    val round: Int = 1, val times: Int = 1, val speed: Double = 1.0, val reciter: Int = 12, val mode: CheckMode = CheckMode.Basic,
    val tries: List<Try> = emptyList(), /** Of a lesson: some of it is not saved. */ val unsaved: Boolean = false,
    /** Of a lesson: the attempt this became. */ val saved: QuranAttempt? = null,
    val message: String? = null, val problem: String? = null, val micOff: Boolean = false,
) {
    val count get() = words.size
    val plan: List<Int> get() = if (ticked.isEmpty()) (1..count).toList() else ticked.sorted()
    val running get() = phase == AyahPhase.Listening || phase == AyahPhase.Reciting || phase == AyahPhase.Marked
    val current: List<String> get() = words.getOrNull(ayah - 1).orEmpty()
    val toImprove get() = current.indices.count { heard[it]?.isRight != true }
    val allCorrect get() = heard.isNotEmpty() && toImprove == 0
    val next: Int? get() = plan.firstOrNull { it > ayah }
    val previous: Int? get() = plan.lastOrNull { it < ayah }
    /** Ayat whose last try had a word that was not right. */
    val weak: List<Int> get() = tries.associateBy { it.ayah }.values.filter { it.correct < words[it.ayah - 1].size }.map { it.ayah }.sorted()
}

/**
 * Runs Ayah by Ayah: free practice, a Nazra lesson ([run]) or a question of a quiz. Everything on the main thread. Free practice keeps
 * its settings and place; a lesson uses its own, and saves an attempt when the last ayah is done.
 */
class AyahPractice(private val tools: PracticeTools, private val scope: CoroutineScope, private val run: Run? = null, private val finished: () -> Unit = {}) {
    private val _state = MutableStateFlow(
        if (run == null) AyahState(
            times = tools.settings[PracticeSettings.repeats].coerceAtLeast(1), speed = tools.settings[PracticeSettings.speed], reciter = tools.settings[PracticeSettings.reciter],
            mode = CheckMode.of(tools.settings[PracticeSettings.mode(QuranPractice.Nazra)]),
        ) else run.lesson.setup.let { AyahState(surah = run.lesson.surah, name = run.lesson.surahName, times = it.repeats, speed = it.speed, reciter = it.reciter, mode = CheckMode.of(it.tajweed)) },
    )
    val state: StateFlow<AyahState> = _state
    private val now get() = _state.value
    val isQuiz get() = run?.question != null

    private var sounds: SurahSounds? = null
    private var text: QuranText? = null
    private var turn: Job? = null
    private var loading: Job? = null
    /** Where Continue goes on. */
    private var pausedIn = AyahPhase.Listening
    private var unheard = 0
    private var kind = run?.kind ?: PracticeKind.Full
    private val drafted = run != null && run.question == null
    var voices = fresh()
        private set

    // The time a lesson takes, without the pauses.
    private var seconds = 0.0
    private var since: Instant? = null
    /** Tries before this one belong to a lesson already saved. */
    private var roundStart = 0

    /** The word the reciter is saying. */
    val recited = combine(_state, tools.player.state) { state, heard ->
        val verse = text?.verse(state.surah, state.ayah)
        if (state.phase != AyahPhase.Listening || verse == null || heard.verse != verse || !heard.lesson) null else text?.spokenAt(verse, heard.position, state.current.size)
    }.distinctUntilChanged()
    val loadingReciter = tools.player.state.map { it.status == Recitation.Status.Loading }.distinctUntilChanged()

    init {
        scope.launch { tools.session.trouble.collect { if (now.phase == AyahPhase.Reciting) pause() } }
        // Paused by a call or an unplugged headset.
        scope.launch {
            tools.player.state.map { it.lesson && it.status == Recitation.Status.Paused }.distinctUntilChanged().collect { if (it && now.phase == AyahPhase.Listening) pause() }
        }
        if (run == null) scope.launch {
            tools.settings.flow(PracticeSettings.mode(QuranPractice.Nazra)).drop(1).collect { key -> _state.update { it.copy(mode = CheckMode.of(key)) } }
        }
    }

    private fun fresh() = if (drafted) Voices(tools.drafts.folder(run!!.key), tools.app) else tools.passing()

    // Loading

    fun open(surah: Int) {
        halt()
        closeVoices()
        loading?.cancel()
        _state.update { AyahState(surah = surah, times = it.times, speed = it.speed, reciter = it.reciter, mode = it.mode) }
        loading = scope.launch {
            try {
                val quran = tools.quran.text().also { text = it }
                val chapter = quran.chapter(surah)
                _state.update { it.copy(name = chapter?.name ?: "Surah $surah", arabic = chapter?.arabic.orEmpty()) }
                val loaded = tools.checker.surah(surah)
                sounds = loaded
                val count = loaded.ayat.size
                val ticked: Set<Int>
                var ayah: Int
                if (run != null) {
                    ticked = run.ayat.filter { it in 1..count }.toSet().let { if (it.size == count) emptySet() else it }
                    ayah = ticked.minOrNull() ?: 1
                } else {
                    ticked = tools.chosenAyat(QuranPractice.Nazra, surah, count)
                    ayah = tools.own(PracticeSettings.ayah(surah)).coerceIn(1, count)
                    if (ticked.isNotEmpty() && ayah !in ticked) ayah = ticked.min()
                }
                _state.update { it.copy(words = loaded.ayat, ticked = ticked, ayah = ayah, loadError = null) }
                if (drafted) restore()
            } catch (reason: CancellationException) {
                throw reason
            } catch (reason: Exception) {
                _state.update { it.copy(loadError = reason.message ?: "Please try again.") }
            }
        }
    }

    /** Goes on with a lesson that was closed. */
    private suspend fun restore() {
        val key = run!!.key
        val draft = tools.drafts.read(key, NazraDraft.serializer()) ?: return
        val fits = draft.ayat.all { it in run.ayat } && draft.ayah in draft.ayat && draft.tries.all { one -> one.ayah in draft.ayat && one.marks.keys.all { it in now.words[one.ayah - 1].indices } }
        if (!fits) return tools.drafts.delete(key)
        voices = Voices(tools.drafts.folder(key), tools.app, draft.takes)
        seconds = draft.seconds
        kind = draft.kind
        pausedIn = AyahPhase.Listening
        _state.update { it.copy(tries = draft.tries, ticked = if (draft.ayat.size == it.count) emptySet() else draft.ayat.toSet(), ayah = draft.ayah, round = draft.round, unsaved = true, phase = AyahPhase.Paused) }
    }

    private fun keepDraft(ayah: Int = now.ayah, round: Int = now.round) {
        if (!drafted || !now.unsaved) return
        tools.drafts.write(run!!.key, NazraDraft.serializer(), NazraDraft(kind, now.plan, ayah, round, time(), now.tries.drop(roundStart), voices.count), voices)
    }

    // Choices

    fun setSpeed(speed: Double) {
        _state.update { it.copy(speed = speed) }
        tools.player.lessonSpeed = speed.toFloat()
        if (run == null) tools.settings[PracticeSettings.speed] = speed
    }

    fun setTimes(times: Int) {
        _state.update { it.copy(times = times) }
        if (run == null) tools.settings[PracticeSettings.repeats] = times
    }

    /** Continue goes on with listening to the new one. */
    fun setReciter(reciter: Int) {
        if (reciter == now.reciter) return
        if (now.running) pause()
        if (now.phase == AyahPhase.Paused && pausedIn != AyahPhase.Marked) pausedIn = AyahPhase.Listening
        _state.update { it.copy(reciter = reciter) }
        if (run == null) tools.settings[PracticeSettings.reciter] = reciter
    }

    /** New ayat to practise. All of them is the same as none. */
    fun choose(ayat: Set<Int>) {
        val ticked = if (ayat.size == now.count) emptySet() else ayat
        _state.update { it.copy(ticked = ticked) }
        if (run == null) tools.setOwn(PracticeSettings.ayat(QuranPractice.Nazra, now.surah), ticked.sorted().joinToString(","))
        if (ticked.isNotEmpty()) go(now.plan.first())
    }

    /** Goes to an ayah. A running lesson goes on from there. */
    fun go(ayah: Int) {
        val going = now.running
        halt()
        pausedIn = AyahPhase.Listening
        unheard = 0
        _state.update { it.copy(ayah = ayah, round = 1, heard = emptyMap(), message = null, problem = null) }
        keepPlace(ayah)
        keepDraft()
        if (going) begin(AyahPhase.Listening)
    }

    private fun keepPlace(ayah: Int) { if (run == null) tools.setOwn(PracticeSettings.ayah(now.surah), ayah) }

    // The lesson

    fun start() {
        if (sounds == null) return
        unheard = 0
        _state.update { it.copy(round = 1, saved = null) }
        begin(AyahPhase.Listening)
    }

    /** The whole lesson once more, after it was saved. */
    fun startOver() {
        val run = run ?: return
        kind = run.kind
        choose(run.ayat.toSet())
        go(now.plan.first())
        start()
    }

    fun practiseAgain(ayat: List<Int>) {
        if (run != null) kind = PracticeKind.Missed
        choose(ayat.toSet())
        go(ayat.first())
        start()
    }

    fun stop() {
        halt()
        _state.update { it.copy(phase = AyahPhase.Setup, heard = emptyMap()) }
    }

    fun pause() {
        if (!now.running) return
        // Paused while the result shows goes on to the next step.
        pausedIn = if (now.phase == AyahPhase.Marked && now.heard.isEmpty()) AyahPhase.Listening else now.phase
        halt()
        _state.update { it.copy(phase = AyahPhase.Paused, heard = emptyMap()) }
        keepDraft()
    }

    /** The same turn, from the beginning of the ayah. */
    fun resume() = begin(pausedIn)

    /** Ends whatever is being played or recorded. */
    private fun halt() {
        turn?.cancel()
        turn = null
        tools.session.stop()
        if (now.phase == AyahPhase.Listening) tools.player.stop()
        seconds = time()
        since = null
        _state.update { it.copy(hearing = false, message = null, problem = null, micOff = false) }
    }

    private fun time() = seconds + (since?.let { java.time.Duration.between(it, Instant.now()).toMillis() / 1000.0 } ?: 0.0)

    private fun fail(reason: String?, micOff: Boolean = false) {
        // A lesson keeps what was done.
        val keeps = run != null && now.unsaved
        if (keeps && now.running) pausedIn = AyahPhase.Listening
        halt()
        _state.update { it.copy(phase = if (keeps) AyahPhase.Paused else AyahPhase.Setup, heard = emptyMap(), problem = reason, micOff = micOff) }
        keepDraft()
    }

    private fun begin(from: AyahPhase) {
        halt()
        since = Instant.now()
        _state.update { it.copy(phase = if (from == AyahPhase.Listening && isQuiz) AyahPhase.Reciting else from, heard = emptyMap()) }
        turn = scope.launch {
            try {
                if (!tools.mayListen()) return@launch fail(MIC_OFF, micOff = true)
                var step: AyahPhase? = if (from == AyahPhase.Marked) proceed() else from
                while (step != null) step = when (step) {
                    // A quiz asks without the reciter.
                    AyahPhase.Listening -> if (isQuiz || listen()) AyahPhase.Reciting else null
                    AyahPhase.Reciting -> if (recite()) AyahPhase.Marked else null
                    else -> if (now.heard.isEmpty()) AyahPhase.Listening else proceed()
                }
            } catch (reason: CancellationException) {
                throw reason
            } catch (_: ModelMissing) {
                fail(null) // The download shows in place of Start.
            } catch (reason: Exception) {
                fail(reason.message ?: "Something went wrong. Please try again.")
            }
        }
    }

    /** The reciter's turn. false: it stopped. */
    private suspend fun listen(): Boolean {
        val verse = tools.quran.text().verse(now.surah, now.ayah) ?: return false
        _state.update { it.copy(phase = AyahPhase.Listening, heard = emptyMap(), message = null) }
        val end = tools.player.recite(verse, now.reciter, now.speed.toFloat())
        if (end != LessonEnd.Heard) fail(end.problem())
        return end == LessonEnd.Heard
    }

    /** The student's turn, with its result shown for a moment. false: nothing was heard for the third time. */
    private suspend fun recite(): Boolean {
        val only = sounds?.only(now.ayah) ?: return false
        val words = now.current.size
        _state.update { it.copy(phase = AyahPhase.Reciting, heard = emptyMap(), hearing = false, message = null) }
        val id = tools.checker.begin(only, 0, keepGoing = true)
        tools.session.keeps = true
        tools.session.start()
        val began = Instant.now().toAppleSeconds()
        _state.update { it.copy(hearing = true) }
        val checks = Checks(now.mode, tools.settings)
        val silence = Silence(Silence.patience(words))
        val take = voices.count
        while (true) {
            val piece = tools.session.take()
            if (piece == null) { delay(50); continue }
            val answer = tools.checker.feed(piece, id) ?: throw IllegalStateException("The checker was used elsewhere. Please try again.")
            if (answer.words.isNotEmpty()) _state.update { state -> state.copy(heard = state.heard + answer.words.associate { it.index to checks.judge(it, take) }) }
            if (silence.ended(piece, answer.at, now.heard.isNotEmpty()) || answer.state == Follower.State.Finished) break
        }
        val recording = tools.session.recording
        tools.session.stop()
        if (now.heard.isEmpty()) {
            if (++unheard >= 3) {
                fail("Your recitation was not heard. Move closer to your phone, then tap Start.")
                return false
            }
            _state.update { it.copy(phase = AyahPhase.Marked, hearing = false, message = if (isQuiz) "Not heard. Recite once more." else "Not heard. Listen once more.") }
        } else {
            unheard = 0
            val kept = voices.keep(recording)
            _state.update { state ->
                val marks = (0 until words).associateWith { state.heard[it] ?: Checks.skipped }
                val one = Try((state.tries.lastOrNull()?.id ?: 0) + 1, state.ayah, state.tries.count { it.ayah == state.ayah } + 1, marks, kept, began)
                state.copy(phase = AyahPhase.Marked, hearing = false, heard = marks, tries = state.tries + one, unsaved = run != null, message = markedMessage(marks.values))
            }
            // Closed now, it goes on after this try.
            if (now.round < now.times) keepDraft(round = now.round + 1) else now.next?.let { keepDraft(ayah = it, round = 1) } ?: keepDraft()
        }
        delay(2000)
        return true
    }

    /** After a try: the same ayah again, the next one, or the end. */
    private suspend fun proceed(): AyahPhase? {
        val next = now.next
        if (now.round < now.times) {
            _state.update { it.copy(round = it.round + 1) }
        } else if (next != null) {
            unheard = 0
            _state.update { it.copy(ayah = next, round = 1) }
            keepPlace(next)
        } else {
            val done = if (now.ticked.isEmpty()) "Surah finished. Masha'Allah!" else "Selected ayat finished. Masha'Allah!"
            val saved = save()
            val first = now.plan.firstOrNull() ?: 1
            keepPlace(first)
            _state.update { it.copy(phase = AyahPhase.Setup, heard = emptyMap(), ayah = first, round = 1, message = if (isQuiz) "Answer saved." else saved ?: done) }
            finished()
            return null
        }
        return AyahPhase.Listening
    }

    /** Keeps a finished lesson as an attempt: each ayah by its best recitation, with its recording. */
    private suspend fun save(): String? {
        run ?: return null
        seconds = time()
        since = null
        val id = UUID.randomUUID()
        val outcomes = nazraOutcomes(now.plan, { now.words[it - 1].size }, now.tries.drop(roundStart)) { best, span ->
            if (best.take < 0) null else voices.part(best.take, span)?.let { wave -> withContext(Dispatchers.IO) { tools.store.recordings.keep(id, Recordings.wave(best.ayah), wave) } }
        }
        val attempt = QuranAttempt(id = id, kind = kind, seconds = seconds, ayat = outcomes, tajweed = now.mode == CheckMode.Tajweed)
        tools.store.add(attempt, run.lesson.id)
        roundStart = now.tries.size
        seconds = 0.0
        _state.update { it.copy(unsaved = false, saved = attempt) }
        // The tries can still be heard while this screen is open.
        if (drafted) tools.drafts.forget(run.key)
        return tools.store.now.lesson(run.lesson.id)?.let { savedMessage(it, it.complete(attempt).score) }
    }

    /** All that was said in one try, to share. */
    fun sound(one: Try): ShortArray {
        val span = one.span ?: return ShortArray(0)
        return voices.sound(one.take, (max(0.0, span.start) * Wave.RATE).toInt(), (span.endInclusive * Wave.RATE).toInt())
    }

    /** A student's voice from one try: a word of it, or all. */
    suspend fun voice(one: Try, word: Int? = null): ByteArray? {
        if (one.take < 0) return null
        if (word == null) return one.span?.let { voices.part(one.take, it) }
        val mark = one.marks[word] ?: return null
        val last = word == one.marks.keys.max()
        return voices.part(one.take, (mark.from ?: return null) - 0.06..(mark.to ?: return null) + if (last) 0.3 else 0.03)
    }

    /** Stop Without Saving. */
    fun discard() {
        halt()
        if (drafted) tools.drafts.delete(run!!.key)
        _state.update { it.copy(unsaved = false, phase = AyahPhase.Setup) }
    }

    private fun closeVoices() { if (!drafted) voices.delete().also { voices = fresh() } }

    fun close() {
        pause()
        halt()
        if (!drafted) voices.delete() else if (!now.unsaved) tools.drafts.delete(run!!.key)
        tools.close()
    }

    companion object {
        fun markedMessage(marks: Collection<Mark>): String {
            val wrong = marks.count { !it.isRight }
            val tips = marks.count { it.level == WordLevel.Tip }
            return when {
                wrong == 1 -> "1 word to work on"
                wrong > 1 -> "$wrong words to work on"
                tips == 0 -> "Masha'Allah! All correct"
                tips == 1 -> "All correct, with a tajweed tip"
                else -> "All correct, with $tips tajweed tips"
            }
        }
    }
}
