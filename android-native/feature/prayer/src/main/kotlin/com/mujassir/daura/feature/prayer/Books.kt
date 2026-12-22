package com.mujassir.daura.feature.prayer

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.mujassir.daura.core.data.json.DauraJson
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

@Serializable
data class Dua(val title: String, val category: String, val arabic: String, val translit: String, val meaning: String, val source: String, val times: String? = null) {
    val copied get() = "$arabic\n$meaning"
    val shared get() = "$title\n\n$arabic\n\n$meaning\n— $source"

    companion object {
        val categories = listOf("Morning & evening", "After salah", "Mosque", "Home", "Food", "Travel", "Sleep", "Knowledge", "From the Qur'an")
    }
}

/** Looks in the title and the meaning, inside one category. */
fun List<Dua>.search(query: String, category: String?): List<Dua> = query.trim().let { words ->
    filter { (category == null || it.category == category) && (words.isEmpty() || it.title.contains(words, true) || it.meaning.contains(words, true)) }
}

/** The prayer book: its chapters, and the blocks of each printed page. */
@Serializable
data class SalahBook(val chapters: List<Chapter>, val pages: Map<String, Page>) {
    /** [pages]: the first and the last. Two chapters can share a page, which then shows in both. */
    @Serializable data class Chapter(val id: Int, val ur: String, val roman: String, val pages: List<Int>)
    @Serializable data class Page(val roman: List<Block>)
    /** In these blocks [ur] is Urdu in Latin letters. */
    @Serializable data class Block(val t: String, val ur: String? = null, val ar: String? = null, val roman: String? = null, val file: String? = null)

    fun blocks(chapter: Chapter): List<Block> = (chapter.pages.first()..chapter.pages.last()).flatMap { pages[it.toString()]?.roman.orEmpty() }
}

/** Without the tags for colour and weight. */
internal fun plain(text: String) = text.replace(tags, "")
private val tags = Regex("<[^>]+>")

/** The duas and the prayer book, read when first opened. */
@Singleton
class Books @Inject constructor(@ApplicationContext private val context: Context) {
    private val lock = Mutex()
    private var duas: List<Dua>? = null
    private var salah: SalahBook? = null
    private val pictures = LruCache<String, ImageBitmap>(6)

    suspend fun duas(): List<Dua> = lock.withLock { duas ?: read("duas.json", ListSerializer(Dua.serializer())).also { duas = it } }
    suspend fun salah(): SalahBook = lock.withLock { salah ?: read("salah.json", SalahBook.serializer()).also { salah = it } }

    private suspend fun <T> read(name: String, serializer: DeserializationStrategy<T>): T = withContext(Dispatchers.IO) {
        context.assets.open(name).bufferedReader().use { DauraJson.decodeFromString(serializer, it.readText()) }
    }

    /** Width by height of each picture, so that the page does not jump when they appear. */
    suspend fun shapes(files: Set<String>): Map<String, Float> = withContext(Dispatchers.IO) {
        files.mapNotNull { file ->
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching { open(file).use { BitmapFactory.decodeStream(it, null, size) } }
            if (size.outWidth > 0 && size.outHeight > 0) file to size.outWidth.toFloat() / size.outHeight else null
        }.toMap()
    }

    fun ready(file: String): ImageBitmap? = pictures[file]
    suspend fun picture(file: String): ImageBitmap? = pictures[file] ?: withContext(Dispatchers.IO) {
        runCatching { open(file).use(BitmapFactory::decodeStream) }.getOrNull()?.asImageBitmap()?.also { pictures.put(file, it) }
    }

    /** The book names them .png, and they are kept as .jpg. */
    private fun open(file: String): InputStream = context.assets.open("salah/${file.substringBeforeLast('.')}.jpg")
}
