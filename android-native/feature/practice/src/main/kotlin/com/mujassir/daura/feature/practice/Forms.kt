package com.mujassir.daura.feature.practice

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.LessonPlanner
import com.mujassir.daura.core.data.lessons.QuranLessonSetup
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.day
import com.mujassir.daura.core.data.lessons.noon
import com.mujassir.daura.core.design.ConfirmDialog
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SettingsGroup
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** Where Is NAME?: new lessons go on from there. */
@Composable
internal fun PlaceScreen(nav: NavController, model: FormModel = hiltViewModel()) {
    val ground by model.ground.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var place by rememberSaveable(stateSaver = jsonSaver<List<Int>>()) { mutableStateOf(emptyList()) }
    LaunchedEffect(ground) { ground?.let { if (place.isEmpty()) place = listOf(it.lines.surahs[it.position], it.lines.ayahs[it.position]) } }
    val child = model.child
    var saving by remember { mutableStateOf(false) }
    ParentForm(child?.let { "Where Is ${it.firstName}?" } ?: "Where Are You?", nav, model, "Save", place.isNotEmpty() && !saving, {
        saving = true
        model.store.setStart(model.practice, place[0], place[1], model.childID)
        val before = ground?.let { listOf(it.lines.surahs[it.position], it.lines.ayahs[it.position]) }
        scope.launch {
            val earlier = child != null && place != before && model.lessons.earlier(model.practice, child.id) != null
            nav.popBackStack()
            if (earlier) nav.navigate(Routes.EarlierQuiz(child.id.key, model.practice.key))
        }
    }) { _, now ->
        if (place.isNotEmpty()) SettingsGroup(footer = "The first ayah not read yet. New lessons go on from there.") {
            SurahLine("Surah", place[0], now, model.lessons.quran) { place = listOf(it, 1) }
            Hairline()
            AyahLine("Ayah", place[1], now.ayat(place[0])) { place = listOf(place[0], it) }
        }
    }
}

@Serializable
internal data class PlanForm(
    val surah: Int, val ayah: Int, /** Tenths of a line a day. */ val amount: Int, val count: Int = 5, val first: Long, val daysOff: Set<Int>, val skipped: Set<Long> = emptySet(),
    val amounts: Map<Long, Int> = emptyMap(), val setup: QuranLessonSetup,
)

