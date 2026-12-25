package com.mujassir.daura.feature.qaida

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.data.lessons.HistoryTab
import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QaidaLessonPlan
import com.mujassir.daura.core.data.lessons.day
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.Relation
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.settings.SupportLanguage
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.CardsWidth
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.HeroCard
import com.mujassir.daura.core.design.LearnSection
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.LocalSupportLanguage
import com.mujassir.daura.core.design.ProgressRing
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SectionTitle
import com.mujassir.daura.core.design.SupportTitle
import com.mujassir.daura.core.design.Tints
import com.mujassir.daura.core.design.isWide
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Where the Noorani Qaida opens: today's lesson, the days ahead, quick play, progress, and the child's lessons. */
@Composable
internal fun HomeScreen(quick: Boolean, onBack: () -> Unit, model: HomeModel = hiltViewModel(), go: (Any) -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val now = state
    fun start(lesson: QaidaLessonPlan) = go(if (now == null || now.book.canStart(lesson)) Practice(lesson.key) else Routes.Lesson("qaida", lesson.key))
    fun practise(title: String, marks: List<QaidaMark>) { model.quick(title, marks)?.let(::start) }

    LaunchedEffect(now != null) {
        if (now == null) return@LaunchedEffect
        if (now.child != null && Stage.Qaida !in now.child.places) model.show(null) // learning elsewhere now
        if (quick && model.takeQuick()) (now.today as? QaidaToday.Lesson)?.let { start(it.lesson) }
    }

    DauraScreen("Noorani Qaida", onBack, actions = { if (now != null && now.canPlan) HomeMenu(now, go) }, widest = Dp.Infinity) { padding ->
        if (now == null) { LoadingState("Opening the Qaida…", Modifier.padding(padding)); return@DauraScreen }
        var tab by rememberSaveable(now.child?.id) { mutableStateOf(HistoryTab.ToDo) }
        val support = LocalSupportLanguage.current
        var passedToo by rememberSaveable(now.child?.id) { mutableStateOf(false) }
        val shown = if (now.child != null) now.lessons.filter { HistoryTab.of(it.passed, it.due, now.now.today) == tab } else now.lessons.filter { passedToo || !it.passed }
        val lessons: LazyListScope.() -> Unit = {
            if (support != SupportLanguage.English) item("support") { SupportTitle(LearnSection.Qaida, Modifier.fillMaxWidth(), MaterialTheme.typography.titleLarge.copy(textAlign = TextAlign.Center)) }
            if (now.children.isNotEmpty() && !now.now.who.isChildView) item("chips") { Chips(now.children, now.child, model::show) }

            val nothingForMe = now.isParent && now.today == QaidaToday.Nothing
            if (nothingForMe) item("play") { ContinueCard(now, go, ::practise) }
            else {
                item("today") { TodayCard(now, go, ::start, { model.dayOff(LocalDate.now()) }, model::catchUp) }
                if (now.planned.isNotEmpty()) {
                    item("ahead") { SectionTitle("Coming up") { if (now.canPlan) TextButton({ go(PlanLessons) }) { Text("Plan More") } } }
                    item("schedule") { Schedule(now, go, model::dayOff, model::delete) }
                }
                // A child follows the lessons.
                if (now.child == null) {
                    item("quickTitle") { SectionTitle("Quick play") }
                    item("quick") { QuickPlay(now, go, ::practise) }
                }
            }
            if (now.isParent) {
                item("family") {
                    val practised = now.family.count { it.progress.week.last().second > 0 }
                    SectionTitle("Children") { Text("$practised of ${now.family.size} practised today", style = MaterialTheme.typography.bodyMedium, color = if (practised == now.family.size) Daura.colors.green else Daura.colors.muted) }
                }
                items(now.family, { "child ${it.child.id}" }) { one ->
                    ChildCard(one, now.now.today, { model.show(one.child.id) }, ::start) { model.show(one.child.id); go(PlanLessons) }
                }
            } else item("progress") { ProgressCard(now) { go(Track) } }

            if (now.lessons.isNotEmpty()) {
                item("lessons") { SectionTitle(if (now.child != null) "Lesson history" else "My lessons") { if (now.canPlan) NewMenu(go) } }
                if (now.child != null) item("tabs") { Choices(HistoryTab.entries, tab, name = { it.title }) { tab = it } }
                if (shown.isEmpty()) item("none") { DauraCard { Text("No lessons here.", Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, textAlign = TextAlign.Center) } }
                items(shown, { it.key }) { lesson -> LessonRow(now, lesson, { go(Routes.Lesson("qaida", lesson.key)) }, { start(lesson) }) }
                val passed = now.lessons.count { it.passed }
                if (now.child == null && passed > 0) item("passed") {
                    TextButton({ passedToo = !passedToo }, Modifier.fillMaxWidth()) { Text(if (passedToo) "Hide Passed Lessons" else "Show Passed Lessons ($passed)") }
                }
            }
        }
        val track: LazyListScope.() -> Unit = {
            if (!now.isParent) {
                item("trackTitle") { SectionTitle(now.child?.let { "${it.firstName}’s track" } ?: "My track") { TextButton({ go(Track) }) { Text("See All 27") } } }
                item("track") {
                    // Where they are, with one before it and a few after.
                    val all = QaidaBook.lessons
                    val first = ((now.progress.current?.number ?: all.size) - 2).coerceIn(0, all.size - 5)
                    TrackList(now, all.subList(first, first + 5), go, ::practise, model::mark)
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding), Alignment.TopCenter) {
            // The track stands beside the lessons where there is room for both.
            val beside = isWide && !now.isParent && maxWidth >= 860.dp
            val widest = if (!isWide) maxWidth else if (beside) CardsWidth else if (now.isParent) 960.dp else 680.dp
            Row(Modifier.widthIn(max = widest)) {
                @Composable fun Part(content: LazyListScope.() -> Unit) = LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
                Part { lessons(); if (!beside) track() }
                if (beside) Part(track)
            }
        }
    }
}

@Composable
private fun HomeMenu(now: HomeModel.State, go: (Any) -> Unit) = Overflow("Qaida options") { close ->
    @Composable fun entry(title: String, icon: ImageVector, route: Any) = MenuEntry(title, icon) { close(); go(route) }
    entry("Plan Lessons", Icons.Rounded.EditCalendar, PlanLessons)
    entry("Make One Lesson", Icons.Rounded.Add, EditLesson())
    entry("New Quiz", Icons.Rounded.Checklist, EditLesson(quiz = true))
    entry(now.child?.let { "Where ${it.firstName} Is" } ?: "Where I Am", Icons.Rounded.Place, StartPlace)
    if (now.isParent) entry("My Progress", Icons.Rounded.BarChart, Track)
    HorizontalDivider()
    entry("Lesson Setup", Icons.Rounded.Tune, Routes.LessonSetup)
}

/** Three dots with a menu. [content] is given what closes it. */
@Composable
internal fun Overflow(label: String, tint: Color = LocalContentColor.current, content: @Composable (close: () -> Unit) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    IconButton({ open = true }) { Icon(Icons.Rounded.MoreVert, label, tint = tint) }
    DropdownMenu(open, { open = false }) { content { open = false } }
}

@Composable
internal fun MenuEntry(title: String, icon: ImageVector? = null, color: Color = Daura.colors.ink, onClick: () -> Unit) =
    DropdownMenuItem({ Text(title, color = color) }, onClick, leadingIcon = icon?.let { { Icon(it, null, tint = if (color == Daura.colors.ink) Daura.colors.muted else color) } })

@Composable
private fun NewMenu(go: (Any) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    TextButton({ open = true }, Modifier.semantics { contentDescription = "Make a lesson or a quiz" }) { Text("New") }
    DropdownMenu(open, { open = false }) {
        MenuEntry("New Lesson", Icons.AutoMirrored.Rounded.MenuBook) { open = false; go(EditLesson()) }
        MenuEntry("New Quiz", Icons.Rounded.Checklist) { open = false; go(EditLesson(quiz = true)) }
    }
}

@Composable
private fun Chips(children: List<Child>, chosen: Child?, onShow: (java.util.UUID?) -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        FilterChip(chosen == null, { onShow(null) }, { Text("Myself") }, leadingIcon = { Icon(Icons.Rounded.Person, null, Modifier.size(18.dp)) })
        for (child in children) FilterChip(chosen?.id == child.id, { onShow(child.id) }, { Text(child.firstName) }, leadingIcon = { Icon(child.icon, null, Modifier.size(18.dp)) })
    }

internal val Child.icon get() = when (relation) { Relation.Son -> Icons.Rounded.Boy; Relation.Daughter -> Icons.Rounded.Girl; null -> Icons.Rounded.Person }

// Today

/** What they do today: the lesson, or what comes next. */
@Composable
private fun TodayCard(state: HomeModel.State, go: (Any) -> Unit, start: (QaidaLessonPlan) -> Unit, dayOff: () -> Unit, catchUp: () -> Unit) = HeroCard {
    val book = state.book
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        when (val today = state.today) {
            is QaidaToday.Lesson -> TodayLesson(state, today, go, start, dayOff, catchUp)
            is QaidaToday.Done -> {
                Heading("Today", "Done for today!", "${book.topic(today.lesson)} · ${percent(today.lesson.best?.score ?: 0.0)}", Icons.Rounded.Verified) { go(Routes.Lesson("qaida", today.lesson.key)) }
                val next = state.planned.firstOrNull()
                if (next != null) WhiteButton("Do the Next One Early", Icons.Rounded.PlayArrow) { start(next) }
                else if (state.canPlan) WhiteButton("Plan the Next Lessons", Icons.Rounded.EditCalendar) { go(PlanLessons) }
            }
            is QaidaToday.Free -> {
                Heading("Today", "Day off", "Next: ${dayName(today.next.due?.day())} · ${book.topic(today.next)}", Icons.Rounded.Bedtime)
                WhiteButton("Practise It Today", Icons.Rounded.PlayArrow) { start(today.next) }
            }
            QaidaToday.Nothing -> when {
                !state.canPlan -> Heading("Today", "No lesson today", "Lessons a parent plans appear here.", Icons.Rounded.CalendarToday)
                state.placed -> {
                    Heading("Today", "No lessons planned", "Assign the next days in one go.", Icons.Rounded.CalendarToday)
                    WhiteButton("Plan Lessons", Icons.Rounded.EditCalendar) { go(PlanLessons) }
                }
                else -> {
                    val name = state.child?.firstName.orEmpty()
                    Heading("First step", "Where is $name today?", "Choose the first letter or word not learnt yet. Lessons go on from there.", Icons.Rounded.Place)
                    WhiteButton("Set Where $name Is", Icons.Rounded.Place) { go(StartPlace) }
                    LightButton("Start from the beginning") { go(PlanLessons) }
                }
            }
        }
    }
}

