package com.mujassir.daura.feature.practice

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.reciteengine.listen
import kotlin.coroutines.resume

/** Reciting from memory, in free practice, in a lesson ([lesson]) and in a quiz ([question]). Its buttons are in [HifzBar]. */
@Composable
internal fun HifzPage(practice: HifzPractice, desk: Desk, modifier: Modifier = Modifier, lesson: QuranLessonPlan? = null, question: Run.Question? = null, onSurah: (Int) -> Unit = {}) {
    val state by practice.state.collectAsStateWithLifecycle()
    val recited by practice.recited.collectAsStateWithLifecycle(null)
    val spell = rememberSpelling(desk.tools.quran, state.surah)
    var surahs by rememberSaveable { mutableStateOf(false) }
    var ayat by rememberSaveable { mutableStateOf(false) }
    var reciters by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    val running = state.phase == HifzPhase.Reciting || state.phase == HifzPhase.Leading
    val passage = state.passage
    PracticeEffects(desk.tools, running, state.phase, practice::pause)
    LaunchedEffect(state.phase) { if (state.phase == HifzPhase.Done) list.animateScrollToItem(0) }

    fun open(word: Int) {
        val place = passage.place(word)
        val range = passage.range(place)
        val marks = range.mapNotNull { at -> state.heard[at]?.let { at - range.first to it } }.toMap()
        practice.stopListening()
        desk.show(OpenAyah(state.surah, passage.ayat[place], passage.words[place], marks) { at -> { practice.voice(range.first + at) } }, word - range.first)
    }

    LazyColumn(modifier.fillMaxSize(), list, PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        item("head") {
            if (state.phase == HifzPhase.Done && question == null) Report(practice, state, lesson, desk, spell, ::open)
            else if (question != null) QuestionCard(state, question, spell, recited)
            else if (state.phase == HifzPhase.Setup) DauraCard(Modifier.widthIn(max = 640.dp), padding = 14.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (lesson != null) Column {
                        Text(state.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
                        Text(ayatTitle(passage.ayat.ifEmpty { lesson.ayat }), style = MaterialTheme.typography.titleSmall, color = Daura.colors.green)
                        Note("${listOf("Words hidden", "First word shown", "Words shown")[state.shown.coerceIn(0, 2)]} · ${state.mode.title} · pass at ${percent(lesson.minimum)}")
                    } else {
                        SurahButton(state.name, state.arabic) { practice.stopListening(); surahs = true }
                        if (state.count > 0) Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { practice.stopListening(); ayat = true }.heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Checklist, null, tint = Daura.colors.green)
                            Text(state.ayatTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Daura.colors.ink)
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)
                        }
                    }
                    ReciterRow("Listen first", chosenReciter(desk.tools), desk.photos, { practice.stopListening(); reciters = true }) {
                        FilledTonalButton({ if (state.listening) practice.stopListening() else practice.listen(passage.ayat) }, enabled = state.total > 0) {
                            Icon(if (state.listening) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.listening) "Stop" else "Listen")
                        }
                    }
                    if (lesson == null) {
                        Option("Words") {
                            Segments(SHOWN, state.shown, onChoose = practice::setShown)
                            Note(SHOWN_ABOUT[state.shown.coerceIn(0, 2)])
                        }
                        CheckModeRow(QuranPractice.Hifz, desk.tools.settings, practice::stopListening)
                    }
                }
            } else ProgressCard(state)
        }
        val error = state.loadError
        if (error != null) item("error") { CouldNotLoad(error) { practice.open(state.surah) } }
        else if (state.total == 0) item("loading") { Waiting() }
        else {
            items(passage.ayat.size, { "ayah${passage.ayat[it]}" }) { place ->
                val range = passage.range(place)
                val words = remember(passage, place, spell) { spell(passage.ayat[place], passage.words[place]) }
                val at = recited?.takeIf { it.first == place && state.phase != HifzPhase.Leading }
                CoveredAyah(
                    words, passage.ayat[place], range.mapNotNull { word -> state.heard[word]?.takeIf { word !in state.hints }?.let { word - range.first to it.level } }.toMap(),
                    if (state.phase == HifzPhase.Done) words.indices.toSet() else words.indices.filter { state.isShown(range.first + it, place, recited?.first) }.toSet(),
                    range.filter { it in state.hints }.map { it - range.first }.toSet(), state.passed.takeIf { state.phase == HifzPhase.Reciting && it in range }?.let { it - range.first }, at?.second,
                    onWord = { word ->
                        if (question == null) { if (state.phase == HifzPhase.Done || !practice.uncover(range.first + word, recited?.first) && !running) open(range.first + word) }
                    },
                    onNumber = { if (question == null && !running) practice.listen(listOf(passage.ayat[place])) },
                )
            }
            if (question == null && !running) item("tips") {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    if (state.phase == HifzPhase.Done && state.heard.isNotEmpty()) MarkLegend(state.mode)
                    Note(if (state.phase == HifzPhase.Done) "Tap a word to compare it with your own voice, or an ayah's number to hear the ayah." else "Tap a covered word to peek, or an ayah's number to hear the ayah.")
                }
            }
        }
    }
    // The word being recited stays in sight.
    LaunchedEffect(state.passed, running) {
        if (state.phase != HifzPhase.Reciting || state.total == 0 || state.passed >= state.total) return@LaunchedEffect
        val index = 1 + passage.place(state.passed)
        val seen = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        val bottom = list.layoutInfo.viewportEndOffset
        if (seen == null) list.animateScrollToItem(index)
        else if (seen.offset + seen.size > bottom) {
            // Within a long ayah it follows by how far the ayah is.
            val range = passage.range(index - 1)
            val at = seen.offset + seen.size * (state.passed - range.first) / range.count()
            if (at > bottom * 2 / 3) list.animateScrollBy((at - bottom / 3).toFloat())
        }
    }
    if (surahs) SurahSheet(desk.tools.quran, state.surah, onSurah) { surahs = false }
    if (ayat && state.count > 0) {
        val all by produceState<List<String>?>(null, state.surah, spell) { value = desk.tools.checker.surah(state.surah).ayat.mapIndexed { index, words -> spell(index + 1, words).joinToString(" ") } }
        all?.let { AyahSheet(it, passage.ayat.firstOrNull() ?: 1, state.ticked, practice::choose) { ayat = false } }
    }
    if (reciters) ReciterSheet(chosenReciter(desk.tools).id, desk.photos, { desk.tools.player.choose(Reciter.find(it)) }) { reciters = false }
    if (question == null) desk.WordPanel()
}

