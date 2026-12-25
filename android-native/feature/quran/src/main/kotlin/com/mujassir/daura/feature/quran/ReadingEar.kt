package com.mujassir.daura.feature.quran

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import com.mujassir.daura.core.design.isWide
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.geometry.Offset
import android.content.Intent
import android.net.Uri
import android.provider.Settings as PhoneSettings
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.LayoutCoordinates
import com.mujassir.daura.core.content.quran.MarkedWords
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.audio.ListenSettings
import com.mujassir.daura.core.audio.Recitation
import com.mujassir.daura.core.audio.mic.ReciteSession
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.content.quran.Script
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.reciteengine.Follower
import com.mujassir.daura.recitemodel.ModelMissing
import com.mujassir.daura.recitemodel.RecitationChecker
import com.mujassir.daura.recitemodel.ReciteModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The microphone and the speech model, as [ReadingEar] uses them. */
interface Hearing {
    /** What the reader was heard to be at, counted in the surah's words from 0. */
    data class Place(val at: Int, /** False while it is only where they are expected to begin. */ val isHeard: Boolean, val isFinished: Boolean)

    val model: StateFlow<ReciteModel.State>
    val size: String
    fun download()
    val isAllowed: Boolean
    /** Something took the sound away. */
    val trouble: Flow<Any>
    /** How many words each ayah has. */
    suspend fun ayat(surah: Int): List<Int>
    suspend fun begin(surah: Int, from: Int): Int
    /** null: the model is used elsewhere now. */
    suspend fun feed(sound: ShortArray, id: Int): Place?
    suspend fun open()
    fun take(): ShortArray?
    fun close()
}

class PhoneHearing @Inject constructor(private val checker: RecitationChecker, private val session: ReciteSession, private val speech: ReciteModel) : Hearing {
    private var first = 0
    override val model get() = speech.state
    override val size get() = speech.size
    override fun download() = speech.download()
    override val isAllowed get() = session.isAllowed
    override val trouble get() = session.trouble
    override suspend fun ayat(surah: Int) = checker.surah(surah).ayat.map { it.size }
    override suspend fun begin(surah: Int, from: Int): Int { first = from; return checker.begin(checker.surah(surah), from, keepGoing = true) }
    override suspend fun feed(sound: ShortArray, id: Int) = checker.feed(sound, id)?.let {
        Hearing.Place(it.at, it.done > first || it.at > first || it.words.isNotEmpty(), it.state == Follower.State.Finished)
    }
    override suspend fun open() = session.start()
    override fun take() = session.take()
    override fun close() = session.stop()
}

/**
 * Hears the user read in Reading Mode, and says which word they are at. Nothing they say is judged or kept: a wrong word, a
 * missed one only moves the place, and a repeat leaves it.
 */
@HiltViewModel
class ReadingEar internal constructor(private val hearing: Hearing, private val settings: AppSettings) : ViewModel() {
    @Inject constructor(hearing: PhoneHearing, settings: AppSettings) : this(hearing as Hearing, settings)

    enum class Problem { NoModel, NoMicrophone, Other }

    val isOn: StateFlow<Boolean> = settings.flow(ListenSettings.readingMic).stateIn(viewModelScope, SharingStarted.Eagerly, settings[ListenSettings.readingMic])
    fun use(on: Boolean) { if (on) close() else forget(); settings[ListenSettings.readingMic] = on }

    /** The word being read, in the form the readers show a recitation. */
    private val _reading = MutableStateFlow(Recitation())
    val reading: StateFlow<Recitation> = _reading
    /** How many words from there are marked: a few to begin with, and then the one being read. */
    private val _words = MutableStateFlow(1)
    val words: StateFlow<Int> = _words
    private val _problem = MutableStateFlow<Problem?>(null)
    val problem: StateFlow<Problem?> = _problem
    private val _isOpen = MutableStateFlow(false)
    val isOpen: StateFlow<Boolean> = _isOpen
    val model get() = hearing.model
    val size get() = hearing.size
    val isAllowed get() = hearing.isAllowed
    val trouble get() = hearing.trouble
    fun download() = hearing.download()

    private var turn: Job? = null
    private var walk: Job? = null
    private var hold = ReadingHold()

    /** Listens from an ayah on, through the end of the Qur'an. */
    fun start(verse: Int, text: QuranText) {
        close()
        hold = ReadingHold()
        _problem.value = null
        if (!hearing.model.value.ready) { _problem.value = Problem.NoModel; return }
        if (!hearing.isAllowed) { _problem.value = Problem.NoMicrophone; return }
        _isOpen.value = true
        turn = viewModelScope.launch {
            try {
                listen(verse, text)
                close()
            } catch (reason: CancellationException) {
                throw reason
            } catch (reason: Exception) {
                hearing.close()
                _isOpen.value = false
                _problem.value = if (reason is ModelMissing) Problem.NoModel else Problem.Other
            }
        }
    }

    fun refused() { close(); _problem.value = Problem.NoMicrophone }

    /** Closes the microphone. The word stays marked. */
    fun close() {
        turn?.cancel()
        turn = null
        walk?.cancel()
        _isOpen.value = false
        hearing.close()
    }

