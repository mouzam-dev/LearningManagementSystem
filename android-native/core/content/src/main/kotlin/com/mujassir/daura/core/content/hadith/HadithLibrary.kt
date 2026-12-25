package com.mujassir.daura.core.content.hadith

import android.content.Context
import android.net.ConnectivityManager
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.net.BadDownload
import com.mujassir.daura.core.data.net.Downloader
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The six hadith books on this phone: downloaded once, when Hadith is opened, with an index of their words that is then made
 * here, for the search.
 */
@Singleton
class HadithLibrary(private val context: Context, private val downloader: Downloader, private val scope: CoroutineScope, private val address: String, private val checksum: String) {
    @Inject constructor(@ApplicationContext context: Context, downloader: Downloader, @AppScope scope: CoroutineScope) :
        this(context, downloader, scope, "https://audio.mujassir.com/hadith/$VERSION.db", CHECKSUM)

    data class State(
        /** null until the books are on the phone. */
        val text: HadithText? = null,
        /** 0 to 1 while downloading. */
        val progress: Float? = null, val error: String? = null,
        /** 0 to 1 while the index is made. The books can be read meanwhile. */
        val indexing: Float? = null, val canSearch: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private val folder = File(context.noBackupFilesDir, "HadithBooks")
    private val file = File(folder, "$VERSION.db")
    private val index = File(folder, "$VERSION-words.db")
    private var opening: Job? = null
    /** Whether the books are on the phone, opened or not. */
    val isDownloaded get() = file.exists()

    /**
     * Gets everything ready: opens the books, or downloads them, and then makes the index. Safe to call again and again.
     * [inBackground]: nobody asked for the books yet, so with Data Saver on they are left for later.
     */
    @Synchronized fun prepare(inBackground: Boolean = false) {
        if (opening?.isActive == true || _state.value.canSearch) return
        if (inBackground && !isDownloaded && savesData()) return
        _state.update { it.copy(error = null) }
        opening = scope.launch(Dispatchers.IO) {
            val text = _state.value.text ?: open() ?: download() ?: return@launch
            _state.update { it.copy(text = text, progress = null) }
            makeIndex(text)
        }
    }

    private fun savesData() = context.getSystemService(ConnectivityManager::class.java).let {
        it.isActiveNetworkMetered && it.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
    }

    private fun open(): HadithText? = if (!file.exists()) null else try { HadithText(file) } catch (_: Exception) { file.delete(); null }

    private suspend fun download(): HadithText? {
        _state.update { it.copy(progress = 0f) }
        val error = try {
            // It gets its name only when it is whole and the one expected.
            downloader.download(address, file, checksum) { value -> percent(value, _state.value.progress) { part -> _state.update { it.copy(progress = part) } } }
            folder.listFiles()?.filter { !it.name.startsWith(VERSION) }?.forEach { it.delete() } // an older version
            open()?.let { return it }
            LATER
        } catch (_: BadDownload) { LATER } catch (_: IOException) { "The download did not finish. Check your internet connection and try again." }
        _state.update { it.copy(progress = null, error = error) }
        return null
    }

    private suspend fun makeIndex(text: HadithText) {
        if (!HadithIndex.isWhole(index, text)) try {
            val job = currentCoroutineContext()
            HadithIndex.build(text, index) { value -> job.ensureActive(); percent(value, _state.value.indexing) { part -> _state.update { it.copy(indexing = part) } } }
        } catch (stopped: CancellationException) { throw stopped } catch (_: Exception) {
            // Without it, everything but the search works. The next time Hadith is opened it goes on.
            return _state.update { it.copy(indexing = null) }
        }
        _state.update { it.copy(indexing = null, canSearch = true) }
    }

    /** The screens are told of whole hundredths only. */
    private fun percent(value: Float, shown: Float?, tell: (Float) -> Unit) { if (shown == null || (value * 100).toInt() != (shown * 100).toInt()) tell(value) }

    /** Hadith with the words, or the one named by its book and number: "Bukhari 52". */
    suspend fun find(query: String): List<HadithEntry> = search(query) { HadithIndex.find(listOf(query), index) }

    /** For Ask AI: the best sahih and hasan hadith for any of these searches. A hadith named by its number comes alone. */
    suspend fun suggest(searches: List<String>, question: String, limit: Int = 20): List<HadithEntry> =
        search(question, { it.isAskable }) { HadithIndex.find(searches, index, sahihAndHasanOnly = true, limit) }

    private suspend fun search(named: String, accept: (HadithEntry) -> Boolean = { true }, find: () -> List<Int>): List<HadithEntry> {
        val now = _state.value
        val text = now.text ?: return emptyList()
        return withContext(Dispatchers.IO) {
            val one = text.named(named)
            if (one != null) text.entries(listOf(one)) else if (now.canSearch) text.entries(find()).filter(accept) else emptyList()
        }
    }

    fun isNamed(question: String) = _state.value.text?.named(question) != null

    companion object {
        // For a new file: run ios/tools/hadith_books.py, upload it, and change these together, here and in HadithBooks.swift.
        private const val VERSION = "hadith-books-v2"
        private const val CHECKSUM = "a84250f5000c261487d9a6c1a5ca8e038051857ee2af5c6cc5063939406715e4"
        const val MEGABYTES = 16
        private const val LATER = "The hadith books could not be downloaded. Please try again later."
    }
}
