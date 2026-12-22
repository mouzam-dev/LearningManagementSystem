package com.mujassir.daura.feature.qaida

import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mujassir.daura.core.data.family.FamilySession
import com.mujassir.daura.core.data.family.FamilyState
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.json.uuidOrNull
import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QaidaItemOutcome
import com.mujassir.daura.core.data.lessons.QaidaLessonPlan
import com.mujassir.daura.core.data.lessons.day
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.data.lessons.rounds
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.ConfirmDialog
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SectionTitle
import com.mujassir.daura.core.design.rememberSlots
import com.mujassir.daura.core.media.SharedFiles
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One lesson with everything that was done in it. */
@HiltViewModel
internal class LessonModel @Inject constructor(@ApplicationContext private val context: android.content.Context, saved: SavedStateHandle, private val desk: QaidaDesk, family: FamilySession) : ViewModel() {
    class State(
        val now: QaidaDesk.Now, val lesson: QaidaLessonPlan?,
        /** For each attempt, in order of time. */
        val reports: List<LessonReport>,
        /** The best, and the latest of equals, if it is passed and can be played back here. */
        val best: LessonReport?,
        /** Bytes of recordings on this phone. */
        val size: Long, val family: FamilyState,
    )

    private val id = uuidOrNull(saved["id"])
    val state = combine(desk.now, family.state) { now, family ->
        val lesson = id?.let(now.lessons::lesson)
        val files = desk.store.recordings
        val reports = lesson?.attempts.orEmpty().map { LessonReport(now.book, lesson!!, it) }
        val best = reports.reversed().maxByOrNull { it.attempt.score }?.takeIf { report -> report.passed && report.items.any { files.voice(it.second, report.attempt.id) != null } }
        State(now, lesson, reports, best, (lesson?.attempts.orEmpty().map { it.id } + listOfNotNull(lesson?.started?.id)).sumOf(files::size), family)
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun delete() { id?.let(desk.store::delete); clear() }
    fun delete(attempt: UUID) { id?.let { desk.store.deleteAttempt(attempt, it) }; clear() }
    fun deleteRecordings() { id?.let { desk.store.deleteRecordings(it) }; clear() }
    /** What was made to share before goes too. */
    private fun clear() { viewModelScope.launch(Dispatchers.IO) { SharedFiles.clear(context) } }
}

/** `Routes.Lesson` for the Qaida: the lesson, or one of its results. */
@Composable
internal fun QaidaLessonContent(attempt: String?, nav: NavController, model: LessonModel = hiltViewModel(), results: @Composable (String) -> ResultModel = { hiltViewModel(key = it) }) {
    val state by model.state.collectAsStateWithLifecycle()
    val now = state
    val back: () -> Unit = { nav.popBackStack() }
    val lesson = now?.lesson
    when {
        now == null -> DauraScreen("Lesson", back) { LoadingState("Opening the lesson…", Modifier.padding(it)) }
        lesson == null -> DauraScreen("Lesson", back) { MessageState("Lesson deleted", "It is not on this phone any more.", Modifier.padding(it), Icons.Rounded.Delete) }
        attempt == null -> LessonPage(now, lesson, model, nav, results)
        else -> {
            val id = uuidOrNull(attempt)
            val report = now.reports.firstOrNull { it.made.id == id }
            DauraScreen(report?.title ?: "Attempt", back) { padding ->
                if (report == null) MessageState("Attempt not found", "It was deleted, or has not reached this phone yet.", Modifier.padding(padding))
                else Page(padding, 16) { AttemptPart(now, report, model, results, { nav.navigate(Review(lesson.id.key, report.made.id.key)) }, back) }
            }
        }
    }
}

@Composable
private fun LessonPage(state: LessonModel.State, lesson: QaidaLessonPlan, model: LessonModel, nav: NavController, results: @Composable (String) -> ResultModel) {
    val book = state.now.book
    val canPlan = state.now.who.canPlan
    val back: () -> Unit = { nav.popBackStack() }
    fun practise(missed: Boolean = false, fresh: Boolean = false) = nav.navigate(Practice(lesson.id.key, missed, fresh))
    fun review(report: LessonReport) = nav.navigate(Review(lesson.id.key, report.made.id.key))
    var asking by rememberSaveable { mutableStateOf<String?>(null) }

    DauraScreen(book.name(lesson), back, actions = {
        if (canPlan) Overflow("Lesson options") { close ->
            if (lesson.quick == null) MenuEntry(if (lesson.isQuiz) "Edit Quiz" else "Edit Lesson", Icons.Rounded.Edit) { close(); nav.navigate(EditLesson(lesson.id.key, lesson.isQuiz)) }
            MenuEntry(if (lesson.isQuiz) "Delete Quiz" else "Delete Lesson", Icons.Rounded.Delete, Daura.colors.red) { close(); asking = "lesson" }
        }
    }) { padding ->
        Page(padding, 14) {
            Summary(state, lesson)
            if (lesson.passed) state.best?.let { ReviewButton { review(it) } }
            val unfinished = book.unfinished(lesson)
            Button({ practise() }, Modifier.fillMaxWidth().heightIn(min = 52.dp), book.canStart(lesson), colors = ButtonDefaults.buttonColors(Daura.colors.gold, Color.White)) {
                Icon(if (lesson.attempts.isEmpty() || unfinished != null) Icons.Rounded.PlayArrow else Icons.Rounded.Replay, null)
                Text(when {
                    unfinished != null -> "Continue · ${unfinished.progress}"
                    lesson.isQuiz -> if (lesson.attempts.isEmpty()) "Start Quiz" else "Take the Quiz Again"
                    else -> if (lesson.attempts.isEmpty()) "Start Lesson" else "Practise Again"
                }, Modifier.padding(start = 8.dp))
            }
            if (lesson.isQuiz && unfinished == null) Note(quizTurns(lesson), Modifier.fillMaxWidth(), TextAlign.Center)
            if (unfinished != null) {
                Note("${if (lesson.isQuiz) "Quiz" else if (unfinished.kind == PracticeKind.Missed) "Missed ones" else "Lesson"} not finished. Kept until ${unfinished.expires.day().format(LAST_DAY)}.", Modifier.fillMaxWidth(), TextAlign.Center)
                // Only a parent throws away what a child did (agreed rule A6). A quiz begun again takes another turn.
                if (canPlan && (!lesson.isQuiz || lesson.quizLeft > 0)) SecondButton("Start Again", Icons.Rounded.Replay) { asking = "again" }
            }
            val missed = book.missed(lesson)
            if (missed.isNotEmpty() && unfinished?.kind != PracticeKind.Missed && !lesson.isQuiz) SecondButton("Practise the Missed Ones (${missed.size})", Icons.Rounded.TrackChanges) { practise(missed = true, fresh = true) }

            val weakest = book.weakest(lesson)
            if (weakest.isNotEmpty() && !lesson.isQuiz) {
                SectionTitle("Work on next")
                DauraCard {
                    ItemRow(weakest)
                    Note("The letters with the lowest scores over every attempt.", Modifier.padding(top = 10.dp))
                }
            }

            val only = state.reports.singleOrNull()
            // One attempt is shown as it is, without a list to open it from.
            if (only != null) AttemptPart(state, only, model, results, if (lesson.passed) null else ({ review(only) })) {}
            else {
                SectionTitle("History")
                if (state.reports.isEmpty()) DauraCard { Text("Every attempt is kept here, with its score and how each item went.", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted) }
                for (report in state.reports.asReversed()) AttemptRow(report) { nav.navigate(Routes.Lesson("qaida", lesson.id.key, report.made.id.key)) }
            }

            // With one attempt here, its own Delete Attempt is enough.
            if (state.size > 0 && canPlan && (only == null || lesson.started != null)) {
                SectionTitle("Recordings")
                val size = Formatter.formatShortFileSize(LocalContext.current, state.size)
                Note(if (state.family.recordingsOn) "The best try at each item is kept on this phone ($size). Your family has ${if (state.family.videosOn) "Sync Voice and Video Recording turned on, so the parents can listen and watch too" else "Sync Voice Recording turned on, so the parents can listen too"}. Scores stay when recordings are deleted."
                    else "Your child’s best try at each item is kept on this phone only ($size), and leaves it only when you tap Share. Scores stay when recordings are deleted.")
                DeleteButton("Delete All Recordings") { asking = "recordings" }
            }
        }
    }

    when (asking) {
        "lesson" -> ConfirmDialog(if (lesson.isQuiz) "Delete this quiz?" else "Delete this lesson?",
            if (lesson.attempts.isEmpty() && lesson.started == null) "It has not been practised yet." else "Its results and recordings are deleted too. This cannot be undone.",
            "Delete", { asking = null; back(); model.delete() }, { asking = null })
        "again" -> ConfirmDialog("Start the ${if (lesson.isQuiz) "quiz" else "lesson"} again?", "What is done so far is removed, with its recordings.", "Start Again", { asking = null; practise(fresh = true) }, { asking = null })
        "recordings" -> ConfirmDialog("Delete all recordings of this lesson?", if (lesson.started == null) "The scores and history stay." else "The scores and history stay. The unfinished lesson is removed.",
            "Delete Recordings", { asking = null; model.deleteRecordings() }, { asking = null })
    }
}

@Composable
private fun SecondButton(title: String, icon: ImageVector, onClick: () -> Unit) = FilledTonalButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
    Icon(icon, null, Modifier.size(20.dp))
    Text(title, Modifier.padding(start = 8.dp))
}

