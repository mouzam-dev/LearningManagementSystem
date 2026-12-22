package com.mujassir.daura.feature.qaida

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.HistoryTab
import com.mujassir.daura.core.data.lessons.QaidaLessonPlan
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.Stage
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
internal class HomeModel @Inject constructor(private val desk: QaidaDesk, private val saved: SavedStateHandle) : ViewModel() {
    class OfChild(val child: Child, val progress: QaidaProgress, val today: QaidaToday)

    class State(
        val now: QaidaDesk.Now, val child: Child?, val progress: QaidaProgress, val today: QaidaToday,
        /** The days ahead, earliest first. */
        val planned: List<QaidaLessonPlan>,
        /** Something says where the child is. Myself is not asked. */
        val placed: Boolean,
        /** The children who learn here, for a parent's Myself. */
        val family: List<OfChild>,
        /** For the list at the end. */
        val lessons: List<QaidaLessonPlan>,
    ) {
        val book get() = now.book
        val canPlan get() = now.who.canPlan
        val children = now.who.childrenIn(Stage.Qaida)
        /** For a parent, Myself is quick play and how the children do. Somebody learning alone keeps their own progress. */
        val isParent get() = child == null && children.isNotEmpty()
        /** The cover has nothing to play. */
        val page = maxOf(1, now.page)
    }

    val state: StateFlow<State?> = desk.now.map { now ->
        val child = now.who.child
        val today = now.today(child?.id)
        State(
            now, child, now.progress(child?.id), today, planned(now.lessons.lessons, child?.id),
            placed = child == null || now.lessons.track(child.id).start != null || now.of(child.id).any { it.quick == null },
            family = if (child == null) now.who.childrenIn(Stage.Qaida).map { OfChild(it, now.progress(it.id), now.today(it.id)) } else emptyList(),
            lessons = if (child == null) own(now.others) else history(now.book, now.of(child.id), now.today),
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Once for each visit: straight on with today's lesson. */
    fun takeQuick(): Boolean = (saved.get<Boolean>("gone") != true).also { saved["gone"] = true }

    fun show(child: UUID?) = desk.people.select(child)
    fun quick(title: String, marks: List<QaidaMark>): QaidaLessonPlan? = desk.quick(title, marks)
    fun dayOff(day: LocalDate) = desk.store.takeOff(day, desk.people.now.child?.id)
    fun catchUp() = desk.store.catchUp(desk.people.now.child?.id)
    fun delete(lesson: QaidaLessonPlan) { if (lesson.attempts.isEmpty()) desk.store.delete(lesson.id) }
    fun mark(number: Int, complete: Boolean) = desk.store.mark(number, complete, desk.people.now.child?.id)

    companion object {
        private fun newest(lesson: QaidaLessonPlan) = lesson.attempts.lastOrNull()?.date ?: lesson.due ?: lesson.created

        /** What a child was given and has reached, newest first. Later lessons are under "Coming up". */
        fun history(book: QaidaBook, lessons: List<QaidaLessonPlan>, today: LocalDate) = lessons
            .filter { it.quick == null && (it.isQuiz || HistoryTab.reached(it.due, today) || it.attempts.isNotEmpty() || book.unfinished(it) != null) }.sortedByDescending(::newest)

        /** Myself's lessons without a day, their quizzes, what they passed, and the lessons of a child who is no longer on the list. */
        fun own(lessons: List<QaidaLessonPlan>) = lessons.filter { it.passed || it.due == null || it.isQuiz || it.childID != null }
            .sortedWith(compareBy<QaidaLessonPlan> { HistoryTab.of(it.passed, it.due).ordinal }.thenByDescending(::newest))
    }
}

internal val QaidaLessonPlan.key get() = id.key