@Composable
private fun TodayLesson(state: HomeModel.State, today: QaidaToday.Lesson, go: (Any) -> Unit, start: (QaidaLessonPlan) -> Unit, dayOff: () -> Unit, catchUp: () -> Unit) {
    val book = state.book
    val lesson = today.lesson
    val items = remember(book, lesson) { book.items(lesson) }
    val open = { go(Routes.Lesson("qaida", lesson.key)) }
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f).clickable(onClickLabel = "Open the lesson", onClick = open), Arrangement.spacedBy(4.dp)) {
            Caption(if (today.late > 0) "From ${dayName(lesson.due?.day())}" else "Today’s lesson")
            Text(book.topic(lesson), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            book.arabic(lesson)?.let { ArabicLabel(it, size = 22.sp, color = Color.White) }
            Text("${QaidaBook.describe(items)} · ~${QaidaBook.minutes(items, lesson.repeats)} min", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
        }
        Overflow("Options for today’s lesson", Color.White) { close ->
            if (state.canPlan) MenuEntry("Day Off Today", Icons.Rounded.Bedtime) { close(); dayOff() }
            MenuEntry("Lesson Details", Icons.Rounded.Info) { close(); open() }
        }
    }
    ItemRow(items.take(12), size = 42.dp)
    val unfinished = book.unfinished(lesson)
    WhiteButton(when {
        unfinished != null -> "Continue · ${unfinished.progress}"
        lesson.attempts.isEmpty() -> "Start Lesson"
        else -> "Try Again · best ${percent(lesson.best?.score ?: 0.0)}"
    }, Icons.Rounded.PlayArrow) { start(lesson) }
    if (today.late > 0 && state.canPlan) LightButton("${if (today.late == 1) "1 lesson" else "${today.late} lessons"} behind. Move the plan to today", catchUp)
}

