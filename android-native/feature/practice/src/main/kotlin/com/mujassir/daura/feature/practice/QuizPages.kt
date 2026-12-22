package com.mujassir.daura.feature.practice

import android.media.AudioManager
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.QuranQuiz
import com.mujassir.daura.core.data.lessons.noon
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.design.ConfirmDialog
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.media.rememberCameraAccess
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject
import kotlinx.serialization.Serializable

@Serializable
internal data class QuizForm(
    val scope: QuranQuiz.Scope = QuranQuiz.Scope.Surah, val surah: Int, val from: Int = 1, val to: Int, val fromSurah: Int, val toSurah: Int, val fromParah: Int = 30, val toParah: Int = 30,
    val ask: Int, val carry: Int, val minimum: Double = 0.7, val retries: Int = 2, val tajweed: Boolean = false, val camera: Boolean = true, val due: Long? = null,
)

/** What a quiz covers, counted through the whole Qur'an from 0. */
internal class Covered(val from: Int, val to: Int, val name: String) { val count get() = to - from + 1 }

/** [lines]: those of Nazra, also for Hifz. */
internal fun covered(form: QuizForm, lines: QuranLines, text: QuranText): Covered {
    fun name(surah: Int) = text.chapter(surah)?.name ?: "Surah $surah"
    fun count(surah: Int) = text.chapter(surah)?.ayat ?: 1
    return when (form.scope) {
        QuranQuiz.Scope.Surah -> {
            val (from, to) = minOf(form.from, form.to) to maxOf(form.from, form.to)
            Covered(lines.place(form.surah, from), lines.place(form.surah, to), if (from == 1 && to == count(form.surah)) name(form.surah) else "${name(form.surah)} · ${ayatTitle((from..to).toList())}")
        }
        QuranQuiz.Scope.Surahs -> {
            val (first, last) = minOf(form.fromSurah, form.toSurah) to maxOf(form.fromSurah, form.toSurah)
            Covered(lines.place(first, 1), lines.place(last, count(last)), if (first == last) name(first) else "${name(first)} – ${name(last)}")
        }
        QuranQuiz.Scope.Parah -> {
            val (first, last) = minOf(form.fromParah, form.toParah) to maxOf(form.fromParah, form.toParah)
            val end = if (last == 30) lines.count else text.juz.first { it.number == last + 1 }.let { lines.place(it.surah, it.ayah) }
            Covered(text.juz.first { it.number == first }.let { lines.place(it.surah, it.ayah) }, end - 1, if (first == last) "Parah $first" else "Parah $first–$last")
        }
    }
}

