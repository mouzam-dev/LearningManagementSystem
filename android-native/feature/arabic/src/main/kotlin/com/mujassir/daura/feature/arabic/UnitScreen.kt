package com.mujassir.daura.feature.arabic

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.audio.arabic.ArabicClips
import com.mujassir.daura.core.content.arabic.ArabicCourse
import com.mujassir.daura.core.content.arabic.ArabicPlace
import com.mujassir.daura.core.content.arabic.ArabicUnit
import com.mujassir.daura.core.content.arabic.ArabicWords
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.SectionTitle

/** A unit: how far it is, its lessons and test, and its audio for offline. */
@Composable
internal fun UnitScreen(id: String, onBack: () -> Unit, onOpen: (Any) -> Unit, model: ArabicModel = hiltViewModel()) {
    val course by model.course.collectAsStateWithLifecycle()
    val progress by model.progress.collectAsStateWithLifecycle()
    val options by model.options.collectAsStateWithLifecycle()
    val clips by model.clips.state.collectAsStateWithLifecycle()
    val unit = course?.unit(id)
    DauraScreen(unit?.let { "Unit ${it.unit}" } ?: "Unit", onBack) { padding ->
        if (unit == null) return@DauraScreen if (course == null) LoadingState("Opening the unit…") else MessageState("This unit is not in the course", "Go back and choose another.")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(16.dp), Arrangement.spacedBy(16.dp)) {
            val next = progress.next(unit)
            val done = progress.done(unit)
            DauraCard {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                        ArabicLabel(unit.title.ar.orEmpty(), size = 28.sp, color = Daura.colors.goldDeep)
                        MeaningText(unit.title, options.meaning, style = MaterialTheme.typography.titleMedium, hugs = true)
                        Text("$done of ${unit.lessons.size} lessons done", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
                    }
                    Ring(progress.share(unit), 62.dp)
                }
                WideButton(if (done == 0) "Start" else if (done == unit.lessons.size) "Practise Again" else "Continue: Lesson ${next.lesson}", Icons.Rounded.PlayArrow, Modifier.padding(top = 14.dp)) { onOpen(route(next)) }
                WideButton("Word cards", Icons.Rounded.Style, Modifier.padding(top = 8.dp), first = false) { onOpen(WordsRoute(unit.book, unit.id)) }
            }
            SectionTitle("Lessons")
            DauraCard(padding = 0.dp) {
                for (listed in unit.lessons) {
                    val place = ArabicPlace(unit.id, listed.n)
                    LessonRow(place, listed.title, progress.isDone(place), place == next, progress.score(place), options) { onOpen(route(place)) }
                    HorizontalDivider(Modifier.padding(start = 64.dp), color = Daura.colors.line)
                }
                val test = ArabicPlace(unit.id, 0)
                LessonRow(test, UNIT_TEST, progress.isDone(test), false, progress.score(test), options) { onOpen(route(test)) }
            }
            Offline(unit, clips, model.clips)
        }
    }
}

@Composable
private fun LessonRow(place: ArabicPlace, title: ArabicWords, done: Boolean, isNext: Boolean, score: Int?, options: ArabicOptions, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onOpen).semantics(mergeDescendants = true) {}.padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    val colors = Daura.colors
    Box(
        Modifier.sizeIn(minWidth = 36.dp, minHeight = 36.dp).background(if (done) colors.green else if (isNext) colors.gold else colors.ink.copy(alpha = 0.06f), CircleShape)
            .clearAndSetSemantics { contentDescription = (if (place.isTest) "" else "Lesson ${place.lesson}") + if (done) ", done" else if (isNext) ", next" else "" },
        Alignment.Center,
    ) {
        if (done) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = colors.card)
        else if (place.isTest) Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(20.dp), tint = colors.goldDeep)
        else Text("${place.lesson}", Modifier.padding(6.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (isNext) colors.card else colors.muted)
    }
    Column(Modifier.weight(1f)) {
        MeaningText(title, options.meaning, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), short = true)
        title.ar?.let { ArabicLabel(it, size = 17.sp, color = colors.muted) } ?: Text("${ArabicCourse.TEST} questions from every lesson", style = MaterialTheme.typography.bodySmall, color = colors.muted)
    }
    Stars(score)
    Chevron()
}

@Composable
private fun Offline(unit: ArabicUnit, state: ArabicClips.State, clips: ArabicClips) = DauraCard {
    val progress = state.progress[unit.id]
    when {
        unit.id in state.saved -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CheckCircle, null, tint = Daura.colors.green)
            Text("Saved for offline", Modifier.weight(1f), color = Daura.colors.green)
            TextButton({ clips.delete(unit.id) }, colors = ButtonDefaults.textButtonColors(contentColor = Daura.colors.red)) { Text("Delete") }
        }
        progress != null -> Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                Text("Downloading… ${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
            }
            TextButton({ clips.cancel(unit.id) }) { Text("Cancel") }
        }
        else -> {
            TextButton({ clips.download(unit.id) }) {
                Icon(Icons.Rounded.Download, null)
                Text("Download for offline · ${Formatter.formatShortFileSize(LocalContext.current, unit.bytes)}", Modifier.padding(start = 8.dp))
            }
            if (unit.id in state.failed) Text("The download did not finish. Check your connection and try again: it goes on from where it stopped.", Modifier.padding(horizontal = 12.dp),
                style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
        }
    }
}