@Composable
private fun Caption(text: String) = Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.8f))

@Composable
private fun Heading(top: String, title: String, detail: String, icon: ImageVector, onClick: (() -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClickLabel = "Open the lesson", onClick = onClick) else Modifier).semantics(mergeDescendants = true) {},
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
        Caption(top)
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
    }
    Icon(icon, null, Modifier.size(36.dp), tint = Color.White.copy(alpha = 0.85f))
    if (onClick != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.75f))
}

@Composable
private fun WhiteButton(title: String, icon: ImageVector, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Daura.colors.greenDeep)) {
        Icon(icon, null, Modifier.size(22.dp))
        Text(title, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }

@Composable
private fun LightButton(title: String, onClick: () -> Unit) =
    TextButton(onClick, Modifier.fillMaxWidth(), colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text(title, textAlign = TextAlign.Center) }

// Coming up

/** The days ahead from [today]: each with its lesson, or free. What is late, or on the card above, is left out. */
internal fun ahead(planned: List<QaidaLessonPlan>, above: java.util.UUID?, today: LocalDate): List<Pair<LocalDate, QaidaLessonPlan?>> {
    val rows = mutableListOf<Pair<LocalDate, QaidaLessonPlan?>>()
    var day = today
    for (lesson in planned) {
        val due = lesson.due!!.day()
        if (due < today) continue
        while (day < due && rows.size < 60) {
            // Today without a lesson shows on the card above.
            if (day != today) rows += day to null
            day = day.plusDays(1)
        }
        if (lesson.id != above) rows += due to lesson
        if (day == due) day = day.plusDays(1)
    }
    return rows
}

@Composable
private fun Schedule(state: HomeModel.State, go: (Any) -> Unit, dayOff: (LocalDate) -> Unit, delete: (QaidaLessonPlan) -> Unit) {
    val rows = remember(state) { ahead(state.planned, (state.today as? QaidaToday.Lesson)?.lesson?.id, state.now.today) }
    var all by rememberSaveable(state.child?.id) { mutableStateOf(false) }
    DauraCard(padding = 12.dp) {
        if (rows.isEmpty()) Text("Nothing planned after today", Modifier.fillMaxWidth().padding(8.dp), style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, textAlign = TextAlign.Center)
        (if (all) rows else rows.take(5)).forEachIndexed { index, (date, lesson) ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = 60.dp), color = Daura.colors.line)
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 5.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                DateBlock(date, faded = lesson == null)
                if (lesson == null) { Text("Day off", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted); return@Row }
                val items = remember(lesson) { state.book.items(lesson) }
                val open = { go(Routes.Lesson("qaida", lesson.key)) }
                Row(Modifier.weight(1f).clickable(onClick = open), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(state.book.topic(lesson), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
                        Note(QaidaBook.describe(items) + if (lesson.own == true) " · own setup" else "")
                    }
                    Ends(items)
                }
                Overflow("Options for ${dayName(date)}", Daura.colors.muted) { close ->
                    MenuEntry("Open Lesson", Icons.AutoMirrored.Rounded.MenuBook) { close(); open() }
                    if (state.canPlan) {
                        MenuEntry("Make It a Day Off", Icons.Rounded.Bedtime) { close(); dayOff(date) }
                        // One that was practised is deleted from its own page, which asks first.
                        if (lesson.attempts.isEmpty() && state.book.unfinished(lesson) == null) MenuEntry("Delete Lesson", Icons.Rounded.Delete, Daura.colors.red) { close(); delete(lesson) }
                    }
                }
            }
        }
        if (rows.size > 5) TextButton({ all = !all }, Modifier.fillMaxWidth()) { Text(if (all) "Show Less" else "Show All ${rows.size} Days") }
    }
}

