package com.mujassir.daura.feature.qaida

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.LessonPlanner
import com.mujassir.daura.core.data.lessons.QaidaLessonPlan
import com.mujassir.daura.core.data.lessons.QaidaLessonSetup
import com.mujassir.daura.core.data.lessons.day
import com.mujassir.daura.core.data.lessons.noon
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.SettingsGroup
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** Assigns the next lessons, one for each practice day. */
@HiltViewModel
internal class PlanModel @Inject constructor(private val saved: SavedStateHandle, private val desk: QaidaDesk) : ViewModel() {
    /** What the parent has chosen. Days are counted from 1970, so that it can be kept while Android stops the app. */
    @Serializable
    data class Form(
        val child: String?, val from: String, val amount: Int, val first: Long, val daysOff: Set<Int>, val count: Int = 5,
        val amounts: Map<Long, Int> = emptyMap(), val skipped: Set<Long> = emptySet(), val own: QaidaLessonSetup? = null,
    )
    class Row(val date: LocalDate, val marks: List<QaidaMark>?)
    class State(val book: QaidaBook, val child: Child?, val form: Form, val rows: List<Row>, val defaults: QaidaLessonSetup, val suggestion: Pair<Pace, String>, val today: LocalDate, val canPlan: Boolean) {
        val start = book.place(form.from) ?: 0
        val repeats = (form.own ?: defaults).repeats
        val unit = if (book.numbers[start] == 1) "letters" else "words"
        val lessons = rows.count { it.marks != null }
        fun marks(pace: Pace) = book.all.subList(start, LessonPlanner.end(start, pace.amount, book.weights, book.numbers))
    }

    private val form = MutableStateFlow<Form?>(null)
    val state: StateFlow<State?> = combine(form.filterNotNull(), desk.now) { form, now ->
        val child = now.who.all.firstOrNull { it.id.key == form.child }
        val start = now.book.place(form.from) ?: 0
        val end = now.book.all.size
        val days = LessonPlanner.days(
            form.count, LocalDate.ofEpochDay(form.first), now.book.weights.subList(start, end), now.book.numbers.subList(start, end), form.amount,
            form.amounts.mapKeys { LocalDate.ofEpochDay(it.key) }, form.daysOff, planned(now.lessons.lessons, child?.id).map { it.due!!.day() }.toSet(), form.skipped.map(LocalDate::ofEpochDay).toSet())
        State(now.book, child, form, days.map { day -> Row(day.date, day.items?.let { now.book.all.subList(start + it.first, start + it.last + 1) }) }, now.defaults,
            suggestedPace(now.lessons.lessons, child?.id, child?.age), now.today, now.who.canPlan)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            val kept = saved.get<String>("form")?.let { runCatching { DauraJson.decodeFromString(Form.serializer(), it) }.getOrNull() }
            form.value = kept ?: desk.now.first().let { now ->
                val child = now.who.child
                val track = now.lessons.track(child?.id)
                Form(child?.id?.key, now.book.all[now.book.position(now.lessons.lessons, track, child?.id)].id, track.amount ?: suggestedPace(now.lessons.lessons, child?.id, child?.age).first.amount,
                    firstFreeDay(now.lessons.lessons, child?.id, now.today).toEpochDay(), track.daysOff.orEmpty().toSet())
            }
            form.collect { saved["form"] = DauraJson.encodeToString(Form.serializer(), it!!) }
        }
    }

    fun change(change: (Form) -> Form) = form.update { it?.let(change) }

    /** Every lesson gets the same moment, so that the next plan goes on after all of them. */
    fun assign(): Boolean {
        val state = state.value ?: return false
        val form = state.form
        val now = Instant.now()
        val lessons = state.rows.mapNotNull { row ->
            row.marks?.let { QaidaLessonPlan(created = now, child = state.child?.name.orEmpty(), childID = state.child?.id, from = it.first().id, to = it.last().id, due = row.date.noon(), own = form.own != null).with(form.own ?: state.defaults) }
        }
        if (lessons.isEmpty()) return false
        desk.store.assign(lessons, form.amount, form.daysOff, state.child?.id)
        return true
    }
}

