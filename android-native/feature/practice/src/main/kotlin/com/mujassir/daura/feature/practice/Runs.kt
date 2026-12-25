package com.mujassir.daura.feature.practice

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.json.toAppleSeconds
import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.QuranQuiz
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.ProgressRing
import com.mujassir.daura.core.design.WholeWindow
import com.mujassir.daura.core.media.CameraPreview
import com.mujassir.daura.core.media.LessonCamera
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Doing a lesson, and taking a quiz.

/** One of the two practices, for a lesson or a question. */
class Practising(val run: Run, val ayah: AyahPractice?, val hifz: HifzPractice?) {
    fun open() { ayah?.open(run.lesson.surah); hifz?.open(run.lesson.surah) }
    fun close() { ayah?.close(); hifz?.close() }
    fun discard() { ayah?.discard(); hifz?.discard() }
    fun pause() { ayah?.pause(); hifz?.pause() }

    companion object {
        fun of(tools: PracticeTools, scope: CoroutineScope, run: Run) =
            if (run.lesson.practice == QuranPractice.Nazra) Practising(run, AyahPractice(tools, scope, run), null) else Practising(run, null, HifzPractice(tools, scope, run))
    }
}

@HiltViewModel
class RunModel @Inject constructor(private val tools: PracticeTools, photos: ReciterPhotos, saved: SavedStateHandle) : ViewModel() {
    val desk = Desk(tools, photos, viewModelScope)
    private val _practising = MutableStateFlow<Practising?>(null)
    val practising: StateFlow<Practising?> = _practising
    private val _gone = MutableStateFlow(false)
    val gone: StateFlow<Boolean> = _gone

    init {
        viewModelScope.launch {
            tools.store.awaitLoaded()
            val lesson = uuid(saved["lesson"])?.let(tools.store.now::lesson)
            if (lesson == null || lesson.quiz != null) { _gone.value = true; return@launch }
            val kind = if (saved.get<Boolean>("missed") == true && lesson.missed.isNotEmpty()) PracticeKind.Missed else PracticeKind.Full
            _practising.value = Practising.of(tools, viewModelScope, Run(lesson, kind)).also { it.open() }
            tools.warm()
        }
    }

    override fun onCleared() { desk.close(); _practising.value?.close() }
}

/** A lesson over the whole screen. */
@Composable
internal fun RunScreen(nav: NavController, model: RunModel = hiltViewModel()) {
    val who by model.desk.tools.people.who.collectAsStateWithLifecycle()
    val gone by model.gone.collectAsStateWithLifecycle()
    val now = model.practising.collectAsStateWithLifecycle().value
    val back: () -> Unit = { nav.popBackStack() }
    if (gone) return DauraScreen("Lesson", back) { MessageState("Lesson deleted", "It is no longer on this phone.", Modifier.padding(it), Icons.Rounded.Delete) }
    if (now == null) return DauraScreen("Lesson", back) { LoadingState("Loading the lesson…", Modifier.padding(it)) }
    val unsaved = (now.ayah?.state?.collectAsStateWithLifecycle()?.value?.unsaved ?: now.hifz?.state?.collectAsStateWithLifecycle()?.value?.unsaved) == true
    var asking by rememberSaveable { mutableStateOf(false) }
    val leave: () -> Unit = { if (unsaved) { now.pause(); asking = true } else back() }
    WholeWindow()
    BackHandler(unsaved) { leave() }
    val lesson = now.run.lesson
    DauraScreen(now.run.title, leave, bottomBar = {
        now.ayah?.let { AyahBar(it, model.desk, isLesson = true, onDone = back) }
        now.hifz?.let { HifzBar(it, model.desk, isLesson = true, onDone = back) }
    }, widest = Dp.Infinity) { padding ->
        now.ayah?.let { AyahPage(it, model.desk, Modifier.padding(padding), lesson) }
        now.hifz?.let { HifzPage(it, model.desk, Modifier.padding(padding), lesson) }
    }
    if (asking) LeaveDialog(
        "Stop the lesson?", if (now.ayah != null) "The score is saved when every ayah is done. What was recited is kept, to continue later." else "The score is saved when you tap Stop or reach the last ayah. What was recited is kept, to continue later.",
        "Keep Practising", if (who.canPlan) ({ asking = false; now.discard(); back() }) else null, { asking = false; back() }, { asking = false },
    )
}

