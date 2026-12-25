package com.mujassir.daura.core.design

import kotlinx.serialization.Serializable

/**
 * Every screen that one feature opens in another. A feature registers its screens with an extension on
 * `NavGraphBuilder` that the app calls for each tab, so a screen opens on top of whichever tab asked for it. Screens
 * that only their own feature opens have routes of their own, in the feature.
 */
object Routes {
    // The first screen of each tab.
    @Serializable data object Today
    @Serializable data object Quran
    @Serializable data object Learn
    /** Ask AI; Search for a child. */
    @Serializable data object Ask
    @Serializable data object Settings

    // Qur'an
    /** 0: the last place read. */
    @Serializable data class FlowingReader(val surah: Int = 0, val ayah: Int = 0, /** Where the recitation is or was: the reading place stays. */ val listening: Boolean = false, /** At once in Reading Mode, where reading stopped. */ val reading: Boolean = false)
    /** [kind]: `15`, `16` or `madinah`. [page] 0: the last page read. [verse]: a verse index from 0, or -1. */
    @Serializable data class Mushaf(val kind: String, val page: Int = 0, val verse: Int = -1, val listening: Boolean = false, val reading: Boolean = false)
    @Serializable data object OfflineRecitations
    /** The switch for tajweed colours, whose colours, and what each means. */
    @Serializable data object TajweedColours

    // Practice. [quick]: go straight on with today's lesson, if there is one.
    @Serializable data class Qaida(val quick: Boolean = false)
    /** A page of the Qaida to read. [page] -1: the one last read. */
    @Serializable data class QaidaPage(val page: Int = -1, val play: Boolean = false)
    @Serializable data class Nazra(val surah: Int = 0, val ayah: Int = 0, val lessons: Boolean = false)
    @Serializable data class Hifz(val surah: Int = 0, val ayah: Int = 0, val lessons: Boolean = false)
    /** Lesson Setup: the defaults of Qaida lessons. */
    @Serializable data object LessonSetup
    /** The tajweed rules that are checked. */
    @Serializable data object RecitationChecking
    /** One lesson's page, by its id and kind (`qaida`, `nazra`, `hifz`); with an attempt, that result. */
    @Serializable data class Lesson(val kind: String, val id: String, val attempt: String? = null)

    // Prayer and Learn
    /** Prayer times. They open from Today. */
    @Serializable data object Prayer
    @Serializable data object Tracker
    @Serializable data object Qibla
    /** [query]: a search already made, to show one dua. */
    @Serializable data class Duas(val query: String = "")
    @Serializable data object LearnDuas
    /** A set of duas; "quran": all that are from the Qur'an. */
    @Serializable data class LearnDuaSet(val set: String)
    @Serializable data class LearnDua(val id: String, val quranOnly: Boolean = false)
    @Serializable data object LearnHadith
    @Serializable data class HadithSet(val set: String)
    @Serializable data class OneHadith(val id: String)
    /** One of the six hadith books: its chapters. */
    @Serializable data class HadithBook(val book: Int)
    /** [hadith]: the one to begin at. 0: the first. */
    @Serializable data class HadithChapter(val chapter: Int, val hadith: Int = 0)
    @Serializable data object LearnSalah
    @Serializable data class SalahChapter(val id: Int)
    /** [id]: the place of its first passage, as in `SalahTopic`. */
    @Serializable data class SalahLesson(val id: String)
    /** The course of four books. Only where `Who.hasArabicCourse`. */
    @Serializable data object LearnArabic
    @Serializable data class ArabicUnit(val unit: String)
    /** [part]: words, dialogue and so on, or empty for the first. */
    @Serializable data class ArabicLesson(val unit: String, val lesson: Int, val part: String = "")

    // People
    @Serializable data object AccountSetup
    /** Adds a child (null) or changes one. */
    @Serializable data class EditChild(val id: String? = null)
    /** A parent's setting opened from a child's profile, behind the parent's check: `account`, `lessons`, `checking`. */
    @Serializable data class ParentSetting(val which: String)
    /** Connect this device with a parent's code. */
    @Serializable data class Pair(val code: String = "")
    /** A tapped "finished a lesson" alert: fetches the result if it is not here yet, then goes on to [Lesson]. */
    @Serializable data class FinishedLesson(val kind: String, val lesson: String, val attempt: String? = null)
    /** After a child is added past the beginning of a place: offers quizzes on what is known. */
    @Serializable data class EarlierQuiz(val child: String, val stages: String)
}

/** Links into the app: `daura://…`. */
object Links {
    const val SCHEME = "daura"
    fun to(place: String) = "$SCHEME://$place"
}
