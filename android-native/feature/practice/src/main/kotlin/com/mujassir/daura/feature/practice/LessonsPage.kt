package com.mujassir.daura.feature.practice

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.HistoryTab
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.day
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.design.ConfirmDialog
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.HeroCard
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.ProgressRing
import com.mujassir.daura.core.design.SectionTitle
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The lessons of one person: today's, what is ahead, how it goes, and what was done. The only page a child sees. */
@Composable
internal fun LessonsPage(practice: QuranPractice, nav: NavController, modifier: Modifier = Modifier, model: LessonsViewModel = hiltViewModel(), above: @Composable () -> Unit = {}) {
    val state by model.state(practice).collectAsStateWithLifecycle()
    if (!state.loaded) return LoadingState("Loading your lessons…", modifier)
    val child = state.child?.id
    var tab by rememberSaveable(child) { mutableStateOf<HistoryTab?>(null) }
    var all by rememberSaveable(child) { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<QuranLessonPlan?>(null) }
    val wide = Modifier.widthIn(max = 640.dp)
    val start = { lesson: QuranLessonPlan -> nav.navigate(RunRoute(lesson.id.key)) }
    val open = { lesson: QuranLessonPlan -> nav.navigate(lesson.route) }
    val plan = { nav.navigate(PlanRoute(practice.key, child?.key)) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        item("above") { above() }
        item("today") { TodayCard(practice, state, wide, start, open, plan, { nav.navigate(PlaceRoute(practice.key, child?.key)) }, { model.takeOff(state.day, practice, child) }, { model.catchUp(practice, child) }) }
        if (state.revision.recent.isNotEmpty()) item("revise") {
            Column(wide, Arrangement.spacedBy(8.dp)) {
                SectionTitle("Revise today")
                DauraCard(padding = 8.dp) {
                    state.revision.recent.forEach { RevisionRow(it, "Sabqi", "learnt lately", state.day, start) }
                    state.revision.older?.let { RevisionRow(it, "Manzil", "learnt earlier", state.day, start) }
                }
                Note("Sabqi is the last few lessons. Manzil is one older lesson, another each day, so that everything learnt comes round again.", Modifier.padding(horizontal = 4.dp))
            }
        }
        if (state.hasPlan || state.placed && state.canPlan) {
            item("ahead") {
                SectionTitle("Coming up", wide) { if (state.canPlan) TextButton(plan) { Icon(Icons.Rounded.EditCalendar, null); Spacer(Modifier.width(6.dp)); Text("Plan More") } }
            }
            if (state.ahead.isEmpty()) item("none ahead") { Note("Nothing planned after today", wide.fillMaxWidth(), TextAlign.Center) }
            items(if (all) state.ahead else state.ahead.take(SOON), { "ahead${it.day}${it.lesson?.id}" }) { row ->
                AheadRow(row, state, wide, open, { model.takeOff(row.day, practice, child) }) { deleting = row.lesson }
            }
            if (state.ahead.size > SOON) item("more ahead") { TextButton({ all = !all }) { Text(if (all) "Show Less" else "Show All ${state.ahead.size} Days") } }
        }
        item("progress") { ProgressCard(state, wide) }
        val shown = tab ?: TABS.firstOrNull { !state.history[it].isNullOrEmpty() } ?: TABS.first()
        if (state.history.isNotEmpty()) {
            item("history") {
                Column(wide, Arrangement.spacedBy(8.dp)) {
                    SectionTitle("Lesson history")
                    Segments(TABS.map { it to it.title }, shown) { tab = it }
                }
            }
            val lessons = state.history[shown].orEmpty()
            if (lessons.isEmpty()) item("no lessons") { DauraCard(wide) { Note("No lessons here.", Modifier.fillMaxWidth(), TextAlign.Center) } }
            items(lessons, { "lesson${it.id}" }) { LessonRow(it, state.day, wide, { open(it) }, { start(it) }) }
        }
        if (state.quizzes.isNotEmpty()) {
            item("quizzes") { SectionTitle("Quizzes", wide) }
            items(state.quizzes, { "quiz${it.quiz.id}" }) { row -> QuizCard(row, state.day, wide) { nav.navigate(QuizRoute(row.quiz.id.key)) } }
        }
    }
    deleting?.let { lesson -> ConfirmDialog("Delete this lesson?", "${lesson.title} is removed from the plan.", "Delete Lesson", { model.delete(lesson); deleting = null }, { deleting = null }, destructive = true) }
}
private const val SOON = 5
private val TABS = listOf(HistoryTab.Passed, HistoryTab.Due, HistoryTab.ToDo)

