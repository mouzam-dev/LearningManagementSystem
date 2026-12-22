package com.mujassir.daura.feature.practice

import android.content.Context
import com.mujassir.daura.core.audio.LessonEnd
import com.mujassir.daura.core.audio.RecitationPlayer
import com.mujassir.daura.core.audio.WordAudio
import com.mujassir.daura.core.audio.mic.ReciteSession
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.content.quran.Script
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Setting
import com.mujassir.daura.recitemodel.RecitationChecker
import com.mujassir.daura.recitemodel.ReciteModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val MIC_OFF = "Microphone access is off. Allow it in Settings."

/** What every practice works with. Not shared: each view model has a microphone of its own, and closes it with [close]. */
class PracticeTools @Inject constructor(
    @ApplicationContext val context: Context, val checker: RecitationChecker, val session: ReciteSession, val model: ReciteModel, val player: RecitationPlayer,
    val audio: WordAudio, val settings: AppSettings, val quran: QuranContent, val store: QuranLessonStore, val people: People, val drafts: Drafts,
    @AppScope val app: CoroutineScope,
) {
    val microphone = MicrophoneAsk()

    /** The chosen value of a setting that each person has of their own (agreed rule A1). */
    fun <T : Any> own(setting: Setting<T>): T = settings[setting.of(people.now.person)]
    fun <T : Any> setOwn(setting: Setting<T>, value: T) { settings[setting.of(people.now.person)] = value }

    /** Asks the first time. */
    suspend fun mayListen(): Boolean = session.isAllowed || microphone.ask()

    /** Voices that are gone with the screen. */
    fun passing() = Voices(File(context.cacheDir, "practice/${UUID.randomUUID()}"), app)

    /** Loads the speech model early, so that Start is quick. */
    suspend fun warm() { if (model.state.value.ready) runCatching { checker.prepare() } }

    fun close() { session.stop(); microphone.answer(false) }
}

/** Asking for the microphone, which only a screen can do: see `MicrophonePermission`. */
class MicrophoneAsk {
    private val _asked = MutableStateFlow(false)
    val asked: StateFlow<Boolean> = _asked
    private var waiting: CompletableDeferred<Boolean>? = null

    suspend fun ask(): Boolean {
        val answer = CompletableDeferred<Boolean>().also { waiting = it }
        _asked.value = true
        return answer.await()
    }

    fun answer(allowed: Boolean) {
        _asked.value = false
        waiting?.complete(allowed)
        waiting = null
    }
}

/** A lesson being practised, or a question of a quiz. */
data class Run(val lesson: QuranLessonPlan, val kind: PracticeKind = PracticeKind.Full, val question: Question? = null) {
    data class Question(val number: Int, val of: Int) { val isLast get() = number == of }

    val ayat: List<Int> = if (kind == PracticeKind.Missed) lesson.missed else lesson.ayat
    val key get() = DraftKey(lesson.id, kind)
    val title get() = question?.let { "Question ${it.number} of ${it.of}" } ?: if (kind == PracticeKind.Missed) "Missed Ayat" else lesson.child.ifEmpty { "Lesson" }
}

/** What was saved, in a sentence. */
fun savedMessage(lesson: QuranLessonPlan, score: Double) =
    if (lesson.passes(score)) "Lesson passed with ${percent(score)}. Masha'Allah!" else "Saved: ${percent(score)}. ${percent(lesson.minimum)} passes."

/** Which of the checked words of an ayah the reciter is at, from 0; null before the first. */
fun QuranText.spokenAt(verse: Int, position: Int, count: Int): Int? =
    if (position < 1) null else (wordAt(verse, position, Script.Uthmani) - 1).coerceIn(0, count - 1)

/** The number of a word in the recordings of single words; null where they count the ayah's words differently and have none of it by itself. */
fun QuranText.clearNumber(verse: Int, word: Int): Int? {
    if (key(verse) == "37:130") return null
    val number = (1..word + 1).firstOrNull { wordAt(verse, it, Script.Uthmani) == word + 1 } ?: return null
    // The one before a jump is read together with the next.
    return number.takeIf { wordAt(verse, it + 1, Script.Uthmani) == word + 2 }
}

/** Plays one word: read clearly by itself, in the student's own voice, or both, to compare. */
class WordPlayer(private val tools: PracticeTools, private val scope: CoroutineScope) {
    enum class Playing { Loading, Clear, Own }
    data class State(val playing: Playing? = null, val problem: String? = null)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var job: Job? = null

    /** [clear]: read the word clearly. [own]: gives the student's voice as a WAV file. */
    fun play(surah: Int, ayah: Int, word: Int, clear: Boolean, speed: Double = 1.0, own: (suspend () -> ByteArray?)? = null) = start {
        if (clear) {
            val text = tools.quran.text()
            val number = text.verse(surah, ayah)?.let { text.clearNumber(it, word) } ?: return@start "There is no recording of this word by itself."
            _state.value = State(Playing.Loading)
            val file = tools.audio.clear(surah, ayah, number) ?: return@start "This word could not load. Check your internet connection."
            _state.value = State(Playing.Clear)
            if (!tools.audio.play(file, speed.toFloat())) return@start null
        }
        val voice = own?.invoke() ?: return@start null
        if (clear) delay(350)
        hear(voice)
    }

    /** The student's voice alone. */
    fun play(own: suspend () -> ByteArray?) = start { own()?.let { hear(it) } ?: "This recording could not be played." }

    private suspend fun hear(voice: ByteArray): String? {
        _state.value = State(Playing.Own)
        val file = File(tools.context.cacheDir, "practice/own-${UUID.randomUUID()}.wav")
        return try {
            withContext(Dispatchers.IO) { file.parentFile?.mkdirs(); file.writeBytes(voice) }
            tools.audio.play(file)
            null
        } catch (_: java.io.IOException) {
            "This recording could not be played."
        } finally { file.delete() }
    }

    private fun start(play: suspend () -> String?) {
        stop()
        // Two sounds at once cannot be compared.
        tools.player.pause()
        job = scope.launch { _state.value = State(problem = play()) }
    }

    fun stop() {
        job?.cancel()
        job = null
        _state.value = State()
    }
}

/** Why the reciter stopped, to show; null when the ayah was heard. */
fun LessonEnd.problem(): String? = when (this) {
    LessonEnd.Heard -> null
    LessonEnd.Stopped -> "The recitation stopped."
    is LessonEnd.Failed -> reason
}

/** The setting that keeps which ayat of a surah were chosen, and those of them the surah has; empty for all. */
fun PracticeTools.chosenAyat(practice: QuranPractice, surah: Int, count: Int): Set<Int> =
    PracticeSettings.numbers(own(PracticeSettings.ayat(practice, surah))).filter { it in 1..count }.toSet().let { if (it.size == count) emptySet() else it }
