package com.mujassir.daura.feature.qaida

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.data.json.uuidOrNull
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.WholeWindow
import com.mujassir.daura.core.media.ReviewClip
import com.mujassir.daura.core.media.ReviewPlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Plays a finished lesson back: only the child's voice, one item after another. */
@HiltViewModel
internal class ReviewModel @Inject constructor(@ApplicationContext private val context: Context, saved: SavedStateHandle, private val desk: QaidaDesk, private val exporter: QaidaExporter) : ViewModel() {
    /** [froms]: where each piece begins in the sound, in seconds. */
    class Loaded(val report: LessonReport?, val pieces: List<Piece>, val froms: List<Double>) { val filmed = pieces.any { it.clip != null } }

    val player = ReviewPlayer(context, viewModelScope)
    private val _loaded = MutableStateFlow<Loaded?>(null)
    val loaded: StateFlow<Loaded?> = _loaded
    private var file: File? = null

    init {
        viewModelScope.launch {
            val route = saved.toRoute<Review>()
            val book = desk.content.book()
            desk.store.awaitLoaded()
            val lesson = uuidOrNull(route.lesson)?.let(desk.store.now::lesson)
            val attempt = lesson?.attempts?.firstOrNull { it.id == uuidOrNull(route.attempt) }
            val report = if (lesson != null && attempt != null) LessonReport(book, lesson, attempt) else null
            val pieces = report?.let { exporter.pieces(it, teacherFirst = false) }.orEmpty()
            // The gap of each piece as it is in the sound, to the sample.
            var at = 0
            val froms = pieces.map { piece -> (at.toDouble() / Wave.RATE).also { at += piece.sound.size + Wave.silence(piece.gap).size } }
            val wave = withContext(Dispatchers.IO) {
                Wave.bytes(QaidaExporter.joined(pieces))?.let { bytes -> File(File(context.cacheDir, "review").apply { mkdirs() }, "${route.attempt}.wav").apply { writeBytes(bytes) } }
            }
            file = wave
            if (wave != null) player.load(wave, pieces.mapIndexed { index, piece -> ReviewPlayer.Part(froms[index], piece.length, piece.clip, piece.clipStart) })
            _loaded.value = Loaded(report, if (wave == null) emptyList() else pieces, froms)
        }
    }

    override fun onCleared() { player.release(); file?.delete() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReviewScreen(onBack: () -> Unit, model: ReviewModel = hiltViewModel()) {
    val loaded by model.loaded.collectAsStateWithLifecycle()
    val state by model.player.state.collectAsStateWithLifecycle()
    val now = loaded
    val report = now?.report
    KeepScreenOn(true)
    OnLeaving(model.player::pause)
    WholeWindow()
    DauraScreen(report?.lesson?.child?.trim()?.ifEmpty { null } ?: "My Lesson", onBack, bottomBar = { if (now != null && now.pieces.isNotEmpty() && !state.failed) Controls(model.player, state) }, widest = Dp.Infinity) { padding ->
        if (now == null) { LoadingState("Preparing…", Modifier.padding(padding)); return@DauraScreen }
        if (report == null || now.pieces.isEmpty() || state.failed) { MessageState("No recording", "Nothing was kept of this attempt to play back.", Modifier.padding(padding), Icons.Rounded.MicOff); return@DauraScreen }
        val current = now.froms.indexOfLast { it <= state.time + 0.001 }.coerceAtLeast(0)
        val piece = now.pieces[current]
        fun done(index: Int) = index < current || index == current && state.time >= now.froms[index] + now.pieces[index].length - 0.001
        val heard = done(current)
        Page(padding, 18) {
            Note("${report.book.topic(report.lesson)} · ${report.book.rangeText(report.lesson)}", Modifier.fillMaxWidth(), TextAlign.Center)
            Text("${current + 1} of ${now.pieces.size}", Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleSmall, color = Daura.colors.muted, textAlign = TextAlign.Center)
            FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                ItemTile(piece.mark, result = if (heard) piece.result else null, size = if (piece.mark.isLetter) (if (now.filmed) 160 else 230).dp else (if (now.filmed) 100 else 180).dp)
                if (now.filmed) {
                    val shape = RoundedCornerShape(22.dp)
                    Box(Modifier.size(150.dp).clip(shape).background(Daura.colors.card).border(3.dp, Color.White, shape), Alignment.Center) {
                        if (piece.clip != null) ReviewClip(model.player, Modifier.size(150.dp).semantics { contentDescription = "Camera recording of this item" })
                        else Icon(Icons.Rounded.VideocamOff, "No camera clip for this item", tint = Daura.colors.muted)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                val color = if (heard) piece.result.color else Daura.colors.goldDeep
                Icon(if (heard) piece.result.icon else Icons.Rounded.Mic, null, tint = color)
                Text(if (heard) piece.result.label else "Reciting…", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = color)
            }
            DauraCard {
                RightToLeft {
                    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
                        now.pieces.forEachIndexed { index, one ->
                            ItemTile(one.mark, if (index == current) Modifier.border(2.5.dp, Daura.colors.gold, RoundedCornerShape(9.6.dp)) else Modifier, if (done(index)) one.result else null, 48.dp, { model.player.seek(now.froms[index]) }, "Play from here")
                        }
                    }
                }
            }
            if (now.pieces.size < report.attempt.items.size) Note("${now.pieces.size} of ${report.attempt.items.size} items have a recording.", Modifier.fillMaxWidth(), TextAlign.Center)
        }
    }
}

private fun clock(seconds: Double) = seconds.toInt().let { String.format(Locale.getDefault(), "%d:%02d", it / 60, it % 60) }

@Composable
private fun Controls(player: ReviewPlayer, state: ReviewPlayer.State) = Surface(color = Daura.colors.card, shadowElevation = 6.dp) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Slider(state.time.toFloat(), { player.seek(it.toDouble()) }, Modifier.widthIn(max = 560.dp).semantics { contentDescription = "Place in the recording"; stateDescription = "${clock(state.time)} of ${clock(state.duration)}" }, valueRange = 0f..maxOf(0.1f, state.duration.toFloat()))
        Row(Modifier.widthIn(max = 560.dp).fillMaxWidth(), Arrangement.SpaceBetween) { Note(clock(state.time)); Note(clock(state.duration)) }
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ player.seek(state.time - 5) }, Modifier.size(56.dp)) { Icon(Icons.Rounded.Replay5, "Back 5 seconds", tint = Daura.colors.green) }
            FilledIconButton(player::toggle, Modifier.size(64.dp)) { Icon(if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.playing) "Pause" else "Play", Modifier.size(32.dp)) }
            IconButton({ player.seek(state.time + 5) }, Modifier.size(56.dp)) { Icon(Icons.Rounded.Forward5, "Forward 5 seconds", tint = Daura.colors.green) }
        }
    }
}
