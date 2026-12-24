package com.mujassir.daura.feature.arabic

import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.content.arabic.ArabicLine
import com.mujassir.daura.reciteengine.Listening
import com.mujassir.daura.reciteengine.parts
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where single words and lines of a report come from, and how they are played. */
internal interface VoiceSource {
    /** What the speech checker hears in 16 kHz sound; null without one. */
    suspend fun hear(sound: FloatArray): Listening?
    /** The line's own clip as 16 kHz sound. */
    suspend fun clip(line: ArabicLine): FloatArray?
    /** A reciter's recording of a word of the Qur'an that a line quotes; null if there is none. */
    suspend fun recited(place: Int, line: ArabicLine): File?
    /** Plays a file to its end. false: it could not be played. */
    suspend fun play(file: File): Boolean
}

/** Plays the lines of a report as the learner said them, and single words: as they should sound, as they were said, or both. */
internal class WordVoices(private val source: VoiceSource, private val folder: File, private val scope: CoroutineScope) {
    enum class Playing { Loading, Clear, Own }
    data class State(
        val playing: Playing? = null, /** The line that is heard whole. */ val line: Int? = null, val problem: String? = null,
        /** The words of the learner's lines that can be heard by themselves. */
        val own: Set<Pair<Int, Int>> = emptySet(),
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var job: Job? = null
    private var cutting: Job? = null
    private var cuts = emptyMap<Pair<Int, Int>, FloatArray>()

    /** Cuts the learner's words out of their lines. */
    fun prepare(report: DialogueReport) {
        cutting?.cancel()
        cuts = emptyMap()
        _state.update { it.copy(own = emptySet()) }
        cutting = scope.launch {
            for (line in report.lines) {
                val voice = line.voice ?: continue
                if (line.checked == 0) continue
                words(voice.sound, line.line).forEachIndexed { place, word -> if (word != null) cuts = cuts + ((line.id to place) to word) }
                _state.update { it.copy(own = cuts.keys) }
            }
        }
    }

    private suspend fun words(sound: FloatArray, line: ArabicLine): List<FloatArray?> {
        val heard = if (sound.size > 3200) source.hear(sound) else null
        if (heard == null) return line.spokenWords.map { null }
        return withContext(Dispatchers.Default) { heard.parts(line.spokenWords, sound.size).map { part -> part?.let { Wave.normalized(sound.copyOfRange(it.first, it.last + 1)) } } }
    }

    /** [clear]: said correctly. [own]: then as the learner said it. */
    fun play(word: DialogueReport.Word, line: ArabicLine, clear: Boolean, own: Boolean) = start {
        if (clear) {
            show(Playing.Loading)
            // Words of the Qur'an are only ever read by a reciter.
            val heard = if (line.quran != null) {
                val file = source.recited(word.place, line) ?: return@start NONE
                show(Playing.Clear)
                source.play(file)
            } else {
                val sound = source.clip(line)?.let { words(it, line).getOrNull(word.place) } ?: return@start NONE
                show(Playing.Clear)
                hear(sound)
            }
            if (!heard) return@start null
        }
        val sound = cuts[word.line to word.place]?.takeIf { own } ?: return@start null
        if (clear) delay(350)
        show(Playing.Own)
        hear(sound)
        null
    }

    fun play(line: DialogueReport.Line) = start {
        val voice = line.voice ?: return@start null
        _state.update { it.copy(line = line.id) }
        if (hear(withContext(Dispatchers.Default) { voice.cut().first })) null else "This recording could not be played."
    }

    private fun show(playing: Playing) = _state.update { it.copy(playing = playing) }

    private suspend fun hear(sound: FloatArray): Boolean {
        val file = File(folder, "word-${UUID.randomUUID()}.wav")
        return try {
            withContext(Dispatchers.IO) { folder.mkdirs(); file.writeBytes(Wave.file(ShortArray(sound.size) { (sound[it].coerceIn(-1f, 1f) * 32767).toInt().toShort() })) }
            source.play(file)
        } catch (_: IOException) { false } finally { file.delete() }
    }

    private fun start(play: suspend () -> String?) {
        stop()
        job = scope.launch {
            val problem = play()
            _state.update { State(problem = problem, own = it.own) }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _state.update { State(own = it.own) }
    }

    /** The practice begins again, or is closed. */
    fun clear() {
        stop()
        cutting?.cancel()
        cuts = emptyMap()
        _state.value = State()
    }

    private companion object { const val NONE = "There is no recording of this word by itself." }
}