    /** Takes the mark away too. */
    fun forget() { close(); _reading.value = Recitation(); _words.value = 1; _problem.value = null }

    override fun onCleared() = close()

    /** Marks an ayah's first words, before anything is heard. */
    fun begin(verse: Int, text: QuranText) {
        // The last is the ayah's sign.
        _words.value = (text.lastWord(verse) - text.firstWord(verse)).coerceIn(1, 3)
        mark(verse, 1)
    }

    /** Marks the words the user marked themselves. */
    fun show(marked: MarkedWords) {
        _words.value = marked.words
        mark(marked.verse, marked.position)
    }

    private suspend fun listen(from: Int, text: QuranText) {
        var verse = from
        // What was heard last, for a surah that began before the one before it was known to be over.
        var last = ShortArray(0)
        var isOpen = false
        while (true) {
            val chapter = text.chapterOf(verse)
            val starts = hearing.ayat(chapter.id).runningFold(0, Int::plus)
            val end = starts.last() - 1
            val id = hearing.begin(chapter.id, starts[text.ayahOf(verse) - 1])
            if (!isOpen) { hearing.open(); isOpen = true }
            var waiting: ShortArray? = last.takeIf { it.isNotEmpty() }
            var ending = 0
            while (true) {
                val piece = waiting ?: hearing.take()
                waiting = null
                if (piece == null) { delay(50); continue }
                last = (last + piece).let { it.copyOfRange(maxOf(0, it.size - RATE), it.size) }
                val place = hearing.feed(piece, id) ?: throw IllegalStateException("The microphone is in use elsewhere.")
                val at = place.at.coerceAtMost(end)
                if (place.isHeard) {
                    val ayah = starts.indexOfLast { it <= at }.coerceAtMost(chapter.ayat - 1)
                    move(chapter.firstVerse + ayah, at - starts[ayah], starts[ayah + 1] - starts[ayah], text)
                }
                if (place.isFinished) { last = ShortArray(0); break }
                // Some go on with the next surah without a pause.
                if (place.isHeard && at == end) { ending += piece.size; if (ending > RATE * LONGEST_END) break } else ending = 0
            }
            verse = chapter.firstVerse + chapter.ayat
            if (chapter.id == 114) return
        }
    }

    /** [word] is counted from 0, as the checker counts; the readers count as the reciters do. */
    private fun move(verse: Int, word: Int, count: Int, text: QuranText) {
        if (!hold.follows(text.firstWord(verse) + word, verse)) return
        _words.value = 1
        val new = (1..count).lastOrNull { text.wordAt(verse, it, Script.Uthmani) <= word + 1 } ?: 1
        val old = _reading.value
        if (old.verse == verse && old.position == new) return
        walk?.cancel()
        // Fast readers say two or three words between one answer and the next. The mark goes through them all, not over them.
        val steps = if (old.verse == verse) new - old.position else 0
        if (steps !in 2..5) { mark(verse, new); return }
        walk = viewModelScope.launch {
            for (position in old.position + 1..new) { mark(verse, position); delay(240L / steps) }
        }
    }

    internal fun mark(verse: Int, position: Int) { _reading.value = Recitation(Recitation.Status.Playing, verse, position) }

    private companion object {
        const val RATE = 16_000
        /** Seconds the last word of a surah may take before the next surah is expected. */
        const val LONGEST_END = 2.5
    }
}

/**
 * Set in Reading Mode: the word on the page is one the user reads themselves. It is marked from behind, and the words after it
 * stay as they are: they are the next to be read.
 */
class ReadingMark {
    /** How high the Arabic of the ayah being read is, without what is below it. */
    var arabic = 0
    /** How many words are marked from the word being read on. */
    var words by mutableIntStateOf(1)
    /** The list of Reading Mode, and the texts in it by their ayah, for a finger that is held on a word. */
    var page: LayoutCoordinates? = null
    val texts = mutableMapOf<Int, ReadText>()
    /** How clearly the mark shows, for it to blink. 0 while the marked words are not shown: the place is still known. */
    var glow by mutableFloatStateOf(1f)
    /** Twice, to show where to go on. */
    suspend fun blink() {
        delay(350) // the mark comes up first
        for (next in listOf(0f, 1f, 0f, 1f)) animate(glow, next, animationSpec = tween(280)) { now, _ -> glow = now }
    }
    suspend fun hide() { delay(300); animate(glow, 0f, animationSpec = tween(280)) { now, _ -> glow = now } }
}

/** Where the words of an ayah's text are. */
class ReadText(private val script: Script) {
    var at: LayoutCoordinates? = null
    var layout: TextLayoutResult? = null
    /** The letters of each word; empty for a word that is not drawn. */
    var words: List<IntRange> = emptyList()