internal val SHOWN = listOf(0 to "Hidden", 1 to "First Word", 2 to "Shown")
internal val SHOWN_ABOUT = listOf(
    "Each word appears when you recite it.", "You see how each ayah begins. The rest appears when you recite it.", "You see all the words, to warm up before hiding them.",
)

@Composable
private fun Report(practice: HifzPractice, state: HifzState, lesson: QuranLessonPlan?, desk: Desk, spell: Spelling, onWord: (Int) -> Unit) {
    if (state.result.asked == 0) return DauraCard(Modifier.widthIn(max = 640.dp)) {
        Text("Nothing was heard", style = MaterialTheme.typography.titleMedium, color = Daura.colors.ink)
        Note("Move closer to your phone and try again.")
    }
    // The lesson as it is with this attempt, for the best of its rounds.
    val lessons by desk.tools.store.state.collectAsStateWithLifecycle()
    val now = lesson?.let { lessons.lesson(it.id) ?: it }
    val report = remember(state, now, spell) { PracticeReport.of(state, now, spell) }
    // In a lesson's report the rows are named by the ayah, otherwise by the place.
    ReportCard(report, Modifier.widthIn(max = 640.dp), onWord = { row, word ->
        val place = if (now != null && state.saved != null) state.passage.ayat.indexOf(row) else row
        if (place >= 0) onWord(state.passage.starts[place] + word)
    }) { FreeShare(report, if (practice.hasSound) ({ practice.sound().map { { it } } }) else null) }
}

@Composable
private fun QuestionCard(state: HifzState, question: Run.Question, spell: Spelling, recited: Pair<Int, Int>?) = DauraCard(Modifier.widthIn(max = 640.dp)) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val lead = state.lead
        if (lead != null) {
            Text("Go on after ayah $lead", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Daura.colors.goldDeep)
            val words = remember(state.leadWords, spell) { spell(lead, state.leadWords) }
            AyahWords(words, lead, emptyMap(), size = 25.sp)
        }
        val many = state.passage.ayat.size
        Text("Question ${question.number} of ${question.of}: recite the next ${if (many == 1) "ayah" else "$many ayat"} from memory.", style = MaterialTheme.typography.titleSmall, color = Daura.colors.ink)
    }
}