/** Leaving something unfinished. Only a parent may throw it away ([onDiscard]). */
@Composable
private fun LeaveDialog(title: String, text: String, stay: String, onDiscard: (() -> Unit)?, onLater: () -> Unit, onStay: () -> Unit) = AlertDialog(
    onStay, title = { Text(title) }, text = { Text(text) },
    confirmButton = {
        Column(horizontalAlignment = Alignment.End) {
            TextButton(onLater) { Text("Continue Later") }
            if (onDiscard != null) TextButton(onDiscard) { Text("Stop Without Saving", color = Daura.colors.red) }
            TextButton(onStay) { Text(stay) }
        }
    },
)

/** Takes a quiz: makes its questions, or goes on with those of a quiz that was left, and films each answer if the quiz asks for it. */
@HiltViewModel
class QuizRunModel @Inject constructor(private val tools: PracticeTools, photos: ReciterPhotos, private val lessons: PracticeLessons, val camera: LessonCamera, saved: SavedStateHandle) : ViewModel() {
    sealed interface Stage {
        data object Preparing : Stage
        data class Blocked(val reason: String, val camera: Boolean = false) : Stage
        data class Asking(val practising: Practising, val index: Int, val of: Int) : Stage
        data class Over(val quiz: QuranQuiz, val score: Double, val left: Int) : Stage
    }

    val id = uuid(saved["id"])
    val desk = Desk(tools, photos, viewModelScope)
    private val _stage = MutableStateFlow<Stage>(Stage.Preparing)
    val stage: StateFlow<Stage> = _stage
    private var parts = emptyList<PickedQuestion>()
    private var began = System.nanoTime()
    private var begun = false
    private var moving = false
    private var asking: CoroutineScope? = null

    /** Whether the camera's question has to be asked first. */
    suspend fun needsCamera(): Boolean {
        tools.store.awaitLoaded()
        return id?.let(tools.store.now::quiz)?.camera == true && camera.isThere && !camera.isAllowed
    }

    /** Once: after the permissions, with the speech checker on the phone. */
    fun begin() {
        if (begun) return
        begun = true
        viewModelScope.launch {
            try { prepare() } catch (reason: CancellationException) { throw reason } catch (_: Exception) { _stage.value = Stage.Blocked("The quiz could not be made. Check what it covers.") }
        }
    }

    private suspend fun prepare() {
        val store = tools.store
        store.awaitLoaded()
        val quiz = id?.let(store.now::quiz) ?: return stop("This quiz was deleted.")
        // Everything that can fail comes before the questions, as showing those uses a turn.
        if (quiz.camera) {
            if (!camera.isThere) return stop("This quiz has to be filmed, and there is no front camera here.")
            if (!camera.open()) return stop("This quiz has to be filmed. Allow the camera for Daura in Settings, then start again.", camera = true)
        }
        tools.checker.prepare()
        val lines = lessons.book.lines(QuranPractice.Nazra)
        val text = tools.quran.text()
        val unfinished = unfinished(store.now, quiz)
        if (unfinished.isNotEmpty()) parts = unfinished.map { lesson -> PickedQuestion(lesson, lesson.ayat.sumOf { lines.words[lines.place(lesson.surah, it)] }) }
        else {
            if (store.now.left(quiz) == 0) return stop("Not passed, and no retries are left.".takeIf { !store.now.passed(quiz) } ?: "Passed. The quiz is over.")
            val now = Instant.now()
            parts = withContext(Dispatchers.Default) { Quizzes.questions(quiz, lines, { text.chapter(it)?.name ?: "Surah $it" }) }
                .mapIndexed { index, one -> one.copy(lesson = one.lesson.copy(created = now.plusMillis(index.toLong()))) }
            if (parts.isEmpty()) return stop("The quiz could not be made. Check what it covers.")
            store.save(parts.map { it.lesson })
            store.quizBegun(quiz.id)
        }
        began = System.nanoTime()
        // After the last one answered: one that was passed over is not asked again.
        val at = parts.indexOfLast { it.lesson.attempts.isNotEmpty() } + 1
        if (at >= parts.size) finish() else ask(at)
    }