// Quick play

/** Quick play as the main thing on the screen, for a parent with no lessons of their own. */
@Composable
private fun ContinueCard(state: HomeModel.State, go: (Any) -> Unit, practise: (String, List<QaidaMark>) -> Unit) = HeroCard {
    val page = state.page
    val lesson = state.book.lessonOn(page)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open the page") { go(Routes.QaidaPage(page)) }, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Thumbnail(page, width = 58.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Caption("Quick play")
                Text(lesson?.english ?: "Noorani Qaida", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                lesson?.let { ArabicLabel(it.arabic, size = 20.sp, color = Color.White) }
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.7f))
        }
        Row(Modifier.clearAndSetSemantics { contentDescription = "Page $page of 39" }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            LinearProgressIndicator({ page / 39f }, Modifier.weight(1f), color = Color.White, trackColor = Color.White.copy(alpha = 0.25f), drawStopIndicator = {})
            Text("Page $page of 39", style = MaterialTheme.typography.labelMedium)
        }
        QuickButtons(state, go, practise, onGreen = true)
    }
}

@Composable
private fun QuickPlay(state: HomeModel.State, go: (Any) -> Unit, practise: (String, List<QaidaMark>) -> Unit) = DauraCard {
    val page = state.page
    val lesson = state.book.lessonOn(page)
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open the page") { go(Routes.QaidaPage(page)) }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Thumbnail(page)
        Column(Modifier.weight(1f)) {
            Text(lesson?.english ?: "Noorani Qaida", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
            lesson?.let { ArabicLabel(it.arabic, size = 18.sp, color = Daura.colors.goldDeep) }
            Text("Page $page of 39", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
        }
        Forward()
    }
    Box(Modifier.padding(top = 12.dp)) { QuickButtons(state, go, practise, onGreen = false) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickButtons(state: HomeModel.State, go: (Any) -> Unit, practise: (String, List<QaidaMark>) -> Unit, onGreen: Boolean) {
    val next = remember(state) { state.progress.next(state.page) }
    val weak = state.progress.weak.take(10)
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(4.dp)) {
        QuickButton("Listen", Icons.AutoMirrored.Rounded.VolumeUp, onGreen, filled = true) { go(Routes.QaidaPage(state.page, play = true)) }
        QuickButton("Practise", Icons.Rounded.Mic, onGreen, enabled = next.isNotEmpty(), label = "Practise ${next.size} items, checked") { practise("Quick practice", next) }
        if (weak.isNotEmpty()) QuickButton("Improve ${weak.size}", Icons.Rounded.TrackChanges, onGreen, label = "Practise ${weak.size} letters to improve") { practise("Letters to improve", weak) }
    }
}

@Composable
private fun RowScope.QuickButton(title: String, icon: ImageVector, onGreen: Boolean, filled: Boolean = false, enabled: Boolean = true, label: String = title, onClick: () -> Unit) {
    val colors = if (!onGreen) ButtonDefaults.filledTonalButtonColors() else if (filled) ButtonDefaults.buttonColors(Color.White, Daura.colors.greenDeep)
        else ButtonDefaults.buttonColors(Color.White.copy(alpha = 0.16f), Color.White, Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.5f))
    FilledTonalButton(onClick, Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = label }, enabled, colors = colors, contentPadding = PaddingValues(horizontal = 10.dp)) {
        Icon(icon, null, Modifier.size(18.dp))
        Text(title, Modifier.padding(start = 6.dp), maxLines = 1)
    }
}

