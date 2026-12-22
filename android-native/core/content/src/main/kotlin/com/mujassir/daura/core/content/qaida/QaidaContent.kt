package com.mujassir.daura.core.content.qaida

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.data.db.AppScope
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer

/** The Qaida's book and its pictures, read when they are first needed and then kept. */
@Singleton
class QaidaContent @Inject constructor(private val files: ContentFiles, @AppScope scope: CoroutineScope) {
    private val reading: Deferred<QaidaBook> = scope.async(start = CoroutineStart.LAZY) {
        QaidaBook(files.json("qaida-marks.json", ListSerializer(QaidaMark.serializer()))).also { loaded = it }
    }

    /** The book, once somebody has asked for it. */
    @Volatile var loaded: QaidaBook? = null
        private set

    suspend fun book(): QaidaBook = loaded ?: reading.await()

    private val pages = object : LruCache<Int, Bitmap>(PAGE_BYTES) { override fun sizeOf(key: Int, value: Bitmap) = value.byteCount }
    private val glyphs = object : LruCache<String, Bitmap>(GLYPH_BYTES) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }
    private val small = ConcurrentHashMap<Int, Bitmap>()
    private val decoding = Mutex()

    /** A page at its full size, if it is in memory. */
    fun pageNow(page: Int): Bitmap? = pages[page]

    /** A page picture, 0 for the cover. */
    suspend fun page(page: Int): Bitmap = pages[page] ?: decoding.withLock {
        pages[page] ?: withContext(Dispatchers.IO) {
            val bytes = files.bytes(name(page))
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size).also { it.prepareToDraw(); pages.put(page, it) }
        }
    }

    fun thumbnailNow(page: Int): Bitmap? = small[page]

    /** A small picture of a page, for lists. */
    suspend fun thumbnail(page: Int): Bitmap = small[page] ?: withContext(Dispatchers.IO) {
        val bytes = files.bytes(name(page))
        val whole = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = 4 })
        Bitmap.createScaledBitmap(whole, SMALL, SMALL * QaidaBook.HEIGHT / QaidaBook.WIDTH, true).also { small[page] = it }
    }

    fun glyphNow(mark: QaidaMark, box: Int = 0): Bitmap? = glyphs["${mark.id}/$box"]

    /** The mark cut out of its page, clean and large. [box]: some marks have two. null when it has no such box. */
    suspend fun glyph(mark: QaidaMark, box: Int = 0): Bitmap? {
        val key = "${mark.id}/$box"
        glyphs[key]?.let { return it }
        val place = mark.boxes.getOrNull(box) ?: return null
        val page = page(mark.page)
        return withContext(Dispatchers.Default) {
            val (left, top, width, height) = QaidaGlyph.place(place, page.width, page.height) ?: return@withContext null
            val pixels = IntArray(width * height)
            page.getPixels(pixels, 0, width, left, top, width, height)
            QaidaGlyph.withoutLines(pixels, width, height)
            val large = QaidaGlyph.enlarged(pixels, width, height)
            Bitmap.createBitmap(large, width * QaidaGlyph.FACTOR, height * QaidaGlyph.FACTOR, Bitmap.Config.ARGB_8888).also { glyphs.put(key, it) }
        }
    }

    private fun name(page: Int) = "qaida/%02d.webp".format(Locale.ROOT, page)

    private companion object {
        /** About four pages: the one read, those beside it, and one more for the letters of a lesson. */
        const val PAGE_BYTES = 36 * 1024 * 1024
        const val GLYPH_BYTES = 24 * 1024 * 1024
        const val SMALL = 150
    }
}