@Composable
private fun DeleteButton(title: String, onClick: () -> Unit) = OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Daura.colors.red)) {
    Icon(Icons.Rounded.Delete, null, Modifier.size(20.dp))
    Text(title, Modifier.padding(start = 8.dp))
}

@Composable
private fun Summary(state: LessonModel.State, lesson: QaidaLessonPlan) = DauraCard(Modifier.semantics(mergeDescendants = true) {}) {
    val book = state.now.book
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val status = if (lesson.passed) "Passed" else if (lesson.attempts.isEmpty() && book.unfinished(lesson) == null) "To do" else "In progress"
            Text((status + (lesson.due?.let { " · ${dayName(it.day(), state.now.today)}" } ?: "")).uppercase(), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (lesson.passed) Daura.colors.green else Daura.colors.goldDeep)
            if (lesson.passed) Stars(lesson.best?.score ?: 0.0)
        }
        Text(book.topic(lesson), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
        book.arabic(lesson)?.let { ArabicLabel(it, size = 22.sp, color = Daura.colors.goldDeep) }
        Text(book.rangeText(lesson), style = MaterialTheme.typography.bodyMedium, color = Daura.colors.ink)
        Text(book.setupText(lesson), style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
        lesson.best?.let { Text("Best ${percent(it.score)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = scoreColor(it.score)) }
    }
}

private val TIME: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

@Composable
private fun AttemptRow(report: LessonReport, onClick: () -> Unit) = DauraCard(onClick = onClick, padding = 14.dp) {
    Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(6.dp)) {
        Row {
            Text(report.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
            Text(percent(report.attempt.score), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = scoreColor(report.attempt.score))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            val at = report.made.date
            Note("${at.day().format(SHORT_DAY)}, ${TIME.format(at.atZone(ZoneId.systemDefault()))} · ${duration(report.made.seconds)}" + (report.missedScore?.let { " · Missed ones ${percent(it)}" } ?: ""), Modifier.weight(1f, fill = false))
            if (report.made.hasRecordings) Icon(Icons.Rounded.GraphicEq, "Has recordings", Modifier.size(16.dp), tint = Daura.colors.muted)
        }
        Strip(report.attempt.items)
    }
}

/** A row of dots from the right, one for each item. */
@Composable
private fun Strip(items: List<QaidaItemOutcome>) {
    val colors = items.map { it.result.color }
    Canvas(Modifier.fillMaxWidth().height(8.dp).clearAndSetSemantics {}) {
        val gap = 2.dp.toPx()
        val width = ((size.width - gap * (colors.size - 1)) / maxOf(1, colors.size)).coerceIn(2.dp.toPx(), 10.dp.toPx())
        colors.forEachIndexed { index, color -> drawRoundRect(color, Offset(size.width - (index + 1) * width - index * gap, 0f), Size(width, size.height), CornerRadius(2.dp.toPx())) }
    }
}

/** How an attempt went, what the family said about it, and deleting it. */
@Composable
private fun AttemptPart(state: LessonModel.State, report: LessonReport, model: LessonModel, results: @Composable (String) -> ResultModel, onReview: (() -> Unit)?, leaving: () -> Unit) {
    var asking by rememberSaveable(report.made.id) { mutableStateOf(false) }
    ResultCard(report, results(resultKey(report)), onReview = onReview)
    rememberSlots().family().Comments(report.made.id, report.lesson.childID, Modifier.fillMaxWidth())
    if (!state.now.who.canPlan) return
    DeleteButton("Delete Attempt") { asking = true }
    if (asking) ConfirmDialog("Delete this attempt?", when {
        report.made.kind == PracticeKind.Missed -> "This round of missed ones is deleted, with its recordings. The attempt it completed stays. This cannot be undone."
        report.lesson.rounds(report.made).isEmpty() -> "Its score, results and recordings are deleted. This cannot be undone."
        else -> "Its score, results and recordings are deleted, with the missed ones practised after it. This cannot be undone."
    }, "Delete", { asking = false; leaving(); model.delete(report.made.id) }, { asking = false })
}