/** Plans the next days in one go. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlanScreen(nav: NavController, form: FormModel = hiltViewModel()) {
    val title = form.child?.let { "Plan for ${it.firstName}" } ?: "Plan Lessons"
    ParentForm(title, nav, form) { model, ground ->
        val practice = model.practice
        val all by model.store.state.collectAsStateWithLifecycle()
        val today = LocalDate.now()
        val known = remember { model.lessons.people.now.all.map { it.id }.toSet() }
        val lessons = remember(all) { Planning.lessons(all, practice, model.childID, known) }
        val (pace, reason) = remember(lessons) { Planning.suggestion(lessons, model.child) }
        var form by rememberSaveable(stateSaver = jsonSaver<PlanForm>()) {
            val track = all.track(practice, model.childID)
            mutableStateOf(PlanForm(
                ground.lines.surahs[ground.position], ground.lines.ayahs[ground.position], track.amount ?: pace.amount(practice), first = Planning.firstDay(lessons, practice, model.childID, today).toEpochDay(),
                daysOff = track.daysOff.orEmpty().toSet(), setup = track.setup ?: QuranLessonSetup(),
            ))
        }
        val taken = remember(lessons) { Planning.planned(lessons, model.childID).mapNotNull { it.due?.day() }.toSet() }
        val start = ground.lines.place(form.surah, form.ayah)
        val days = remember(form.copy(setup = QuranLessonSetup()), taken) {
            Planning.days(ground.lines, start, form.count, LocalDate.ofEpochDay(form.first), form.amount, form.amounts.mapKeys { LocalDate.ofEpochDay(it.key) }, form.daysOff, taken, form.skipped.map(LocalDate::ofEpochDay).toSet())
        }
        val count = days.count { it.items != null }

        SettingsGroup("Start from", if (model.child == null) "Goes on from where you are. Change it to repeat something or jump ahead." else "Goes on from where ${model.child?.firstName} is. Change it to repeat something or jump ahead.") {
            SurahLine("Surah", form.surah, ground, model.lessons.quran) { form = form.copy(surah = it, ayah = 1) }
            Hairline()
            AyahLine("Ayah", form.ayah, ground.ayat(form.surah)) { form = form.copy(ayah = it) }
        }
        SettingsGroup("Each day", "Suggested: ${pace.title}, $reason. Lines are those of the 15-line mushaf. A lesson always ends at the end of an ayah, and stays within one surah.") {
            Row(Modifier.selectableGroup().padding(12.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                for (one in Planning.Pace.entries) {
                    val amount = one.amount(practice)
                    val range = remember(start, amount) { Planning.lesson(ground.lines, start, amount) }
                    PaceCard(one.title, linesTitle(amount), if (practice == QuranPractice.Hifz) ayatCount(range.count()) else "~${ground.lines.minutes(range, form.setup.repeats)} min", form.amount == amount, one == pace, Modifier.weight(1f)) { form = form.copy(amount = amount) }
                }
            }
            StepLine("Lines a day", form.amount / 10, 1..30, { form = form.copy(amount = it * 10) })
        }
        SettingsGroup("Days") {
            Titled("Number of lessons") { Segments(listOf(1, 3, 5, 7, 14).map { it to "$it" }, form.count) { form = form.copy(count = it) } }
            var picking by rememberSaveable { mutableStateOf(false) }
            val first = LocalDate.ofEpochDay(form.first)
            ChoiceLine("First day", dayName(first).replaceFirstChar(Char::uppercase)) { picking = true }
            if (picking) DayDialog(first, { form = form.copy(first = it.toEpochDay()) }, { picking = false })
            Titled("Practice days") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Counted as the records do: 1 is Sunday.
                    for (day in 1..7) {
                        val on = day !in form.daysOff
                        FilterChip(on, { form = form.copy(daysOff = if (on) form.daysOff + day else form.daysOff - day) }, { Text(DayOfWeek.of(if (day == 1) 7 else day - 1).getDisplayName(TextStyle.SHORT, Locale.getDefault())) }, Modifier.heightIn(min = 48.dp))
                    }
                }
            }
        }
        SettingsGroup("Lessons", "Tap ••• on a day to skip it or change how much there is. Nothing is lost: the rest moves on.") {
            if (days.isEmpty()) Line { Note("Choose at least one practice day.") }
            days.forEachIndexed { index, day ->
                if (index > 0) Hairline()
                key(day.date) { PlanDay(day, form, ground, practice) { form = it } }
            }
        }
        SettingsGroup("Lesson setup") { SetupRows(practice, form.setup, model.photos) { form = form.copy(setup = it) } }
        LessonButton("Assign $count ${if (count == 1) "Lesson" else "Lessons"}", Icons.Rounded.EventAvailable, Daura.colors.green, Modifier.fillMaxWidth().padding(top = 8.dp), count > 0) {
            val now = Instant.now()
            val made = days.filter { it.items != null }.mapIndexed { index, day -> Planning.plan(ground.lines, day.items!!, practice, model.child, ground::name, form.setup, day.date, now.plusMillis(index.toLong())) }
            model.store.assign(made, practice, form.amount, form.daysOff, form.setup, model.childID)
            nav.popBackStack()
        }
    }
}

private fun linesTitle(amount: Int) = if (amount == 10) "1 line" else "${amount / 10} lines"

@Composable
private fun PaceCard(title: String, lines: String, size: String, chosen: Boolean, suggested: Boolean, modifier: Modifier, onChoose: () -> Unit) = Column(
    modifier.fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(if (chosen) Daura.colors.green.copy(alpha = 0.12f) else Daura.colors.stripe)
        .border(2.dp, if (chosen) Daura.colors.green else Color.Transparent, RoundedCornerShape(14.dp)).selectable(chosen, role = Role.RadioButton, onClick = onChoose).padding(8.dp),
    Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally,
) {
    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (chosen) Daura.colors.green else Daura.colors.ink)
    Text(lines, style = MaterialTheme.typography.bodySmall, color = Daura.colors.ink)
    Text(size, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
    if (suggested) Text("Suggested", style = MaterialTheme.typography.labelSmall, color = Daura.colors.goldDeep)
}

@Composable
private fun PlanDay(day: LessonPlanner.Day, form: PlanForm, ground: Ground, practice: QuranPractice, onChange: (PlanForm) -> Unit) = Line {
    val at = day.date.toEpochDay()
    Text(shortDate(day.date), Modifier.widthIn(min = 72.dp), style = MaterialTheme.typography.labelLarge, color = Daura.colors.goldDeep)
    val range = day.items
    if (range == null) {
        Note("Day off", Modifier.weight(1f))
        TextButton({ onChange(form.copy(skipped = form.skipped - at)) }) { Text("Undo") }
        return@Line
    }
    val lines = ground.lines
    val size = QuranLines.describe(lines.lines(range))
    Words(
        "${ground.name(lines.surahs[range.first])} · ${ayatTitle((lines.ayahs[range.first]..lines.ayahs[range.last]).toList())}",
        if (practice == QuranPractice.Hifz) size else "$size · ~${lines.minutes(range, form.setup.repeats)} min", Modifier.weight(1f),
    )
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton({ menu = true }) { Icon(Icons.Rounded.MoreHoriz, "Options for ${shortDate(day.date)}", tint = Daura.colors.muted) }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Skip This Day") }, { menu = false; onChange(form.copy(skipped = form.skipped + at)) }, leadingIcon = { Icon(Icons.Rounded.Bedtime, null) })
            val own = form.amounts[at] ?: form.amount
            Text("Amount", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = Daura.colors.muted)
            for (amount in ((if (practice == QuranPractice.Hifz) listOf(10, 20, 30, 50, 70) else listOf(20, 30, 50, 70, 100, 150)) + form.amount + own).distinct().sorted()) {
                DropdownMenuItem({ Text(linesTitle(amount)) }, { menu = false; onChange(form.copy(amounts = form.amounts + (at to amount))) }, trailingIcon = if (amount == own) ({ Icon(Icons.Rounded.Check, "Chosen") }) else null)
            }
        }
    }
}

@Serializable
internal data class LessonForm(val surah: Int, val from: Int, val to: Int, val due: Long?, val setup: QuranLessonSetup)

/** Makes one lesson, or changes one. */
@Composable
internal fun EditScreen(nav: NavController, model: FormModel = hiltViewModel()) {
    val ground by model.ground.collectAsStateWithLifecycle()
    val old = remember(ground) { model.lessonID?.let(model.store.now::lesson) }
    val fixed = old != null && old.attempts.isNotEmpty()
    var form by rememberSaveable(stateSaver = jsonSaver<List<LessonForm>>()) { mutableStateOf(emptyList()) }
    var asking by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(ground) {
        val now = ground ?: return@LaunchedEffect
        if (form.isNotEmpty()) return@LaunchedEffect
        if (model.lessonID != null) {
            if (old == null) nav.popBackStack() else form = listOf(LessonForm(old.surah, minOf(old.from, old.to), maxOf(old.from, old.to), old.due?.day()?.toEpochDay(), old.setup))
        } else {
            val track = model.store.now.track(model.practice, model.childID)
            val range = Planning.lesson(now.lines, now.position, track.amount ?: 50)
            form = listOf(LessonForm(now.lines.surahs[range.first], now.lines.ayahs[range.first], now.lines.ayahs[range.last], null, track.setup ?: QuranLessonSetup()))
        }
    }
    fun save() {
        val now = ground ?: return
        val one = form.firstOrNull() ?: return
        val places = now.lines.place(one.surah, one.from)..now.lines.place(one.surah, maxOf(one.from, one.to))
        val due = one.due?.let(LocalDate::ofEpochDay)
        val made = Planning.plan(now.lines, places, model.practice, model.child, now::name, one.setup, due)
        // The newest of it, as it may have been practised meanwhile.
        val kept = old?.let { model.store.now.lesson(it.id) }
        if (kept == null) { if (old == null) model.store.save(made) }
        else if (kept.attempts.isNotEmpty()) model.store.save(kept.with(one.setup).copy(due = due?.noon()))
        else model.store.save(kept.with(one.setup).copy(surah = made.surah, surahName = made.surahName, from = made.from, to = made.to, lines = made.lines, due = due?.noon()))
        nav.popBackStack()
    }
    ParentForm(if (model.lessonID == null) "New Lesson" else "Edit Lesson", nav, model, if (model.lessonID == null) "Make" else "Save", form.isNotEmpty(), { if (fixed) asking = true else save() }) { _, now ->
        val one = form.firstOrNull() ?: return@ParentForm
        fun change(new: LessonForm) { form = listOf(new) }
        val count = now.ayat(one.surah)
        SettingsGroup(footer = if (fixed) "The ayat cannot change once the lesson has been practised." else now.length(one.surah, one.from, one.to, one.setup.repeats)) {
            if (fixed) Line { Words(now.name(one.surah), old.range) } else {
                SurahLine("Surah", one.surah, now, model.lessons.quran) { change(one.copy(surah = it, from = 1, to = 1)) }
                Hairline()
                AyahLine("From ayah", one.from, count) { change(one.copy(from = it, to = maxOf(it, one.to))) }
                Hairline()
                AyahLine("To ayah", one.to, count, one.from) { change(one.copy(to = it)) }
            }
        }
        SettingsGroup { DueRows("For a certain day", "Day", one.due?.let(LocalDate::ofEpochDay)) { change(one.copy(due = it?.toEpochDay())) } }
        SettingsGroup("Lesson setup") { SetupRows(model.practice, one.setup, model.photos) { change(one.copy(setup = it)) } }
    }
    if (asking) ConfirmDialog("Change this lesson?", "It was practised already. The changes are for the next practice. Saved results keep their scores.", "Save", { asking = false; save() }, { asking = false })
}
