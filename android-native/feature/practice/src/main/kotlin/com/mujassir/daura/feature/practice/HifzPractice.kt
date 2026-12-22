package com.mujassir.daura.feature.practice

import com.mujassir.daura.core.audio.Recitation
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.data.json.toAppleSeconds
import com.mujassir.daura.core.data.lessons.QuranAttempt
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.Recordings
import com.mujassir.daura.reciteengine.Follower
import com.mujassir.daura.reciteengine.SurahSounds
import com.mujassir.daura.recitemodel.ModelMissing
import java.time.Instant
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class HifzPhase { Setup, /** The ayah before a question is being read. */ Leading, Reciting, Paused, Done }

data class HifzState(
    val surah: Int = 1, val name: String = "", val arabic: String = "", /** How many ayat the surah has; 0 while it loads. */ val count: Int = 0,
    val passage: Passage = Passage(emptyList(), emptyList()), val loadError: String? = null, val ticked: Set<Int> = emptySet(),
    val phase: HifzPhase = HifzPhase.Setup, val hearing: Boolean = false, val stuck: Boolean = false,
    /** The words by their place in the passage. */
    val heard: Map<Int, Mark> = emptyMap(), val hints: Set<Int> = emptySet(), val peeked: Set<Int> = emptySet(),
    /** Words done, right or not. */
    val passed: Int = 0,
    val shown: Int = 0, val mode: CheckMode = CheckMode.Basic, val unsaved: Boolean = false, /** The reciter is heard on this screen. */ val listening: Boolean = false,
    /** Of a question: the ayah read before it, and its words. */
    val lead: Int? = null, val leadWords: List<String> = emptyList(),
    /** The attempt this became. */ val saved: QuranAttempt? = null,
    val message: String? = null, val problem: String? = null, val micOff: Boolean = false,
) {
    val total get() = passage.total
    val result by lazy { Remembered(passage, heard, hints) }
    val ayatTitle get() = if (ticked.isEmpty()) "All ${ayatCount(count)}" else ayatTitle(passage.ayat)

    /** Whether a word can be read. [recited]: the ayah the reciter is at, which is also read. */
    fun isShown(word: Int, place: Int, recited: Int? = null) =
        shown == 2 || word < passed || word in heard || word in hints || shown == 1 && word == passage.starts[place] || phase != HifzPhase.Reciting && (word in peeked || recited == place)
}

/**
 * Runs Hifz: the words are covered, and appear as the student recites them from memory. It never stops at a mistake. Free practice, a
 * lesson ([run]) or a question of a quiz. Everything on the main thread.
 */
class HifzPractice(private val tools: PracticeTools, private val scope: CoroutineScope, private val run: Run? = null) {
    private val _state = MutableStateFlow(
        if (run == null) HifzState(shown = tools.settings[PracticeSettings.shown], mode = CheckMode.of(tools.settings[PracticeSettings.mode(QuranPractice.Hifz)]))
        else HifzState(
            surah = run.lesson.surah, name = run.lesson.surahName, shown = if (run.question != null) 0 else run.lesson.setup.shown, mode = CheckMode.of(run.lesson.setup.tajweed),
            lead = run.lesson.lead,
        ),
    )
    val state: StateFlow<HifzState> = _state
    private val now get() = _state.value
    val isQuiz get() = run?.question != null

    private var sounds: SurahSounds? = null
    private var part: SurahSounds? = null
    private var text: QuranText? = null
    private var turn: Job? = null
    private var loading: Job? = null
    private var listening: Job? = null
    private val drafted = run != null && run.question == null
    private var voices = fresh()
    /** When the microphone opened, for each of [voices]. */
    private val began = mutableListOf<Double>()
    private var opened = 0.0
    private var seconds = 0.0
    private var since: Instant? = null
    private var saving: Job? = null

    /** The place in the passage and the word of it the reciter is saying. */
    val recited = combine(_state, tools.player.state) { state, heard ->
        val verse = heard.verse
        val text = text
        if (!state.listening && state.phase != HifzPhase.Leading || verse == null || text == null || text.surahOf(verse) != state.surah) return@combine null
        val place = state.passage.ayat.indexOf(text.ayahOf(verse))
        if (place < 0) null else text.spokenAt(verse, heard.position, state.passage.words[place].size)?.let { place to it }
    }.distinctUntilChanged()

