package com.mujassir.daura.feature.arabic

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.LocalArabicFont
import com.mujassir.daura.core.design.ProgressRing
import com.mujassir.daura.core.media.ShareAction
import com.mujassir.daura.core.media.ShareButtons
import com.mujassir.daura.reciteengine.SaidWord

/** The end of a practice: how it went, the words to work on, sharing, and every line to hear again. */
@Composable
internal fun ReportPage(practice: Practice, report: DialogueReport, voices: WordVoices, files: @Composable () -> ReportFiles, onClose: () -> Unit) {
    val state by voices.state.collectAsStateWithLifecycle()
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    val focus = report.focus.take(16)
    // The last line's colours may still be on their way.
    LaunchedEffect(voices, report.mine.map { it.voice to (it.checked > 0) }) { voices.prepare(report) }
    DisposableEffect(voices) { onDispose { voices.stop() } }
    fun again(swap: Boolean = false) {
        voices.clear()
        chosen = null
        if (swap) practice.swap()
        practice.again()
    }
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).safeDrawingPadding(), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 680.dp).padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            Summary(report, focus) { chosen = it }
            if (report.said > 0) {
                val made = files()
                ShareButtons(listOf(
                    ShareAction("Share PDF", Icons.Rounded.Description) { voices.stop(); made.pdf() },
                    ShareAction("Share Audio", Icons.Rounded.GraphicEq) { voices.stop(); made.audio() },
                    ShareAction("Share Video", Icons.Rounded.Videocam, isLong = true) { progress -> voices.stop(); made.video(progress) },
                ))
            }
            Column(Modifier.widthIn(max = 340.dp).padding(vertical = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                WideButton("Practise Again", Icons.Rounded.Replay) { again() }
                if (practice.way.isShared) WideButton("Swap Places", Icons.Rounded.SwapHoriz, first = false) { again(swap = true) }
                TextButton(onClose) { Text("Done") }
            }
            if (report.said > 0) SpokenLines(report, state, voices)
        }
    }
    chosen?.let { index ->
        if (index in focus.indices) WordSheet(focus, index, state, { chosen = it }, { word, clear, own -> voices.play(word, report.lines[word.line].line, clear, own) }) { voices.stop(); chosen = null }
    }
}

@Composable
private fun Summary(report: DialogueReport, focus: List<DialogueReport.Word>, onWord: (Int) -> Unit) = DauraCard(padding = 18.dp) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
            Score(report)
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Text(report.headline, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
                Text(report.position, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Daura.colors.green)
                report.details.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted) }
            }
        }
        if (report.checked > 0) Tallies(report)
        if (focus.isNotEmpty()) FocusWords(focus, onWord)
    }
}

@Composable
private fun Score(report: DialogueReport) {
    val ratio = report.ratio
    val colors = Daura.colors
    if (ratio == null) return Icon(if (report.said > 0) Icons.Rounded.Verified else Icons.Rounded.MicOff, null, Modifier.size(72.dp), tint = if (report.said > 0) colors.gold else colors.muted)
    ProgressRing(ratio.toFloat(), if (ratio >= 0.9) colors.green else if (ratio >= 0.6) colors.goldDeep else colors.red, Modifier.size(88.dp), 9.dp) {
        // In a ring it has no room to grow.
        Text(report.score!!, fontSize = with(LocalDensity.current) { 20.dp.toSp() }, fontWeight = FontWeight.Bold, color = colors.ink, maxLines = 1)
    }
}

@Composable
private fun Tallies(report: DialogueReport) = Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth().height(10.dp), Arrangement.spacedBy(3.dp)) {
        for (mark in SaidWord.entries) report.count(mark).let { if (it > 0) Box(Modifier.weight(it.toFloat()).fillMaxHeight().background(Daura.colors.of(mark), CircleShape)) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        for (mark in SaidWord.entries) Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).background(Daura.colors.of(mark), CircleShape))
            Text("${report.count(mark)} ${mark.title.lowercase()}", style = MaterialTheme.typography.bodySmall, color = Daura.colors.ink)
        }
    }
}

