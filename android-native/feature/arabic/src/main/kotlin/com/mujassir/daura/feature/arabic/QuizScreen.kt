package com.mujassir.daura.feature.arabic

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.content.arabic.ArabicPlace
import com.mujassir.daura.core.content.arabic.ArabicQuestion
import com.mujassir.daura.core.content.arabic.ArabicScore
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.Nastaliq
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.WholeWindow
import com.mujassir.daura.core.design.rememberHaptics

/** The quiz of a lesson or a unit. The right answer is always shown. [onLesson]: goes on to the next lesson. */
@Composable
internal fun QuizScreen(onBack: () -> Unit, onLesson: (ArabicPlace) -> Unit, quiz: QuizModel = hiltViewModel(), model: ArabicModel = hiltViewModel()) {
    val state by quiz.state.collectAsStateWithLifecycle()
    val options by model.options.collectAsStateWithLifecycle()
    val course by model.course.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    WholeWindow()
    DauraScreen(if (state.place.isTest) "Unit Test" else "Lesson ${state.place.lesson} Quiz", onBack, bottomBar = {
        if (state.picked != null && state.result == null) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            WideButton(if (state.isLast) "See My Stars" else "Continue", modifier = Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                quiz.goOn()
                if ((quiz.state.value.result ?: 0) >= ArabicScore.ENOUGH) haptics.success()
            }
        }
    }, widest = Dp.Infinity) { padding ->
        val questions = state.questions ?: return@DauraScreen LoadingState("Opening the quiz…")
        val scroll = rememberScrollState()
        LaunchedEffect(state.number, state.result) { scroll.scrollTo(0) }
        Box(Modifier.fillMaxSize().verticalScroll(scroll).padding(padding), Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 620.dp).padding(16.dp), Arrangement.spacedBy(14.dp)) {
                val result = state.result
                val question = state.question
                if (result != null) Finished(result, state, course?.next(state.place), quiz::start, { if (it.isTest) quiz.start(it) else onLesson(it) }, onBack)
                else if (question != null) {
                    Text("Question ${state.number + 1} of ${questions.size}", style = MaterialTheme.typography.labelLarge, color = Daura.colors.muted)
                    LinearProgressIndicator({ state.number.toFloat() / questions.size }, Modifier.fillMaxWidth(), color = Daura.colors.gold, trackColor = Daura.colors.gold.copy(alpha = 0.16f), drawStopIndicator = {})
                    DauraCard {
                        val title = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                        if (options.meaning.hasEnglish) {
                            MixedText(question.q.en, style = title)
                            if (options.meaning.hasUrdu) UrduMeaning(question.q, options.meaning, Modifier.padding(top = 8.dp), MaterialTheme.typography.bodyLarge, Daura.colors.muted)
                        } else UrduMeaning(question.q, options.meaning, style = title)
                    }
                    for (option in state.orders[state.number]) Answer(question, option, state.picked, options.meaning) { quiz.pick(option)?.let { if (it) haptics.success() else haptics.reject() } }
                    state.picked?.let { Verdict(it == question.answer, question.options[question.answer], options.meaning) }
                }
            }
        }
    }
}

@Composable
private fun Answer(question: ArabicQuestion, option: Int, picked: Int?, meaning: Meaning, onPick: () -> Unit) {
    val isRight = picked != null && option == question.answer
    val isWrong = picked == option && !isRight
    val tint = if (isRight) Daura.colors.green else if (isWrong) Daura.colors.red else null
    val content: @Composable () -> Unit = {
        // In Urdu alone the answers start from the right, like the question.
        CompositionLocalProvider(LocalLayoutDirection provides if (meaning == Meaning.Urdu) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            Row(Modifier.heightIn(min = 56.dp).padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Option(question, option, meaning) }
                if (isRight) Icon(Icons.Rounded.CheckCircle, null, tint = Daura.colors.green)
                if (isWrong) Icon(Icons.Rounded.Cancel, null, tint = Daura.colors.red)
            }
        }
    }
    Surface(
        onPick, Modifier.fillMaxWidth().semantics { role = Role.Button; if (isRight) stateDescription = "Right answer" else if (isWrong) stateDescription = "Your answer, not right" }, enabled = picked == null,
        shape = MaterialTheme.shapes.medium, color = tint?.copy(alpha = 0.12f)?.compositeOver(Daura.colors.card) ?: Daura.colors.card, contentColor = Daura.colors.ink,
        border = BorderStroke(if (tint == null) 1.dp else 2.dp, tint ?: Daura.colors.line), content = content,
    )
}

/** In Urdu's own letters where they are chosen and the option has them. */
@Composable
private fun Option(question: ArabicQuestion, option: Int, meaning: Meaning) {
    val style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium)
    val urdu = question.urdu(option)?.takeIf { meaning.isInUrduLetters } ?: return MixedText(question.options[option], style = style)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (meaning.hasEnglish) MixedText(question.english(option), style = style)
        Nastaliq(urdu, style = style.copy(fontWeight = FontWeight.Normal))
    }
}

/** TalkBack says it, with the right answer. */
@Composable
private fun Verdict(isRight: Boolean, answer: String, meaning: Meaning) {
    val color = if (isRight) Daura.colors.green else Daura.colors.red
    Row(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite; if (!isRight) contentDescription = "Not quite. The answer is $answer" }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(if (isRight) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel, null, tint = color)
        Text(if (!isRight) "Not quite. The answer with the tick is right." else if (meaning.isInUrduLetters || !meaning.hasUrdu) "Correct!" else "Correct! Bilkul sahi!", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
private fun Finished(percent: Int, state: QuizModel.State, next: ArabicPlace?, onAgain: () -> Unit, onNext: (ArabicPlace) -> Unit, onDone: () -> Unit) = DauraCard(padding = 24.dp) {
    val passed = percent >= ArabicScore.ENOUGH
    val isTest = state.place.isTest
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Icon(if (passed) Icons.Rounded.EmojiEvents else Icons.Rounded.Replay, null, Modifier.size(60.dp), tint = if (passed) Daura.colors.gold else Daura.colors.muted)
        Text(if (percent >= 90) "Mashallah! Excellent!" else if (passed) "Shabash! Well done!" else "Good try! Keep going", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Stars(percent, 40.dp)
        Text("${state.right} of ${state.questions?.size} right", color = Daura.colors.muted)
        if (!passed) Text("${ArabicScore.ENOUGH}% completes the ${if (isTest) "test" else "lesson"}.", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
        val title = if (next?.isTest == true) "Unit Test" else if (isTest) "Next Unit" else "Next Lesson"
        // Nothing is locked: going on is always possible, and first once the lesson is done.
        if (passed && next != null) {
            WideButton(title) { onNext(next) }
            TextButton(onAgain) { Text("Try Again") }
        } else {
            WideButton("Try Again", onClick = onAgain)
            if (next != null) TextButton({ onNext(next) }) { Text(title) }
        }
        TextButton(onDone) { Text("Done") }
    }
}
