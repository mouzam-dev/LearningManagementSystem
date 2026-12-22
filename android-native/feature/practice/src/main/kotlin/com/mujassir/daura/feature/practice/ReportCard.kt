package com.mujassir.daura.feature.practice

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.ProgressRing
import com.mujassir.daura.core.media.SharedFiles
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/** How a practice went, at its end: the score, how each ayah went, the words to work on, and sharing. */
@Composable
internal fun ReportCard(
    report: PracticeReport, modifier: Modifier = Modifier, /** Such as practising the weak ayat again. */ again: Pair<String, () -> Unit>? = null,
    /** Opens a word, by its row and place. */ onWord: ((row: Int, word: Int) -> Unit)? = null, share: (@Composable () -> Unit)? = null,
) = DauraCard(modifier, padding = 18.dp) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
            ProgressRing(report.score.toFloat(), scoreColor(report.score), Modifier.size(88.dp), 9.dp) {
                Text(percent(report.score), style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.dp.asSp()), fontWeight = FontWeight.Bold, color = Daura.colors.ink)
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Text(report.headline, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
                Text("${report.surah} · ${report.ayat}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Daura.colors.green)
                report.lines.forEach { Note(it) }
            }
        }
        if (report.tallies.any { it.count > 0 }) TallyBar(report.tallies)
        if (report.outcomes.size > 1) Outcomes(report.outcomes)
        if (report.focus.isNotEmpty()) FocusWords(report.focus, onWord)
        if (report.showsTajweed) TajweedItems(report.tajweed, onWord)
        if (again != null) LessonButton(again.first, Icons.Rounded.TrackChanges, Daura.colors.green, Modifier.fillMaxWidth(), onClick = again.second)
        share?.invoke()
    }
}

/** For text in a ring, which has no room to grow. */
@Composable
internal fun Dp.asSp() = with(LocalDensity.current) { toSp() }

@Composable
private fun Heading(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)

@Composable
private fun TallyBar(tallies: List<PracticeReport.Tally>) = Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth().height(10.dp), Arrangement.spacedBy(3.dp)) {
        for (tally in tallies) if (tally.count > 0) Box(Modifier.weight(tally.count.toFloat()).fillMaxHeight().background(tally.level.color(), CircleShape))
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        for (tally in tallies) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(8.dp).background(tally.level.color(), CircleShape))
            Text("${tally.count}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
            Text(tally.title, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
        }
    }
}

@Composable
private fun Outcomes(outcomes: List<Pair<Int, PracticeReport.Outcome>>) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var all by rememberSaveable { mutableStateOf(false) }
    Heading("Ayat")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((ayah, outcome) in if (all) outcomes else outcomes.take(MANY)) {
            val (color, icon) = when (outcome) {
                PracticeReport.Outcome.Correct -> Daura.colors.green to Icons.Rounded.Check
                PracticeReport.Outcome.Improve -> Daura.colors.goldDeep to Icons.Rounded.PriorityHigh
                PracticeReport.Outcome.Missed -> Daura.colors.red to Icons.Rounded.Close
                PracticeReport.Outcome.Partial -> Daura.colors.muted to null
            }
            val shape = RoundedCornerShape(8.dp)
            Row(
                Modifier.heightIn(min = 28.dp).background(color.copy(alpha = 0.12f), shape)
                    .then(if (icon == null) Modifier.drawBehind { drawRoundRect(color.copy(alpha = 0.6f), cornerRadius = CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))) } else Modifier)
                    .padding(horizontal = 8.dp, vertical = 4.dp).clearAndSetSemantics { contentDescription = "Ayah $ayah, ${outcome.spoken}" },
                Arrangement.spacedBy(3.dp), Alignment.CenterVertically,
            ) {
                Text("$ayah", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color)
                if (icon != null) Icon(icon, null, Modifier.size(12.dp), tint = color)
            }
        }
    }
    if (outcomes.size > MANY) TextButton({ all = !all }) { Text(if (all) "Show Fewer" else "Show All ${outcomes.size} Ayat") }
    if (outcomes.any { it.second == PracticeReport.Outcome.Partial }) Text("A dashed ayah was not recited to the end.", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
}
private const val MANY = 60

