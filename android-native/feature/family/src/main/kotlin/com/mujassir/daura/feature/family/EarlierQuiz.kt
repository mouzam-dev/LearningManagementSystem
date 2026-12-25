package com.mujassir.daura.feature.family

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.data.lessons.noon
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.EarlierContent
import com.mujassir.daura.core.design.LearningPlace
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.QuizChoice
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.design.WholeWindow
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class EarlierQuizViewModel @Inject constructor(private val people: People, private val places: Set<@JvmSuppressWildcards LearningPlace>) : ViewModel() {
    var child by mutableStateOf<Child?>(null)
        private set
    /** null while it is looked up. */
    var earlier by mutableStateOf<List<Pair<Stage, EarlierContent>>?>(null)
        private set
    var made by mutableStateOf(false)
        private set
    private var making = false

    fun load(id: UUID, stages: String) {
        if (earlier != null) return
        viewModelScope.launch {
            people.awaitLoaded()
            val who = people.now.all.firstOrNull { it.id == id }
            child = who
            earlier = if (who == null) emptyList() else stages.split(',').mapNotNull(Stage::of).mapNotNull { stage ->
                withContext(Dispatchers.Default) { places.firstOrNull { it.stage == stage }?.before(who) }?.let { stage to it }
            }
        }
    }

    fun make(choices: Map<Stage, QuizChoice>) {
        val child = child ?: return
        if (making) return
        making = true
        viewModelScope.launch {
            for ((stage, choice) in choices) withContext(Dispatchers.Default) { places.firstOrNull { it.stage == stage }?.makeQuiz(child, choice) }
            made = true
        }
    }
}

/** A child placed past the beginning is offered a quiz on what comes before. The place is saved already. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EarlierQuizScreen(id: UUID, stages: String, model: EarlierQuizViewModel = hiltViewModel(), onDone: () -> Unit) {
    LaunchedEffect(id) { model.load(id, stages) }
    val earlier = model.earlier
    LaunchedEffect(earlier, model.made) { if (model.made || earlier?.isEmpty() == true) onDone() }

    var left by rememberSaveable { mutableStateOf(emptyList<Stage>()) }
    var asks by rememberSaveable { mutableStateOf(emptyMap<Stage, Int>()) }
    var minimum by rememberSaveable { mutableIntStateOf(70) }
    var retries by rememberSaveable { mutableIntStateOf(2) }
    var camera by rememberSaveable { mutableStateOf(true) }
    var due by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val chosen = earlier.orEmpty().filter { it.first !in left }

    fun make() = model.make(chosen.associate { (stage, content) -> stage to QuizChoice(asks[stage] ?: content.ask, minimum / 100.0, retries, camera, due?.noon()) })
    // Asked for now, with a parent at hand, and not when the child starts. The quiz is made either way.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { make() }
    WholeWindow()
    BackHandler(onBack = onDone)

    DauraScreen("Quiz", actions = {
        TextButton(onDone) { Text("Not Now") }
        TextButton({ if (camera) permission.launch(Manifest.permission.CAMERA) else make() }, enabled = chosen.isNotEmpty() && !model.made) {
            Text(if (chosen.size > 1) "Make ${chosen.size} Quizzes" else "Make Quiz", fontWeight = FontWeight.SemiBold)
        }
    }) { padding ->
        val child = model.child
        if (earlier == null || child == null) { LoadingState("Looking at what comes before…"); return@DauraScreen }
        Form(padding) {
            DauraCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Checklist, null, tint = Daura.colors.goldDeep)
                    Text("Check what ${child.firstName} already knows", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
                    Note("${child.firstName} does not start at the beginning. A quiz picks at random from everything before, back to the start.")
                }
            }
            for ((stage, content) in earlier) SettingsGroup(stage.title) {
                val on = stage !in left
                SwitchLine(content.name, on, { left = if (it) left - stage else left + stage }, content.amount)
                if (on) StepLine("Ask at least", asks[stage] ?: content.ask, 1..minOf(50, content.count).coerceAtLeast(1), { asks = asks + (stage to it) })
            }
            if (chosen.isNotEmpty()) SettingsGroup(if (chosen.size == 1) "Quiz" else "Every quiz") {
                StepLine("Passing marks", minimum, 40..100, { minimum = it }, step = 5, text = percent(minimum / 100.0))
                StepLine("Allowed retries", retries, 1..3, { retries = it })
                SwitchLine("Require camera", camera, { camera = it })
                SwitchLine("Due date", due != null, { due = if (it) LocalDate.now() else null })
                due?.let { day -> Line(onClick = { picking = true }) {
                    Words("Day", modifier = Modifier.weight(1f))
                    Text(day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), color = Daura.colors.goldDeep, fontWeight = FontWeight.SemiBold)
                } }
            }
        }
    }

    if (picking) {
        // The picker counts its days in UTC.
        val today = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val state = rememberDatePickerState((due ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= today
            override fun isSelectableYear(year: Int) = year >= LocalDate.now().year
        })
        DatePickerDialog({ picking = false }, confirmButton = {
            TextButton({ state.selectedDateMillis?.let { due = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }; picking = false }) { Text("OK") }
        }, dismissButton = { TextButton({ picking = false }) { Text("Cancel") } }) { DatePicker(state) }
    }
}