    init {
        scope.launch { tools.session.trouble.collect { if (now.phase == HifzPhase.Reciting) pause() } }
        scope.launch {
            tools.player.state.map { it.lesson && it.status == Recitation.Status.Paused }.distinctUntilChanged().collect { if (it && now.phase == HifzPhase.Leading) pause() }
        }
        if (run == null) scope.launch {
            tools.settings.flow(PracticeSettings.mode(QuranPractice.Hifz)).drop(1).collect { key -> _state.update { it.copy(mode = CheckMode.of(key)) } }
        }
    }

    private fun fresh() = if (drafted) Voices(tools.drafts.folder(run!!.key), tools.app) else tools.passing()

    fun open(surah: Int) {
        reset()
        loading?.cancel()
        _state.update { HifzState(surah = surah, shown = it.shown, mode = it.mode, lead = it.lead) }
        sounds = null
        loading = scope.launch {
            try {
                val quran = tools.quran.text().also { text = it }
                val chapter = quran.chapter(surah)
                _state.update { it.copy(name = chapter?.name ?: "Surah $surah", arabic = chapter?.arabic.orEmpty()) }
                val loaded = tools.checker.surah(surah)
                sounds = loaded
                val count = loaded.ayat.size
                val ticked = if (run != null) run.ayat.filter { it in 1..count }.toSet().let { if (it.size == count) emptySet() else it } else tools.chosenAyat(QuranPractice.Hifz, surah, count)
                _state.update { it.copy(count = count, loadError = null, leadWords = it.lead?.let { ayah -> loaded.ayat.getOrNull(ayah - 1) }.orEmpty()) }
                takePart(ticked)
                if (drafted) restore()
            } catch (reason: CancellationException) {
                throw reason
            } catch (reason: Exception) {
                _state.update { it.copy(loadError = reason.message ?: "Please try again.") }
            }
        }
    }

    private fun takePart(ticked: Set<Int>) {
        val sounds = sounds ?: return
        val ayat = if (ticked.isEmpty()) (1..sounds.ayat.size).toList() else ticked.sorted()
        val some = if (ticked.isEmpty()) sounds else sounds.only(ayat)
        part = some
        _state.update { it.copy(ticked = ticked, passage = Passage(ayat, some.ayat)) }
    }

    private suspend fun restore() {
        val key = run!!.key
        val draft = tools.drafts.read(key, HifzDraft.serializer()) ?: return
        if (draft.ayat != now.passage.ayat || (draft.marks.keys + draft.hints).any { it !in 0 until now.total }) return tools.drafts.delete(key)
        voices = Voices(tools.drafts.folder(key), tools.app, draft.takes)
        began += draft.began
        seconds = draft.seconds
        _state.update { it.copy(heard = draft.marks, hints = draft.hints, passed = draft.passed, unsaved = true, phase = HifzPhase.Paused) }
    }

    private fun keepDraft() {
        if (!drafted || !now.unsaved || now.result.asked == 0) return
        tools.drafts.write(run!!.key, HifzDraft.serializer(), HifzDraft(now.passage.ayat, now.heard, now.hints, now.passed, seconds, began.toList(), voices.count), voices)
    }

    // Choices

    fun choose(ayat: Set<Int>) {
        reset()
        val ticked = if (ayat.size == now.count) emptySet() else ayat
        if (run == null) tools.setOwn(PracticeSettings.ayat(QuranPractice.Hifz, now.surah), ticked.sorted().joinToString(","))
        takePart(ticked)
    }

    fun setShown(shown: Int) {
        _state.update { it.copy(shown = shown) }
        if (run == null) tools.settings[PracticeSettings.shown] = shown
    }

    // The reciter

    /** Ayat that follow each other are recited without a break. */
    fun listen(ayat: List<Int>) {
        if (isQuiz || now.phase == HifzPhase.Reciting) return
        stopListening()
        val surah = now.surah
        _state.update { it.copy(listening = true, problem = null) }
        listening = scope.launch {
            val text = tools.quran.text()
            var left = ayat
            while (left.isNotEmpty()) {
                val first = left.first()
                val through = left.withIndex().takeWhile { (index, ayah) -> ayah == first + index }.last().value
                val (from, to) = (text.verse(surah, first) ?: break) to (text.verse(surah, through) ?: break)
                tools.player.play(from, to, translated = false)
                // Until it is over, or somebody stopped it on the lock screen.
                val last = lastHeard(from)
                left = if (last == to) left.filter { it > through } else emptyList()
            }
            _state.update { it.copy(listening = false) }
        }
    }

