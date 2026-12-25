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

/** A written translation, by its number at Quran.com. One with a [quranEnc] name comes from QuranEnc.com, and its number is the apps' own, from 9001. */
data class Translation(
    val id: Int, val language: String, val nativeLanguage: String, val translator: String, val nativeTranslator: String? = null, val rightToLeft: Boolean = false,
    val quranEnc: String? = null,
) {
    companion object {
        val offered = listOf(
            Translation(20, "English", "English", "Saheeh International"),
            Translation(203, "English", "English", "Al-Hilali & Khan"),
            Translation(234, "Urdu", "اردو", "Fateh Muhammad Jalandhari", "فتح محمد جالندھری", rightToLeft = true),
            Translation(54, "Urdu", "اردو", "Muhammad Junagarhi", "محمد جوناگڑھی", rightToLeft = true),
            Translation(9001, "Tamil", "தமிழ்", "Omar Sharif, abridged", "உமர் ஷரீப், சுருக்கம்", quranEnc = "tamil_omar_brief"),
            Translation(133, "Tamil", "தமிழ்", "Abdul Hameed Baqavi", "அப்துல் ஹமீத் பாகவி"),
        )
        fun find(id: Int) = offered.firstOrNull { it.id == id }
    }
}

/** The text of the translations, from Quran.com or QuranEnc.com. A surah is kept for good once it was read. */
@Singleton
class TranslationTexts @Inject constructor(@ApplicationContext context: Context, private val http: OkHttpClient, private val quran: QuranContent) {
    private val folder = File(context.noBackupFilesDir, "Translations")
    private val recent = LruCache<String, List<String>>(12)
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable private data class Answer(val translations: List<Item>) { @Serializable data class Item(val text: String) }
    @Serializable private data class EncAnswer(val result: List<Item>) { @Serializable data class Item(val translation: String) }

    fun now(surah: Int, translation: Int): List<String>? = recent["$translation-$surah"]

    /** The surah as kept on this phone. The first is ayah 1. */
    suspend fun saved(surah: Int, translation: Int): List<String>? = now(surah, translation) ?: withContext(Dispatchers.IO) {
        try { json.decodeFromString<List<String>>(file(surah, translation).readText()) } catch (_: IOException) { null } catch (_: SerializationException) { null }
    }?.also { recent.put("$translation-$surah", it) }

    /** The surah, from this phone or from where the translation is. */
    @Throws(IOException::class)
    suspend fun surah(surah: Int, translation: Int): List<String> = saved(surah, translation) ?: withContext(Dispatchers.IO) {
        val quranEnc = Translation.find(translation)?.quranEnc
        val url = if (quranEnc != null) "https://quranenc.com/api/v1/translation/sura/$quranEnc/$surah" else "https://api.quran.com/api/v4/quran/translations/$translation?chapter_number=$surah"
        val source = if (quranEnc != null) "QuranEnc.com" else "Quran.com"
        val answer = runInterruptible { http.newCall(Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) it.body.string() else throw BadDownload("$source answered ${it.code}") } }
        val texts = try {
            if (quranEnc != null) json.decodeFromString<EncAnswer>(answer).result.map { cleanEnc(it.translation) } else json.decodeFromString<Answer>(answer).translations.map { clean(it.text) }
        } catch (_: SerializationException) { throw BadDownload("The answer of $source could not be read") }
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
        private val encNotes = Regex("\\[\\d+]")
        /** Without footnote numbers and other tags. */
        fun clean(text: String) = text.replace(notes, "").replace(tags, "")
        /** QuranEnc.com writes a footnote's number as [1]. */
        fun cleanEnc(text: String) = text.replace(encNotes, "").trim()
    }
}
