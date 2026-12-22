package com.mujassir.daura.feature.family

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.json.uuidOrNull
import com.mujassir.daura.core.data.lessons.QaidaLessonStore
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Relation
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.family.Family
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LearningPlace
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SettingsGroup
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class ChildEditorViewModel @Inject constructor(
    val people: People, val family: Family, private val places: Set<@JvmSuppressWildcards LearningPlace>, private val qaida: QaidaLessonStore, private val quran: QuranLessonStore,
) : ViewModel() {
    fun place(stage: Stage) = places.firstOrNull { it.stage == stage }

    /** Where the child is, or the beginning. */
    suspend fun start(child: UUID): Map<Stage, String> {
        qaida.awaitLoaded(); quran.awaitLoaded()
        return places.associate { it.stage to (it.placed(child) ?: withContext(Dispatchers.Default) { it.beginning() }) }
    }

    /** The quiz to offer, as a route; Unit when there is none. */
    var saved by mutableStateOf<Any?>(null)
        private set
    private var saving = false

    /** Saves the child and the places set, then looks for what a quiz could check: everything before a place past the beginning. */
    fun save(child: Child, isNew: Boolean, at: Map<Stage, String>) {
        if (saving) return
        saving = true
        viewModelScope.launch {
            people.save(child)
            val moved = mutableListOf<Stage>()
            for (stage in child.places) {
                val place = place(stage) ?: continue
                val chosen = at[stage] ?: continue
                val before = place.placed(child.id)
                // A new child is placed even at the very beginning; for others only a change counts.
                if (chosen == before || !isNew && before == null && chosen == withContext(Dispatchers.Default) { place.beginning() }) continue
                place.place(child.id, chosen)
                moved += stage
            }
            val offered = moved.filter { stage -> withContext(Dispatchers.Default) { place(stage)?.before(child) } != null }
            saved = if (offered.isEmpty()) Unit else Routes.EarlierQuiz(child.id.key, offered.joinToString(",") { it.key })
        }
    }
}

/** Adds a child ([id] null), or changes one. */
@Composable
internal fun ChildEditorScreen(id: UUID?, onBack: () -> Unit, model: ChildEditorViewModel = hiltViewModel(), onQuiz: (Routes.EarlierQuiz) -> Unit) {
    val who by model.people.who.collectAsStateWithLifecycle()
    val state by model.family.state.collectAsStateWithLifecycle()
    val before = remember(id) { model.people.now.all.firstOrNull { it.id == id } }
    // Removed meanwhile, or a child's own view.
    LaunchedEffect(who.canPlan) { if (!who.canPlan || id != null && before == null) onBack() }
    LaunchedEffect(model.saved) { when (val next = model.saved) { null -> {}; is Routes.EarlierQuiz -> onQuiz(next); else -> onBack() } }

    val child = rememberSaveable { (id ?: UUID.randomUUID()).key }
    var name by rememberSaveable { mutableStateOf(before?.name.orEmpty()) }
    var age by rememberSaveable { mutableStateOf(before?.age?.toString().orEmpty()) }
    var relation by rememberSaveable { mutableStateOf(before?.relation) }
    var stages by rememberSaveable { mutableStateOf(before?.places ?: listOf(Stage.Qaida)) }
    /** The place chosen in each stage, by its key. */
    var at by rememberSaveable { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(Unit) { if (at.isEmpty()) at = model.start(uuidOrNull(child)!!).mapKeys { it.key.key } }

    val ageIsRight = age.isEmpty() || age.toIntOrNull() in 1..120
    val valid = name.isNotBlank() && stages.isNotEmpty() && ageIsRight
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (id == null && name.isEmpty()) focus.requestFocus() }

    DauraScreen(if (before == null) "Add Child" else "Edit Child", onBack, actions = {
        TextButton({
            val kept = (before?.let { old -> model.people.now.all.firstOrNull { it.id == old.id } } ?: Child(uuidOrNull(child)!!, ""))
            model.save(kept.copy(name = name.trim(), age = age.toIntOrNull(), relation = relation).withPlaces(stages.toSet()), before == null,
                at.mapNotNull { (key, place) -> Stage.of(key)?.let { it to place } }.toMap())
        }, enabled = valid && model.saved == null) { Text(if (before == null) "Add" else "Save", fontWeight = FontWeight.SemiBold) }
    }) { padding ->
        Form(padding) {
            DauraCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    RelationPicker(relation) { relation = it }
                    OutlinedTextField(name, { name = it.take(NAME_LIMIT) }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text("Full name") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Next))
                    OutlinedTextField(age, { text -> age = text.filter { it.isDigit() }.take(3) }, Modifier.fillMaxWidth(), label = { Text("Age (optional)") }, singleLine = true, isError = !ageIsRight,
                        supportingText = if (ageIsRight) null else ({ Text("From 1 to 120") }), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done))
                }
            }
            Note(if (state.managesChildren) "Each child has their own lessons and progress, shared with your family’s devices."
                else "Each child has their own lessons and progress. They stay on this phone.", Modifier.padding(horizontal = 16.dp))

            // One card for each place: its switch, and under it where the child is there today.
            for (stage in Stage.entries) {
                val on = stage in stages
                val footer = if (on) when (stage) {
                    Stage.Qaida -> "The first letter or word not learnt yet. Everything before it counts as known. Leave it for a beginner."
                    Stage.Nazra -> "The first ayah not read yet. Lessons go on from there."
                    Stage.Hifz -> "The first ayah not memorised yet. Lessons go on from there, towards Al-Fatihah."
                } else if (stage != Stage.Hifz) null
                else if (stages.isEmpty()) "Choose at least one." else "Turn on every one your child is learning. Turning one off keeps what was done there."
                SettingsGroup(if (stage == Stage.Qaida) "Learning now" else null, footer, Modifier.animateContentSize()) {
                    SwitchLine(stage.title, on, { chosen -> stages = Stage.entries.filter { if (it == stage) chosen else it in stages } }, when (stage) {
                        Stage.Qaida -> "Learning to read, letter by letter"
                        Stage.Nazra -> "Reading the Qur’an with a reciter"
                        Stage.Hifz -> "Memorising the Qur’an"
                    })
                    val chosen = at[stage.key]
                    if (on && chosen != null) model.place(stage)?.Picker(chosen) { at = at + (stage.key to it) }
                }
            }
        }
    }
}

/** Son or Daughter, side by side. Tapping the chosen one again clears it. */
@Composable
private fun RelationPicker(chosen: Relation?, onChoose: (Relation?) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    for (option in Relation.entries) {
        val on = option == chosen
        val color = if (on) option.tint else Daura.colors.muted
        Surface(Modifier.weight(1f).selectable(on, role = Role.Checkbox) { onChoose(if (on) null else option) }, MaterialTheme.shapes.medium,
            if (on) option.tint.copy(alpha = 0.14f) else Daura.colors.stripe, border = if (on) BorderStroke(1.5.dp, option.tint) else null) {
            Row(Modifier.heightIn(min = 48.dp).padding(8.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                Icon(option.icon, null, tint = color)
                Text(option.title, style = MaterialTheme.typography.titleSmall, color = if (on) Daura.colors.ink else color)
            }
        }
    }
}

/** What the family service takes. */
private const val NAME_LIMIT = 80
