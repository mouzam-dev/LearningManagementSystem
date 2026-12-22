package com.mujassir.daura.core.content.quran

import android.content.Context
import android.util.LruCache
import com.mujassir.daura.core.data.net.BadDownload
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** A written translation, by its number at Quran.com. */
data class Translation(
    val id: Int, val language: String, val nativeLanguage: String, val translator: String, val nativeTranslator: String? = null, val rightToLeft: Boolean = false,
) {
    companion object {
        val offered = listOf(
            Translation(20, "English", "English", "Saheeh International"),
            Translation(203, "English", "English", "Al-Hilali & Khan"),
            Translation(234, "Urdu", "اردو", "Fateh Muhammad Jalandhari", "فتح محمد جالندھری", rightToLeft = true),
            Translation(54, "Urdu", "اردو", "Muhammad Junagarhi", "محمد جوناگڑھی", rightToLeft = true),
        )
        fun find(id: Int) = offered.firstOrNull { it.id == id }
    }
}

/** The text of the translations, from Quran.com. A surah is kept for good once it was read. */
@Singleton
class TranslationTexts @Inject constructor(@ApplicationContext context: Context, private val http: OkHttpClient, private val quran: QuranContent) {
    private val folder = File(context.noBackupFilesDir, "Translations")
    private val recent = LruCache<String, List<String>>(12)
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable private data class Answer(val translations: List<Item>) { @Serializable data class Item(val text: String) }

    fun now(surah: Int, translation: Int): List<String>? = recent["$translation-$surah"]

    /** The surah as kept on this phone. The first is ayah 1. */
    suspend fun saved(surah: Int, translation: Int): List<String>? = now(surah, translation) ?: withContext(Dispatchers.IO) {
        try { json.decodeFromString<List<String>>(file(surah, translation).readText()) } catch (_: IOException) { null } catch (_: SerializationException) { null }
    }?.also { recent.put("$translation-$surah", it) }

    /** The surah, from this phone or from Quran.com. */
    @Throws(IOException::class)
    suspend fun surah(surah: Int, translation: Int): List<String> = saved(surah, translation) ?: withContext(Dispatchers.IO) {
        val request = Request.Builder().url("https://api.quran.com/api/v4/quran/translations/$translation?chapter_number=$surah").build()
        val answer = runInterruptible { http.newCall(request).execute().use { if (it.isSuccessful) it.body.string() else throw BadDownload("Quran.com answered ${it.code}") } }
        val texts = try { json.decodeFromString<Answer>(answer).translations.map { clean(it.text) } } catch (_: SerializationException) { throw BadDownload("Quran.com's answer could not be read") }
        if (texts.size != quran.text().chapter(surah)?.ayat) throw BadDownload("The translation is not complete")
        val file = file(surah, translation)
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        part.writeText(json.encodeToString(texts))
        part.renameTo(file)
        texts
    }.also { recent.put("$translation-$surah", it) }

    private fun file(surah: Int, translation: Int) = File(folder, "$translation/$surah.json")

    companion object {
        private val notes = Regex("<sup[^>]*>.*?</sup>")
        private val tags = Regex("<[^>]+>")
        /** Without footnote numbers and other tags. */
        fun clean(text: String) = text.replace(notes, "").replace(tags, "")
    }
}
