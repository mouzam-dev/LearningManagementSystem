package com.mujassir.daura.feature.qaida

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.mujassir.daura.core.audio.mic.MicrophoneUnavailable
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.setting
import com.mujassir.daura.recitemodel.ReciteModel
import com.mujassir.daura.reciteengine.Likeness
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How a page is played. For the phone, not for a person, and lessons do not use it. */
internal data class Playback(
    val speed: Double = 1.0, val repeat: Int = 1, val reciteAlong: Boolean = false, val check: Boolean = true, val instructions: Boolean = false,
    /** Seconds between letters. */
    val delay: Double = 0.0,
) {
    companion object {
        private val SPEED = setting("qaida-speed", 1.0)
        private val REPEAT = setting("qaida-repeat", 1)
        private val ALONG = setting("qaida-recite-along", false)
        private val CHECK = setting("qaida-check", true)
        private val VOICE = setting("qaida-voice-instructions", false)
        private val DELAY = setting("qaida-letter-delay", 0.0)
        val DELAYS = listOf(0.0, 1.0, 2.5, 5.0)

        private fun of(speed: Double, repeat: Int, delay: Double, along: Boolean, check: Boolean, voice: Boolean) =
            Playback(if (speed < 1) 0.75 else 1.0, repeat.coerceIn(1, 3), along, check, voice, DELAYS.minBy { abs(it - delay) })
        fun read(settings: AppSettings) = of(settings[SPEED], settings[REPEAT], settings[DELAY], settings[ALONG], settings[CHECK], settings[VOICE])
        fun flow(settings: AppSettings): Flow<Playback> = combine(settings.flow(SPEED), settings.flow(REPEAT), settings.flow(DELAY), combine(settings.flow(ALONG), settings.flow(CHECK), settings.flow(VOICE), ::Triple)) { speed, repeat, delay, (along, check, voice) ->
            of(speed, repeat, delay, along, check, voice)
        }
        fun write(settings: AppSettings, value: Playback) {
            settings[SPEED] = value.speed
            settings[REPEAT] = value.repeat
            settings[DELAY] = value.delay
            settings[ALONG] = value.reciteAlong
            settings[CHECK] = value.check
            settings[VOICE] = value.instructions
        }
    }
}

/** How a try beside a page went. */
internal enum class Along(val label: String) { Heard("Heard"), Right("Correct"), Close("Nearly"), Different("Listen again") }

/** What follows a try on a page: the words, how long they show, and whether the letter plays once more. */
internal class Answer(val sign: Along, val words: String, val millis: Long, val again: Boolean)

/** [wrong]: how many tries at this letter were not right before this one. null: it was not checked. */
internal fun answer(likeness: Likeness?, wrong: Int): Answer {
    val sign = when (likeness) { null -> Along.Heard; Likeness.Same -> Along.Right; Likeness.Close -> Along.Close; Likeness.Different, Likeness.Nothing -> Along.Different }
    return when {
        likeness == null -> Answer(sign, "Good", 900, false)
        likeness == Likeness.Same -> Answer(sign, "Well done", 900, false)
        wrong >= 2 -> Answer(sign, "Let’s go on, and come back to it later", 900, false)
        likeness == Likeness.Close -> Answer(sign, "Nearly! Listen once more", 1400, true)
        likeness == Likeness.Nothing -> Answer(sign, "I couldn’t hear that clearly. Listen again, then try", 1400, true)
        else -> Answer(sign, "Listen again, then try", 1400, true)
    }
}