@Composable
internal fun PlanScreen(onBack: () -> Unit, model: PlanModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val now = state
    LaunchedEffect(now?.canPlan) { if (now?.canPlan == false) onBack() }
    DauraScreen(now?.child?.let { "Plan for ${it.firstName}" } ?: "Plan Lessons", onBack, bottomBar = {
        if (now != null) MainButton("Assign ${now.lessons} ${if (now.lessons == 1) "Lesson" else "Lessons"}", now.lessons > 0) { if (model.assign()) onBack() }
    }) { padding ->
        if (now == null) { LoadingState("Working out the plan…", Modifier.padding(padding)); return@DauraScreen }
        val form = now.form
        Page(padding) {
            SettingsGroup(footer = now.child?.let { "Goes on from where ${it.firstName} is. Change it to repeat something or jump ahead." } ?: "Goes on from where you are. Change it to repeat something or jump ahead.") {
                MarkLine("Start from", now.book, form.from) { mark -> model.change { it.copy(from = mark) } }
            }
            SettingsGroup("Each day", "Suggested: ${now.suggestion.first.title}, ${now.suggestion.second}. A long phrase counts as three words.") {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(12.dp), Arrangement.spacedBy(8.dp)) {
                    for (pace in Pace.entries) PaceCard(pace, now, Modifier.weight(1f).fillMaxHeight()) { model.change { it.copy(amount = pace.amount, amounts = emptyMap()) } }
                }
                Divide()
                StepLine("${now.unit.replaceFirstChar { it.uppercase() }} a day", form.amount, 2..30) { amount -> model.change { it.copy(amount = amount) } }
            }
            SettingsGroup("Days") {
                ChoiceLine("Number of lessons", listOf(1, 3, 5, 7, 14), form.count, name = { "$it" }) { count -> model.change { it.copy(count = count) } }
                Divide()
                DayLine("First day", LocalDate.ofEpochDay(form.first), now.today) { day -> model.change { it.copy(first = day.toEpochDay()) } }
                Divide()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
                    Text("Practice days", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Daura.colors.ink)
                    Weekdays(form.daysOff) { days -> model.change { it.copy(daysOff = days) } }
                }
            }
            SettingsGroup("Lessons", "Use the menu on a day to skip it or change how much there is. Nothing is lost: the rest moves on.") {
                if (now.rows.isEmpty()) Text("Choose at least one practice day.", Modifier.padding(16.dp), color = Daura.colors.muted)
                now.rows.forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 76.dp), color = Daura.colors.line)
                    DayRow(row, now, model)
                }
            }
            SetupPanel(form.own, now.defaults) { own -> model.change { it.copy(own = own) } }
        }
    }
}

@Composable
private fun PaceCard(pace: Pace, state: PlanModel.State, modifier: Modifier, onClick: () -> Unit) {
    val chosen = state.form.amount == pace.amount
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.clip(shape).background(if (chosen) Daura.colors.green.copy(alpha = 0.12f) else Daura.colors.ink.copy(alpha = 0.04f))
            .then(if (chosen) Modifier.border(1.5.dp, Daura.colors.green, shape) else Modifier).selectable(chosen, role = Role.RadioButton, onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally,
    ) {
        Text(pace.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (chosen) Daura.colors.green else Daura.colors.ink)
        Text("${pace.amount} ${state.unit}", style = MaterialTheme.typography.bodySmall, color = Daura.colors.ink, textAlign = TextAlign.Center)
        Note("~${QaidaBook.minutes(state.marks(pace), state.repeats)} min")
        if (pace == state.suggestion.first) Text("Suggested", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Daura.colors.goldDeep)
    }
}

/** The week in the order of the phone. A touch makes a day a day off, or a practice day again. */
@Composable
internal fun Weekdays(daysOff: Set<Int>, onChange: (Set<Int>) -> Unit) = Row(Modifier.fillMaxWidth()) {
    val first = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    for (offset in 0L..6L) {
        val day: DayOfWeek = first.plus(offset)
        val number = day.value % 7 + 1
        val off = number in daysOff
        Box(
            Modifier.weight(1f).heightIn(min = 48.dp).toggleable(!off, role = Role.Checkbox) { onChange(if (off) daysOff - number else daysOff + number) }
                .semantics { contentDescription = day.getDisplayName(TextStyle.FULL, Locale.getDefault()); stateDescription = if (off) "Day off" else "Practice day" }, Alignment.Center,
        ) {
            Box(Modifier.size(38.dp).background(if (off) Daura.colors.line.copy(alpha = 0.5f) else Daura.colors.green, CircleShape), Alignment.Center) {
                Text(day.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (off) Daura.colors.muted else Daura.colors.card)
            }
        }
    }
}

@Composable
private fun DayRow(row: PlanModel.Row, state: PlanModel.State, model: PlanModel) = Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    val marks = row.marks
    val day = row.date.toEpochDay()
    DateBlock(row.date, faded = marks == null)
    if (marks == null) {
        Text("Day off", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
        TextButton({ model.change { it.copy(skipped = it.skipped - day) } }) { Text("Undo") }
        return@Row
    }
    Words(QaidaBook.describe(marks), "~${QaidaBook.minutes(marks, state.repeats)} min · ${state.book.lessonOf(marks.first())?.english.orEmpty()}", Modifier.weight(1f))
    Ends(marks)
    Overflow("Options for ${row.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())}", Daura.colors.muted) { close ->
        MenuEntry("Skip This Day", Icons.Rounded.Bedtime) { close(); model.change { it.copy(skipped = it.skipped + day) } }
        HorizontalDivider()
        val amount = state.form.amounts[day] ?: state.form.amount
        for (one in (listOf(3, 5, 8, 10, 12, 15, 20) + state.form.amount + amount).distinct().sorted())
            MenuEntry("$one ${state.unit}", if (one == amount) Icons.Rounded.Check else null) { close(); model.change { it.copy(amounts = it.amounts + (day to one)) } }
    }
}