    /** Waits until the player is idle again, and gives the last ayah it was at. */
    private suspend fun lastHeard(from: Int): Int {
        var last = from
        tools.player.state.first { heard ->
            heard.verse?.let { last = it }
            heard.status == Recitation.Status.Idle
        }
        return last
    }

    fun stopListening() {
        if (!now.listening) return
        listening?.cancel()
        listening = null
        _state.update { it.copy(listening = false) }
        tools.player.stop()
    }

    // Reciting

    /** Back to choosing, with nothing recited. */
    fun reset() {
        halt()
        stopListening()
        clear()
        _state.update { it.copy(phase = HifzPhase.Setup) }
    }

    private fun clear() {
        if (!drafted) voices.delete()
        voices = fresh()
        began.clear()
        seconds = 0.0
        since = null
        _state.update { it.copy(heard = emptyMap(), hints = emptySet(), peeked = emptySet(), passed = 0, problem = null, micOff = false, message = null, saved = null, unsaved = false) }
    }

    fun start() {
        if (part == null || now.phase == HifzPhase.Leading || saving?.isActive == true) return
        halt()
        stopListening()
        clear()
        val lead = now.lead
        if (isQuiz && lead != null) lead(lead) else recite(0)
    }

    /** The ayah to go on from is recited to the student. Without a connection it is only on the screen, so go on. */
    private fun lead(ayah: Int) {
        _state.update { it.copy(phase = HifzPhase.Leading) }
        turn = scope.launch {
            if (!tools.mayListen()) return@launch fail(MIC_OFF, micOff = true)
            tools.quran.text().verse(now.surah, ayah)?.let { verse ->
                val reading = async { tools.player.recite(verse, run!!.lesson.setup.reciter) }
                // A long ayah that is being heard is not cut off: only one that does not start is left out.
                withTimeoutOrNull(25_000) { reading.await() } ?: if (tools.player.state.value.status == Recitation.Status.Playing) reading.await() else reading.cancel()
            }
            recite(0)
        }
    }

    fun practise(ayat: List<Int>) { choose(ayat.toSet()); start() }

    fun pause() {
        if (now.phase == HifzPhase.Leading) {
            halt()
            _state.update { it.copy(phase = HifzPhase.Setup) }
        } else if (now.phase == HifzPhase.Reciting) {
            halt()
            _state.update { it.copy(phase = HifzPhase.Paused) }
            keepDraft()
        }
    }

    fun resume() = recite(min(now.passed, now.total - 1))

    /** The next covered word. */
    fun hint() {
        val state = now
        val word = (state.passed until state.total).firstOrNull { !state.isShown(it, state.passage.place(it)) } ?: return
        _state.update { it.copy(hints = it.hints + word, stuck = false) }
    }

    /** Uncovers a word. Before Start it is only a peek; after that it counts as a hint. false: it is not covered. */
    fun uncover(word: Int, recitedPlace: Int?): Boolean {
        if (now.isShown(word, now.passage.place(word), recitedPlace)) return false
        if (!isQuiz) _state.update { if (it.phase == HifzPhase.Setup) it.copy(peeked = it.peeked + word) else it.copy(hints = it.hints + word) }
        return true
    }

    /** Closes the microphone and keeps what it heard. */
    private fun halt() {
        turn?.cancel()
        turn = null
        if (now.hearing) keepSound()
        tools.session.stop()
        if (now.phase == HifzPhase.Leading) tools.player.stop()
        since?.let { seconds += java.time.Duration.between(it, Instant.now()).toMillis() / 1000.0 }
        since = null
        _state.update { it.copy(hearing = false, stuck = false) }
    }

    private fun keepSound() { if (voices.keep(tools.session.recording) >= 0) began += opened }

    private fun fail(reason: String?, micOff: Boolean = false) {
        halt()
        _state.update { it.copy(phase = if (it.heard.isEmpty()) HifzPhase.Setup else HifzPhase.Paused, problem = reason, micOff = micOff) }
        keepDraft()
    }

    private fun recite(from: Int) {
        val part = part ?: return
        // Called at the end of the reading before a question too, which is this same turn.
        val before = turn
        turn = null
        halt()
        stopListening()
        tools.player.pause() // The checker would hear it too.
        _state.update { state ->
            state.copy(heard = state.heard.filterKeys { it < from }, passed = from, phase = HifzPhase.Reciting, problem = null, micOff = false, unsaved = run != null)
        }
        turn = scope.launch {
            try {
                if (!tools.mayListen()) return@launch fail(MIC_OFF, micOff = true)
                val id = tools.checker.begin(part, from, keepGoing = true)
                tools.session.keeps = true
                tools.session.start()
                since = Instant.now()
                opened = since!!.toAppleSeconds()
                _state.update { it.copy(hearing = true) }
                follow(id)
                finish()
            } catch (reason: CancellationException) {
                throw reason
            } catch (_: ModelMissing) {
                fail(null)
            } catch (reason: Exception) {
                fail(reason.message ?: "Something went wrong. Please try again.")
            }
        }
        before?.cancel()
    }