@Composable
private fun FocusWords(focus: List<DialogueReport.Word>, onWord: (Int) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("Words to work on", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
    Text("Tap a word to hear it said correctly, then as you said it.", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
            focus.forEachIndexed { index, word ->
                val color = Daura.colors.of(word.mark)
                Box(
                    Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.09f)).border(1.dp, color.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                        .clickable(onClickLabel = "Hear the word", role = Role.Button) { onWord(index) }.semantics(mergeDescendants = true) { contentDescription = "${word.text}, ${word.mark.title}" }
                        .padding(horizontal = 10.dp),
                    Alignment.Center,
                ) { ArabicLabel(word.text, Modifier.clearAndSetSemantics {}, 22.sp, color) }
            }
        }
    }
}

/** Every line that was said, with its colours, to hear again. */
@Composable
private fun SpokenLines(report: DialogueReport, state: WordVoices.State, voices: WordVoices) = DauraCard {
    Text("Your lines", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    for (line in report.lines) if (line.voice != null) {
        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Daura.colors.line)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val isOn = state.line == line.id
            IconButton({ if (isOn) voices.stop() else voices.play(line) }) { Icon(if (isOn) Icons.Rounded.StopCircle else Icons.Rounded.PlayCircle, if (isOn) "Stop" else "Hear yourself", Modifier.size(34.dp), tint = Daura.colors.green) }
            SaidText(line.line, line.marks, 22.sp, Modifier.weight(1f))
        }
    }
    Text("Your voice is kept only until you close this practice, unless you share it.", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
}

/** A word as it should sound and as the learner said it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WordSheet(focus: List<DialogueReport.Word>, index: Int, state: WordVoices.State, onChoose: (Int) -> Unit, onPlay: (DialogueReport.Word, clear: Boolean, own: Boolean) -> Unit, onClose: () -> Unit) {
    val word = focus[index]
    val hasOwn = word.line to word.place in state.own
    LaunchedEffect(word) { onPlay(word, true, true) }
    ModalBottomSheet(onClose, containerColor = Daura.colors.canvas) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // Arabic goes on to the left.
                Step("Next word", Icons.AutoMirrored.Rounded.KeyboardArrowLeft, index + 1 < focus.size) { onChoose(index + 1) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    ArabicLabel(word.text, size = 42.sp, color = Daura.colors.of(word.mark))
                    Text(word.mark.title, style = MaterialTheme.typography.titleSmall, color = Daura.colors.of(word.mark))
                }
                Step("Previous word", Icons.AutoMirrored.Rounded.KeyboardArrowRight, index > 0) { onChoose(index - 1) }
            }
            Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                VoiceButton("Correct", Icons.Rounded.RecordVoiceOver, state.playing == WordVoices.Playing.Clear, Modifier.weight(1f), loading = state.playing == WordVoices.Playing.Loading) { onPlay(word, true, false) }
                VoiceButton("Your Voice", Icons.Rounded.Mic, state.playing == WordVoices.Playing.Own, Modifier.weight(1f), enabled = hasOwn) { onPlay(word, false, true) }
            }
            if (hasOwn) TextButton({ onPlay(word, true, true) }) { Icon(Icons.Rounded.Compare, null); Spacer(Modifier.width(8.dp)); Text("Compare Both") }
            else Text("This word was not heard by itself.", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, textAlign = TextAlign.Center)
            state.problem?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.red, textAlign = TextAlign.Center) }
        }
    }
}

@Composable
private fun Step(title: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) = IconButton(onClick, enabled = enabled) { Icon(icon, title, tint = if (enabled) Daura.colors.green else Daura.colors.line) }

@Composable
private fun VoiceButton(title: String, icon: ImageVector, on: Boolean, modifier: Modifier, loading: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = FilledTonalButton(
    onClick, modifier.fillMaxHeight().heightIn(min = 52.dp), enabled, contentPadding = PaddingValues(10.dp),
    colors = if (on) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer),
) {
    if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(if (on) Icons.Rounded.GraphicEq else icon, null, Modifier.size(20.dp))
    Spacer(Modifier.width(8.dp))
    Text(title, textAlign = TextAlign.Center)
}