    private fun stop(reason: String, camera: Boolean = false) { _stage.value = Stage.Blocked(reason, camera) }

    private fun ask(index: Int) {
        val scope = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext.job)).also { asking = it }
        val practising = Practising.of(tools, scope, Run(parts[index].lesson, question = Run.Question(index + 1, parts.size)))
        practising.open()
        _stage.value = Stage.Asking(practising, index, parts.size)
        if (camera.isOpen.value) camera.begin(File(File(tools.context.cacheDir, "practice").apply { mkdirs() }, "film-${UUID.randomUUID()}.mp4"))
    }

    fun next() {
        val now = _stage.value as? Stage.Asking ?: return
        if (moving) return
        moving = true
        viewModelScope.launch {
            now.practising.hifz?.saved()
            keepFilm(parts[now.index].lesson.id)
            now.practising.close()
            asking?.cancel()
            if (now.index + 1 < parts.size) ask(now.index + 1) else finish()
            moving = false
        }
    }

    private suspend fun keepFilm(lesson: UUID) {
        val clip = camera.finish() ?: return
        val attempt = tools.store.now.lesson(lesson)?.attempts?.lastOrNull()
        val first = Instant.now().toAppleSeconds() - (System.nanoTime() - clip.first) / 1e9
        withContext(Dispatchers.IO) {
            if (attempt != null) {
                tools.store.recordings.keep(attempt.id, AttemptSound.FILM, clip.file)
                tools.store.recordings.keep(attempt.id, AttemptSound.FILM_START, first.toString().toByteArray())
            }
            clip.file.delete()
        }
    }

    private fun finish() {
        camera.close()
        val store = tools.store
        // What was answered before it was left counts too.
        val seconds = (System.nanoTime() - began) / 1e9 + parts.sumOf { part -> part.lesson.attempts.sumOf { it.seconds } }
        val take = QuranQuiz.Take(seconds = seconds, parts = parts.map { QuranQuiz.Part(it.lesson.id, it.words) })
        store.add(take, id!!)
        parts = emptyList()
        val quiz = store.now.quiz(id) ?: return stop("This quiz was deleted.")
        _stage.value = Stage.Over(quiz, store.now.score(take), store.now.left(quiz))
    }

    /** The turn stays used: the questions were seen. */
    fun discard() {
        val now = _stage.value as? Stage.Asking ?: return
        now.practising.close()
        asking?.cancel()
        tools.store.deleteQuestions(parts.map { it.lesson.id })
        parts = emptyList()
        _stage.value = Stage.Preparing
    }

    override fun onCleared() {
        desk.close()
        (_stage.value as? Stage.Asking)?.practising?.close()
        camera.close()
        tools.close()
    }

    companion object {
        /** The questions of a turn that was not taken to its end. */
        fun unfinished(state: QuranLessonStore.State, quiz: QuranQuiz): List<QuranLessonPlan> {
            val over = quiz.takes.flatMap { take -> take.parts.map { it.lesson } }.toSet()
            return state.lessons.filter { it.quiz == quiz.id && it.id !in over }.sortedBy { it.created }
        }
    }
}

