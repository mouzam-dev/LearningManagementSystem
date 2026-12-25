package com.mujassir.daura.feature.practice

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.WholeWindow
import com.mujassir.daura.core.media.ReviewClip
import com.mujassir.daura.core.media.ReviewPlayer
import com.mujassir.daura.recitemodel.RecitationChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Plays an attempt back: the student's voice, ayah after ayah, with the words taking their colours as they are said. */
@HiltViewModel
class ReviewModel @Inject constructor(@ApplicationContext context: Context, saved: SavedStateHandle, private val lessons: PracticeLessons, checker: RecitationChecker, settings: AppSettings) : ViewModel() {
    class Loaded(val name: String, val report: PracticeReport?, val parts: List<ReviewPart>, val hasFilm: Boolean)

    val player = ReviewPlayer(context, viewModelScope)
    private val _loaded = MutableStateFlow<Loaded?>(null)
    val loaded: StateFlow<Loaded?> = _loaded
    private var file: File? = null

    init {
        viewModelScope.launch {
            lessons.store.awaitLoaded()
            val lesson = uuid(saved["lesson"])?.let(lessons.store.now::lesson)
            val attempt = lesson?.attempts?.firstOrNull { it.id == uuid(saved["attempt"]) }
            if (lesson == null || attempt == null) { _loaded.value = Loaded("", null, emptyList(), false); return@launch }
            val words = checker.surah(lesson.surah).ayat
            val report = PracticeReport.of(lesson, attempt, { words.getOrNull(it - 1) }, spell = spelling(lessons.quran.text(), lesson.surah, ArabicFont.of(settings[Settings.arabicFont])))
            val sound = AttemptSound.load(lessons.store.recordings, lesson, attempt)
            val wave = withContext(Dispatchers.IO) {
                Wave.bytes(joined(report.rows, sound, sound.gap))?.let { bytes -> File(File(context.cacheDir, "practice").apply { mkdirs() }, "review-${UUID.randomUUID()}.wav").apply { writeBytes(bytes) } }
            }
            file = wave
            val parts = if (wave == null) emptyList() else reviewParts(report.rows, sound, sound.gap, withContext(Dispatchers.IO) { filmSeconds(sound.film) })
            if (wave != null && parts.isNotEmpty()) player.load(wave, parts.map { ReviewPlayer.Part(it.from, it.length, sound.film, it.filmStart ?: 0.0) })
            _loaded.value = Loaded(lesson.child, report, parts, sound.film != null)
        }
    }

    override fun onCleared() { player.release(); file?.delete() }
}

@Composable
internal fun ReviewScreen(nav: NavController, model: ReviewModel = hiltViewModel()) {
    val loaded by model.loaded.collectAsStateWithLifecycle()
    val state by model.player.state.collectAsStateWithLifecycle()
    val now = loaded
    val report = now?.report
    KeepScreenOn(true)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { model.player.pause() }
    val plays = now != null && report != null && now.parts.isNotEmpty() && !state.failed
    WholeWindow()
    DauraScreen(now?.name?.ifEmpty { null } ?: report?.surah ?: "Review", { nav.popBackStack() }, bottomBar = { if (plays) ReviewControls(model.player, state) }, widest = Dp.Infinity) { padding ->
        if (now == null) return@DauraScreen LoadingState("Preparing…", Modifier.padding(padding))
        if (!plays || report == null) return@DauraScreen MessageState("No recording", "Nothing was kept of this attempt to play back.", Modifier.padding(padding), Icons.Rounded.MicOff)
        val current = now.parts.lastOrNull { it.from <= state.time + 0.001 }?.row
        val list = rememberLazyListState()
        val still = rememberStill()
        LaunchedEffect(current) { if (current != null) { if (still) list.scrollToItem(current + 1, -120) else list.animateScrollToItem(current + 1, -120) } }
        Box(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(16.dp, 16.dp, 16.dp, if (now.hasFilm) 160.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                item { Note("${report.surah} · ${report.ayat}") }
                items(report.rows.size, { report.rows[it].id }) { index ->
                    val part = now.parts.firstOrNull { it.row == index }
                    ReviewAyah(report.rows[index], part?.said(state.time) ?: report.rows[index].words.size, current == index, part?.let { { model.player.seek(it.from) } })
                }
            }
            if (now.hasFilm && current != null) {
                val shape = RoundedCornerShape(20.dp)
                ReviewClip(model.player, Modifier.align(Alignment.BottomStart).padding(14.dp).size(124.dp).clip(shape).border(3.dp, Color.White, shape).semantics { contentDescription = "Camera recording of the answer" })
            }
        }
    }
}

@Composable
private fun ReviewAyah(row: PracticeReport.Row, said: Int, now: Boolean, onSeek: (() -> Unit)?) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.widthIn(max = 760.dp).fillMaxWidth().clip(shape).background(Daura.colors.card).border(2.dp, if (now) Daura.colors.green else Color.Transparent, shape)
            .then(if (onSeek != null) Modifier.clickable(onClickLabel = "Play from here", role = Role.Button, onClick = onSeek) else Modifier).padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text("Ayah ${row.ayah}", style = MaterialTheme.typography.labelLarge, color = if (now) Daura.colors.green else Daura.colors.muted)
            if (onSeek == null) Icon(Icons.Rounded.MicOff, "No recording", Modifier.size(18.dp), tint = Daura.colors.muted)
        }
        AyahWords(row.words, row.ayah, remember(row, said) { row.levels.filterKeys { it < said } }, size = 28.sp)
    }
}

private fun clock(seconds: Double) = seconds.toInt().let { String.format(Locale.getDefault(), "%d:%02d", it / 60, it % 60) }

@Composable
private fun ReviewControls(player: ReviewPlayer, state: ReviewPlayer.State) = PracticeBar {
    Slider(
        state.time.toFloat(), { player.seek(it.toDouble()) }, Modifier.semantics { contentDescription = "Place in the recording"; stateDescription = "${clock(state.time)} of ${clock(state.duration)}" },
        valueRange = 0f..maxOf(0.1f, state.duration.toFloat()),
    )
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Note(clock(state.time)); Note(clock(state.duration)) }
    Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ player.seek(state.time - 5) }, Modifier.size(56.dp)) { Icon(Icons.Rounded.Replay5, "Back 5 seconds", tint = Daura.colors.green) }
        FilledIconButton(player::toggle, Modifier.size(64.dp)) { Icon(if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.playing) "Pause" else "Play", Modifier.size(32.dp)) }
        IconButton({ player.seek(state.time + 5) }, Modifier.size(56.dp)) { Icon(Icons.Rounded.Forward5, "Forward 5 seconds", tint = Daura.colors.green) }
    }
}