/** Planning, making and placing: for a parent. */
@Composable
internal fun LessonsMenu(practice: QuranPractice, child: Child?, nav: NavController) {
    var open by remember { mutableStateOf(false) }
    @Composable fun item(title: String, icon: ImageVector, route: Any) = DropdownMenuItem({ Text(title) }, { open = false; nav.navigate(route) }, leadingIcon = { Icon(icon, null) })
    val id = child?.id?.key
    Box {
        IconButton({ open = true }) { Icon(Icons.Rounded.Add, "Lesson options") }
        DropdownMenu(open, { open = false }) {
            item("Plan Lessons", Icons.Rounded.EditCalendar, PlanRoute(practice.key, id))
            item("Make One Lesson", Icons.Rounded.Add, EditRoute(practice.key, id))
            item("New Quiz", Icons.Rounded.Checklist, NewQuizRoute(practice.key, id))
            item(child?.let { "Where ${it.firstName} Is" } ?: "Where I Am", Icons.Rounded.Place, PlaceRoute(practice.key, id))
        }
    }
}

@Composable
private fun TodayCard(
    practice: QuranPractice, state: LessonsState, modifier: Modifier, start: (QuranLessonPlan) -> Unit, open: (QuranLessonPlan) -> Unit, plan: () -> Unit, place: () -> Unit, dayOff: () -> Unit, catchUp: () -> Unit,
) = HeroCard(modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        when (val today = state.today) {
            is QuranToday.Lesson -> {
                val lesson = today.lesson
                Row {
                    Column(Modifier.weight(1f).clickable(onClickLabel = "Open the lesson") { open(lesson) }, Arrangement.spacedBy(3.dp)) {
                        Text(if (today.late == 0) "Today’s lesson" else "From ${dayName(lesson.due, state.day)}", style = MaterialTheme.typography.labelLarge, color = SOFT)
                        Text(lesson.surahName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(lesson.range, style = MaterialTheme.typography.titleLarge)
                        Text(lesson.length, style = MaterialTheme.typography.bodyMedium, color = SOFT)
                    }
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Options for today’s lesson") }
                        DropdownMenu(menu, { menu = false }) {
                            if (state.canPlan) DropdownMenuItem({ Text("Day Off Today") }, { menu = false; dayOff() }, leadingIcon = { Icon(Icons.Rounded.Bedtime, null) })
                            DropdownMenuItem({ Text("Lesson Details") }, { menu = false; open(lesson) }, leadingIcon = { Icon(Icons.Rounded.Info, null) })
                        }
                    }
                }
                HeroButton(lesson.best?.let { "Try Again · best ${percent(it.score)}" } ?: "Start Lesson", Icons.Rounded.PlayArrow) { start(lesson) }
                if (today.late > 0 && state.canPlan) TextButton(catchUp, Modifier.fillMaxWidth(), colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                    Text("${if (today.late == 1) "1 lesson" else "${today.late} lessons"} behind. Move the plan to today", textAlign = TextAlign.Center)
                }
            }
            is QuranToday.Done -> {
                Heading("Today", "Done for today!", "${today.lesson.title} · ${percent(today.lesson.best?.score ?: 0.0)}", Icons.Rounded.Verified, Modifier.clickable(onClickLabel = "Open the lesson") { open(today.lesson) })
                val next = state.next
                if (next != null) HeroButton("Do the Next One Early", Icons.Rounded.PlayArrow) { start(next) }
                else if (state.canPlan) HeroButton("Plan the Next Lessons", Icons.Rounded.EditCalendar, plan)
            }
            is QuranToday.Free -> {
                Heading("Today", "Day off", "Next: ${dayName(today.next.due, state.day)} · ${today.next.title}", Icons.Rounded.Bedtime)
                HeroButton("Practise It Today", Icons.Rounded.PlayArrow) { start(today.next) }
            }
            QuranToday.Nothing -> if (!state.canPlan) Heading("Today", "No lesson today", "Lessons a parent plans appear here.", Icons.Rounded.CalendarMonth)
            else if (state.placed) {
                Heading("Today", "No lessons planned", "Assign the next days in one go.", Icons.Rounded.CalendarMonth)
                HeroButton("Plan Lessons", Icons.Rounded.EditCalendar, plan)
            } else {
                val hifz = practice == QuranPractice.Hifz
                val name = state.child?.firstName
                Heading(
                    "First step", if (name == null) "Where are you today?" else "Where is $name today?",
                    if (hifz) "Choose the surah and ayah to memorise next. Lessons go on from there, towards Al-Fatihah." else "Choose the surah and ayah to read next. Lessons go on from there.", Icons.Rounded.Place,
                )
                HeroButton(if (name == null) "Set Where I Am" else "Set Where $name Is", Icons.Rounded.Place, place)
                TextButton(plan, Modifier.fillMaxWidth(), colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text(if (hifz) "Start from An-Nas" else "Start from Al-Fatihah") }
            }
        }
    }
}
private val SOFT = Color.White.copy(alpha = 0.85f)

