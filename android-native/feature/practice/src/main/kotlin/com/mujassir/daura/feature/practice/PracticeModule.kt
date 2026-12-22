package com.mujassir.daura.feature.practice

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.coerceAtMost
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mujassir.daura.core.content.quran.Chapter
import com.mujassir.daura.core.data.lessons.LearningCard
import com.mujassir.daura.core.data.lessons.LearningOverview
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.design.EarlierContent
import com.mujassir.daura.core.design.LearningPlace
import com.mujassir.daura.core.design.LessonScreens
import com.mujassir.daura.core.design.ParentSettingContent
import com.mujassir.daura.core.design.QuizChoice
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow

// What Nazra and Hifz show in the screens of other features.

/** Today's card and the widgets. */
private class Overview(private val practice: QuranPractice, private val lessons: PracticeLessons) : LearningOverview {
    override val stage = practice.stage

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun card(): Flow<LearningCard> = combine(lessons.state(practice), lessons.people.who) { state, who -> state to who }.flatMapLatest { (state, who) ->
        val person = who.person
        val last = Settings.lastSurah.of(person)
        lessons.settings.flow(last).flatMapLatest { surah ->
            val chosen = PracticeSettings.ayat(practice, maxOf(1, surah)).of(person)
            combine(lessons.settings.flow(chosen), flow { emit(lessons.quran.text()) }) { ayat, text -> card(practice, state, text.chapter(surah), PracticeSettings.numbers(ayat).size) }
        }
    }.distinctUntilChanged()
}

/** [surah]: practised last in free practice; [ticked]: how many of its ayat are chosen. */
internal fun card(practice: QuranPractice, state: LessonsState, surah: Chapter?, ticked: Int): LearningCard {
    val stage = practice.stage
    fun make(title: String, detail: String, kind: LearningCard.State, progress: Float? = null, arabic: String? = null, used: Boolean = true) = LearningCard(stage, title, detail, kind, progress, arabic, used)
    return when (val today = state.today) {
        is QuranToday.Lesson -> make(
            today.lesson.title, if (today.late > 0) "${if (today.late == 1) "1 lesson" else "${today.late} lessons"} behind" else today.lesson.best?.let { "Try again · best ${percent(it.score)}" } ?: today.lesson.length,
            if (today.late > 0) LearningCard.State.Late else LearningCard.State.Lesson,
        )
        is QuranToday.Done -> make(today.lesson.title, "Done for today!", LearningCard.State.Done)
        is QuranToday.Free -> make("Day off", "Next: ${dayName(today.next.due, state.day)} · ${today.next.title}", LearningCard.State.Free)
        QuranToday.Nothing -> if (state.child != null || !state.canPlan) make(if (state.canPlan) "No lessons planned" else "No lesson today", if (state.canPlan) "Assign the next days in one go." else "Lessons a parent plans appear here.", LearningCard.State.Nothing, used = state.placed)
        else if (surah == null) make(stage.title, if (practice == QuranPractice.Hifz) "Recite a surah from memory" else "Listen to a reciter, then recite", LearningCard.State.Nothing, used = state.placed)
        else make("Continue ${surah.name}", if (practice == QuranPractice.Hifz) "Recite from memory" else "Listen, then recite", LearningCard.State.Nothing, if (practice == QuranPractice.Hifz && ticked > 0) (ticked.toFloat() / surah.ayat).coerceAtMost(1f) else null, surah.arabic)
    }
}

@Singleton internal class NazraOverview @Inject constructor(lessons: PracticeLessons) : LearningOverview by Overview(QuranPractice.Nazra, lessons)
@Singleton internal class HifzOverview @Inject constructor(lessons: PracticeLessons) : LearningOverview by Overview(QuranPractice.Hifz, lessons)

