package com.mujassir.daura.core.content.prayer

import com.mujassir.daura.core.content.ContentFiles
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

@Serializable
data class Dua(val title: String, val category: String, val arabic: String, val translit: String, val meaning: String, val source: String, val times: String? = null) {
    val copied get() = "$arabic\n$meaning"
    val shared get() = "$title\n\n$arabic\n\n$meaning\n— $source"
    /** Its name in an id: "Entering the mosque" is entering-the-mosque. */
    val slug get() = title.lowercase().split(other).filter { it.isNotEmpty() }.joinToString("-")

    companion object {
        val categories = listOf("Morning & evening", "After salah", "Mosque", "Home", "Food", "Travel", "Sleep", "Knowledge", "From the Qur'an")
        private val other = Regex("[^a-z0-9]+")
    }
}

/** Looks in the title and the meaning, inside one category. */
fun List<Dua>.search(query: String, category: String?): List<Dua> = query.trim().let { words ->
    filter { (category == null || it.category == category) && (words.isEmpty() || it.title.contains(words, true) || it.meaning.contains(words, true)) }
}

/** The duas and the prayer book, read when first opened. */
@Singleton
class PrayerBooks @Inject constructor(private val files: ContentFiles) {
    private val lock = Mutex()
    private var duas: List<Dua>? = null
    /** What was read before, to draw the first frame with. */
    @Volatile var salahNow: SalahBook? = null
        private set

    private val learn = ConcurrentHashMap<LearnBook, LearnDuas>()
    fun learnNow(book: LearnBook): LearnDuas? = learn[book]
    suspend fun learn(book: LearnBook): LearnDuas = learn[book] ?: lock.withLock { learn[book] ?: files.json(book.file, LearnDuas.serializer()).also { learn[book] = it } }
    suspend fun learnDuas(): LearnDuas = learn(LearnBook.Duas)
    suspend fun duas(): List<Dua> = lock.withLock { duas ?: files.json("duas.json", ListSerializer(Dua.serializer())).also { duas = it } }
    suspend fun salah(): SalahBook = salahNow ?: lock.withLock {
        salahNow ?: run {
            val file = files.json("salah.json", SalahFile.serializer())
            val english = files.json("salah-en.json", MapSerializer(String.serializer(), String.serializer()))
            withContext(Dispatchers.Default) { SalahBook(file, english) }.also { salahNow = it }
        }
    }
}
