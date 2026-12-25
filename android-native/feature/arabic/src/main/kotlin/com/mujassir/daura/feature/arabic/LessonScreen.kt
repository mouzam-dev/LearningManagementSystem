package com.mujassir.daura.feature.arabic

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.audio.arabic.ArabicPlayer
import com.mujassir.daura.core.content.arabic.ArabicCourse
import com.mujassir.daura.core.content.arabic.ArabicLesson
import com.mujassir.daura.core.content.arabic.ArabicLine
import com.mujassir.daura.core.content.arabic.ArabicPlace
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Badge
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.ReadableWidth
import com.mujassir.daura.core.design.Tints
import com.mujassir.daura.core.design.isWide

enum class LessonPart { Learn, Dialogue, Words }

/** A lesson has only the parts it has something for. */
internal fun parts(lesson: ArabicLesson) = LessonPart.entries.filter { it == LessonPart.Learn || (if (it == LessonPart.Dialogue) lesson.dialogue else lesson.words).isNotEmpty() }

/** What the lesson teaches, its dialogue and its words. [asked]: the part to open at. */
@Composable
internal fun LessonScreen(place: ArabicPlace, asked: LessonPart?, onBack: () -> Unit, onOpen: (Any) -> Unit, model: ArabicModel = hiltViewModel()) {
    val course by model.course.collectAsStateWithLifecycle()
    val progress by model.progress.collectAsStateWithLifecycle()
    val options by model.options.collectAsStateWithLifecycle()
    val lesson by produceState<ArabicLesson?>(null, place) { value = model.lesson(place) }
    var part by rememberSaveable { mutableStateOf(asked ?: LessonPart.Learn) }
    var showOptions by rememberSaveable { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    val practise = { model.player.stop(); choosing = true }
    SoundOfScreen(model.player)
    LaunchedEffect(place, course) { course?.let { model.opened(place, it) } }

    DauraScreen("Lesson ${place.lesson}", onBack, {
        More(quiz = if (lesson?.quiz.isNullOrEmpty()) null else if (progress.score(place) == null) "Take the Quiz" else "Take the Quiz Again", onQuiz = {
            model.player.stop()
            onOpen(QuizRoute(place.unit, place.lesson))
        }, onOptions = { showOptions = true })
    }, widest = Dp.Infinity) { padding ->
        val lesson = lesson
        val course = course
        if (lesson == null || course == null) return@DauraScreen LoadingState("Opening the lesson…")
        val parts = remember(lesson) { parts(lesson) }
        val shown = part.takeIf { it in parts } ?: LessonPart.Learn
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            // Room for the dialogue and its words together: it is this section's own width that counts.
            val beside = maxWidth >= 820.dp && lesson.dialogue.isNotEmpty() && lesson.words.isNotEmpty()
            val wide = maxWidth
            Column {
                if (parts.size > 1) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    parts.forEachIndexed { index, one ->
                        SegmentedButton(one == shown, {
                            if (one != shown && (one == LessonPart.Learn || !beside)) model.player.stop()
                            part = one
                        }, SegmentedButtonDefaults.itemShape(index, parts.size), icon = {}) { SegmentLabel(one.name) }
                    }
                }
                when {
                    shown == LessonPart.Learn -> Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
                        Box(if (isWide) Modifier.widthIn(max = ReadableWidth) else Modifier) { Learn(place, lesson, course, progress.score(place), options) }
                    }
                    beside -> Row {
                        Dialogue(place, lesson.dialogue, options, model.player, practise, Modifier.weight(0.58f))
                        VerticalDivider(color = Daura.colors.line)
                        LessonWords(place, lesson.words, wordColumns(wide * 0.42f - 32.dp), options, model.player, Modifier.weight(0.42f))
                    }
                    shown == LessonPart.Dialogue -> Dialogue(place, lesson.dialogue, options, model.player, practise)
                    else -> LessonWords(place, lesson.words, wordColumns(wide - 32.dp), options, model.player)
                }
            }
        }
    }
    if (showOptions) OptionsSheet(model) { showOptions = false }
    if (choosing) PracticeSheet(lesson?.dialogue.orEmpty(), model, { choosing = false }) { onOpen(PracticeRoute(place.unit, place.lesson, it.name)) }
}

/** [quiz]: what its line says, or null without a quiz. */
@Composable
private fun More(quiz: String?, onQuiz: () -> Unit, onOptions: () -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    IconButton({ open = true }) { Icon(Icons.Rounded.MoreVert, "More") }
    DropdownMenu(open, { open = false }) {
        if (quiz != null) DropdownMenuItem({ Text(quiz) }, { open = false; onQuiz() }, leadingIcon = { Icon(Icons.Rounded.Checklist, null) })
        DropdownMenuItem({ Text("Options") }, { open = false; onOptions() }, leadingIcon = { Icon(Icons.Rounded.Tune, null) })
    }
}

