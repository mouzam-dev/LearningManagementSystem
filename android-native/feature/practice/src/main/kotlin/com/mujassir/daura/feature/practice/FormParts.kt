package com.mujassir.daura.feature.practice

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.data.lessons.QuranLessonSetup
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/** Keeps what is typed into a form when the phone is turned or the app is stopped. */
internal inline fun <reified T : Any> jsonSaver(): Saver<T, String> = Saver({ Json.encodeToString(it) }, { Json.decodeFromString(it) })

/** For the forms of a parent: whose they are, and what planning works on. */
@HiltViewModel
class FormModel @Inject constructor(val lessons: PracticeLessons, val photos: ReciterPhotos, saved: SavedStateHandle) : ViewModel() {
    val practice = QuranPractice.of(saved["practice"]) ?: QuranPractice.Nazra
    val childID = uuid(saved["child"])
    val lessonID = uuid(saved["lesson"])
    val child: Child? get() = childID?.let { id -> lessons.people.now.all.firstOrNull { it.id == id } }
    val store get() = lessons.store
    private val _ground = MutableStateFlow<Ground?>(null)
    val ground: StateFlow<Ground?> = _ground

    init { viewModelScope.launch { _ground.value = lessons.ground(practice, childID) } }
}

/** A form of a parent. It closes when a child's profile is opened. */
@Composable
internal fun ParentForm(title: String, nav: NavController, model: FormModel, action: String? = null, enabled: Boolean = true, onAction: () -> Unit = {}, content: @Composable ColumnScope.(FormModel, Ground) -> Unit) {
    val ground by model.ground.collectAsStateWithLifecycle()
    val who by model.lessons.people.who.collectAsStateWithLifecycle()
    LaunchedEffect(who.canPlan) { if (!who.canPlan) nav.popBackStack() }
    DauraScreen(title, { nav.popBackStack() }, actions = { if (action != null) TextButton(onAction, enabled = enabled && ground != null) { Text(action) } }) { padding ->
        val ready = ground
        if (ready == null) LoadingState("Loading the Qur’an…", Modifier.padding(padding)) else Form(padding) { content(model, ready) }
    }
}

@Composable
internal fun SurahLine(title: String, surah: Int, ground: Ground, quran: QuranContent, enabled: Boolean = true, onChoose: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    ChoiceLine(title, "$surah. ${ground.name(surah)}", enabled) { open = true }
    if (open) SurahSheet(quran, surah, onChoose) { open = false }
}

/** An ayah of a surah: one at a time with the buttons, far with the slider. */
@Composable
internal fun AyahLine(title: String, ayah: Int, count: Int, first: Int = 1, onChange: (Int) -> Unit) = Column {
    StepLine(title, ayah, first..maxOf(first, count), onChange, text = "$ayah of $count")
    if (count - first > 10) Slider(ayah.toFloat(), { onChange(it.roundToInt().coerceIn(first, count)) }, Modifier.padding(horizontal = 16.dp).semantics { contentDescription = title; stateDescription = "$ayah of $count" }, valueRange = first.toFloat()..count.toFloat())
}

/** How a lesson is practised. */
@Composable
internal fun SetupRows(practice: QuranPractice, setup: QuranLessonSetup, photos: ReciterPhotos, onChange: (QuranLessonSetup) -> Unit) {
    var reciters by rememberSaveable { mutableStateOf(false) }
    val mode = CheckMode.of(setup.tajweed)
    @Composable fun modeRow() = Titled("Mode") {
        Segments(CheckMode.entries.map { it to it.title }, mode) { onChange(setup.copy(tajweed = it == CheckMode.Tajweed)) }
        Note(mode.about)
    }
    if (practice == QuranPractice.Hifz) {
        Titled("Words") {
            Segments(SHOWN, setup.shown) { onChange(setup.copy(shown = it)) }
            Note(listOf("Each word appears when it is recited.", "Each ayah's first word is shown. The rest appears when it is recited.", "All the words are shown, to warm up.")[setup.shown.coerceIn(0, 2)])
        }
        modeRow()
    } else {
        val reciter = Reciter.find(setup.reciter)
        Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) { ReciterRow("Reciter · ${reciter.style}", reciter, photos, { reciters = true }) }
        Titled("Speed") { Segments(listOf(0.5, 0.75, 1.0).map { it to it.speedTitle }, setup.speed) { onChange(setup.copy(speed = it)) } }
        modeRow()
        Titled("Repeat") {
            Segments(listOf(1, 2, 3, 5).map { it to times(it) }, setup.repeats) { onChange(setup.copy(repeats = it)) }
            Note("How many times each ayah is listened to and recited. The best recitation counts.")
        }
    }
    PassLine("Score to pass", setup.minimum) { onChange(setup.copy(minimum = it)) }
    if (reciters) ReciterSheet(setup.reciter, photos, { onChange(setup.copy(reciter = it)) }) { reciters = false }
}

@Composable
internal fun PassLine(title: String, minimum: Double, onChange: (Double) -> Unit) = StepLine(title, (minimum * 100).roundToInt(), 40..100, { onChange(it / 100.0) }, 5, percent(minimum))

/** A day that can be left out. */
@Composable
internal fun DueRows(title: String, dayTitle: String, day: LocalDate?, onChange: (LocalDate?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SwitchLine(title, day != null, { onChange(if (it) LocalDate.now() else null) })
    if (day != null) {
        ChoiceLine(dayTitle, dayName(day).replaceFirstChar(Char::uppercase)) { open = true }
        if (open) DayDialog(day, onChange, { open = false }, minOf(day, LocalDate.now()))
    }
}