@Composable
private fun ProgressCard(state: HifzState) = DauraCard(Modifier.widthIn(max = 640.dp), padding = 14.dp) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${state.name} · ${state.ayatTitle}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
        LinearProgressIndicator({ if (state.total == 0) 0f else state.passed.toFloat() / state.total }, Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Note("${state.passed} of ${state.total} words")
            if (state.hints.isNotEmpty()) Text("${state.hints.size} ${if (state.hints.size == 1) "hint" else "hints"}", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.goldDeep)
            val wrong = state.heard.values.count { !it.isRight }
            if (wrong > 0) Text("$wrong to work on", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.red)
        }
    }
}

/** What is happening, and the buttons. */
@Composable
internal fun HifzBar(practice: HifzPractice, desk: Desk, isLesson: Boolean = false, quizNext: Pair<String, () -> Unit>? = null, onDone: (() -> Unit)? = null) = PracticeBar {
    val state by practice.state.collectAsStateWithLifecycle()
    val model by desk.tools.model.state.collectAsStateWithLifecycle()
    val colors = Daura.colors
    val row = Arrangement.spacedBy(10.dp)
    when (state.phase) {
        HifzPhase.Leading -> { StageCircle(Icons.AutoMirrored.Rounded.VolumeUp, colors.green); StageText("Listen…", colors.green) }
        HifzPhase.Reciting -> {
            LiveMicrophone(desk.tools.session.levels, state.hearing)
            StageText(
                if (!state.hearing) "Get ready…" else if (state.stuck && state.shown != 2 && quizNext == null) "Stuck? Tap Hint for the next word." else if (state.passed == 0) "Recite from memory" else "Listening to you…", colors.goldDeep,
            )
            Row(horizontalArrangement = row) {
                LessonButton("Stop", Icons.Rounded.Stop, colors.red, Modifier.weight(1f)) { practice.finish() }
                if (state.shown != 2 && quizNext == null) LessonButton("Hint", Icons.Rounded.Lightbulb, colors.goldDeep, Modifier.weight(1f)) { practice.hint() }
                LessonButton("Pause", Icons.Rounded.Pause, colors.green, Modifier.weight(1f)) { practice.pause() }
            }
        }
        HifzPhase.Paused -> {
            StageText("Paused", colors.muted)
            Problem(state.problem)
            if (state.micOff) SettingsButton()
            Row(horizontalArrangement = row) {
                LessonButton("Stop", Icons.Rounded.Stop, colors.red, Modifier.weight(1f)) { practice.finish() }
                LessonButton("Continue", Icons.Rounded.PlayArrow, colors.green, Modifier.weight(1f)) { practice.resume() }
            }
        }
        HifzPhase.Done -> if (quizNext != null) {
            StageText(if (state.result.asked > 0) "Answer saved." else "Not answered.", colors.green)
            LessonButton(quizNext.first, if (quizNext.first == NEXT) Icons.AutoMirrored.Rounded.ArrowForward else Icons.Rounded.Check, colors.green, Modifier.fillMaxWidth(), onClick = quizNext.second)
        } else {
            state.message?.let { StageText(it, colors.green) }
            val weak = state.result.weak
            Row(horizontalArrangement = row) {
                LessonButton("Try Again", Icons.Rounded.Refresh, if (weak.isEmpty() && !isLesson) colors.green else colors.quiet, Modifier.weight(1f)) { practice.start() }
                if (isLesson) LessonButton("Done", Icons.Rounded.Check, colors.green, Modifier.weight(1f)) { onDone?.invoke() }
                else if (weak.isNotEmpty()) LessonButton(if (weak.size == 1) "Practise ${weak[0]}" else "${weak.size} Weak Ayat", Icons.Rounded.TrackChanges, colors.green, Modifier.weight(1f)) { practice.practise(weak) }
            }
            if (!isLesson) TextButton({ practice.reset() }) { Text("Choose Other Ayat") }
        }
        HifzPhase.Setup -> if (!model.ready) SpeechDownload(desk.tools.model) else {
            Problem(state.problem)
            if (state.micOff) SettingsButton()
            LessonButton("Start", Icons.Rounded.PlayArrow, colors.green, Modifier.fillMaxWidth(), state.total > 0) { practice.start() }
        }
    }
}
