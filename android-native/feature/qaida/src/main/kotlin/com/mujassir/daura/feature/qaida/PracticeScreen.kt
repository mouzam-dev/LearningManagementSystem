package com.mujassir.daura.feature.qaida

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QaidaItemResult
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.WholeWindow
import com.mujassir.daura.core.design.rememberHaptics
import com.mujassir.daura.core.media.CameraPreview
import com.mujassir.daura.core.media.LessonCamera
import com.mujassir.daura.core.media.openAppSettings
import com.mujassir.daura.core.media.rememberCameraAccess
import com.mujassir.daura.core.media.rememberMicrophoneAccess
import com.mujassir.daura.feature.qaida.QaidaRunner.Phase
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Practises a lesson, one item at a time. */
@Composable
internal fun PracticeScreen(onBack: () -> Unit, model: PracticeModel = hiltViewModel()) {
    val shown by model.screen.collectAsStateWithLifecycle()
    val gone by model.gone.collectAsStateWithLifecycle()
    val checker by model.checker.collectAsStateWithLifecycle()
    var asking by rememberSaveable { mutableStateOf(false) }
    val screen = shown
    if (screen == null) {
        DauraScreen("Lesson", onBack) { if (gone) MessageState("Lesson deleted", "It is not on this phone any more.", Modifier.padding(it)) else LoadingState("Opening the lesson…", Modifier.padding(it)) }
        return
    }
    val runner = screen.runner
    val state = screen.state
    val finished = state.phase == Phase.Finished
    val haptics = rememberHaptics()
    KeepScreenOn(true)
    OnLeaving(model::pause)
    LaunchedEffect(state.index) { if (state.index > 0 && !finished) haptics.tick() }
    LaunchedEffect(state.phase) { if ((state.phase as? Phase.Verdict)?.result == QaidaItemResult.Right) haptics.success() }

    // A quiz whose questions were seen has used a turn, also with nothing answered.
    val seen = runner.lesson.isQuiz && !runner.isContinued && state.items.isNotEmpty()
    val leave = { if (finished || state.new == 0 && !seen) onBack() else { model.pause(); asking = true } }
    WholeWindow()
    BackHandler(onBack = leave)

    DauraScreen(screen.book.name(runner.lesson), leave, widest = Dp.Infinity) { padding ->
        Page(padding, 20) {
            if (finished) Finished(screen, { hiltViewModel(key = it) }, model::practiseMissed, onBack)
            else if (!checker.ready || state.needsChecker) Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.GraphicEq, null, Modifier.size(56.dp), tint = Daura.colors.gold)
                Text("Download the speech checker", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink, textAlign = TextAlign.Center)
                Text("Lessons check each try on this phone, with Daura’s speech checker. It is downloaded once (${model.checkerSize}).", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, textAlign = TextAlign.Center)
                val progress = checker.progress
                if (progress != null) LinearProgressIndicator({ progress }, Modifier.fillMaxWidth(), color = Daura.colors.gold) else Button(model::download) { Text("Download") }
                checker.error?.let { Problem(it) }
            } else Practising(screen, model)
        }
    }

    if (asking) {
        val later = runner.canContinueLater && state.index > 0
        AlertDialog(
            { asking = false },
            title = { Text(if (runner.lesson.isQuiz) "Stop the quiz?" else "Stop the lesson?") },
            text = {
                Text(when {
                    later -> "${state.index} of ${state.items.size} done. Continue from here within 7 days."
                    seen -> "The questions were shown, so this counts as one turn, and nothing has been answered yet."
                    else -> "This practice is only saved once every item has been practised."
                })
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    if (later) TextButton({ asking = false; onBack() }) { Text("Continue Later") }
                    // Only a parent throws away what was done; a quick practice anyone may leave (agreed rule A6).
                    if (!later && seen) TextButton({ asking = false; onBack() }) { Text("Stop the Quiz", color = Daura.colors.red) }
                    else if (screen.canPlan || !runner.canContinueLater) TextButton({ asking = false; model.discard(); onBack() }) { Text("Stop Without Saving", color = Daura.colors.red) }
                    TextButton({ asking = false }) { Text("Keep Practising") }
                }
            },
        )
    }
}