    /** The words to mark for a finger on [page], at the nearest word. */
    fun marked(verse: Int, finger: Offset, page: LayoutCoordinates, text: QuranText): MarkedWords? {
        val (at, layout) = (at?.takeIf { it.isAttached } ?: return null) to (layout ?: return null)
        val point = at.localPositionOf(page, finger)
        val line = layout.getLineForVerticalPosition(point.y)
        val near = words.indices.filter { !words[it].isEmpty() && words[it].last < layout.layoutInput.text.length && layout.getLineForOffset(words[it].first) == line }
        val word = near.minByOrNull { index -> layout.getPathForRange(words[index].first, words[index].last + 1).getBounds().let { maxOf(it.left - point.x, point.x - it.right, 0f) } } ?: return null
        return markedPair(verse, word + 1, near.map { it + 1 }, script, text)
    }
}

/** The words that are marked for a finger on one of them: with the next in its line, or else the one before it. All are places in the ayah, from 1; [line]: the ayah's words there. */
internal fun markedPair(verse: Int, word: Int, line: List<Int>, script: Script, text: QuranText): MarkedWords {
    // The last is the ayah's sign.
    val last = text.lastWord(verse) - text.firstWord(verse)
    val at = word.coerceAtMost(last)
    val near = line.filter { it <= last }
    val (first, count) = when { at + 1 in near -> at to 2; at - 1 in near -> at - 1 to 2; else -> at to 1 }
    return MarkedWords(verse, (1..first).lastOrNull { text.wordAt(verse, it, script) <= first } ?: 1, count)
}

val LocalReadingMark = staticCompositionLocalOf<ReadingMark?> { null }

/** What keeps the page from following the reader, with the way to solve it. */
@Composable
internal fun ReadingEarHelp(ear: ReadingEar, problem: ReadingEar.Problem, onRetry: () -> Unit, onTurnOff: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val model by ear.model.collectAsStateWithLifecycle()
    LaunchedEffect(model.ready) { if (problem == ReadingEar.Problem.NoModel && model.ready) onRetry() }
    Surface(modifier.padding(24.dp).widthIn(max = 360.dp), RoundedCornerShape(24.dp), Daura.colors.card, shadowElevation = 12.dp) {
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Mic, null, tint = Daura.colors.ink)
                Text(HIGHLIGHT, style = MaterialTheme.typography.titleMedium, color = Daura.colors.ink)
            }
            val progress = model.progress
            if (problem == ReadingEar.Problem.NoModel && progress != null) {
                Say("Downloading… ${(progress * 100).toInt()}%")
                LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
            } else {
                val (note, button, action) = when (problem) {
                    ReadingEar.Problem.NoModel -> Triple(
                        model.error ?: "To follow your reading, Daura needs its speech checker. It is downloaded once, and your voice never leaves your phone.",
                        if (model.error == null) "Download (${ear.size})" else "Try Again", ear::download,
                    )
                    ReadingEar.Problem.NoMicrophone -> Triple("Microphone access is off. Allow it in Settings, so that Daura can hear where you are.", "Open Settings") {
                        context.startActivity(Intent(PhoneSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    ReadingEar.Problem.Other -> Triple("The microphone could not start. Please try again.", "Try Again", onRetry)
                }
                Say(note)
                Button(action, Modifier.fillMaxWidth()) { Text(button) }
            }
            TextButton(onTurnOff) { Text("Turn Off") }
        }
    }
}

@Composable
private fun Say(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, textAlign = TextAlign.Center)

internal const val HIGHLIGHT = "Highlight with mic"

/** Comes up in the middle of the screen when words were marked: a ring draws itself, then the tick in it, and both fade. */
@Composable
internal fun RingTick(modifier: Modifier = Modifier) {
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { animate(0f, 1.7f, animationSpec = tween(1_700, easing = LinearEasing)) { now, _ -> time = now } }
    val colors = Daura.colors
    val color = if (colors.isDark) colors.green else Color(0.16f, 0.55f, 0.32f)
    Canvas(modifier.size(if (isWide) 170.dp else 132.dp)) {
        fun part(from: Float, length: Float) = FastOutSlowInEasing.transform(((time - from) / length).coerceIn(0f, 1f))
        val gone = part(1.35f, 0.35f)
        val alpha = 1 - gone
        val wide = size.width
        scale(1 + 0.06f * gone) {
            val there = 0.88f * part(0f, 0.2f) * alpha
            drawCircle(Brush.radialGradient(0.94f to colors.canvas.copy(alpha = there), 1f to colors.canvas.copy(alpha = 0f), radius = wide * 0.52f), wide * 0.52f)
            val inset = wide * 0.03f
            drawArc(color, -90f, 360 * part(0f, 0.45f), false, Offset(inset, inset), Size(wide - 2 * inset, wide - 2 * inset), alpha, Stroke(wide * 0.063f, cap = StrokeCap.Round))
            val drawn = part(0.36f, 0.32f)
            if (drawn > 0f) {
                val tick = Path().apply { moveTo(wide * 0.27f, wide * 0.53f); lineTo(wide * 0.44f, wide * 0.69f); lineTo(wide * 0.74f, wide * 0.34f) }
                val measure = PathMeasure().apply { setPath(tick, false) }
                val shown = Path().also { measure.getSegment(0f, measure.length * drawn, it) }
                drawPath(shown, color, alpha, Stroke(wide * 0.087f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}