@Composable
private fun Heading(top: String, title: String, detail: String, icon: ImageVector, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(34.dp))
    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
        Text(top, style = MaterialTheme.typography.labelLarge, color = SOFT)
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = SOFT)
    }
}

@Composable
private fun HeroButton(title: String, icon: ImageVector, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF14532D))) {
        Icon(icon, null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }

@Composable
private fun RevisionRow(lesson: QuranLessonPlan, kind: String, note: String, day: LocalDate, start: (QuranLessonPlan) -> Unit) {
    val today = lesson.attempts.lastOrNull { it.date.day() == day }
    Line(Modifier.clip(RoundedCornerShape(12.dp)), { start(lesson) }) {
        Icon(if (today == null) Icons.Rounded.RadioButtonUnchecked else Icons.Rounded.CheckCircle, if (today == null) "Not revised yet today" else "Revised today", tint = if (today == null) Daura.colors.muted else Daura.colors.green)
        Words(lesson.title, "$kind · ${today?.let { "${percent(lesson.complete(it).score)} today" } ?: note}", Modifier.weight(1f))
        Icon(Icons.Rounded.PlayArrow, "Revise", tint = Daura.colors.green)
    }
}

@Composable
private fun AheadRow(row: Ahead, state: LessonsState, modifier: Modifier, open: (QuranLessonPlan) -> Unit, dayOff: () -> Unit, delete: () -> Unit) = DauraCard(modifier, padding = 4.dp) {
    val lesson = row.lesson
    Line(onClick = lesson?.let { { open(it) } }) {
        Column(Modifier.widthIn(min = 44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(row.day.format(WEEKDAY), style = MaterialTheme.typography.labelMedium, color = Daura.colors.muted)
            Text("${row.day.dayOfMonth}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
        }
        if (lesson == null) Note("Day off", Modifier.weight(1f)) else {
            Words(lesson.title, lesson.length, Modifier.weight(1f))
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Options for ${dayName(row.day, state.day)}", tint = Daura.colors.muted) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Open Lesson") }, { menu = false; open(lesson) })
                    if (state.canPlan) {
                        DropdownMenuItem({ Text("Make It a Day Off") }, { menu = false; dayOff() })
                        if (lesson.attempts.isEmpty()) DropdownMenuItem({ Text("Delete Lesson", color = Daura.colors.red) }, { menu = false; delete() })
                    }
                }
            }
        }
    }
}
private val WEEKDAY = DateTimeFormatter.ofPattern("EEE")