@Composable
internal fun Practising(screen: PracticeModel.Screen, model: PracticeModel) {
    val runner = screen.runner
    val state = screen.state
    val lesson = runner.lesson
    val phase = state.phase
    val context = LocalContext.current
    val microphone = rememberMicrophoneAccess(model::start)
    // Asked again here if it was not decided when the quiz was made. The quiz itself says when it cannot start.
    val camera = rememberCameraAccess { microphone.ask() }

    val total = if (state.items.isEmpty() && lesson.isQuiz) min(lesson.quiz!!.ask, runner.range.size) else state.items.size
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LinearProgressIndicator({ min(state.index, total) / maxOf(1, total).toFloat() }, Modifier.fillMaxWidth().clearAndSetSemantics {}, color = Daura.colors.gold, trackColor = Daura.colors.line, drawStopIndicator = {})
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Note("${min(state.index + 1, total)} of $total")
            if (runner.kind == PracticeKind.Missed) Note("Missed ones")
            if (lesson.isQuiz) Note("Quiz")
            if (!lesson.isQuiz && lesson.tries > 1 && phase.isRunning) Note("Try ${min(state.tryNumber + 1, lesson.tries)} of ${lesson.tries}")
        }
    }

    val shape = RoundedCornerShape(24.dp)
    val edge = when (phase) {
        Phase.Listening -> Daura.colors.green
        is Phase.Verdict -> phase.result.color
        Phase.Playing, Phase.Checking -> Daura.colors.gold.copy(alpha = 0.7f)
        else -> Daura.colors.gold.copy(alpha = 0.3f)
    }
    Box(Modifier.fillMaxWidth().height(280.dp).clip(shape).background(Color.White).border(if (phase.isRunning) 3.dp else 1.5.dp, edge, shape), Alignment.Center) {
        AnimatedContent(state.current, Modifier.fillMaxSize(), transitionSpec = { (slideInHorizontally { -it } + fadeIn()) togetherWith (slideOutHorizontally { it } + fadeOut()) }, contentAlignment = Alignment.Center, label = "item") { mark ->
            if (mark != null) LargeItem(mark, Modifier.fillMaxSize().padding(20.dp))
            // The questions of a quiz are not shown before it starts.
            else Box(Modifier.fillMaxSize(), Alignment.Center) { Icon(Icons.Rounded.Checklist, null, Modifier.size(72.dp), tint = Color(0xFFA2761C).copy(alpha = 0.6f)) }
        }
        screen.camera?.takeIf { state.filming }?.let { CameraCorner(it, phase == Phase.Listening, runner.cameraRequired, model::turnCameraOff, Modifier.align(Alignment.TopEnd)) }
    }

    Status(screen)
    val problem = state.problem
    val loading = screen.loading
    if (problem != null) {
        Problem(problem)
        if ("in Settings" in problem) TextButton({ context.openAppSettings() }, Modifier.fillMaxWidth()) { Text("Open Settings") }
    } else if (loading != null) AudioLoader(loading, Modifier.fillMaxWidth())

    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        FilledTonalIconButton(model::skip, Modifier.size(56.dp), phase == Phase.Playing || phase == Phase.Listening) { Icon(Icons.Rounded.SkipNext, "Skip this item") }
        FilledIconButton(
            { if (phase.isRunning) model.pause() else if (runner.cameraRequired && hasFrontCamera(context)) camera.ask() else microphone.ask() },
            Modifier.size(80.dp), runner.range.isNotEmpty() && (total > 0), colors = IconButtonDefaults.filledIconButtonColors(Daura.colors.gold, Color.White),
        ) { Icon(if (phase.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (phase.isRunning) "Pause" else if (phase == Phase.Paused) "Resume" else "Start", Modifier.size(40.dp)) }
        // Keeps the large button in the middle.
        Box(Modifier.size(56.dp))
    }
}

@Composable
private fun Status(screen: PracticeModel.Screen) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    val phase = screen.state.phase
    Box(Modifier.height(122.dp), Alignment.Center) {
        when (phase) {
            Phase.Listening -> ListeningSign(64.dp)
            is Phase.Verdict -> Icon(phase.result.icon, null, Modifier.size(64.dp), tint = phase.result.color)
            Phase.Checking, Phase.Preparing -> CircularProgressIndicator(Modifier.size(48.dp), color = Daura.colors.gold)
            Phase.Playing -> Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(52.dp), tint = Daura.colors.gold)
            else -> Icon(Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(52.dp), tint = Daura.colors.gold.copy(alpha = 0.6f))
        }
    }
    Text(prompt(screen.runner, screen.state), Modifier.liveText(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink, textAlign = TextAlign.Center)
}

