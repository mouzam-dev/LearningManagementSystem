package com.mujassir.daura.feature.qaida

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaLesson
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.data.lessons.day
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.ProgressRing

/** Somebody's way through the whole Qaida, from the first lesson to the last. */
@Composable
internal fun TrackScreen(onBack: () -> Unit, model: HomeModel = hiltViewModel(), go: (Any) -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val now = state
    val list = rememberLazyListState()
    var placed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(now != null) {
        // Far along, it opens where they are.
        val current = now?.progress?.current?.number ?: return@LaunchedEffect
        if (!placed && current > 5) list.scrollToItem(current - 1)
        placed = true
    }
    DauraScreen(now?.child?.let { "${it.firstName}’s Track" } ?: "My Track", onBack) { padding ->
        if (now == null) { LoadingState("Opening the track…", Modifier.padding(padding)); return@DauraScreen }
        LazyColumn(Modifier.fillMaxSize().padding(padding), list, PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item("head") { Box(Modifier.padding(bottom = 16.dp)) { Header(now.progress) } }
            items(QaidaBook.lessons, { it.number }) { lesson ->
                TrackRow(now, lesson, lesson.number == QaidaBook.lessons.size, go, { title, marks -> model.quick(title, marks)?.let { go(Practice(it.key)) } }, model::mark)
            }
            item("note") {
                Note("A lesson is complete once 80% of it has been recited right." + if (now.canPlan) " A few lessons have lines too long to check: mark those complete from the menu beside them." else "", Modifier.padding(top = 12.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Header(progress: QaidaProgress) = DauraCard {
    val total = QaidaBook.lessons.size
    val share = progress.doneCount.toDouble() / total
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
        ProgressRing(share.toFloat(), Daura.colors.green, Modifier.size(88.dp), 9.dp) {
            if (progress.doneCount == total) Icon(Icons.Rounded.Star, null, Modifier.size(36.dp), tint = Daura.colors.gold)
            else Text(percent(share), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
        }
        Column(Modifier.weight(1f)) {
            val current = progress.current
            Text(if (current != null) "Lesson ${current.number} of $total" else "Qaida complete!", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = if (current != null) Daura.colors.ink else Daura.colors.green)
            Text(current?.english ?: "Every lesson, from start to end.", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
            if (current != null) ArabicLabel(current.arabic, size = 20.sp, color = Daura.colors.goldDeep)
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Daura.colors.line)
    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(8.dp)) {
        Fact("${progress.doneCount}", "completed")
        Fact("${progress.days}", if (progress.days == 1) "day practised" else "days practised")
        Fact(duration(progress.seconds), "in all")
        Fact(progress.started?.day()?.format(SHORT_DAY) ?: "–", "started")
    }
}

@Composable
private fun Fact(value: String, label: String) = Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
    Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
    Note(label)
}

/** Book lessons along a line: completed, the one being learnt, and those to come. */
@Composable
internal fun TrackList(state: HomeModel.State, lessons: List<QaidaLesson>, go: (Any) -> Unit, practise: (String, List<QaidaMark>) -> Unit, mark: (Int, Boolean) -> Unit) = Column {
    for (lesson in lessons) TrackRow(state, lesson, lesson == lessons.last(), go, practise, mark)
}

@Composable
private fun TrackRow(state: HomeModel.State, lesson: QaidaLesson, last: Boolean, go: (Any) -> Unit, practise: (String, List<QaidaMark>) -> Unit, mark: (Int, Boolean) -> Unit) {
    val progress = state.progress
    val done = progress.isDone(lesson.number)
    val current = progress.current?.number == lesson.number
    val items = state.book.items[lesson.number].orEmpty()
    val learnt = progress.learnt(items)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(14.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(38.dp).background(if (done) Daura.colors.green else if (current) Daura.colors.gold else Daura.colors.card, CircleShape)
                    .then(if (!done && !current) Modifier.border(2.dp, Daura.colors.line, CircleShape) else Modifier), Alignment.Center,
            ) {
                if (done) Icon(Icons.Rounded.Check, null, tint = Daura.colors.card)
                else Text("${lesson.number}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (current) Daura.colors.card else Daura.colors.muted)
            }
            if (!last) Box(Modifier.width(3.dp).fillMaxHeight().background(if (done) Daura.colors.green else Daura.colors.line))
        }
        Column(Modifier.weight(1f).heightIn(min = 56.dp).clickable(onClickLabel = "Open page ${lesson.page}") { go(Routes.QaidaPage(lesson.page)) }.padding(top = 4.dp, bottom = 16.dp), Arrangement.spacedBy(4.dp)) {
            Text(lesson.english, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
            ArabicLabel(lesson.arabic, size = 16.sp, color = Daura.colors.goldDeep)
            if (learnt > 0 && !done) LinearProgressIndicator({ learnt / items.size.toFloat() }, Modifier.fillMaxWidth(), color = if (current) Daura.colors.gold else Daura.colors.green, trackColor = Daura.colors.line, drawStopIndicator = {})
            Text(trackDetail(progress, lesson, learnt, items.size), style = MaterialTheme.typography.bodySmall, color = if (done) Daura.colors.green else Daura.colors.muted)
        }
        Overflow("Options for ${lesson.english}", Daura.colors.muted) { close ->
            MenuEntry("Open Page ${lesson.page}", Icons.AutoMirrored.Rounded.MenuBook) { close(); go(Routes.QaidaPage(lesson.page)) }
            if (items.isNotEmpty()) MenuEntry("Practise", Icons.Rounded.Mic) { close(); practise(lesson.english, progress.next(lesson)) }
            // Marking by hand is a parent's.
            if (state.canPlan && !done) MenuEntry("Mark as Complete", Icons.Rounded.CheckCircle) { close(); mark(lesson.number, true) }
            else if (state.canPlan && progress.isMarked(lesson.number)) MenuEntry("Undo Mark as Complete", Icons.AutoMirrored.Rounded.Undo) { close(); mark(lesson.number, false) }
        }
    }
}

internal fun trackDetail(progress: QaidaProgress, lesson: QaidaLesson, learnt: Int, of: Int): String {
    val date = progress.completed[lesson.number]
    return if (date != null) "Completed ${date.day().format(LONG_DAY)}" else if (lesson.number in progress.known) "Known before"
        else if (learnt > 0) "Page ${lesson.page} · $learnt of $of learnt" else "Page ${lesson.page}"
}