@Composable
private fun Learn(place: ArabicPlace, lesson: ArabicLesson, course: ArabicCourse, score: Int?, options: ArabicOptions) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(16.dp)) {
        DauraCard {
            Text(position(place, course), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
            ArabicText(lesson.title.ar.orEmpty(), size = 27.sp)
            MeaningText(lesson.title, options.meaning, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            Stars(score, 22.dp, Modifier.padding(top = 6.dp))
        }
        DauraCard {
            Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lightbulb, null, tint = Daura.colors.goldDeep)
                Text("What we learn", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
            }
            val style = MaterialTheme.typography.bodyLarge
            if (options.meaning.hasEnglish) MixedText(lesson.intro.en, style = style)
            if (options.meaning.hasEnglish && options.meaning.hasUrdu) HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Daura.colors.line)
            if (options.meaning.hasUrdu) UrduMeaning(lesson.intro, options.meaning, style = style)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (lesson.dialogue.isNotEmpty()) Badge("${lesson.dialogue.size} lines")
            if (lesson.words.isNotEmpty()) Badge("${lesson.words.size} words", Daura.colors.goldDeep)
            Badge("${lesson.quiz.size} questions", Tints.indigo)
        }
    }

internal fun items(place: ArabicPlace, lines: List<ArabicLine>, kind: String) = lines.mapIndexed { index, line -> ArabicPlayer.Item("${place.key}-$kind$index", line) }

@Composable
private fun Dialogue(place: ArabicPlace, lines: List<ArabicLine>, options: ArabicOptions, player: ArabicPlayer, onPractise: () -> Unit, modifier: Modifier = Modifier) {
    val state by player.state.collectAsStateWithLifecycle()
    val items = remember(place, lines) { items(place, lines, "d") }
    val names = remember(lines) { lines.mapNotNull { it.who }.distinct() }
    val list = rememberLazyListState()
    LaunchedEffect(state.current, state.isPlayingAll) {
        val index = items.indexOfFirst { it.id == state.current }
        // The line being said, a third down the screen. The first row is the button.
        if (state.isPlayingAll && index >= 0) list.animateScrollToItem(index + 1, -list.layoutInfo.viewportSize.height / 3)
    }
    LazyColumn(modifier.fillMaxHeight(), list, PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item("all") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton({ if (state.isPlayingAll) player.stop() else player.playAll(items) }) {
                    Icon(if (state.isPlayingAll) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                    Text(if (state.isPlayingAll) "Stop" else "Play All", Modifier.padding(start = 6.dp))
                }
                FilledTonalButton(onPractise) {
                    Icon(Icons.Rounded.RecordVoiceOver, null, Modifier.size(20.dp))
                    Text("Practice", Modifier.padding(start = 6.dp))
                }
            }
        }
        // A text read by one voice keeps to one side.
        items(items, { it.id }) { item -> Bubble(item, names.indexOf(item.line.who) % 2 == 1, state, options) { player.toggle(item) } }
    }
}

@Composable
private fun Bubble(item: ArabicPlayer.Item, isSecond: Boolean, state: ArabicPlayer.State, options: ArabicOptions, onTap: () -> Unit) {
    val line = item.line
    val isCurrent = state.current == item.id
    Surface(
        onTap, Modifier.fillMaxWidth().padding(start = if (isSecond) 28.dp else 0.dp, end = if (isSecond) 0.dp else 28.dp)
            .semantics { onClick(if (isCurrent) "Stop" else "Play this line") { onTap(); true } },
        shape = MaterialTheme.shapes.large, color = if (isSecond) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Daura.colors.card, contentColor = Daura.colors.ink,
        border = if (isCurrent) BorderStroke(2.dp, Daura.colors.green) else null,
    ) {
        Column(Modifier.padding(14.dp), Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SoundSign(item.id, state)
                Spacer(Modifier.weight(1f))
                line.who?.let { ArabicLabel(it, size = 16.sp, color = if (isSecond) Daura.colors.green else Daura.colors.goldDeep) }
            }
            ArabicText(line.ar, size = 24.sp)
            line.tr?.takeIf { options.pronunciation }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = Daura.colors.goldDeep) }
            MeaningText(line.meaning, options.meaning, style = MaterialTheme.typography.bodyMedium)
            line.quran?.let { quotes ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(16.dp), tint = Daura.colors.green)
                    Text("${quotes.joinToString { it.reference }} · ${Reciter.find(options.reciter).name}", style = MaterialTheme.typography.bodySmall, color = Daura.colors.green)
                }
            }
        }
    }
}

@Composable
private fun LessonWords(place: ArabicPlace, words: List<ArabicLine>, columns: Int, options: ArabicOptions, player: ArabicPlayer, modifier: Modifier = Modifier) {
    val state by player.state.collectAsStateWithLifecycle()
    val items = remember(place, words) { items(place, words, "v") }
    LazyColumn(modifier.fillMaxHeight(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        wordCards(items, columns, options, state, onTap = player::toggle)
    }
}