/** What the child is told at each moment. */
internal fun prompt(runner: QaidaRunner, state: QaidaRunner.State): String {
    val more = state.tryNumber < runner.lesson.tries
    return when (val phase = state.phase) {
        Phase.Ready -> if (runner.range.isEmpty() || state.items.isEmpty() && !runner.lesson.isQuiz) "Nothing to practise" else if (runner.isContinued) "Press Start to go on."
            else if (runner.lesson.isQuiz) "Press Start, then recite each one." else "Press Start. Listen, then recite."
        Phase.Preparing -> "Getting the quiz ready…"
        Phase.Playing -> "Listen…"
        Phase.Listening -> if (runner.lesson.isQuiz) "Recite it" else "Now you try"
        Phase.Checking -> "Checking…"
        is Phase.Verdict -> when (phase.result) {
            QaidaItemResult.Right -> "Well done"
            QaidaItemResult.Close -> if (more) "Nearly! Listen once more" else "Nearly!"
            QaidaItemResult.Missed -> if (more) "Listen again, then try" else "Let’s go on, and come back to it later"
            QaidaItemResult.Skipped -> if (more) "I didn’t hear anything. Listen, then try" else "Let’s go on"
        }
        Phase.Paused -> "Paused"
        Phase.Finished -> "Done"
    }
}

/** The child as the camera sees them, with a red dot while a try is filmed. */
@Composable
private fun CameraCorner(camera: LessonCamera, recording: Boolean, required: Boolean, onOff: () -> Unit, modifier: Modifier) = Box(modifier.padding(10.dp).size(96.dp)) {
    val shape = RoundedCornerShape(16.dp)
    CameraPreview(camera, Modifier.fillMaxSize().clip(shape).border(if (recording) 2.5.dp else 1.dp, if (recording) Color.Red else Color.Black.copy(alpha = 0.15f), shape))
    Row(
        Modifier.align(Alignment.BottomStart).padding(4.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 6.dp, vertical = 2.dp).clearAndSetSemantics { contentDescription = if (recording) "Recording video" else "Camera on" },
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(if (recording) Color.Red else Color.White.copy(alpha = 0.7f), CircleShape))
        Text(if (recording) "REC" else "Camera", style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
    if (!required) IconButton(onOff, Modifier.align(Alignment.TopEnd).size(48.dp)) {
        Icon(Icons.Rounded.Close, "Turn the camera off", Modifier.size(24.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(4.dp), tint = Color.White)
    }
}

@Composable
internal fun Finished(screen: PracticeModel.Screen, results: @Composable (String) -> ResultModel, practiseMissed: () -> Unit, onDone: () -> Unit) {
    val attempt = screen.state.attempt ?: return
    val lesson = screen.lesson
    val report = remember(lesson, attempt) { LessonReport(screen.book, lesson, attempt) }
    if (report.passed) Celebration(report.attempt.score, if (lesson.quick == null) "Lesson passed!" else "Well done!", attempt.id.toString())
    ResultCard(report, results(resultKey(report)))
    if (lesson.isQuiz) Text(
        if (lesson.passed) "Quiz passed. Masha’Allah!" else if (lesson.quizLeft == 0) "Not passed, and no retries are left." else "Not passed yet. ${retries(lesson.quizLeft)} left.",
        Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = if (lesson.passed) Daura.colors.green else Daura.colors.goldDeep, textAlign = TextAlign.Center,
    ) else {
        val missed = remember(lesson) { screen.book.missed(lesson) }
        if (missed.isNotEmpty()) Button(practiseMissed, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(Icons.Rounded.TrackChanges, null)
            Text("Practise the Missed Ones (${missed.size})", Modifier.padding(start = 8.dp))
        }
    }
    TextButton(onDone, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Done") }
}

/** The stars grow in, with a few gold sparks once. With animations turned off, the stars are simply there. */
@Composable
private fun Celebration(score: Double, words: String, key: String) {
    var over by rememberSaveable(key) { mutableStateOf(false) }
    val grow = remember(key) { Animatable(if (over) 1f else 0.4f) }
    val spark = remember(key) { Animatable(if (over) 1f else 0f) }
    val haptics = rememberHaptics()
    LaunchedEffect(key) {
        if (over) return@LaunchedEffect
        over = true
        haptics.success()
        grow.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
    }
    LaunchedEffect(key) { spark.animateTo(1f, tween(1100)) }
    val gold = Daura.colors.gold
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Box(Modifier.scale(grow.value).drawBehind {
            val at = spark.value
            if (at < 1f) for (one in 0 until 14) {
                val angle = 2 * PI * one / 14
                val far = size.width * (0.4f + 0.7f * at)
                drawCircle(gold.copy(alpha = 1 - at), (if (one % 2 == 0) 4 else 3).dp.toPx() * (1 - at / 2), center + Offset((cos(angle) * far).toFloat(), (sin(angle) * far * 0.6f).toFloat()))
            }
        }) { Stars(score, 40.dp) }
        Text(words, Modifier.liveText(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Daura.colors.green)
    }
}