/** Where a child is in the Qur'an, for the children's pages and the quiz on what is known. */
internal class QuranPlace(private val practice: QuranPractice, private val lessons: PracticeLessons) : LearningPlace {
    override val stage = practice.stage
    override suspend fun beginning() = if (practice == QuranPractice.Hifz) "114:1" else "1:1"
    override fun placed(child: UUID): String? = lessons.store.now.track(practice, child).let { track -> track.surah?.let { "$it:${track.ayah ?: 1}" } }
    override fun place(child: UUID, at: String) { surahAyah(at)?.let { (surah, ayah) -> lessons.store.setStart(practice, surah, ayah, child) } }

    @Composable
    override fun Picker(at: String, onPick: (String) -> Unit) {
        val text by produceState(lessons.quran.textNow) { value = lessons.quran.text() }
        val now = text ?: return Line { Note("Loading the Qur’an…") }
        val (surah, ayah) = surahAyah(at) ?: if (practice == QuranPractice.Hifz) 114 to 1 else 1 to 1
        var open by rememberSaveable { mutableStateOf(false) }
        Column {
            ChoiceLine("Surah", "$surah. ${now.chapter(surah)?.name ?: "Surah $surah"}") { open = true }
            Hairline()
            AyahLine("Ayah", ayah, now.chapter(surah)?.ayat ?: 1) { onPick("$surah:$it") }
        }
        if (open) SurahSheet(lessons.quran, surah, { onPick("$it:1") }) { open = false }
    }

    @Composable
    override fun today(child: UUID): String {
        val all by lessons.store.state.collectAsStateWithLifecycle()
        val text by produceState("…", child, all) { value = lessons.ground(practice, child).let { "${it.name(it.lines.surahs[it.position])} · Ayah ${it.lines.ayahs[it.position]}" } }
        return text
    }

    override suspend fun before(child: Child) = lessons.earlier(practice, child.id)?.let { EarlierContent(it.name, ayatCount(it.count), it.count, it.ask) }
    override suspend fun makeQuiz(child: Child, choice: QuizChoice) {
        val earlier = lessons.earlier(practice, child.id) ?: return
        lessons.store.save(earlier.quiz(practice, child).copy(ask = choice.ask.coerceIn(1, earlier.count), minimum = choice.minimum, retries = choice.retries, camera = choice.camera, due = choice.due))
    }
}

/** `67:5`, if there is such a place. */
internal fun surahAyah(at: String): Pair<Int, Int>? {
    val parts = at.split(':').mapNotNull { it.toIntOrNull() }
    return if (parts.size == 2 && parts[0] in 1..114 && parts[1] >= 1) parts[0] to parts[1] else null
}

@Singleton internal class NazraPlace @Inject constructor(lessons: PracticeLessons) : LearningPlace by QuranPlace(QuranPractice.Nazra, lessons)
@Singleton internal class HifzPlace @Inject constructor(lessons: PracticeLessons) : LearningPlace by QuranPlace(QuranPractice.Hifz, lessons)

internal class CheckingSetting @Inject constructor(private val settings: AppSettings) : ParentSettingContent {
    override val which = "checking"
    @Composable override fun Content(onBack: () -> Unit) = TajweedRulesScreen(settings, modes = true, onBack)
}

internal class QuranLessonScreens @Inject constructor() : LessonScreens {
    override val kinds = QuranPractice.entries.map { it.key }.toSet()
    @Composable override fun Content(kind: String, id: String, attempt: String?, nav: NavController) = LessonScreen(attempt, nav)
}

@Module
@InstallIn(SingletonComponent::class)
internal interface PracticeModule {
    @Binds @IntoSet fun nazraOverview(it: NazraOverview): LearningOverview
    @Binds @IntoSet fun hifzOverview(it: HifzOverview): LearningOverview
    @Binds @IntoSet fun nazraPlace(it: NazraPlace): LearningPlace
    @Binds @IntoSet fun hifzPlace(it: HifzPlace): LearningPlace
    @Binds @IntoSet fun checking(it: CheckingSetting): ParentSettingContent
    @Binds @IntoSet fun screens(it: QuranLessonScreens): LessonScreens
}

@HiltViewModel
class CheckingModel @Inject constructor(val settings: AppSettings) : ViewModel()
