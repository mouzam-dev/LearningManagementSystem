package com.mujassir.daura.core.content.quran

import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.tajweed.TajweedShapes
import com.mujassir.daura.core.data.db.AppScope
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * The Qur'an that comes with the app: its text, the three mushafs and the search. Each part is read once, off the main
 * thread, when it is first asked for, and kept. Everything handed out never changes and may be used on any thread.
 */
@Singleton
class QuranContent @Inject constructor(private val files: ContentFiles, @AppScope private val scope: CoroutineScope) {
    private val loads = ConcurrentHashMap<String, Deferred<Any>>()

    /** What was read before, to draw the first frame with. */
    @Volatile var textNow: QuranText? = null
        private set
    private val layoutsNow = ConcurrentHashMap<MushafKind, MushafLayout>()
    fun layoutNow(kind: MushafKind): MushafLayout? = layoutsNow[kind]
    @Volatile var madinahNow: MadinahWords? = null
        private set

    suspend fun text(): QuranText = textNow ?: once("text") {
        coroutineScope {
            val index = async { files.bytes("quran/index.bin") }
            val words = async { files.bytes("quran/indopak.bin") }
            val uthmani = async { files.bytes("quran/uthmani.bin") }
            QuranFiles.text(index.await(), words.await(), uthmani.await()).also { textNow = it }
        }
    }

    suspend fun layout(kind: MushafKind): MushafLayout = layoutsNow[kind] ?: once("layout-${kind.key}") {
        QuranFiles.layout(kind, files.bytes("quran/layout-${kind.key}.bin")).also { layoutsNow[kind] = it }
    }

    suspend fun madinah(): MadinahWords = madinahNow ?: once("madinah") {
        coroutineScope {
            val hafs = async { files.bytes("quran/hafs.bin") }
            val glyphs = async { files.bytes("quran/glyphs.bin") }
            MadinahWords(QuranFiles.words(hafs.await()), QuranFiles.words(glyphs.await())).also { madinahNow = it }
        }
    }

    @Volatile var tajweedNow: TajweedShapes? = null
        private set
    suspend fun tajweed(): TajweedShapes = tajweedNow ?: once("tajweed") {
        files.json("quran/tajweed-shapes.json", TajweedShapes.File.serializer()).let { TajweedShapes(it.ways, it.hafs, it.indopak) }.also { tajweedNow = it }
    }

    suspend fun search(): QuranSearch {
        val text = text()
        return once("search") { QuranSearch(text) }
    }

    /** Screens that ask at the same time wait for one reading, which goes on if they leave. */
    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> once(name: String, read: suspend () -> T): T {
        val load = loads.computeIfAbsent(name) { scope.async(kotlinx.coroutines.SupervisorJob()) { read() } }
        return try {
            load.await() as T
        } catch (error: Exception) {
            if (load.isCompleted) loads.remove(name, load)
            throw error
        }
    }
}
