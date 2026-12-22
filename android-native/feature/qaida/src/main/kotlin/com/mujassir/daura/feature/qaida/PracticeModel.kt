package com.mujassir.daura.feature.qaida

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.data.json.uuidOrNull
import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QaidaAttempt
import com.mujassir.daura.core.data.lessons.QaidaLessonPlan
import com.mujassir.daura.core.data.lessons.QaidaUnfinished
import com.mujassir.daura.core.data.lessons.Recordings
import com.mujassir.daura.core.media.LessonCamera
import com.mujassir.daura.recitemodel.ReciteModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Provider
import kotlin.math.max
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The phone's own player, microphone, checker and camera for a [QaidaRunner]. */
internal class PhoneStage @Inject constructor(
    @ApplicationContext private val context: Context, private val player: QaidaPlayer, private val ear: QaidaEar, private val check: QaidaCheck,
    private val cameras: Provider<LessonCamera>, private val desk: QaidaDesk,
) : LessonStage {
    private val _camera = MutableStateFlow<LessonCamera?>(null)
    /** The front camera while the lesson is filmed. */
    val camera: StateFlow<LessonCamera?> = _camera
    val trouble get() = ear.trouble
    var onLost by player::onLost

    override suspend fun open() { player.take(); ear.on() }
    override suspend fun play(mark: QaidaMark, speed: Double) = player.play(mark.video, mark.start, mark.voiceEnd, speed)
    override suspend fun listen(length: Double, from: Long) = ear.listen(length, from)
    override fun rest() { ear.off(); player.quiet(); closeCamera() }
    fun release() { rest(); player.release() }

    override suspend fun canCheck(mark: QaidaMark) = check.canCheck(mark)
    override suspend fun prepare(mark: QaidaMark) = check.prepare(mark)
    override suspend fun judge(sound: FloatArray, mark: QaidaMark) = check.judge(sound, mark)

    override suspend fun openCamera(): CameraTrouble? {
        val camera = _camera.value ?: cameras.get()
        if (!camera.isThere) return CameraTrouble.Missing
        // Closed again if the lesson is paused meanwhile.
        _camera.value = camera
        if (camera.open()) return null
        closeCamera()
        return CameraTrouble.Refused
    }
    override fun closeCamera() { _camera.value?.close(); _camera.value = null }
    override fun film() { _camera.value?.begin(File(File(context.cacheDir, "clips").apply { mkdirs() }, "${UUID.randomUUID()}.mp4")) }
    override suspend fun filmed() = _camera.value?.finish()
    override fun drop(clip: LessonCamera.Clip) { clip.file.delete() }

    override suspend fun keep(attempt: UUID, index: Int, best: Best): Kept = withContext(Dispatchers.IO + NonCancellable) {
        val files = desk.store.recordings
        val voice = Wave.bytes(Wave.trimmed(best.sound))?.let { files.keep(attempt, Recordings.wave(index), it) }
        val clip = best.clip
        if (voice == null || clip == null) { clip?.file?.delete(); return@withContext Kept(voice) }
        val film = files.keep(attempt, Recordings.film(index), clip.file) ?: return@withContext Kept(voice)
        // Where in the clip the kept sound begins. Both were timed on one clock.
        Kept(voice, film, max(0.0, (best.start - clip.first) / 1e9 + Wave.lead(best.sound).toDouble() / Wave.RATE))
    }

    override fun quizBegun(lesson: UUID) = desk.store.quizBegun(lesson)
    override fun save(unfinished: QaidaUnfinished, lesson: UUID) = desk.store.keep(unfinished, lesson)
    override fun finish(attempt: QaidaAttempt, lesson: UUID) = desk.store.add(attempt, lesson)
    override fun nanos() = System.nanoTime()
}

/** A lesson being practised. It lives through a turn of the phone; a lesson that Android stopped goes on from its last item. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class PracticeModel @Inject constructor(
    private val saved: SavedStateHandle, private val desk: QaidaDesk, private val stage: PhoneStage, private val sounds: QaidaSounds, private val speech: ReciteModel,
) : ViewModel() {
    data class Screen(
        val book: QaidaBook, val runner: QaidaRunner, val state: QaidaRunner.State,
        /** The lesson as it is in the store now. */
        val lesson: QaidaLessonPlan, val canPlan: Boolean,
        /** How much of what plays next is downloaded, the first time. */
        val loading: Float?, val camera: LessonCamera?,
    )

    private val route = saved.toRoute<Practice>()
    private val runner = MutableStateFlow<QaidaRunner?>(null)
    /** The lesson is not here any more. */
    val gone = MutableStateFlow(false)
    val checker = speech.state
    val checkerSize = speech.size

    val screen: StateFlow<Screen?> = runner.filterNotNull().flatMapLatest { runner ->
        combine(desk.now, runner.state, sounds.progress, stage.camera) { now, state, progress, camera ->
            val loading = when (state.phase) {
                QaidaRunner.Phase.Preparing -> progress.values.firstOrNull()
                QaidaRunner.Phase.Playing, QaidaRunner.Phase.Listening -> state.current?.let { progress[it.video] }
                else -> null
            }
            Screen(now.book, runner, state, now.lessons.lesson(runner.lesson.id) ?: runner.lesson, now.who.canPlan, loading, camera)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        stage.onLost = { pause() }
        viewModelScope.launch { stage.trouble.collect { pause() } }
        viewModelScope.launch {
            desk.store.awaitLoaded()
            val book = desk.content.book()
            val lesson = uuidOrNull(route.lesson)?.let(desk.store.now::lesson)
            if (lesson == null) { gone.value = true; return@launch }
            // Begun before Android stopped the app: it goes on, also when it was to start afresh.
            val same = lesson.started?.id?.toString() == saved.get<String>(BEGUN)
            if (route.fresh && !same && desk.people.now.canPlan) desk.store.discard(lesson.id)
            begin(book, desk.store.now.lesson(lesson.id) ?: lesson, if (route.missed) PracticeKind.Missed else PracticeKind.Full, route.fresh && !same)
        }
    }

    private fun begin(book: QaidaBook, lesson: QaidaLessonPlan, kind: PracticeKind, fresh: Boolean) {
        val made = QaidaRunner(book, lesson, kind, fresh, stage, viewModelScope)
        saved[BEGUN] = made.attempt.toString()
        runner.value = made
    }

    fun start(microphone: Boolean) { runner.value?.start(microphone) }
    fun pause() { runner.value?.pause() }
    fun skip() { runner.value?.skip() }
    fun turnCameraOff() { runner.value?.turnCameraOff() }
    fun download() = speech.download()

    fun practiseMissed() {
        val lesson = runner.value?.lesson?.id?.let(desk.store.now::lesson) ?: return
        val book = desk.content.loaded ?: return
        begin(book, lesson, PracticeKind.Missed, fresh = true)
    }

    /** Forgets what was done, in earlier sittings too. A child may only do that to a quick practice (agreed rule A6). */
    fun discard() {
        val runner = runner.value ?: return
        runner.pause()
        desk.store.discard(runner.lesson.id)
    }

    override fun onCleared() {
        runner.value?.pause()
        stage.release()
    }

    private companion object { const val BEGUN = "begun" }
}