    /** Until the last word is finished. */
    private suspend fun follow(id: Int) {
        val checks = Checks(now.mode, tools.settings)
        val take = voices.count
        var moved = System.nanoTime()
        while (true) {
            val piece = tools.session.take()
            if (piece == null) { delay(50); continue }
            val answer = tools.checker.feed(piece, id) ?: throw IllegalStateException("The checker was used elsewhere. Please try again.")
            if (answer.done != now.passed || answer.words.isNotEmpty()) moved = System.nanoTime()
            _state.update { state ->
                state.copy(
                    heard = if (answer.words.isEmpty()) state.heard else state.heard + answer.words.associate { it.index to checks.judge(it, take) }, passed = answer.done,
                    // Longer than the longest madd or a breath.
                    stuck = System.nanoTime() - moved > 7_000_000_000,
                )
            }
            if (answer.state == Follower.State.Finished) return
        }
    }

    /** Stop, or the last word was finished. */
    fun finish() {
        halt()
        _state.update { it.copy(phase = HifzPhase.Done) }
        if (run == null || now.result.asked == 0) {
            _state.update { it.copy(unsaved = false) }
            if (drafted) tools.drafts.delete(run!!.key)
            return
        }
        // Not cancelled with the screen: what was recited is kept.
        saving = tools.app.launch(Dispatchers.Main.immediate) { save() }
    }

    /** Waits for the answer to be kept, before the next question. */
    suspend fun saved() { saving?.join() }

    private suspend fun save() {
        val lesson = run!!.lesson
        val state = now
        val voices = voices
        val id = UUID.randomUUID()
        val outcomes = withContext(Dispatchers.IO) {
            val takes = Takes((0 until voices.count).map { voices.samples(it).toDouble() / Wave.RATE }, began.toList())
            val cuts = takes.cuts(state.passage, state.heard).values
            fun sample(moment: Double) = (moment * Wave.RATE).toInt()
            // One loudness for the whole, so that no ayah is louder than the one before.
            val gain = if (cuts.isEmpty()) 1f else voices.gain(sample(cuts.minOf { it.start }), sample(cuts.maxOf { it.endInclusive }))
            hifzOutcomes(state.result, takes) { ayah, cut ->
                Voices.voiceFile(voices.joined(sample(cut.start), sample(cut.endInclusive)), gain, fade = false)?.let { tools.store.recordings.keep(id, Recordings.wave(ayah), it) }
            }
        }
        val attempt = QuranAttempt(id = id, kind = run.kind, seconds = seconds, ayat = outcomes, tajweed = state.mode == CheckMode.Tajweed, flow = true)
        tools.store.add(attempt, lesson.id)
        if (drafted) tools.drafts.forget(run.key)
        val whole = tools.store.now.lesson(lesson.id)
        _state.update { it.copy(unsaved = false, saved = attempt, message = whole?.let { kept -> savedMessage(kept, kept.complete(attempt).score) }) }
    }

    /** The student's voice in one word. */
    suspend fun voice(word: Int): ByteArray? {
        val mark = now.heard[word] ?: return null
        val last = word == now.passage.range(now.passage.place(word)).last
        return voices.part(mark.take, (mark.from ?: return null) - 0.06..(mark.to ?: return null) + if (last) 0.3 else 0.03)
    }

    /** All that was recited, with half a second between the parts. */
    fun sound(): List<ShortArray> = (0 until voices.count).map { voices.sound(it, 0, max(0, voices.samples(it))) }
    val hasSound get() = voices.count > 0

    fun discard() {
        halt()
        if (drafted) tools.drafts.delete(run!!.key)
        _state.update { it.copy(unsaved = false, phase = HifzPhase.Setup) }
    }

    fun close() {
        pause()
        stopListening()
        val (own, kept) = voices to now.unsaved
        if (!drafted) tools.app.launch { saving?.join(); own.delete() } else if (!kept) tools.app.launch { saving?.join(); tools.drafts.delete(run!!.key) }
        tools.close()
    }
}