/** A page being read and played, and recited along with. Nothing is saved but the page. */
@HiltViewModel
internal class PageModel @Inject constructor(
    saved: SavedStateHandle, private val desk: QaidaDesk, private val player: QaidaPlayer, private val sounds: QaidaSounds,
    private val ear: QaidaEar, private val check: QaidaCheck, private val coach: VoiceCoach, private val speech: ReciteModel,
) : ViewModel() {
    data class State(
        val book: QaidaBook? = null, val page: Int = 1, val active: QaidaMark? = null,
        /** Something plays, waits or listens. */
        val running: Boolean = false, val listening: Boolean = false, val prompt: String = LISTENING, val sign: Along? = null,
        val error: String? = null, val refused: Boolean = false, val large: Boolean = false, val loading: Float? = null,
        /** The microphone has to be asked for before this plays. */
        val askFor: QaidaMark? = null,
    ) {
        val marks get() = book?.onPage(page).orEmpty()
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = combine(_state, sounds.progress) { state, progress ->
        state.copy(loading = if (state.running) state.active?.let { progress[it.video] } else null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), _state.value)
    val playback: StateFlow<Playback> = Playback.flow(desk.settings).stateIn(viewModelScope, SharingStarted.Eagerly, Playback.read(desk.settings))
    val checker = speech.state
    val checkerSize = speech.size

    private var job: Job? = null
    private var preparing: Job? = null
    private val how get() = Playback.read(desk.settings)

    init {
        player.onLost = ::stop
        viewModelScope.launch { ear.trouble.collect { stop() } }
        viewModelScope.launch {
            val route = saved.toRoute<Routes.QaidaPage>()
            val book = desk.content.book()
            desk.store.awaitLoaded()
            // After Android stopped the app it opens where the reader had come to.
            val first = saved.get<Boolean>("opened") != true
            saved["opened"] = true
            val page = if (first && route.page >= 0) route.page.coerceAtMost(QaidaBook.LAST_PAGE) else desk.page()
            _state.update { it.copy(book = book, page = page) }
            desk.opened()
            desk.remember(page)
            ready()
            if (first && route.play) _state.value.marks.firstOrNull()?.let(::play)
        }
    }

    /** Opens what this page needs, if it is on the phone, so that a tap sounds at once and the first check is quick. */
    private fun ready() {
        val mark = _state.value.marks.firstOrNull() ?: return
        player.ready(mark.video, mark.start)
        preparing?.cancel()
        if (how.reciteAlong && how.check && speech.state.value.ready && sounds.saved(mark.video) != null)
            preparing = viewModelScope.launch { quietly { check.prepare(mark) } }
    }

    private suspend fun quietly(work: suspend () -> Unit) = try { work() } catch (stopped: CancellationException) { throw stopped } catch (_: Exception) {}

    fun turn(page: Int) {
        val to = page.coerceIn(0, QaidaBook.LAST_PAGE)
        if (_state.value.book == null || to == _state.value.page) return
        stop()
        open(to)
    }

    private fun open(page: Int) {
        _state.update { it.copy(page = page, active = null, error = null) }
        desk.remember(page)
        ready()
    }

    fun large(open: Boolean) {
        _state.update { it.copy(large = open) }
        val now = _state.value
        if (open && !now.running) (now.active ?: now.marks.firstOrNull())?.let(::play)
    }

    fun set(value: Playback) {
        val old = how
        Playback.write(desk.settings, value)
        player.speed(value.speed)
        val now = _state.value
        if (old.reciteAlong != value.reciteAlong || old.check != value.check) ready()
        // It goes on from the same letter in the new way. A change of speed is heard at once without that.
        if (now.running && value.copy(speed = old.speed) != old) now.active?.let(::play)
    }

    fun togglePage() { val now = _state.value; if (now.running) stop() else now.marks.firstOrNull()?.let(::play) }
    fun toggleLarge() { val now = _state.value; if (now.running) stop(keepPlace = true) else (now.active ?: now.marks.firstOrNull())?.let(::play) }

    fun next() {
        val now = _state.value
        val at = now.marks.indexOf(now.active)
        now.marks.getOrNull(at + 1)?.let(::play) ?: run { job?.cancel(); job = viewModelScope.launch { pageOver()?.let { run(it) } ?: stop() } }
    }

    /** On the first letter it plays that one again. */
    fun previous() {
        val now = _state.value
        now.marks.getOrNull(maxOf(0, now.marks.indexOf(now.active) - 1))?.let(::play)
    }

    fun play(mark: QaidaMark) {
        if (how.reciteAlong && !ear.isAllowed) { stop(); _state.update { it.copy(active = mark, askFor = mark) }; return }
        job?.cancel()
        job = viewModelScope.launch { run(mark) }
    }

    fun microphone(given: Boolean) {
        val mark = _state.value.askFor
        _state.update { it.copy(askFor = null) }
        if (!given && mark != null) microphoneRefused()
        if (given && mark != null) play(mark)
    }

    fun microphoneRefused() = _state.update { it.copy(refused = true, error = "Allow the microphone in Settings to recite along.") }

    fun stop() = stop(keepPlace = false)

    private fun stop(keepPlace: Boolean) {
        job?.cancel()
        job = null
        ear.off()
        coach.stop()
        player.quiet()
        _state.update { it.copy(running = false, listening = false, sign = null, prompt = LISTENING, active = if (keepPlace) it.active else null) }
    }

    /** "Close" or "Skip" while it listens: the next letter plays after five seconds. */
    fun skipListening() {
        val now = _state.value
        val mark = now.active ?: return
        if (!now.listening) return
        job?.cancel()
        ear.off()
        coach.stop()
        _state.update { it.copy(listening = false, sign = null, prompt = LISTENING) }
        job = viewModelScope.launch {
            delay(5_000)
            after(mark)?.let { run(it) } ?: stop()
        }
    }

    /** What plays after a letter. At the end of a page the big player turns to the next page that has letters. */
    private suspend fun after(mark: QaidaMark): QaidaMark? {
        val marks = _state.value.marks
        return marks.getOrNull(marks.indexOf(mark) + 1) ?: pageOver()
    }

    private suspend fun pageOver(): QaidaMark? {
        val now = _state.value
        val next = now.book?.pageAfter(now.page)
        if (!now.large || next == null) return null
        open(next)
        _state.update { it.copy(active = it.marks.firstOrNull()) }
        delay(600)
        return _state.value.marks.firstOrNull()
    }

    private suspend fun run(from: QaidaMark) {
        var mark: QaidaMark? = from
        var wrong = 0
        _state.update { it.copy(running = true, listening = false, sign = null, prompt = LISTENING, error = null, refused = false) }
        try {
            while (mark != null) {
                val now: QaidaMark = mark
                _state.update { it.copy(active = now, listening = false, sign = null, prompt = LISTENING) }
                val how = how
                if (!how.reciteAlong && how.repeat == 1 && how.delay == 0.0) {
                    // Without a gap to the end of the page, or of its part in this file.
                    val marks = _state.value.marks
                    val row = marks.drop(marks.indexOf(now)).takeWhile { it.video == now.video }
                    player.play(now.video, now.start, row.last().end, how.speed, row.drop(1).map { one -> one.start to { _state.update { it.copy(active = one) } } })
                    mark = after(row.last())
                    continue
                }
                // Titles and explanations are only played.
                val along = how.reciteAlong && now.recite
                if (along && !how.instructions) ear.on()
                var ended = 0L
                val times = if (wrong > 0) 1 else how.repeat
                for (time in 1..times) {
                    if (time > 1) delay(600)
                    ended = player.play(now.video, now.start, if (along && time == times) now.voiceEnd else now.end, how.speed)
                }
                if (along) {
                    val again = recite(now, how, ended, wrong)
                    if (again) { wrong++; continue }
                } else if (how.delay > 0 && !how.reciteAlong) delay((how.delay * 1000).toLong())
                wrong = 0
                mark = after(now)
            }
            stop()
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (reason: Exception) {
            stop()
            _state.update { it.copy(error = if (reason is MicrophoneUnavailable) reason.message else QaidaSounds.message(reason)) }
        }
    }

    /** Listens to one try. true: the letter plays once more. */
    private suspend fun recite(mark: QaidaMark, how: Playback, ended: Long, wrong: Int): Boolean {
        _state.update { it.copy(listening = true) }
        var from = ended + 50_000_000
        if (how.instructions) {
            // The voice needs the sound to itself, so the microphone starts after it.
            ear.off()
            delay(350)
            _state.update { it.copy(prompt = "Now you try") }
            coach.speak("Now you try.")
            _state.update { it.copy(prompt = LISTENING) }
            from = System.nanoTime() + 50_000_000
        }
        val heard = ear.listen(mark.seconds / how.speed, from) ?: return false // silence: on to the next, without a word
        if (how.instructions) ear.off()
        var likeness: Likeness? = null
        if (how.check && speech.state.value.ready && mark.seconds < 30) {
            _state.update { it.copy(prompt = "Checking…") }
            quietly { likeness = check.judge(heard.sound, mark) }
        }
        val answer = answer(likeness, wrong)
        _state.update { it.copy(sign = answer.sign, prompt = answer.words) }
        if (how.instructions) {
            delay(300)
            coach.speak(if (!answer.again) coach.praise() + " Next." else if (answer.sign == Along.Close) "Nearly. Listen once more." else "Listen again, then try.")
        } else delay(answer.millis)
        return answer.again
    }

    fun download() = speech.download()

    override fun onCleared() {
        stop()
        player.release()
        coach.release()
    }

    companion object { const val LISTENING = "Listening…" }
}

/** Speaks a few words of English between the letters, with the phone's own voice. */
internal class VoiceCoach @Inject constructor(@ApplicationContext private val context: Context) {
    private var engine: TextToSpeech? = null
    private var working: CompletableDeferred<Boolean>? = null
    private var saying: CompletableDeferred<Unit>? = null
    private var said = 0

    private suspend fun ready(): TextToSpeech? {
        val opened = working ?: CompletableDeferred<Boolean>().also { answer ->
            working = answer
            engine = TextToSpeech(context) { answer.complete(it == TextToSpeech.SUCCESS) }
        }
        val engine = engine.takeIf { opened.await() } ?: return null
        val voice = Locale.forLanguageTag("en-IN")
        engine.language = if (engine.isLanguageAvailable(voice) >= TextToSpeech.LANG_AVAILABLE) voice else Locale.ENGLISH
        engine.setPitch(1.1f)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { saying?.complete(Unit) }
            override fun onStop(id: String?, interrupted: Boolean) { saying?.complete(Unit) }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { saying?.complete(Unit) }
        })
        return engine
    }

    /** Until it is said. A phone without a voice says nothing, and nothing waits for it for long. */
    suspend fun speak(text: String) {
        withTimeoutOrNull(8_000) {
            val engine = ready() ?: return@withTimeoutOrNull
            val done = CompletableDeferred<Unit>().also { saying = it }
            if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "qaida") == TextToSpeech.SUCCESS) done.await()
        }
    }

    fun praise() = listOf("Very nice.", "You are doing good.")[said++ % 2]
    fun stop() { engine?.stop() }
    fun release() { engine?.shutdown(); engine = null; working = null }
}
