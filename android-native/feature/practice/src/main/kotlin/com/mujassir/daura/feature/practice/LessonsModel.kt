package com.mujassir.daura.feature.practice

import androidx.compose.runtime.key
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.HistoryTab
import com.mujassir.daura.core.data.lessons.QuranAttempt
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.QuranQuiz
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.people.Who
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.design.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

// The screens only this feature opens.
@Serializable internal data class PlanRoute(val practice: String, val child: String? = null)
@Serializable internal data class PlaceRoute(val practice: String, val child: String? = null)
/** Makes a lesson, or changes [lesson]. */
@Serializable internal data class EditRoute(val practice: String, val child: String? = null, val lesson: String? = null)
@Serializable internal data class RunRoute(val lesson: String, /** Only the ayat missed last time. */ val missed: Boolean = false)
@Serializable internal data class NewQuizRoute(val practice: String, val child: String? = null)
@Serializable internal data class QuizRoute(val id: String)
@Serializable internal data class QuizRunRoute(val id: String)
@Serializable internal data class ReviewRoute(val lesson: String, val attempt: String)

internal fun uuid(text: String?): UUID? = text?.let { runCatching { UUID.fromString(it) }.getOrNull() }
internal val QuranLessonPlan.route get() = Routes.Lesson(practice.key, id.key)
internal fun QuranLessonPlan.route(attempt: QuranAttempt) = Routes.Lesson(practice.key, id.key, attempt.id.key)

/** The one practising in a place of learning: a child chosen elsewhere who does not learn here gives way to Myself. */
internal fun Who.childIn(stage: Stage): Child? = child?.takeIf { isChildView || stage in it.places }

/** Everything the lessons page of one person shows. */
data class LessonsState(
    val loaded: Boolean = false, val child: Child? = null, val canPlan: Boolean = false, val today: QuranToday = QuranToday.Nothing, /** Where they are is known. */ val placed: Boolean = false,
    val next: QuranLessonPlan? = null, val revision: Revision = Revision(emptyList(), null), val ahead: List<Ahead> = emptyList(), val hasPlan: Boolean = false,
    val progress: QuranProgress = QuranProgress(0, emptyList(), 0), val history: Map<HistoryTab, List<QuranLessonPlan>> = emptyMap(),
    val quizzes: List<QuizRow> = emptyList(), val day: LocalDate = LocalDate.now(),
)
data class QuizRow(val quiz: QuranQuiz, val passed: Boolean, val best: Double?, val left: Int)

/** The lessons of whoever is practising. Worked out off the main thread. */
@Singleton
class PracticeLessons @Inject constructor(val store: QuranLessonStore, val people: People, val book: LineBook, val quran: QuranContent, val settings: AppSettings) {
    /** Another day may begin while a screen is open. */
    private val day = flow { while (true) { emit(LocalDate.now()); delay(60_000) } }.distinctUntilChanged()

    fun state(practice: QuranPractice): Flow<LessonsState> = combine(store.state, people.who, day) { all, who, today ->
        val child = who.childIn(practice.stage)
        // On a child's device nothing of Myself may show, even before the child's name has come.
        if (!all.loaded || who.isChildView && child == null) return@combine LessonsState(loaded = all.loaded, canPlan = false, day = today)
        val known = who.all.map { it.id }.toSet()
        val lessons = Planning.lessons(all, practice, child?.id, known)
        val planned = Planning.planned(lessons, child?.id)
        val now = Planning.today(lessons, practice, child?.id, today)
        LessonsState(
            true, child, who.canPlan, now, all.track(practice, child?.id).surah != null || lessons.isNotEmpty(), planned.firstOrNull(),
            if (practice == QuranPractice.Hifz) Planning.revision(lessons, today) else Revision(emptyList(), null),
            Planning.ahead(planned, (now as? QuranToday.Lesson)?.lesson?.id, today), planned.isNotEmpty(), Planning.progress(lessons, today), Planning.history(lessons, today),
            Planning.quizzes(all, practice, child?.id, known).map { QuizRow(it, all.passed(it), all.best(it), all.left(it)) }, today,
        )
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    /** What a child is taken to know before their place, unless a quiz covers just that already. */
    suspend fun earlier(practice: QuranPractice, child: UUID): Quizzes.Earlier? {
        store.awaitLoaded()
        val track = store.now.track(practice, child)
        val surah = track.surah ?: return null
        val lines = book.lines(QuranPractice.Nazra)
        val text = quran.text()
        return withContext(Dispatchers.Default) {
            Quizzes.earlier(practice, surah, track.ayah ?: 1, lines) { text.chapter(it)?.name ?: "Surah $it" }?.takeIf { !Quizzes.isMade(it, store.now.quizzes, practice, child) }
        }
    }

    /** The lines of a practice and the names of the surahs, with where the person is. */
    suspend fun ground(practice: QuranPractice, child: UUID?): Ground {
        store.awaitLoaded()
        val lines = book.lines(practice)
        val text = quran.text()
        val known = people.now.all.map { it.id }.toSet()
        return withContext(Dispatchers.Default) { Ground(practice, lines, text, Planning.position(lines, Planning.lessons(store.now, practice, child, known), store.now.track(practice, child), child)) }
    }
}

/** What planning works on. [position]: where new lessons go on from. */
class Ground(val practice: QuranPractice, val lines: QuranLines, val text: QuranText, val position: Int) {
    fun name(surah: Int) = text.chapter(surah)?.name ?: "Surah $surah"
    fun ayat(surah: Int) = text.chapter(surah)?.ayat ?: 1
    fun length(surah: Int, from: Int, to: Int, repeats: Int): String {
        val range = lines.place(surah, from)..lines.place(surah, maxOf(from, to))
        val size = QuranLines.describe(lines.lines(range))
        return if (practice == QuranPractice.Hifz) size else "$size · about ${lines.minutes(range, repeats)} min"
    }
}

@HiltViewModel
class LessonsViewModel @Inject constructor(private val lessons: PracticeLessons) : ViewModel() {
    private var showing: StateFlow<LessonsState>? = null
    /** Always asked with the same practice by one screen. */
    fun state(practice: QuranPractice) = showing ?: lessons.state(practice).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LessonsState()).also { showing = it }
    fun takeOff(day: LocalDate, practice: QuranPractice, child: UUID?) = lessons.store.takeOff(day, practice, child)
    fun catchUp(practice: QuranPractice, child: UUID?) = lessons.store.catchUp(practice, child)
    fun delete(lesson: QuranLessonPlan) = lessons.store.delete(lesson.id)
}
