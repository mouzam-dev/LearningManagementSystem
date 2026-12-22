package com.mujassir.daura.feature.practice

import com.mujassir.daura.core.audio.Recitation
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.WordLevel
import com.mujassir.daura.reciteengine.Follower
import com.mujassir.daura.reciteengine.SurahSounds
import com.mujassir.daura.recitemodel.ModelMissing
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SurahPhase { Ready, Opening, Reciting, Paused, Ended }

data class SurahState(
    val surah: Int = 1, val name: String = "", val arabic: String = "", val passage: Passage = Passage(emptyList(), emptyList()), val loadError: String? = null,
    val phase: SurahPhase = SurahPhase.Ready, val heard: Map<Int, Mark> = emptyMap(), /** The word to go on from. */ val place: Int = 0,
    val atMistake: Boolean = false, /** How often it stopped at a mistake. */ val stops: Int = 0, val mode: CheckMode = CheckMode.Basic,
    val listening: Boolean = false, val status: String = CHOOSE, val micOff: Boolean = false,
) {
    val total get() = passage.total
    companion object {
        const val CHOOSE = "Choose a surah, then start."
        const val READY = "Tap Start, then recite."
        const val FINISHED = "Surah finished. Masha'Allah!"
    }
}

/** Runs Full Surah: it follows the student and stops at the first clear mistake. Nothing is saved. Everything on the main thread. */
class SurahPractice(private val tools: PracticeTools, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(SurahState(mode = CheckMode.of(tools.settings[PracticeSettings.mode(QuranPractice.Nazra)])))
    val state: StateFlow<SurahState> = _state
    private val now get() = _state.value

    private var sounds: SurahSounds? = null
    private var text: QuranText? = null
    private var turn: Job? = null
    private var loading: Job? = null
    private var listening: Job? = null
    private var voices = tools.passing()

    /** The word of the surah the reciter is saying. */
    val recited = combine(_state, tools.player.state) { state, heard ->
        val verse = heard.verse
        val text = text
        if (!state.listening || verse == null || text == null || text.surahOf(verse) != state.surah) return@combine null
        val place = text.ayahOf(verse) - 1
        val words = state.passage.words.getOrNull(place) ?: return@combine null
        text.spokenAt(verse, heard.position, words.size)?.let { state.passage.starts[place] + it }
    }.distinctUntilChanged()

    init {
        scope.launch { tools.session.trouble.collect { if (now.phase == SurahPhase.Reciting) pause() } }
        scope.launch { tools.settings.flow(PracticeSettings.mode(QuranPractice.Nazra)).drop(1).collect { key -> _state.update { it.copy(mode = CheckMode.of(key)) } } }
    }

    fun open(surah: Int) {
        halt()
        stopListening()
        loading?.cancel()
        sounds = null
        _state.update { SurahState(surah = surah, mode = it.mode) }
        loading = scope.launch {
            try {
                val quran = tools.quran.text().also { text = it }
                val chapter = quran.chapter(surah)
                _state.update { it.copy(name = chapter?.name ?: "Surah $surah", arabic = chapter?.arabic.orEmpty()) }
                val loaded = tools.checker.surah(surah)
                sounds = loaded
                _state.update { it.copy(passage = Passage((1..loaded.ayat.size).toList(), loaded.ayat), loadError = null) }
                startOver()
            } catch (reason: CancellationException) {
                throw reason
            } catch (reason: Exception) {
                _state.update { it.copy(loadError = reason.message ?: "Please try again.") }
            }
        }
    }

    /** Clears the marks, ready to recite from the first word. */
    private fun startOver() {
        voices.delete()
        voices = tools.passing()
        _state.update { it.copy(heard = emptyMap(), stops = 0, place = 0, atMistake = false, phase = SurahPhase.Ready, status = SurahState.READY, micOff = false) }
    }

    // The reciter

    fun listen(fromAyah: Int, throughAyah: Int = now.passage.ayat.size) {
        if (now.phase == SurahPhase.Reciting || now.phase == SurahPhase.Opening) return
        stopListening()
        val surah = now.surah
        _state.update { it.copy(listening = true) }
        listening = scope.launch {
            val text = tools.quran.text()
            val from = text.verse(surah, fromAyah)
            if (from != null) {
                tools.player.play(from, text.verse(surah, throughAyah), translated = false)
                tools.player.state.first { it.status == Recitation.Status.Idle }
            }
            _state.update { it.copy(listening = false) }
        }
    }

    fun stopListening() {
        if (!now.listening) return
        listening?.cancel()
        _state.update { it.copy(listening = false) }
        tools.player.stop()
    }

    // Reciting

    fun start() { startOver(); recite(0) }
    /** A new recitation at the marked word, which clears the marks from there on. */
    fun resume() = recite(now.place)

    fun pause() {
        if (now.phase != SurahPhase.Reciting && now.phase != SurahPhase.Opening) return
        halt()
        _state.update { it.copy(phase = SurahPhase.Paused, atMistake = false, status = "Paused") }
    }

    fun stop() {
        halt()
        _state.update {
            if (it.heard.isEmpty()) it.copy(phase = SurahPhase.Ready, atMistake = false, status = SurahState.READY)
            else it.copy(phase = SurahPhase.Ended, atMistake = false, status = "Stopped. Your report is above.")
        }
    }

    /** The checker was wrong about the marked word: it counts as right, and the recitation goes on after it. */
    fun itWasRight() {
        val place = now.place
        val mark = now.heard[place] ?: return
        _state.update { it.copy(heard = it.heard + (place to mark.copy(level = WordLevel.Ok, rules = emptyList(), notes = emptyList())), atMistake = false) }
        if (place + 1 < now.total) recite(place + 1) else _state.update { it.copy(phase = SurahPhase.Ended, place = 0, status = SurahState.FINISHED) }
    }

    private fun halt() {
        turn?.cancel()
        turn = null
        if (now.phase == SurahPhase.Reciting) voices.keep(tools.session.recording)
        tools.session.stop()
    }

    private fun fail(reason: String, micOff: Boolean = false) {
        halt()
        _state.update { it.copy(phase = if (it.place > 0) SurahPhase.Paused else SurahPhase.Ready, status = reason, micOff = micOff) }
    }

    private fun recite(from: Int) {
        val sounds = sounds ?: return
        halt()
        stopListening()
        tools.player.pause()
        _state.update { it.copy(phase = SurahPhase.Opening, place = from, atMistake = false, status = "Getting ready…", micOff = false) }
        turn = scope.launch {
            try {
                if (!tools.mayListen()) return@launch fail(MIC_OFF, micOff = true)
                val id = tools.checker.begin(sounds, from, keepGoing = false)
                tools.session.keeps = true
                tools.session.start()
                _state.update { state -> state.copy(phase = SurahPhase.Reciting, heard = state.heard.filterKeys { it < from }, status = "Listening…") }
                follow(id)
            } catch (reason: CancellationException) {
                throw reason
            } catch (_: ModelMissing) {
                fail(SurahState.READY)
            } catch (reason: Exception) {
                fail(reason.message ?: "Something went wrong. Please try again.")
            }
        }
    }

    private suspend fun follow(id: Int) {
        val checks = Checks(now.mode, tools.settings)
        val take = voices.count
        while (true) {
            val piece = tools.session.take()
            if (piece == null) { delay(50); continue }
            val answer = tools.checker.feed(piece, id) ?: throw IllegalStateException("The checker was used elsewhere. Please try again.")
            val status = if (answer.begun) "Listening…" else "Waiting for you to begin…"
            _state.update { state ->
                val heard = if (answer.words.isEmpty()) state.heard else state.heard + answer.words.associate { it.index to checks.judge(it, take) }
                state.copy(heard = heard, place = min(answer.done, max(0, state.total - 1)), status = status)
            }
            when (answer.state) {
                Follower.State.Listening -> continue
                Follower.State.Mistake -> {
                    halt()
                    _state.update {
                        it.copy(phase = SurahPhase.Paused, stops = it.stops + 1, atMistake = it.place in it.heard, status = "Check the marked word, then tap Continue to go on from it.")
                    }
                }
                Follower.State.Lost -> {
                    halt()
                    _state.update {
                        it.copy(
                            phase = SurahPhase.Paused,
                            status = if (it.place > 0) "The checker lost its place. Tap Continue and go on from the marked word." else "The checker could not follow. Tap Continue and start again.",
                        )
                    }
                }
                Follower.State.Finished -> {
                    halt()
                    _state.update { it.copy(phase = SurahPhase.Ended, place = 0, status = SurahState.FINISHED) }
                }
            }
            return
        }
    }

    suspend fun voice(word: Int): ByteArray? {
        val mark = now.heard[word] ?: return null
        val last = word == now.passage.range(now.passage.place(word)).last
        return voices.part(mark.take, (mark.from ?: return null) - 0.06..(mark.to ?: return null) + if (last) 0.3 else 0.03)
    }

    fun sound(): List<ShortArray> = (0 until voices.count).map { voices.sound(it, 0, voices.samples(it)) }
    val hasSound get() = voices.count > 0

    fun close() {
        halt()
        stopListening()
        voices.delete()
        tools.close()
    }
}
