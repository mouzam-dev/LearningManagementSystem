package com.mujassir.daura.core.data.lessons

import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.people.Child
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** What Today and the widgets say about one place of learning, for whoever is using the app. */
data class LearningCard(
    val stage: Stage,
    /** Such as "Joined letters" or "Al-Mulk · Ayat 1–5"; what comes next, or where to go on. */
    val title: String,
    /** Such as "Page 3 · 10 words", "Done for today!" or "2 lessons behind". */
    val detail: String,
    val state: State,
    /** 0 to 1, for a progress bar; null for none. */
    val progress: Float? = null,
    val arabic: String? = null,
    /** Practised at least once, or planned. Today leaves out what nobody uses. */
    val used: Boolean = true,
) {
    enum class State { Lesson, Late, Done, Free, Nothing }
}

/** Each practice feature adds its own to a Hilt set (`@IntoSet`), so that Today needs to know none of them. */
interface LearningOverview {
    val stage: Stage
    fun card(): Flow<LearningCard>
    /**
     * One child's row on Today's Children card. null: Today says what it can tell from the lessons alone, which is all
     * there is to say for Nazra and Hifz. The Qaida knows its book, so it gives the lesson's name and the lessons done.
     */
    fun child(child: Child): Flow<ChildRow?> = flowOf(null)
}

/** How one child does in one place of learning. */
data class ChildRow(
    /** Such as "Today: 10 words · Joined letters" or "Lesson 3 · Joined letters". */
    val plan: String,
    /** Such as "4 of 21" or "Nazra Quran · 12 ayat passed". */
    val progressText: String,
    /** 0 to 1, for a bar beside [progressText]; null for none. */
    val progress: Float? = null,
    /** Seconds practised today. */
    val secondsToday: Double = 0.0,
    /** Days in a row with practice, up to today, or to yesterday while today has none yet. */
    val streak: Int = 0,
)
