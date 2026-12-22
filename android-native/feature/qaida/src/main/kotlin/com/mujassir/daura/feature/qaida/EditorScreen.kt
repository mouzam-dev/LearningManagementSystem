package com.mujassir.daura.feature.qaida

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.json.uuidOrNull
import com.mujassir.daura.core.data.lessons.QaidaLessonPlan
import com.mujassir.daura.core.data.lessons.QaidaLessonSetup
import com.mujassir.daura.core.data.lessons.day
import com.mujassir.daura.core.data.lessons.noon
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.media.rememberCameraAccess
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import kotlin.math.min
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Makes one lesson or quiz, or changes one. A change is for the practice to come: results stay as they are (agreed rule A8). */
@HiltViewModel
internal class EditorModel @Inject constructor(private val saved: SavedStateHandle, private val desk: QaidaDesk) : ViewModel() {
    class State(val now: QaidaDesk.Now, val lesson: QaidaLessonPlan, val isNew: Boolean) {
        val items = now.book.items(lesson)
        /** Its results are this person's. */
        val practised = !isNew && (lesson.attempts.isNotEmpty() || lesson.started != null)
        val child: Child? = now.who.all.firstOrNull { it.id == lesson.childID }
    }

    private val route = saved.toRoute<EditLesson>()
    private val lesson = MutableStateFlow<QaidaLessonPlan?>(null)
    val state: StateFlow<State?> = combine(lesson.filterNotNull(), desk.now) { lesson, now -> State(now, lesson, route.id == null) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    /** The lesson to change is not here any more. */
    val gone = MutableStateFlow(false)
    private var known = desk.people.now.all.map { it.id }.toSet()

    init {
        viewModelScope.launch {
            val now = desk.now.first()
            val old = uuidOrNull(route.id)?.let(now.lessons::lesson)
            if (route.id != null && old == null) { gone.value = true; return@launch }
            // What Android kept is the form; the attempts are in the store.
            val kept = saved.get<String>("lesson")?.let { runCatching { DauraJson.decodeFromString(QaidaLessonPlan.serializer(), it) }.getOrNull() }
            lesson.value = kept?.copy(attempts = old?.attempts.orEmpty(), started = old?.started, turns = old?.turns ?: 0) ?: old ?: fresh(now, now.who.child)
            launch { lesson.filterNotNull().collect { saved["lesson"] = DauraJson.encodeToString(QaidaLessonPlan.serializer(), it.copy(attempts = emptyList())) } }
            // A child added from here is chosen on the way back.
            desk.people.who.collect { who ->
                val added = who.all.firstOrNull { it.id !in known && Stage.Qaida in it.places }
                known = who.all.map { it.id }.toSet()
                if (added != null) choose(added)
            }
        }
    }

    private fun fresh(now: QaidaDesk.Now, child: Child?): QaidaLessonPlan {
        val track = now.lessons.track(child?.id)
        return if (route.quiz) now.book.newQuiz(now.lessons.lessons, track, child) else now.book.nextLesson(now.lessons.lessons, track, child, now.defaults)
    }

    fun change(change: (QaidaLessonPlan) -> QaidaLessonPlan) { lesson.value = lesson.value?.let(change) }

    /** A new lesson moves to where that person is. */
    fun choose(child: Child?) {
        val state = state.value ?: return
        if (state.practised) return
        val next = fresh(state.now, child)
        change { old ->
            val moved = old.copy(child = child?.name.orEmpty(), childID = child?.id)
            if (state.isNew) moved.copy(from = next.from, to = next.to, quiz = old.quiz?.let { quiz -> quiz.copy(ask = min(quiz.ask, state.now.book.range(next.from, next.to).size)) }) else moved
        }
    }

    fun save(): UUID? {
        val state = state.value ?: return null
        if (state.items.isEmpty()) return null
        val made = state.lesson.copy(quiz = state.lesson.quiz?.let { it.copy(ask = min(it.ask, state.items.size)) })
        val ready = if (made.own == false) made.with(state.now.defaults) else made
        // Over what is there now: a result may have come in from another device while this was open.
        val latest = desk.store.now.lesson(ready.id)
        if (!state.isNew && latest == null) { gone.value = true; return null }
        desk.store.save(latest?.copy(child = ready.child, childID = ready.childID, from = ready.from, to = ready.to, due = ready.due, own = ready.own, quiz = ready.quiz)?.with(ready.setup) ?: ready)
        return ready.id
    }
}

@Composable
internal fun LessonEditorScreen(onBack: () -> Unit, onAddChild: () -> Unit, model: EditorModel = hiltViewModel(), onMade: (UUID) -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val gone by model.gone.collectAsStateWithLifecycle()
    val now = state
    val save = { model.save()?.let(onMade); Unit }
    // Asked for now, with a parent at hand, and not when the child starts. The quiz is made either way.
    val camera = rememberCameraAccess { save() }
    LaunchedEffect(gone, now?.now?.who?.canPlan) { if (gone || now?.now?.who?.canPlan == false) onBack() }
    val quiz = now?.lesson?.quiz
    val title = if (now == null) "" else (if (now.isNew) "New " else "Edit ") + if (quiz != null) "Quiz" else "Lesson"
    DauraScreen(title, onBack, actions = {
        if (now != null) TextButton({ if (quiz?.camera == true) camera.ask() else save() }, enabled = now.items.isNotEmpty()) { Text(if (now.isNew) "Make" else "Save", fontWeight = FontWeight.SemiBold) }
    }) { padding ->
        if (now == null) { LoadingState("Opening the Qaida…", Modifier.padding(padding)); return@DauraScreen }
        val lesson = now.lesson
        val book = now.now.book
        Page(padding, 14) {
            SettingsGroup(footer = if (now.practised) "The results belong to this person, so this cannot change any more." else null) { WhoLine(now, model, onAddChild) }
            SettingsGroup("Letters and words", when {
                quiz != null -> "The quiz asks from these: ${QaidaBook.describe(now.items)}."
                else -> "${QaidaBook.describe(now.items)} · about ${QaidaBook.minutes(now.items, lesson.repeats)} min"
            } + if (now.practised) " A change is for the next time it is practised. Results already here stay as they are." else "") {
                MarkLine("From", book, lesson.from) { mark -> model.change { it.copy(from = mark) } }
                Divide()
                MarkLine("To", book, lesson.to, atEnd = true) { mark -> model.change { it.copy(to = mark) } }
            }
            SettingsGroup {
                SwitchLine(if (quiz != null) "Due date" else "For a certain day", lesson.due != null) { on -> model.change { it.copy(due = if (on) LocalDate.now().noon() else null) } }
                lesson.due?.let { due -> Divide(); DayLine("Day", due.day()) { day -> model.change { it.copy(due = day.noon()) } } }
            }
            if (quiz != null) SettingsGroup("Quiz", "Letters and words are picked at random from the range and asked once each, without the teacher reciting first.") {
                val count = maxOf(1, now.items.size)
                StepLine("Ask at least", min(quiz.ask, count), 1..count) { ask -> model.change { it.copy(quiz = quiz.copy(ask = ask)) } }
                Divide()
                ScoreLine("Passing marks", lesson.minimum) { score -> model.change { it.copy(minimum = score) } }
                Divide()
                ChoiceLine("Allowed retries", listOf(1, 2, 3), quiz.retries, "How many more times the quiz may be taken if it is not passed. The best one counts.", name = { "$it" }) { more -> model.change { it.copy(quiz = quiz.copy(retries = more)) } }
                Divide()
                SwitchLine("Require camera", quiz.camera, "Your child is filmed on the front camera while answering. The quiz does not start without it.") { on -> model.change { it.copy(quiz = quiz.copy(camera = on)) } }
            } else SetupPanel(if (lesson.own == false) null else lesson.setup, now.now.defaults) { own: QaidaLessonSetup? -> model.change { it.copy(own = own != null).with(own ?: now.now.defaults) } }
        }
    }
}

@Composable
private fun WhoLine(state: EditorModel.State, model: EditorModel, onAddChild: () -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    Line(onClick = { open = true }, enabled = !state.practised) {
        Icon(state.child?.icon ?: Icons.Rounded.Person, null, tint = Daura.colors.goldDeep)
        Words(state.child?.name ?: state.lesson.child.ifEmpty { "Myself" }, "Who the lesson is for", Modifier.weight(1f))
        if (!state.practised) Icon(Icons.Rounded.UnfoldMore, null, tint = Daura.colors.muted)
    }
    DropdownMenu(open, { open = false }) {
        MenuEntry("Myself", Icons.Rounded.Person) { open = false; model.choose(null) }
        for (child in state.now.who.childrenIn(Stage.Qaida)) MenuEntry(child.name, child.icon) { open = false; model.choose(child) }
        HorizontalDivider()
        MenuEntry("Add Child", Icons.Rounded.Add) { open = false; onAddChild() }
    }
}
