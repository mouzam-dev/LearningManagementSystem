package com.mujassir.daura.feature.qaida

import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaContent
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.lessons.QaidaLessonPlan
import com.mujassir.daura.core.data.lessons.QaidaLessonSetup
import com.mujassir.daura.core.data.lessons.QaidaLessonStore
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Who
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.data.settings.setting
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** The book, the lessons, the settings and the person together: what every screen of the Qaida starts from. */
@Singleton
internal class QaidaDesk @Inject constructor(val content: QaidaContent, val store: QaidaLessonStore, val people: People, val settings: AppSettings) {
    /** Everything the lessons' screens show at one moment. */
    data class Now(val book: QaidaBook, val who: Who, val lessons: QaidaLessonStore.State, val defaults: QaidaLessonSetup, val today: LocalDate, val page: Int) {
        fun of(child: UUID?) = lessons.lessons.filter { it.childID == child }
        fun progress(child: UUID?) = QaidaProgress(book, of(child), lessons.track(child), today)
        fun today(child: UUID?) = todayOf(lessons.lessons, child, today)
        /** Lessons made for Myself, with those of a child who is no longer on the list. No quick practices. */
        val others get() = lessons.lessons.filter { lesson -> lesson.quick == null && who.all.none { it.id == lesson.childID } }
    }

    /** Changes at midnight, and when the clock or the time zone is changed, for as long as a screen shows it. */
    private val days: Flow<LocalDate> = flow { while (true) { emit(LocalDate.now()); delay(20_000) } }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val whoAndPage = people.who.flatMapLatest { who -> settings.flow(Settings.qaidaPage.of(who.person)).map { who to it } }

    val now: Flow<Now> = flow {
        val book = content.book()
        store.awaitLoaded()
        emitAll(combine(whoAndPage, store.state.filter { it.loaded }, settings.flow(SETUP), days) { (who, page), lessons, setup, day ->
            Now(book, who, lessons, read(setup), day, page(who, lessons, page))
        })
    }.flowOn(Dispatchers.Default)

    // Lesson Setup

    val defaults: QaidaLessonSetup get() = read(settings[SETUP])

    private fun read(text: String): QaidaLessonSetup =
        if (text.isEmpty()) QaidaLessonSetup() else runCatching { DauraJson.decodeFromString(QaidaLessonSetup.serializer(), text) }.getOrDefault(QaidaLessonSetup())

    /** The setup for every lesson without its own. Lessons that follow it and were never begun change too. */
    fun setDefaults(setup: QaidaLessonSetup) {
        if (!people.now.canPlan) return
        settings[SETUP] = DauraJson.encodeToString(QaidaLessonSetup.serializer(), setup)
        if (!store.now.loaded) return
        store.save(store.now.lessons.filter { it.own == false && it.attempts.isEmpty() && it.started == null && it.setup != setup }.map { it.with(setup) })
    }

    // The page

    /**
     * Where somebody is reading. Whoever uses the app has a page of their own, which Today shows too. A child a parent has
     * chosen is on the page of their track.
     */
    fun page(): Int = page(people.now, store.now, settings[own])

    private fun page(who: Who, lessons: QaidaLessonStore.State, own: Int): Int {
        val child = who.child?.id ?: return own.coerceIn(0, QaidaBook.LAST_PAGE)
        return (lessons.track(child).page ?: if (who.only == child) own else 1).coerceIn(0, QaidaBook.LAST_PAGE)
    }

    private val own get() = Settings.qaidaPage.of(people.now.person)

    fun remember(page: Int) {
        val child = people.now.child?.id
        if (child == people.now.only) settings[own] = page
        store.remember(page, child)
    }

    fun opened() { settings[Settings.qaidaStarted.of(people.now.person)] = true }

    // Making

    /** A practice of these items without making a lesson. Its results count, and no recordings are kept. */
    fun quick(title: String, marks: List<QaidaMark>): QaidaLessonPlan? {
        if (marks.isEmpty() || !store.now.loaded) return null
        val child = people.now.child
        return store.quick(QaidaLessonPlan(child = child?.name.orEmpty(), childID = child?.id, from = marks.first().id, to = marks.last().id, quick = title, chosen = marks.map { it.id }))
    }

    private companion object { val SETUP = setting("qaida-setup", "") }
}