// Children

/** One child: how much of the book is done, the last seven days, and what to do next. */
@Composable
private fun ChildCard(one: HomeModel.OfChild, day: LocalDate, open: () -> Unit, start: (QaidaLessonPlan) -> Unit, plan: () -> Unit) = DauraCard {
    val child = one.child
    val progress = one.progress
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open ${child.firstName}’s Qaida", onClick = open), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        ProgressRing(progress.doneCount / 27f, Daura.colors.green, Modifier.size(56.dp).clearAndSetSemantics { contentDescription = "${progress.doneCount} of 27 lessons completed" }, 4.dp) {
            Icon(child.icon, null, Modifier.size(28.dp), tint = when (child.relation) { Relation.Son -> Tints.blue; Relation.Daughter -> Tints.pink; null -> Daura.colors.muted })
        }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(child.firstName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
                if (progress.streak > 1) Row(Modifier.clearAndSetSemantics { contentDescription = "${progress.streak} days in a row" }, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LocalFireDepartment, null, Modifier.size(16.dp), tint = Tints.orange)
                    Text("${progress.streak}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Tints.orange)
                }
            }
            Text(progress.current?.let { "Lesson ${it.number} of 27 · ${it.english}" } ?: "Qaida complete!", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
        }
        Forward()
    }
    HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Daura.colors.line)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Week(progress, day) }
        when (val today = one.today) {
            is QaidaToday.Lesson -> Button({ start(today.lesson) }, Modifier.semantics { contentDescription = "Start ${child.firstName}’s lesson" }) {
                Text(if (today.lesson.started?.isOpen() == true) "Continue" else if (today.late > 0) "Catch up" else "Start today’s")
            }
            is QaidaToday.Done -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = Daura.colors.green)
                Text("Done today", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.green)
            }
            is QaidaToday.Free -> Text("Next ${dayName(today.next.due?.day())}", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
            QaidaToday.Nothing -> FilledTonalButton(plan, Modifier.semantics { contentDescription = "Plan lessons for ${child.firstName}" }) { Text("Plan") }
        }
    }
}