@Composable
internal fun NewQuizScreen(nav: NavController, model: FormModel = hiltViewModel()) {
    val ground by model.ground.collectAsStateWithLifecycle()
    val practice = model.practice
    val hifz = practice == QuranPractice.Hifz
    val lines by produceState<QuranLines?>(null) { value = model.lessons.book.lines(QuranPractice.Nazra) }
    var forms by rememberSaveable(stateSaver = jsonSaver<List<QuizForm>>()) { mutableStateOf(emptyList()) }
    LaunchedEffect(ground) {
        val now = ground ?: return@LaunchedEffect
        if (forms.isNotEmpty()) return@LaunchedEffect
        val surah = now.lines.surahs[now.position]
        val count = now.ayat(surah)
        val to = if (hifz) count else minOf(count, now.lines.ayahs[now.position]).let { if (it < 2) count else it }
        forms = listOf(QuizForm(surah = surah, to = to, fromSurah = surah, toSurah = if (hifz) 114 else surah, ask = minOf(if (hifz) 10 else 5, to), carry = if (hifz) 10 else 3, tajweed = false))
    }
    val form = forms.firstOrNull()
    val covers = remember(form, lines, ground) { val now = lines; if (form == null || now == null) null else ground?.let { covered(form, now, it.text) } }
    val access = rememberCameraAccess { given -> if (!given) forms = forms.map { it.copy(camera = false) } }
    val student = model.child?.firstName ?: "The student"

    ParentForm("New Quiz", nav, model, "Make", covers != null && covers.count >= practice.leastCovered, {
        if (form != null && covers != null) {
            model.store.save(QuranQuiz(
                practice = practice, child = model.child?.name.orEmpty(), childID = model.childID, scope = form.scope, from = covers.from, to = covers.to, name = covers.name, ask = minOf(form.ask, covers.count),
                minimum = form.minimum, retries = form.retries, camera = form.camera, due = form.due?.let(LocalDate::ofEpochDay)?.noon(), tajweed = form.tajweed, carry = form.carry,
            ))
            nav.popBackStack()
        }
    }) { _, now ->
        if (form == null) return@ParentForm
        fun change(new: QuizForm) { forms = listOf(new) }
        val quran = model.lessons.quran
        val size = covers?.count ?: 1
        Note("This quiz stays on this phone.", Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
        SettingsGroup("What it covers", covers?.let { "${it.name}: ${ayatCount(size)} to pick from." } ?: "Loading the Qur’an…") {
            Titled("Covers") { Segments(QuranQuiz.Scope.entries.map { it to it.title }, form.scope) { change(form.copy(scope = it)) } }
            when (form.scope) {
                QuranQuiz.Scope.Surah -> {
                    SurahLine("Surah", form.surah, now, quran) { change(form.copy(surah = it, from = 1, to = now.ayat(it))) }
                    AyahLine("From ayah", form.from, now.ayat(form.surah)) { change(form.copy(from = it, to = maxOf(it, form.to))) }
                    AyahLine("To ayah", form.to, now.ayat(form.surah)) { change(form.copy(to = it, from = minOf(it, form.from))) }
                }
                QuranQuiz.Scope.Surahs -> {
                    SurahLine("From", form.fromSurah, now, quran) { change(form.copy(fromSurah = it)) }
                    SurahLine("To", form.toSurah, now, quran) { change(form.copy(toSurah = it)) }
                }
                QuranQuiz.Scope.Parah -> {
                    StepLine("From", form.fromParah, 1..30, { change(form.copy(fromParah = it)) }, text = "Parah ${form.fromParah}")
                    StepLine("To", form.toParah, 1..30, { change(form.copy(toParah = it)) }, text = "Parah ${form.toParah}")
                }
            }
        }
        SettingsGroup(
            "Quiz", if (hifz) "A place is picked at random: its ayah is shown and recited, and ${model.child?.firstName ?: "the student"} goes on from memory for that many ayat in a row. Then another place is picked, until enough ayat have been asked."
            else "A place is picked at random, and that many ayat in a row are read from the page without the reciter. Then another place is picked, until enough ayat have been asked.",
        ) {
            val most = minOf(50, size).coerceAtLeast(1)
            StepLine("Ask at least", form.ask.coerceIn(1, most), 1..most, { change(form.copy(ask = it)) }, text = ayatCount(form.ask.coerceIn(1, most)))
            StepLine("In a row", form.carry, 1..30, { change(form.copy(carry = it)) }, text = ayatCount(form.carry))
            PassLine("Passing marks", form.minimum) { change(form.copy(minimum = it)) }
            Titled("Allowed retries") {
                Segments((1..3).map { it to "$it" }, form.retries) { change(form.copy(retries = it)) }
                Note("How many more times the quiz may be taken if it is not passed. The best one counts.")
            }
            Titled("Checking") { Segments(CheckMode.entries.map { it to it.title }, CheckMode.of(form.tajweed)) { change(form.copy(tajweed = it == CheckMode.Tajweed)) } }
            SwitchLine("Require camera", form.camera, { change(form.copy(camera = it)); if (it) access.ask() }, "$student is filmed on the front camera while answering. The quiz does not start without it.")
        }
        SettingsGroup { DueRows("Due date", "Day", form.due?.let(LocalDate::ofEpochDay)) { change(form.copy(due = it?.toEpochDay())) } }
    }
}

@HiltViewModel
class QuizModel @Inject constructor(private val lessons: PracticeLessons, saved: SavedStateHandle) : ViewModel() {
    val id = uuid(saved["id"])
    val store = lessons.store
    val people = lessons.people
}

/** One quiz: taking it, and how it went. */
@Composable
internal fun QuizScreen(nav: NavController, model: QuizModel = hiltViewModel()) {
    val all by model.store.state.collectAsStateWithLifecycle()
    val who by model.people.who.collectAsStateWithLifecycle()
    val back: () -> Unit = { nav.popBackStack() }
    val quiz = model.id?.let(all::quiz)
    var deleting by rememberSaveable { mutableStateOf(false) }
    var deletingTake by remember { mutableStateOf<UUID?>(null) }
    var watching by rememberSaveable { mutableStateOf<String?>(null) }
    if (!all.loaded) return DauraScreen("Quiz", back) { LoadingState("Loading the quiz…", Modifier.padding(it)) }
    if (quiz == null || who.isChildView && quiz.childID != who.child?.id) return DauraScreen("Quiz", back) { MessageState("Quiz deleted", "It is no longer on this phone.", Modifier.padding(it), Icons.Rounded.Delete) }
    val best = all.best(quiz)
    val passed = all.passed(quiz)
    val left = all.left(quiz)
    val unfinished = remember(all, quiz) { QuizRunModel.unfinished(all, quiz) }
    val used = maxOf(quiz.turns, quiz.takes.size)
    DauraScreen(quiz.child.ifEmpty { "Quiz" }, back) { padding ->
        Form(padding) {
            DauraCard(Modifier.padding(top = 8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(4.dp)) {
                        Text(if (passed) "Passed" else if (used == 0) "To do" else if (left == 0 && unfinished.isEmpty()) "Not passed" else "In progress", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = if (passed) Daura.colors.green else Daura.colors.goldDeep)
                        Text(quiz.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
                        Text("${quiz.practice.stage.short} quiz · ${CheckMode.of(quiz.tajweed).title} checking · ${quiz.carry} in a row", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.ink)
                        Note(quiz.summary)
                        quiz.due?.let { Note("Due ${dayName(it)}") }
                        if (best != null) Text("Best ${percent(best)}", style = MaterialTheme.typography.titleSmall, color = scoreColor(best))
                    }
                    if (best != null) ScoreRing(best, 64.dp)
                }
            }
            val shown = quiz.takes.withIndex().maxWithOrNull(compareBy({ all.score(it.value) }, { it.index }))?.value
            shown?.parts.orEmpty().forEachIndexed { index, part ->
                val answer = all.lesson(part.lesson)?.attempts?.lastOrNull()?.takeIf { it.hasRecordings }
                if (answer != null) LessonButton(if (shown!!.parts.size > 1) "Review Question ${index + 1}" else "Review the Recitation", Icons.Rounded.PlayCircle, Daura.colors.green, Modifier.fillMaxWidth()) { nav.navigate(ReviewRoute(part.lesson.key, answer.id.key)) }
            }
            LessonButton(if (unfinished.isNotEmpty()) "Continue the Quiz" else if (used == 0) "Start Quiz" else "Take the Quiz Again", Icons.Rounded.PlayArrow, Daura.colors.goldDeep, Modifier.fillMaxWidth(), left > 0 || unfinished.isNotEmpty()) { nav.navigate(QuizRunRoute(quiz.id.key)) }
            Note(
                if (unfinished.isNotEmpty()) "It was left before the end. Continuing it does not use a retry." else if (passed) "Passed. The quiz is over." else if (left == 0) "Not passed, and no retries are left."
                else if (used == 0) "It can be taken ${1 + quiz.retries} times in all." else "${retriesLeft(left)} left.", Modifier.fillMaxWidth(), TextAlign.Center,
            )
            for ((number, take) in quiz.takes.withIndex().reversed()) key(take.id) {
                val score = all.score(take)
                val enough = score >= quiz.minimum - 0.0001
                SettingsGroup("Quiz ${number + 1} · ${TAKEN.format(take.date.atZone(ZoneId.systemDefault()))}") {
                    Line { Words("${percent(score)} · ${if (enough) "passed" else "not passed"}", duration(take.seconds), color = if (enough) Daura.colors.green else Daura.colors.red) }
                    take.parts.forEachIndexed { index, part ->
                        val lesson = all.lesson(part.lesson) ?: return@forEachIndexed
                        val attempt = lesson.attempts.lastOrNull()
                        Hairline()
                        Line(onClick = attempt?.let { { nav.navigate(lesson.route(it)) } }) {
                            Column(Modifier.weight(1f)) {
                                Text("${index + 1}. ${lesson.surahName} · ${lesson.lead?.let { "after ayah $it" } ?: lesson.range}", style = MaterialTheme.typography.titleSmall, color = Daura.colors.ink)
                                val right = attempt?.correct ?: 0
                                Text(if (attempt == null) "Not answered" else "$right of ${part.words} words right", style = MaterialTheme.typography.bodyMedium, color = if (attempt == null) Daura.colors.red else scoreColor(right.toDouble() / maxOf(1, part.words)))
                            }
                            val film = attempt?.let { model.store.recordings.file(it.id, AttemptSound.FILM) }
                            if (film != null) IconButton({ watching = film.path }) { Icon(Icons.Rounded.Videocam, "Watch the camera recording of question ${index + 1}", tint = Daura.colors.green) }
                            if (attempt != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)
                        }
                    }
                    if (who.canPlan) { Hairline(); Line(onClick = { deletingTake = take.id }) { Text("Delete Quiz Result", color = Daura.colors.red, style = MaterialTheme.typography.bodyLarge) } }
                }
            }
            Note("This quiz stays on this phone. Answers and camera recordings are left out of backups, and are deleted with the quiz.", Modifier.padding(4.dp))
            if (who.canPlan) TextButton({ deleting = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Delete Quiz", color = Daura.colors.red) }
        }
    }
    watching?.let { path -> FilmDialog(File(path)) { watching = null } }
    deletingTake?.let { take ->
        ConfirmDialog("Delete this quiz result?", "Its score, recordings and camera recordings are deleted. The turn stays used.", "Delete Result", { model.store.deleteTake(take, quiz.id); deletingTake = null }, { deletingTake = null }, destructive = true)
    }
    if (deleting) ConfirmDialog("Delete this quiz?", "Its results, recordings and camera recordings are deleted too.", "Delete Quiz", {
        deleting = false
        back()
        model.store.deleteQuiz(quiz.id)
        model.store.deleteQuestions(unfinished.map { it.id })
    }, { deleting = false }, destructive = true)
}
private val TAKEN = DateTimeFormatter.ofPattern("d MMM, HH:mm")

/** The film of an answer, which has no sound. */
@Composable
private fun FilmDialog(film: File, onClose: () -> Unit) = Dialog(onClose) {
    Column(Modifier.clip(RoundedCornerShape(24.dp)).background(Daura.colors.canvas).padding(16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        AndroidView({ context -> VideoView(context).apply { setVideoPath(film.path); setOnCompletionListener { start() }; setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE); start() } }, Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "Camera recording of the answer" }, onRelease = { it.stopPlayback() })
        TextButton(onClose) { Text("Close") }
    }
}
