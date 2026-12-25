package com.mujassir.daura.feature.practice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.data.family.FamilySession
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QuranAttempt
import com.mujassir.daura.core.data.lessons.QuranAyahOutcome
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.day
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.design.ConfirmDialog
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.LocalArabicFont
import com.mujassir.daura.core.design.LocalSupportLanguage
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.design.rememberSlots
import com.mujassir.daura.core.media.ShareAction
import com.mujassir.daura.core.media.ShareButtons
import com.mujassir.daura.core.media.SoundFiles
import com.mujassir.daura.reciteengine.Rule
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One lesson, or one of its attempts: `Routes.Lesson`. */
@HiltViewModel
class LessonModel @Inject constructor(tools: PracticeTools, photos: ReciterPhotos, val session: FamilySession, saved: SavedStateHandle) : ViewModel() {
    val id = uuid(saved["id"])
    val store = tools.store
    val people = tools.people
    val desk = Desk(tools, photos, viewModelScope)
    /** The words of the surah's ayat. */
    private val _words = MutableStateFlow<List<List<String>>?>(null)
    val words: StateFlow<List<List<String>>?> = _words

    init {
        viewModelScope.launch {
            store.awaitLoaded()
            val lesson = id?.let(store.now::lesson) ?: return@launch
            // Without its words the report still shows how each went.
            _words.value = runCatching { tools.checker.surah(lesson.surah).ayat }.getOrDefault(emptyList())
        }
    }

    override fun onCleared() { desk.close(); desk.tools.close() }
}

@Composable
internal fun LessonScreen(attempt: String?, nav: NavController, model: LessonModel = hiltViewModel()) {
    val all by model.store.state.collectAsStateWithLifecycle()
    val who by model.people.who.collectAsStateWithLifecycle()
    val lesson = model.id?.let(all::lesson)
    val back: () -> Unit = { nav.popBackStack() }
    if (!all.loaded) return DauraScreen("Lesson", back) { LoadingState("Loading the lesson…", Modifier.padding(it)) }
    // Another child's lesson is not for the child whose view this is.
    if (lesson == null || who.isChildView && lesson.childID != who.child?.id) return DauraScreen("Lesson", back) { MessageState("Lesson deleted", "It is no longer on this phone.", Modifier.padding(it), Icons.Rounded.Delete) }
    if (attempt != null) {
        val shown = uuid(attempt)?.let { id -> lesson.attempts.firstOrNull { it.id == id } }
        return DauraScreen(shown?.let(lesson::titleOf) ?: "Attempt", back) { padding ->
            if (shown == null) MessageState("Attempt deleted", "It is no longer on this phone.", Modifier.padding(padding), Icons.Rounded.Delete, "Open the Lesson") { back(); nav.navigate(lesson.route) }
            else Form(padding) { Spacer(Modifier.height(8.dp)); AttemptParts(model, lesson, shown, nav, who.canPlan, deleted = back) }
        }
    }
    Detail(model, lesson, nav, who.canPlan)
}