/** The last seven days, today last: a filled dot for each day practised. */
@Composable
private fun Week(progress: QaidaProgress, today: LocalDate) = Row(
    Modifier.clearAndSetSemantics { contentDescription = "Practised on ${progress.week.count { it.second > 0 }} of the last 7 days" }, Arrangement.spacedBy(6.dp),
) {
    for ((day, seconds) in progress.week) Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(if (seconds > 0) Daura.colors.green else Daura.colors.line)
            .then(if (day == today && seconds == 0.0) Modifier.border(1.5.dp, Daura.colors.gold, CircleShape) else Modifier))
        Text(day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = if (day == today) Daura.colors.ink else Daura.colors.muted)
    }
}

// Progress

/** How much is learnt, the days in a row, and the last seven days. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProgressCard(state: HomeModel.State, open: () -> Unit) = DauraCard(onClick = open) {
    val progress = state.progress
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(progress.current?.let { "Lesson ${it.number} of 27" } ?: "Qaida complete!", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
        Text("${progress.doneCount} completed", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
        Forward()
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.spacedBy(2.dp)) {
        for (lesson in QaidaBook.lessons) Box(Modifier.weight(1f).heightIn(min = 8.dp).clip(CircleShape).background(
            if (progress.isDone(lesson.number)) Daura.colors.green else if (progress.current?.number == lesson.number) Daura.colors.gold else Daura.colors.line))
    }
    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Arrangement.spacedBy(8.dp)) {
        Stat("${progress.learnt}", "of ${state.book.all.size} learnt", Icons.Rounded.Verified, Daura.colors.green)
        Stat("${progress.streak}", if (progress.streak == 1) "day in a row" else "days in a row", Icons.Rounded.LocalFireDepartment, Tints.orange)
        Stat("${progress.minutesThisWeek}", "min this week", Icons.Rounded.Schedule, Daura.colors.gold)
    }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp).clearAndSetSemantics { contentDescription = "Practised on ${progress.week.count { it.second > 0 }} of the last 7 days" }) {
        for ((day, seconds) in progress.week) Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(if (seconds > 0) Daura.colors.green else Daura.colors.line.copy(alpha = 0.6f))
                .then(if (day == state.now.today && seconds == 0.0) Modifier.border(1.5.dp, Daura.colors.gold, CircleShape) else Modifier), Alignment.Center) {
                if (seconds > 0) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = Daura.colors.card)
            }
            Text(day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = if (day == state.now.today) Daura.colors.ink else Daura.colors.muted)
        }
    }
}

@Composable
private fun Stat(value: String, label: String, icon: ImageVector, color: Color) = Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = color)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
    }
    Note(label)
}

// Lessons

/** A lesson a parent made. The row opens it; the button starts it at once. */
@Composable
private fun LessonRow(state: HomeModel.State, lesson: QaidaLessonPlan, open: () -> Unit, play: () -> Unit) = DauraCard(onClick = open, padding = 12.dp) {
    val book = state.book
    val best = lesson.best
    val passed = lesson.passed
    val unfinished = book.unfinished(lesson)
    val canStart = book.canStart(lesson)
    val again = passed && unfinished == null
    // The child is chosen above, unless they are no longer on the list.
    val title = if (lesson.childID == null || state.now.who.all.any { it.id == lesson.childID }) book.topic(lesson) else book.name(lesson)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        ProgressRing((best?.score ?: 0.0).toFloat(), if (passed) Daura.colors.green else if (best == null) Daura.colors.goldDeep else scoreColor(best.score), Modifier.size(50.dp)) {
            if (best == null) Icon(if (lesson.isQuiz) Icons.Rounded.Checklist else Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(20.dp), tint = Daura.colors.goldDeep)
            else Text(percent(best.score), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (passed) Stars(best?.score ?: 0.0, 14.dp)
            book.arabic(lesson)?.let { ArabicLabel(it, size = 17.sp, color = Daura.colors.goldDeep) }
            Text(book.rangeText(lesson), style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
            Note(rowDetail(book, lesson, state.now.today))
        }
        IconButton(play, Modifier.size(48.dp), colors = if (again || !canStart) IconButtonDefaults.filledTonalIconButtonColors() else IconButtonDefaults.filledIconButtonColors(Daura.colors.gold, Color.White)) {
            Icon(if (!canStart) Icons.AutoMirrored.Rounded.KeyboardArrowRight else if (again) Icons.Rounded.Replay else Icons.Rounded.PlayArrow,
                if (!canStart) "Open $title" else if (unfinished != null) "Continue $title" else if (again) "Practise $title again" else "Start $title")
        }
    }
}

/** One line on how a lesson stands. */
internal fun rowDetail(book: QaidaBook, lesson: QaidaLessonPlan, today: LocalDate): String {
    book.unfinished(lesson)?.let {
        return "${if (it.kind == PracticeKind.Missed) "Missed ones: " else ""}${it.progress} · continue by ${it.expires.day().format(SHORT_DAY)}"
    }
    val pass = "pass at ${percent(lesson.minimum)}"
    val last = lesson.attempts.lastOrNull()?.date?.day() ?: return "Not started${if (lesson.isQuiz && lesson.due != null) " · due ${lesson.due!!.day().format(SHORT_DAY)}" else ""} · $pass"
    val count = lesson.fullAttempts.size
    return "$count ${if (count == 1) "attempt" else "attempts"} · last ${if (last == today) "today" else last.format(SHORT_DAY)} · $pass"
}