@Composable
private fun FocusWords(focus: List<PracticeReport.FocusWord>, onWord: ((Int, Int) -> Unit)?) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var all by rememberSaveable { mutableStateOf(false) }
    Heading("Words to work on")
    if (onWord != null) Text("Tap a word to hear it and see what to improve.", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
    WordChips(if (all) focus else focus.take(12), onWord)
    if (focus.size > 12) TextButton({ all = !all }) { Text(if (all) "Show Fewer" else "Show All ${focus.size} Words") }
}

@Composable
private fun WordChips(words: List<PracticeReport.FocusWord>, onWord: ((Int, Int) -> Unit)?) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        for (word in words) {
            val color = word.level.color()
            Column(
                Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.09f))
                    .then(if (onWord != null) Modifier.clickable(onClickLabel = "Hear the word", role = Role.Button) { onWord(word.row, word.index) } else Modifier)
                    .semantics(mergeDescendants = true) { contentDescription = "${word.word}, ayah ${word.ayah}, ${word.level.title}" }.padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ArabicLabel(word.word, Modifier.clearAndSetSemantics {}, 21.sp, color)
                Row(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
                    Text("${word.ayah}", style = MaterialTheme.typography.labelSmall, color = Daura.colors.muted)
                    if (onWord != null) Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(12.dp), tint = Daura.colors.muted)
                }
            }
        }
    }
}

@Composable
private fun TajweedItems(items: List<PracticeReport.TajweedItem>, onWord: ((Int, Int) -> Unit)?) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    var all by rememberSaveable { mutableStateOf(false) }
    Heading("Tajweed to practise")
    Text(
        if (items.isEmpty()) "No tips on the rules that were checked. Masha'Allah!"
        else (if (onWord != null) "Tap a word to hear it and compare it with your voice. " else "") + "Tips do not lower the score and can be wrong, so ask your teacher when unsure.",
        style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted,
    )
    for (item in if (all) items else items.take(4)) Column(Modifier.fillMaxWidth().background(Daura.colors.tip.copy(alpha = 0.08f), RoundedCornerShape(14.dp)).padding(12.dp), Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { RuleName(item.rule) }
            Text(item.progress, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = if (item.words.isEmpty()) Daura.colors.green else Daura.colors.goldDeep)
        }
        Note(item.rule.text.meaning)
        if (item.words.isNotEmpty()) {
            Tip(item.rule.text.tip)
            WordChips(item.words.take(8), onWord)
        }
    }
    if (items.size > 4) TextButton({ all = !all }) { Text(if (all) "Show Fewer" else "Show All ${items.size} Rules") }
}

/** Makes files of a report and hands them to the phone's share sheet. Leaving the screen stops it. */
@Composable
internal fun ShareButtons(make: List<ShareAction>) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var working by remember { mutableStateOf<ShareAction?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var failed by remember { mutableStateOf(false) }
    KeepScreenOn(working?.isLong == true)
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) {
        for (action in make) FilledTonalButton({
            working = action
            progress = 0f
            scope.launch {
                try {
                    val file = action.make { progress = it }
                    SharedFiles.share(context, file, action.type(file))
                } catch (reason: CancellationException) { throw reason } catch (error: Exception) {
                    android.util.Log.w("Daura", "Nothing to share was made", error)
                    failed = true
                } finally { working = null }
            }
        }, Modifier.heightIn(min = 48.dp), enabled = working == null) {
            if (working?.title == action.title) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(action.icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (working?.title == action.title && action.isLong) "Making the video… ${(progress * 100).toInt()}%" else action.title)
        }
    }
    if (failed) AlertDialog({ failed = false }, { TextButton({ failed = false }) { Text("OK") } }, title = { Text("Could not prepare it") }, text = { Text("Check that the phone has room, then try again.") })
}

internal class ShareAction(val title: String, val icon: ImageVector, val isLong: Boolean = false, val make: suspend (progress: (Float) -> Unit) -> File) {
    fun type(file: File) = when (file.extension) { "png" -> "image/png"; "pdf" -> "application/pdf"; "m4a" -> "audio/mp4"; else -> "video/mp4" }
}
