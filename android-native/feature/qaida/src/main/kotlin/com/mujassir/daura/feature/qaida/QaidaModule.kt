package com.mujassir.daura.feature.qaida

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaContent
import com.mujassir.daura.core.data.lessons.ChildRow
import com.mujassir.daura.core.data.lessons.LearningCard
import com.mujassir.daura.core.data.lessons.LearningOverview
import com.mujassir.daura.core.data.lessons.QaidaLessonPlan
import com.mujassir.daura.core.data.lessons.QaidaLessonStore
import com.mujassir.daura.core.data.lessons.QaidaQuiz
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.design.EarlierContent
import com.mujassir.daura.core.design.LearningPlace
import com.mujassir.daura.core.design.LessonScreens
import com.mujassir.daura.core.design.ParentSettingContent
import com.mujassir.daura.core.design.QuizChoice
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.util.UUID
import javax.inject.Inject
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

@Module
@InstallIn(SingletonComponent::class)
internal interface QaidaModule {
    @Binds @IntoSet fun overview(it: QaidaOverview): LearningOverview
    @Binds @IntoSet fun place(it: QaidaPlace): LearningPlace
    @Binds @IntoSet fun setup(it: QaidaSetupSetting): ParentSettingContent
    @Binds @IntoSet fun lessons(it: QaidaLessonScreens): LessonScreens
}

internal class QaidaLessonScreens @Inject constructor() : LessonScreens {
    override val kinds = setOf(Stage.Qaida.key)
    @Composable override fun Content(kind: String, id: String, attempt: String?, nav: NavController) = QaidaLessonContent(attempt, nav)
}

internal class QaidaSetupSetting @Inject constructor() : ParentSettingContent {
    override val which = "lessons"
    @Composable override fun Content(onBack: () -> Unit) = LessonSetupScreen(onBack)
}

/** What Today and the widgets say about the Qaida. */
internal class QaidaOverview @Inject constructor(private val desk: QaidaDesk) : LearningOverview {
    override val stage = Stage.Qaida

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun card(): Flow<LearningCard> = desk.people.who.map { it.person }.distinctUntilChanged()
        .flatMapLatest { person -> combine(desk.now, desk.settings.flow(Settings.qaidaStarted.of(person))) { now, started -> card(now, started) } }.distinctUntilChanged().flowOn(Dispatchers.Default)

    override fun child(child: Child): Flow<ChildRow?> = desk.now.map { row(it, child.id) }.distinctUntilChanged().flowOn(Dispatchers.Default)

    companion object {
        fun card(now: QaidaDesk.Now, started: Boolean): LearningCard {
            val book = now.book
            val child = now.who.child?.id
            val progress = now.progress(child)
            val done = progress.doneCount / QaidaBook.lessons.size.toFloat()
            fun of(lesson: QaidaLessonPlan, detail: String, state: LearningCard.State) = LearningCard(Stage.Qaida, book.topic(lesson), detail, state, done, book.arabic(lesson))
            return when (val today = now.today(child)) {
                is QaidaToday.Lesson -> {
                    val items = book.items(today.lesson)
                    if (today.late > 0) of(today.lesson, "${today.late} ${if (today.late == 1) "lesson" else "lessons"} behind", LearningCard.State.Late)
                    else of(today.lesson, book.unfinished(today.lesson)?.let { "Continue · ${it.progress}" } ?: "${QaidaBook.describe(items)} · ~${QaidaBook.minutes(items, today.lesson.repeats)} min", LearningCard.State.Lesson)
                }
                is QaidaToday.Done -> of(today.lesson, "Done for today! · ${percent(today.lesson.best?.score ?: 0.0)}", LearningCard.State.Done)
                is QaidaToday.Free -> of(today.next, "Day off · next ${dayName(today.next.due?.let { it.atZone(java.time.ZoneId.systemDefault()).toLocalDate() }, now.today)}", LearningCard.State.Free)
                QaidaToday.Nothing -> {
                    val page = maxOf(1, now.page)
                    val lesson = book.lessonOn(page)
                    LearningCard(Stage.Qaida, lesson?.english ?: "Noorani Qaida", "Page $page of ${QaidaBook.LAST_PAGE}", LearningCard.State.Nothing, done, lesson?.arabic, used = started || progress.days > 0)
                }
            }
        }

        fun row(now: QaidaDesk.Now, child: UUID): ChildRow {
            val book = now.book
            val progress = now.progress(child)
            fun of(lesson: QaidaLessonPlan) = "${QaidaBook.describe(book.items(lesson))} · ${book.topic(lesson)}"
            val plan = when (val today = now.today(child)) {
                is QaidaToday.Lesson -> if (today.late > 0) "${today.late} ${if (today.late == 1) "lesson" else "lessons"} behind · ${book.topic(today.lesson)}" else "Today: ${of(today.lesson)}"
                is QaidaToday.Done -> "Done today: ${of(today.lesson)}"
                is QaidaToday.Free -> "Day off · next: ${of(today.next)}"
                QaidaToday.Nothing -> progress.current?.let { "Lesson ${it.number} · ${it.english}" } ?: "Qaida complete!"
            }
            return ChildRow(plan, "${progress.doneCount} of ${QaidaBook.lessons.size}", progress.doneCount / QaidaBook.lessons.size.toFloat(), progress.week.last().second, progress.streak)
        }
    }
}

/** Where a child is in the Qaida: the id of the first letter or word not learnt yet. */
internal class QaidaPlace @Inject constructor(private val content: QaidaContent, private val store: QaidaLessonStore) : LearningPlace {
    override val stage = Stage.Qaida
    override suspend fun beginning() = content.book().all.first().id
    override fun placed(child: UUID) = store.now.track(child).start
    override fun place(child: UUID, at: String) = store.setStart(at, content.loaded?.mark(at)?.page, child)

    @Composable override fun Picker(at: String, onPick: (String) -> Unit) { rememberBook()?.let { MarkLine("Today at", it, at, onChoose = onPick) } }

    @Composable override fun today(child: UUID): String {
        val book = rememberBook() ?: return "…"
        val state by store.state.collectAsStateWithLifecycle()
        if (!state.loaded) return "…"
        val mark = book.all[book.position(state.lessons, state.track(child), child)]
        return "Page ${mark.page} · ${book.lessonOf(mark)?.english.orEmpty()}"
    }

    override suspend fun before(child: Child): EarlierContent? {
        store.awaitLoaded()
        return content.book().earlier(store.now.lessons, placed(child.id), child.id)
    }

    override suspend fun makeQuiz(child: Child, choice: QuizChoice) {
        val book = content.book()
        store.awaitLoaded()
        val place = placed(child.id)?.let(book::place) ?: return
        if (place == 0) return
        store.save(QaidaLessonPlan(child = child.name, childID = child.id, from = book.all.first().id, to = book.all[place - 1].id, repeats = 1, tries = 1, minimum = choice.minimum, due = choice.due, own = true,
            quiz = QaidaQuiz(min(choice.ask, place), choice.retries, choice.camera)))
    }
}