@Composable
internal fun QuizRunScreen(nav: NavController, model: QuizRunModel = hiltViewModel()) {
    val stage by model.stage.collectAsStateWithLifecycle()
    val who by model.desk.tools.people.who.collectAsStateWithLifecycle()
    val speech by model.desk.tools.model.state.collectAsStateWithLifecycle()
    var asking by rememberSaveable { mutableStateOf(false) }
    val back: () -> Unit = { nav.popBackStack() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { model.begin() }
    LaunchedEffect(speech.ready) { if (speech.ready) { if (model.needsCamera()) launcher.launch(Manifest.permission.CAMERA) else model.begin() } }
    val now = stage
    val leave: () -> Unit = { if (now is QuizRunModel.Stage.Asking) { now.practising.pause(); asking = true } else back() }
    WholeWindow()
    BackHandler(now is QuizRunModel.Stage.Asking) { leave() }
    val question = (now as? QuizRunModel.Stage.Asking)?.practising?.run?.question
    val next = if (question?.isLast == true) "Complete the Quiz" to model::next else NEXT to model::next
    DauraScreen(question?.let { "Question ${it.number} of ${it.of}" } ?: "Quiz", leave, bottomBar = {
        if (now is QuizRunModel.Stage.Asking) key(now.index) {
            now.practising.ayah?.let { AyahBar(it, model.desk, quizNext = next) }
            now.practising.hifz?.let { HifzBar(it, model.desk, quizNext = next) }
        }
    }, widest = Dp.Infinity) { padding ->
        when (now) {
            QuizRunModel.Stage.Preparing -> if (speech.ready) LoadingState("Getting the quiz ready…", Modifier.padding(padding)) else Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) { SpeechDownload(model.desk.tools.model) }
            is QuizRunModel.Stage.Blocked -> Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Icon(if (now.camera) Icons.Rounded.VideocamOff else Icons.Rounded.Info, null, Modifier.size(48.dp), tint = Daura.colors.goldDeep)
                Text(now.reason, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = Daura.colors.ink)
                if (now.camera) SettingsButton()
                Button(back) { Text("Close") }
            }
            is QuizRunModel.Stage.Asking -> Box(Modifier.padding(padding)) {
                key(now.index) {
                    now.practising.ayah?.let { AyahPage(it, model.desk, lesson = now.practising.run.lesson, isQuiz = true) }
                    now.practising.hifz?.let { HifzPage(it, model.desk, lesson = now.practising.run.lesson, question = question) }
                }
                val filmed by model.camera.isOpen.collectAsStateWithLifecycle()
                if (filmed) Lens(model.camera, Modifier.align(Alignment.TopEnd).padding(12.dp))
            }
            is QuizRunModel.Stage.Over -> QuizResult(now, Modifier.padding(padding), back)
        }
    }
    if (asking) LeaveDialog(
        "Stop the quiz?", "The answers so far are kept. Continuing it later does not use a retry; starting it again does.", "Keep Going",
        if (who.canPlan) ({ asking = false; model.discard(); back() }) else null, { asking = false; back() }, { asking = false },
    )
}

/** A small picture of what the camera films. */
@Composable
private fun Lens(camera: LessonCamera, modifier: Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Box(modifier.size(72.dp).clip(shape).background(Color.Black).border(2.dp, Color.Red, shape).clearAndSetSemantics { contentDescription = "Recording video" }) {
        CameraPreview(camera, Modifier.fillMaxSize())
        Row(Modifier.align(Alignment.BottomStart).padding(4.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(horizontal = 5.dp, vertical = 2.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(Color.Red, CircleShape))
            Text("REC", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.dp.asSp(), lineHeight = 11.dp.asSp()), color = Color.White)
        }
    }
}

@Composable
private fun QuizResult(over: QuizRunModel.Stage.Over, modifier: Modifier, onDone: () -> Unit) {
    val passed = over.score >= over.quiz.minimum - 0.0001
    val needed = percent(over.quiz.minimum)
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text("Quiz complete", style = MaterialTheme.typography.titleMedium, color = Daura.colors.muted)
        ProgressRing(over.score.toFloat(), scoreColor(over.score), Modifier.size(132.dp), 12.dp) { Text(percent(over.score), style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.dp.asSp()), fontWeight = FontWeight.Bold, color = Daura.colors.ink) }
        Text(if (passed) "Quiz passed. Masha’Allah!" else "Not passed yet", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = if (passed) Daura.colors.green else Daura.colors.goldDeep)
        Note(if (passed) "$needed was needed." else "$needed passes. " + if (over.left == 0) "No retries are left." else "${retriesLeft(over.left)} left.", align = TextAlign.Center)
        LessonButton("Done", Icons.Rounded.Check, Daura.colors.green, Modifier.widthIn(max = 420.dp).fillMaxWidth(), onClick = onDone)
    }
}
