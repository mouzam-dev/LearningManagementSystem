package com.mujassir.daura.core.content.arabic

import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.data.people.Who
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.setting
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Reads the course that comes with the app. A unit's file is opened only when it is needed. */
@Singleton
class ArabicContent @Inject constructor(private val files: ContentFiles) {
    @Serializable private class Whole(val lessons: List<ArabicLesson>)
    private val reading = Mutex()
    /** What was read before, to draw the first frame with. */
    @Volatile var courseNow: ArabicCourse? = null
        private set

    suspend fun course(): ArabicCourse = courseNow ?: reading.withLock {
        courseNow ?: ArabicCourse(files.json("arabic/index.json", ListSerializer(ArabicUnit.serializer()))).also { courseNow = it }
    }

    suspend fun lessons(unit: String): List<ArabicLesson> = files.json("arabic/$unit.json", Whole.serializer()).lessons
    suspend fun lesson(place: ArabicPlace): ArabicLesson? = lessons(place.unit).firstOrNull { it.n == place.lesson }

    /** Every text of the course, for the search: some megabytes, so whoever asks keeps it only while it is needed. */
    suspend fun search(): ArabicSearch {
        val course = course()
        val all = course.units.associate { it.id to lessons(it.id) }
        return withContext(Dispatchers.Default) { ArabicSearch.of(course) { all.getValue(it) } }
    }
}

/** Learn Arabic is Myself's: a child's profile, also while a parent visits it, and a child's own device do not have it yet. */
val Who.hasArabicCourse: Boolean get() = !isChoosing && only == null

/** Progress in Learn Arabic. It stays on this device. */
@Singleton
class ArabicStore @Inject constructor(private val settings: AppSettings) {
    private val _progress = MutableStateFlow(
        try { json.decodeFromString(ArabicProgress.serializer(), settings[PROGRESS].ifEmpty { "{}" }) } catch (_: IllegalArgumentException) { ArabicProgress() },
    )
    val progress: StateFlow<ArabicProgress> = _progress

    fun opened() = change { it.copy(opened = true) }
    /** [book]: the course opens at the book of the lesson. */
    fun opened(place: ArabicPlace, book: Int?) {
        change { it.copy(last = place) }
        if (book != null) settings[BOOK] = book
    }
    fun finished(place: ArabicPlace, percent: Int, day: LocalDate = LocalDate.now()) = change { it.record(percent, place, day) }

    private fun change(edit: (ArabicProgress) -> ArabicProgress) = synchronized(this) {
        val before = _progress.value
        _progress.update(edit)
        if (_progress.value != before) settings[PROGRESS] = json.encodeToString(ArabicProgress.serializer(), _progress.value)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val PROGRESS = setting("arabic.progress", "").of(Who.MYSELF)
        /** The book shown on the course's first screen. */
        val BOOK = setting("arabic.book", 1).of(Who.MYSELF)
    }
}