@Composable
private fun ProgressCard(state: LessonsState, modifier: Modifier) = DauraCard(modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Figure("${state.progress.ayat}", "ayat passed", Icons.Rounded.CheckCircle, Modifier.weight(1f))
            Figure("${state.progress.streak}", "days in a row", Icons.Rounded.LocalFireDepartment, Modifier.weight(1f))
            Figure("${state.progress.minutes}", "min this week", Icons.Rounded.Schedule, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            for ((day, seconds) in state.progress.week) {
                val done = seconds > 0
                Column(Modifier.clearAndSetSemantics { contentDescription = "${day.format(DateTimeFormatter.ofPattern("EEEE"))}, ${if (done) "practised" else "no practice"}" }, Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                    Text(day.format(DateTimeFormatter.ofPattern("EEEEE")), style = MaterialTheme.typography.labelMedium, color = Daura.colors.muted)
                    val ring = if (day == state.day) Modifier.border(2.dp, Daura.colors.gold, CircleShape) else Modifier
                    Box(Modifier.size(30.dp).background(if (done) Daura.colors.green else Daura.colors.stripe, CircleShape).then(ring), contentAlignment = Alignment.Center) {
                        if (done) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = if (Daura.colors.isDark) Color.Black else Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun Figure(value: String, label: String, icon: ImageVector, modifier: Modifier) = Column(modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
    Icon(icon, null, Modifier.size(20.dp), tint = Daura.colors.goldDeep)
    Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
    Text(label, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted, textAlign = TextAlign.Center)
}

@Composable
private fun LessonRow(lesson: QuranLessonPlan, day: LocalDate, modifier: Modifier, onOpen: () -> Unit, onStart: () -> Unit) = DauraCard(modifier, onOpen, 14.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val best = lesson.best?.score
        ScoreRing(best)
        Column(Modifier.weight(1f)) {
            Text(lesson.title, style = MaterialTheme.typography.titleMedium, color = Daura.colors.ink)
            Note(lesson.length)
            val passes = "pass at ${percent(lesson.minimum)}"
            val last = lesson.attempts.lastOrNull()
            Text(
                if (last == null) "Not started · $passes" else "${attempts(lesson.attempts.size)} · last ${dayName(last.date.day(), day)} · $passes", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted,
            )
        }
        FilledTonalIconButton(onStart) { Icon(if (lesson.passed) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow, if (lesson.passed) "Practise ${lesson.title} again" else "Start ${lesson.title}") }
    }
}
internal fun attempts(count: Int) = if (count == 1) "1 attempt" else "$count attempts"

/** The best score, or a dash. */
@Composable
internal fun ScoreRing(score: Double?, size: Dp = 46.dp) = ProgressRing(score?.toFloat() ?: 0f, scoreColor(score ?: 0.0), Modifier.size(size), 4.dp) {
    Text(score?.let(::percent) ?: "–", style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.dp.asSp()), fontWeight = FontWeight.Bold, color = Daura.colors.ink)
}

@Composable
private fun QuizCard(row: QuizRow, day: LocalDate, modifier: Modifier, onOpen: () -> Unit) = DauraCard(modifier, onOpen, 14.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        ScoreRing(row.best)
        val quiz = row.quiz
        Column(Modifier.weight(1f)) {
            Text(quiz.name, style = MaterialTheme.typography.titleMedium, color = Daura.colors.ink)
            Note(quiz.summary)
            val used = maxOf(quiz.turns, quiz.takes.size) > 0
            Text(
                if (row.passed) "Passed" else if (!used) "Not started · pass at ${percent(quiz.minimum)}" else if (row.left == 0) "Not passed · no retries left" else "${retriesLeft(row.left)} left",
                style = MaterialTheme.typography.labelLarge, color = if (row.passed) Daura.colors.green else Daura.colors.goldDeep,
            )
            quiz.due?.let { due -> if (!row.passed) Text((if (due.day() < day) "Was due " else "Due ") + dayName(due, day), style = MaterialTheme.typography.bodySmall, color = if (due.day() < day) Daura.colors.red else Daura.colors.muted) }
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)
    }
}
