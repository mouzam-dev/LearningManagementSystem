package com.mujassir.daura.feature.qaida

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.audio.WordAudio
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.data.lessons.QaidaItemOutcome
import com.mujassir.daura.core.data.lessons.QaidaItemResult
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.LocalArabicFont
import com.mujassir.daura.core.design.ProgressRing
import com.mujassir.daura.core.media.Reports
import com.mujassir.daura.core.media.SharedFiles
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Plays the kept tries of one attempt, and makes its files. A file goes on being made while the phone is turned. */
@HiltViewModel
internal class ResultModel @Inject constructor(private val desk: QaidaDesk, private val exporter: QaidaExporter, private val words: WordAudio) : ViewModel() {
    enum class Share(val type: String) { Picture("image/png"), Pdf("application/pdf"), Voice("audio/mp4"), Both("audio/mp4"), Video("video/mp4"), VideoBoth("video/mp4") }
    data class State(
        /** The items whose recording is on this phone. null until that is looked up. */
        val heard: Set<String>? = null,
        val filmed: Boolean = false, val playing: String? = null,
        val preparing: Share? = null, val made: Float = 0f, val failed: Boolean = false, val ready: Pair<File, Share>? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var playing: Job? = null

    /** A recording can be here or not, whatever the result says: one from another device stays there. */
    suspend fun look(report: LessonReport) = withContext(Dispatchers.IO) {
        val files = desk.store.recordings
        val heard = report.items.filter { files.voice(it.second, report.attempt.id) != null }.map { it.first.id }.toSet()
        val filmed = report.items.any { it.first.id in heard && files.clip(it.second, report.attempt.id) != null }
        _state.update { it.copy(heard = heard, filmed = filmed) }
    }

    fun play(report: LessonReport, item: QaidaItemOutcome) {
        val again = _state.value.playing == item.mark
        quiet()
        if (again) return
        val file = desk.store.recordings.voice(item, report.attempt.id) ?: return
        _state.update { it.copy(playing = item.mark) }
        playing = viewModelScope.launch {
            words.play(file)
            _state.update { if (it.playing == item.mark) it.copy(playing = null) else it }
        }
    }

    fun quiet() {
        playing?.cancel()
        playing = null
        _state.update { it.copy(playing = null) }
    }

    fun share(what: Share, report: LessonReport, child: Boolean, font: ArabicFont) {
        if (_state.value.preparing != null) return
        quiet()
        _state.update { it.copy(preparing = what, made = 0f, failed = false) }
        viewModelScope.launch {
            try {
                val file = when (what) {
                    Share.Picture -> exporter.report(report, Reports.Format.Picture, font)
                    Share.Pdf -> exporter.report(report, Reports.Format.Pdf, font)
                    Share.Voice, Share.Both -> exporter.sound(report, what == Share.Both)
                    Share.Video, Share.VideoBoth -> exporter.video(report, what == Share.VideoBoth, child, font) { part -> _state.update { it.copy(made = part) } }
                }
                _state.update { it.copy(ready = file to what) }
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (error: Exception) {
                android.util.Log.w("Daura", "Nothing to share was made", error)
                _state.update { it.copy(failed = true) }
            } finally {
                _state.update { it.copy(preparing = null) }
            }
        }
    }

    fun shared() = _state.update { it.copy(ready = null) }
    fun understood() = _state.update { it.copy(failed = false) }
}

/** Each attempt shown has a model of its own. */
internal fun resultKey(report: LessonReport) = "result ${report.made.id}"

/** How an attempt went: the score against the minimum, every item in its colour, and sharing. [onReview]: null leaves its button out. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ResultCard(report: LessonReport, model: ResultModel, modifier: Modifier = Modifier, onReview: (() -> Unit)? = null) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(report) { model.look(report) }
    LaunchedEffect(state.ready) { state.ready?.let { (file, what) -> model.shared(); SharedFiles.share(context, file, what.type) } }
    OnLeaving(model::quiet)
    if (state.preparing != null) KeepScreenOn(true)
    val heard = state.heard.orEmpty()

    DauraCard(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Score(report)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Every item", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
                RightToLeft {
                    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
                        for ((mark, item) in report.items) Box {
                            ItemTile(mark, result = item.result, size = 48.dp, onClick = if (mark.id in heard) ({ model.play(report, item) }) else null, clickLabel = if (report.mine) "Hear your best try" else "Hear your child’s best try")
                            if (state.playing == mark.id) Icon(Icons.AutoMirrored.Rounded.VolumeUp, "Playing", Modifier.align(Alignment.BottomEnd).size(20.dp).background(Daura.colors.gold, CircleShape).padding(3.dp), tint = Color.White)
                        }
                    }
                }
                Note(when {
                    heard.isNotEmpty() -> if (report.mine) "Tap an item to hear your best try." else "Tap an item to hear your child’s best try."
                    state.heard != null && report.attempt.hasRecordings -> "The recordings of this attempt are not on this phone."
                    else -> "No recordings are kept for this attempt."
                })
            }
            if (onReview != null && heard.isNotEmpty()) ReviewButton(onReview)
            Sharing(report, state) { what, child, font -> model.share(what, report, child, font) }
        }
    }
    if (state.failed) AlertDialog(model::understood, { TextButton(model::understood) { Text("OK") } }, title = { Text("Could not prepare it") },
        text = { Text("Please try again, and keep the app open. The teacher’s voice may need the internet the first time.") })
}

@Composable
internal fun ReviewButton(onClick: () -> Unit) = Button(onClick, Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
    Icon(Icons.Rounded.SmartDisplay, null)
    Text("Review the Recitation", Modifier.padding(start = 8.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Score(report: LessonReport) = Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
    val attempt = report.attempt
    ProgressRing(attempt.score.toFloat(), scoreColor(attempt.score), Modifier.size(88.dp), 9.dp) {
        Text(percent(attempt.score), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
    }
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(if (report.passed) "Passed" else "Not yet", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
            if (report.passed) Stars(attempt.score)
        }
        Text("Minimum ${percent(report.lesson.minimum)} · ${duration(attempt.seconds)}", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
        report.missedScore?.let { Note("Missed ones this time: ${percent(it)}") }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (result in QaidaItemResult.entries) {
                val count = attempt.count(result)
                if (count > 0) Row(Modifier.clearAndSetSemantics { contentDescription = "$count ${result.label}" }, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                    Icon(result.icon, null, Modifier.size(16.dp), tint = result.color)
                    Text("$count", style = MaterialTheme.typography.labelLarge, color = Daura.colors.ink)
                }
            }
        }
    }
}

@Composable
private fun Sharing(report: LessonReport, state: ResultModel.State, share: (ResultModel.Share, Boolean, ArabicFont) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val font = LocalArabicFont.current
    var showChild by rememberSaveable { mutableStateOf(true) }
    val recorded = report.items.map { it.first }.filter { it.id in state.heard.orEmpty() }
    val voice = if (report.mine) "Your voice" else "Child’s voice"
    val both = if (report.mine) "Teacher, then you" else "Teacher, then child"
    @Composable fun row(title: String, detail: String, icon: ImageVector, what: ResultModel.Share) = ShareRow(title, detail, icon, what, state) { share(what, showChild, font) }

    ShareGroup("Share the report", "Picture or PDF", Icons.Rounded.Description) {
        row("Picture", "Best for WhatsApp and other chats", Icons.Rounded.Image, ResultModel.Share.Picture)
        Divide()
        row("PDF", "Best for printing, or email to a teacher", Icons.Rounded.PictureAsPdf, ResultModel.Share.Pdf)
    }
    if (recorded.isEmpty()) return@Column
    ShareGroup("Share the recording", "$voice, or with the teacher", Icons.Rounded.GraphicEq,
        if (recorded.size < report.attempt.items.size) "One sound file with the ${recorded.size} of ${report.attempt.items.size} items that have a recording." else "One sound file with the whole lesson: ${QaidaBook.describe(recorded)}.") {
        row(voice, "Only the best try at each item", Icons.Rounded.RecordVoiceOver, ResultModel.Share.Voice)
        Divide()
        row(both, "Each item twice, to compare the two", Icons.Rounded.Groups, ResultModel.Share.Both)
    }
    ShareGroup("Share the video", "Each item on screen, with the voice", Icons.Rounded.Videocam, "Made on this phone, with the full report at the end. Keep the app open while it is made.") {
        if (state.filmed) {
            SwitchLine(if (report.mine) "Show me" else "Show my child", showChild, "From the camera, in a corner of the video") { showChild = it }
            Divide()
        }
        row(voice, "Shorter, best for family chats", Icons.Rounded.RecordVoiceOver, ResultModel.Share.Video)
        Divide()
        row(both, "Longer, best for a teacher", Icons.Rounded.Groups, ResultModel.Share.VideoBoth)
    }
}

/** Closed until its title is tapped, to keep the results in view. */
@Composable
private fun ShareGroup(title: String, detail: String, icon: ImageVector, note: String? = null, rows: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Daura.colors.green.copy(alpha = 0.07f))) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.semantics { stateDescription = if (open) "Open" else "Closed" }.heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = Daura.colors.green)
            Words(title, detail, Modifier.weight(1f))
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = Daura.colors.muted)
        }
        AnimatedVisibility(open) { Column { Divide(); rows() } }
    }
    if (open && note != null) Note(note)
}

@Composable
private fun ShareRow(title: String, detail: String, icon: ImageVector, what: ResultModel.Share, state: ResultModel.State, onClick: () -> Unit) {
    val making = state.preparing == what
    Row(
        Modifier.fillMaxWidth().clickable(state.preparing == null, "Share", Role.Button, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(Daura.colors.green.copy(alpha = 0.12f), CircleShape), Alignment.Center) { Icon(icon, null, tint = Daura.colors.green) }
        Words(title, if (!making) detail else if (state.made > 0) "Making the video… ${(state.made * 100).toInt()}%" else "Getting it ready…", Modifier.weight(1f))
        if (making) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.Share, null, tint = Daura.colors.goldDeep)
    }
}