@Composable
private fun Detail(model: LessonModel, lesson: QuranLessonPlan, nav: NavController, canPlan: Boolean) {
    var menu by remember { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    DauraScreen(lesson.child.ifEmpty { "Lesson" }, { nav.popBackStack() }, actions = {
        if (canPlan && lesson.quiz == null) Box {
            IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Lesson options") }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Edit Lesson") }, { menu = false; nav.navigate(EditRoute(lesson.practice.key, lesson.childID?.key, lesson.id.key)) }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                DropdownMenuItem({ Text("Delete Lesson", color = Daura.colors.red) }, { menu = false; deleting = true }, leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = Daura.colors.red) })
            }
        }
    }) { padding ->
        Form(padding) {
            val best = lesson.best
            DauraCard(Modifier.padding(top = 8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(4.dp)) {
                        Text(lesson.status + lesson.due?.let { " · ${dayName(it)}" }.orEmpty(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = if (lesson.passed) Daura.colors.green else Daura.colors.goldDeep)
                        Text(lesson.surahName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
                        Text(lesson.range, style = MaterialTheme.typography.titleMedium, color = Daura.colors.ink)
                        Note("${lesson.length} · pass at ${percent(lesson.minimum)}")
                        if (best != null) Text("Best ${percent(best.score)}", style = MaterialTheme.typography.titleSmall, color = scoreColor(best.score))
                    }
                    if (best != null) ScoreRing(best.score, 64.dp)
                }
            }
            val shown = lesson.shownBest?.takeIf { lesson.passed && lesson.complete(it).hasRecordings }
            if (shown != null) LessonButton("Review the Recitation", Icons.Rounded.PlayCircle, Daura.colors.green, Modifier.fillMaxWidth()) { nav.navigate(ReviewRoute(lesson.id.key, shown.id.key)) }
            val drafts by model.desk.tools.drafts.kept.collectAsStateWithLifecycle()
            val open = DraftKey(lesson.id, PracticeKind.Full) in drafts
            LessonButton(if (open) "Continue Lesson" else if (lesson.attempts.isEmpty()) "Start Lesson" else "Practise Again", Icons.Rounded.PlayArrow, Daura.colors.goldDeep, Modifier.fillMaxWidth()) { nav.navigate(RunRoute(lesson.id.key)) }
            val missed = lesson.missed
            if (missed.isNotEmpty() && missed.size < lesson.ayat.size) {
                LessonButton(if (missed.size == 1) "Practise the Missed Ayah (${missed[0]})" else "Practise the Missed Ayat (${missed.size})", Icons.Rounded.TrackChanges, Daura.colors.quiet, Modifier.fillMaxWidth()) { nav.navigate(RunRoute(lesson.id.key, missed = true)) }
            }
            if (lesson.attempts.size == 1) {
                Spacer(Modifier.height(8.dp))
                AttemptParts(model, lesson, lesson.attempts[0], nav, canPlan, review = shown == null)
            } else if (lesson.attempts.isNotEmpty()) SettingsGroup("History") {
                lesson.attempts.asReversed().forEachIndexed { index, attempt ->
                    if (index > 0) Hairline()
                    key(attempt.id) { AttemptRow(lesson, attempt) { nav.navigate(lesson.route(attempt)) } }
                }
            }
            if (lesson.attempts.isNotEmpty()) {
                val family by model.session.state.collectAsStateWithLifecycle()
                val whose = if (lesson.childID == null) "Your best recitation" else "Your child’s best recitation"
                Note(
                    "$whose of each ayah is kept on this phone" + if (lesson.childID != null && lesson.quiz == null && family.recordingsOn) ", and synced to the family’s parents." else " only, and leaves it only when you tap Share.",
                    Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
    if (deleting) ConfirmDialog(
        "Delete this lesson?", if (lesson.attempts.isEmpty()) "It is removed from the plan." else "Its results and recordings are deleted too.", "Delete Lesson",
        { deleting = false; nav.popBackStack(); model.store.delete(lesson.id) }, { deleting = false }, destructive = true,
    )
}

@Composable
private fun AttemptRow(lesson: QuranLessonPlan, attempt: QuranAttempt, onOpen: () -> Unit) = Line(onClick = onOpen) {
    val whole = remember(lesson, attempt) { lesson.complete(attempt) }
    Column(Modifier.weight(1f)) {
        Text(lesson.titleOf(attempt), style = MaterialTheme.typography.titleSmall, color = Daura.colors.ink)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(attempt.date.atZone(ZoneId.systemDefault()))
            Note("${dayName(attempt.date.day()).replaceFirstChar(Char::uppercase)}, $time · ${duration(attempt.seconds)}")
            if (whole.hasRecordings) Icon(Icons.Rounded.GraphicEq, "Has recordings", Modifier.size(16.dp), tint = Daura.colors.muted)
        }
    }
    Text(percent(whole.score), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (lesson.passes(whole.score)) Daura.colors.green else scoreColor(whole.score))
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)
}

/** How an attempt went, playing it back, sharing it, the parent's comments, and deleting it. */
@Composable
internal fun AttemptParts(model: LessonModel, lesson: QuranLessonPlan, attempt: QuranAttempt, nav: NavController, canPlan: Boolean, review: Boolean = true, deleted: () -> Unit = {}) {
    val words = model.words.collectAsStateWithLifecycle().value ?: return Waiting()
    val desk = model.desk
    val spell = rememberSpelling(desk.tools.quran, lesson.surah)
    val whole = remember(lesson, attempt) { lesson.complete(attempt) }
    val report = remember(lesson, attempt, words, spell) { PracticeReport.of(lesson, attempt, { words.getOrNull(it - 1) }, spell = spell) }
    val context = LocalContext.current
    val font = LocalArabicFont.current
    val language = LocalSupportLanguage.current
    var deleting by rememberSaveable { mutableStateOf(false) }
    val recordings = model.store.recordings

    ReportCard(report, onWord = if (words.isEmpty()) null else { row, word ->
        whole.ayat.firstOrNull { it.ayah == row }?.let { ayah ->
            val marks = ayah.levels.withIndex().associate { (index, level) -> index to Mark(level, ayah.tips?.get(index) ?: if (level.isRight) emptyList() else listOf(Rule.Word.key), from = ayah.starts?.getOrNull(index)) }
            val file = recordings.voice(ayah, attempt.id)
            // Only Hifz keeps when each word was said.
            val voice = if (file == null || ayah.starts == null) null else { at: Int -> suspend { wordVoice(file, ayah, at) } }
            words.getOrNull(ayah.ayah - 1)?.let { desk.show(OpenAyah(lesson.surah, ayah.ayah, it, marks, voice = voice), word) }
        }
    })
    if (whole.hasRecordings && review) LessonButton("Review the Recitation", Icons.Rounded.PlayCircle, Daura.colors.green, Modifier.fillMaxWidth()) { nav.navigate(ReviewRoute(lesson.id.key, attempt.id.key)) }
    DauraCard {
        ShareButtons(buildList {
            add(ShareAction("Share PDF", Icons.Rounded.Description) { ReportPages(context, report, font, language).write(pdf = true) })
            if (whole.hasRecordings) {
                add(ShareAction("Share Audio", Icons.Rounded.GraphicEq) { audioFile(context, report, AttemptSound.load(recordings, lesson, attempt)) })
                add(ShareAction("Share Video", Icons.Rounded.Videocam, isLong = true) { progress -> LessonVideo(context, report, lesson.child, AttemptSound.load(recordings, lesson, attempt), font).make(progress) })
            }
        })
        if (whole.hasRecordings) Note("The video is made on this phone, with the full report at the end. Keep the app open while it is made.", Modifier.padding(top = 10.dp))
    }
    rememberSlots().family().Comments(attempt.id, lesson.childID, Modifier)
    // The answer to a quiz question goes with the quiz's result, and is deleted there.
    if (canPlan && lesson.quiz == null) TextButton({ deleting = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(Icons.Rounded.Delete, null, tint = Daura.colors.red)
        Spacer(Modifier.width(8.dp))
        Text("Delete Attempt", color = Daura.colors.red)
    }
    if (deleting) ConfirmDialog("Delete this attempt?", "Its score and recordings are deleted, with the missed ayat practised after it.", "Delete Attempt", {
        deleting = false
        deleted()
        model.store.deleteAttempt(attempt.id, lesson.id)
    }, { deleting = false }, destructive = true)
    desk.WordPanel()
}

/** One word of an ayah that was kept, until the next one begins. */
private suspend fun wordVoice(file: File, ayah: QuranAyahOutcome, word: Int): ByteArray? = withContext(Dispatchers.IO) {
    val starts = ayah.starts ?: return@withContext null
    val from = starts.getOrNull(word) ?: return@withContext null
    val to = starts.drop(word + 1).firstOrNull { it != null }
    val sound = Wave.read(file) ?: SoundFiles.read(file) ?: return@withContext null
    val first = ((from - 0.06) * Wave.RATE).toInt().coerceIn(0, sound.size)
    val last = if (to == null) sound.size else ((to + 0.03) * Wave.RATE).toInt().coerceIn(first, sound.size)
    if (last - first <= 800) null else Wave.bytes(Wave.normalized(sound.copyOfRange(first, last)))
}
