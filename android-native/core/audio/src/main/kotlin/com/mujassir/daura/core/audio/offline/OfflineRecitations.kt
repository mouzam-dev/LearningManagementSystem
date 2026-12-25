package com.mujassir.daura.core.audio.offline

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.audio.Speaker
import com.mujassir.daura.core.audio.SurahTimings
import com.mujassir.daura.core.audio.Voice
import com.mujassir.daura.core.audio.recitationTimes
import com.mujassir.daura.core.audio.text
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.TranslationTexts
import com.mujassir.daura.core.data.AppMessages
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.net.BadDownload
import com.mujassir.daura.core.data.net.Downloader
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.setting
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** What is kept of one reciter or voice, and what is on its way. */
data class Shelf(
    val saved: Set<Int> = emptySet(), val waiting: List<Int> = emptyList(), /** Surahs downloading now, 0 to 1. */ val progress: Map<Int, Float> = emptyMap(),
    /** On this phone, in bytes. */ val bytes: Long = 0,
) {
    val isBusy get() = waiting.isNotEmpty() || progress.isNotEmpty()
    val isWhole get() = saved.size == 114
}

/**
 * Surahs kept on this phone, by reciter or voice. The files are plain and tell all: a surah counts as saved only when both
 * its sound and its `.json` are there, and the `.json` is written last. What was asked for is kept in a file too, and
 * WorkManager goes through it, so downloads go on with the screen off and after a restart.
 *
 * `Recitations/7/2.mp3` and `2.json` (the timings as they came); `Recitations/1002/2/002001.mp3` … and `2.json` (the texts).
 */
@Singleton
class OfflineRecitations @Inject constructor(
    @ApplicationContext private val context: Context, private val http: OkHttpClient, private val downloader: Downloader, private val quran: QuranContent,
    private val texts: TranslationTexts, private val settings: AppSettings, private val messages: AppMessages, @AppScope private val scope: CoroutineScope,
) {
    @Serializable private data class Wanted(val id: Int, val surah: Int, val wifi: Boolean)
    class Saved(val audio: File, val timings: File)

    private val root = File(context.noBackupFilesDir, "Recitations")
    private val queueFile = File(context.noBackupFilesDir, "recitation-queue.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val queue = mutableListOf<Wanted>()
    private val running = ConcurrentHashMap<Int, Pair<Int, Deferred<Unit>>>()
    private val turns = ConcurrentHashMap<Int, Mutex>()

    private val _shelves = MutableStateFlow<Map<Int, Shelf>>(emptyMap())
    /** By the number of the reciter or voice. */
    val shelves: StateFlow<Map<Int, Shelf>> = _shelves
    private val _sizes = MutableStateFlow<Map<Int, Map<Int, Long>>>(emptyMap())
    /** Bytes of each surah, by reciter or voice and then by surah, once [loadSizes] found them. */
    val sizes: StateFlow<Map<Int, Map<Int, Long>>> = _sizes

    /** Read when first needed, not as the app starts. */
    private val scanned = scope.async(Dispatchers.IO, CoroutineStart.LAZY) {
        val waiting = runCatching { json.decodeFromString<List<Wanted>>(queueFile.readText()) }.getOrDefault(emptyList())
        synchronized(queue) { queue += waiting }
        val ids = root.list().orEmpty().mapNotNull { it.toIntOrNull() }
        _shelves.update { ids.associateWith(::scan) }
        showQueue()
    }
    suspend fun ready() = scanned.await()

    // Files

    private fun folder(id: Int) = File(root, "$id")
    private fun audioFile(id: Int, surah: Int) = File(folder(id), if (Voice.find(id) == null) "$surah.mp3" else "$surah")
    private fun textFile(id: Int, surah: Int) = File(folder(id), "$surah.json")

    private fun scan(id: Int): Shelf {
        val names = folder(id).list().orEmpty().toSet()
        val saved = (1..114).filterTo(mutableSetOf()) { audioFile(id, it).name in names && "$it.json" in names }
        return Shelf(saved, bytes = folder(id).walkTopDown().filter { it.isFile }.sumOf { it.length() })
    }

    /** A saved surah of a reciter. Reads the disk. */
    fun recitation(reciter: Int, surah: Int): Saved? =
        Saved(audioFile(reciter, surah), textFile(reciter, surah)).takeIf { it.timings.exists() && it.audio.exists() }

    /** The saved recording of one ayah's translation. Reads the disk. */
    fun clip(voice: Int, surah: Int, ayah: Int): File? =
        File(audioFile(voice, surah), Voice.file(surah, ayah)).takeIf { textFile(voice, surah).exists() && it.exists() }

    // Sizes

    /** Finds the sizes of a reciter's surahs. Quran.com's list is wrong or empty for some, so the files are asked once. */
    suspend fun loadSizes(id: Int) {
        if (id in _sizes.value) return
        val voice = Voice.find(id)
        if (voice != null) { _sizes.update { all -> all + (id to voice.sizes.withIndex().associate { (index, size) -> index + 1 to size * 1000L }) }; return }
        if (Reciter.find(id).isBundled) {
            val sizes = withContext(Dispatchers.IO) { context.assets.open("reciter-times/$id/sizes.json").use { json.decodeFromString<List<Long>>(it.reader().readText()) } }
            _sizes.update { all -> all + (id to sizes.withIndex().associate { (index, size) -> index + 1 to size }) }
            return
        }
        val kept = File(context.noBackupFilesDir, "recitation-sizes-$id.json")
        withContext(Dispatchers.IO) { runCatching { json.decodeFromString<Map<Int, Long>>(kept.readText()) }.getOrNull() }?.let { known ->
            _sizes.update { it + (id to known) }
            return
        }
        try {
            val files = json.decodeFromString<SizeList>(http.text("https://api.qurancdn.com/api/qdc/audio/reciters/$id/audio_files")).audio_files
                .filter { it.chapter_id in 1..114 && it.audio_url != null }.associateBy { it.chapter_id!! }
            val gate = Semaphore(8)
            val found = coroutineScope {
                files.map { (surah, file) -> async { gate.withPermit { length(file.audio_url!!)?.let { surah to it } } } }.mapNotNull { it.await() }.toMap()
            }
            if (found.isEmpty()) return
            _sizes.update { it + (id to found) }
            if (found.size == 114) withContext(Dispatchers.IO) { kept.writeText(json.encodeToString(found)) }
        } catch (_: IOException) {} catch (_: IllegalArgumentException) {}
    }

    @Serializable private data class SizeList(val audio_files: List<Item>) {
        @Serializable data class Item(val chapter_id: Int? = null, val audio_url: String? = null)
    }

    private suspend fun length(url: String): Long? = try {
        runInterruptible(Dispatchers.IO) {
            http.newCall(Request.Builder().url(url).head().build()).execute().use { answer ->
                answer.header("Content-Length")?.toLongOrNull()?.takeIf { answer.isSuccessful && it > 0 }
            }
        }
    } catch (_: IOException) { null }

    // Asking for downloads

    /** [wifi]: wait for a network that is not paid by use. */
    fun download(id: Int, surahs: List<Int>, wifi: Boolean) {
        scope.launch(Dispatchers.IO) {
            ready()
            val shelf = _shelves.value[id] ?: Shelf()
            synchronized(queue) {
                queue += surahs.filter { surah -> surah !in shelf.saved && surah !in shelf.progress && queue.none { it.id == id && it.surah == surah } }.map { Wanted(id, it, wifi) }
                keep()
            }
            showQueue()
            start(id, wifi)
        }
    }

    /** Stops one surah, or all of a reciter's. What is already saved stays. */
    fun cancel(id: Int, surah: Int? = null) {
        scope.launch(Dispatchers.IO) {
            ready()
            synchronized(queue) { queue.removeAll { it.id == id && (surah == null || it.surah == surah) }; keep() }
            running[id]?.let { (now, job) -> if (surah == null || surah == now) job.cancel(Stopped()) }
            showQueue()
        }
    }

    /** Deletes one surah, or all of a reciter's. */
    fun remove(id: Int, surah: Int? = null) {
        scope.launch(Dispatchers.IO) {
            if (surah == null) {
                cancel(id)
                running[id]?.second?.join()
                folder(id).deleteRecursively()
            } else {
                // The .json first: without it the surah does not count.
                textFile(id, surah).delete()
                audioFile(id, surah).deleteRecursively()
            }
            rescan(id)
        }
    }

    private fun start(id: Int, wifi: Boolean) {
        val work = OneTimeWorkRequestBuilder<RecitationWorker>()
            .setInputData(workDataOf(RecitationWorker.ID to id, RecitationWorker.WIFI to wifi))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifi) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .build()
        // One that already runs finds the new surahs by itself; this one follows in case it was just ending.
        WorkManager.getInstance(context).enqueueUniqueWork("recitations-$id-$wifi", ExistingWorkPolicy.APPEND_OR_REPLACE, work)
    }

    private fun keep() {
        val part = File(queueFile.path + ".part")
        runCatching { part.writeText(json.encodeToString(queue.toList())); part.renameTo(queueFile) }
    }

    private fun showQueue() {
        val waiting = synchronized(queue) { queue.groupBy({ it.id }, { it.surah }) }
        _shelves.update { all -> (all.keys + waiting.keys).associateWith { id -> (all[id] ?: Shelf()).let { it.copy(waiting = waiting[id].orEmpty() - it.progress.keys) } } }
    }

    private fun rescan(id: Int) {
        val found = scan(id)
        _shelves.update { all -> all + (id to (all[id] ?: Shelf()).copy(saved = found.saved, bytes = found.bytes)) }
    }

    private fun progress(id: Int, surah: Int, value: Float?) = _shelves.update { all ->
        val shelf = all[id] ?: Shelf()
        val before = shelf.progress[surah]
        // Not for every packet.
        if (value != null && before != null && value < 1 && value - before < 0.01f) all
        else all + (id to shelf.copy(progress = if (value == null) shelf.progress - surah else shelf.progress + (surah to value), waiting = shelf.waiting - surah))
    }

    // Doing them, in the worker

    /** How [run] ended. */
    internal enum class End { Done, /** The network went: go on when it is back. */ Later, Failed }

    /** Goes through what is wanted of one reciter, one surah at a time. [surah] is told of each before it begins. */
    internal suspend fun run(id: Int, wifi: Boolean, surah: suspend (Int) -> Unit): End = turns.getOrPut(id) { Mutex() }.withLock {
        ready()
        while (true) {
            val next = synchronized(queue) { queue.firstOrNull { it.id == id && it.wifi == wifi } } ?: return End.Done
            if (recitation(id, next.surah) == null) {
                surah(next.surah)
                progress(id, next.surah, 0f)
                val end = try { one(id, next.surah) } finally { progress(id, next.surah, null) }
                rescan(id)
                if (end != End.Done) {
                    if (end == End.Failed) { synchronized(queue) { queue.removeAll { it.id == id }; keep() } }
                    showQueue()
                    return end
                }
            }
            synchronized(queue) { queue.remove(next); keep() }
            showQueue()
        }
        @Suppress("UNREACHABLE_CODE") End.Done
    }

    private suspend fun one(id: Int, surah: Int): End {
        repeat(TRIES) { attempt ->
            val size = _sizes.value[id]?.get(surah) ?: 0
            if (context.noBackupFilesDir.usableSpace < size + SPARE) {
                messages.show("Download failed", "There is not enough space on this phone. Free some space and try again.")
                return End.Failed
            }
            try {
                supervisorScope {
                    val job = async(Dispatchers.IO) { save(id, surah) }
                    running[id] = surah to job
                    job.await()
                }
                return End.Done
            } catch (stop: CancellationException) {
                // The system stopped the work: it comes back and goes on. Otherwise somebody stopped this surah.
                currentCoroutineContext().ensureActive()
                discard(id, surah)
                return End.Done
            } catch (_: IOException) {
                if (!isOnline()) return End.Later
                if (attempt < TRIES - 1) delay(2_000L shl attempt * 2)
            } finally {
                running.remove(id)
            }
        }
        messages.show("Download failed", "A surah could not download. Check your connection and try again.")
        return End.Failed
    }

    private suspend fun save(id: Int, surah: Int) {
        val voice = Voice.find(id)
        val text: String
        if (voice == null) {
            text = context.recitationTimes(http, id, surah)
            val timings = SurahTimings.parse(text, quran.text()) ?: throw BadDownload("There is no recording of this surah")
            downloader.download(timings.url, audioFile(id, surah), accept = ::isMp3) { progress(id, surah, it) }
        } else {
            val verses = texts.surah(surah, voice.translation)
            text = json.encodeToString(verses)
            val building = File(folder(id), "$surah.new")
            val done = AtomicInteger()
            val gate = Semaphore(6)
            coroutineScope {
                for (ayah in 1..verses.size) launch {
                    gate.withPermit {
                        downloader.download(voice.url(surah, ayah), File(building, Voice.file(surah, ayah)), accept = ::isMp3)
                        progress(id, surah, done.incrementAndGet().toFloat() / verses.size)
                    }
                }
            }
            val target = audioFile(id, surah)
            target.deleteRecursively()
            if (!building.renameTo(target)) throw IOException("Could not save surah $surah")
        }
        val part = File(textFile(id, surah).path + ".part")
        part.writeText(text)
        if (!part.renameTo(textFile(id, surah))) throw IOException("Could not save surah $surah")
    }

    private fun discard(id: Int, surah: Int) {
        File(audioFile(id, surah).path + ".part").delete()
        File(folder(id), "$surah.new").deleteRecursively()
        if (!textFile(id, surah).exists()) audioFile(id, surah).deleteRecursively()
    }

    private fun isMp3(head: ByteArray) = head.size > 3 && (head.decodeToString(0, 3) == "ID3" || head[0] == 0xFF.toByte() && head[1].toInt() and 0xE0 == 0xE0)
    private fun isOnline(): Boolean = context.getSystemService(ConnectivityManager::class.java).let {
        it.getNetworkCapabilities(it.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    private class Stopped : CancellationException("Stopped by the user")

    // Choices

    /** Whether "Download All" waits for Wi-Fi. */
    val wifiOnly = settings.flow(WIFI_ONLY)
    fun setWifiOnly(on: Boolean) { settings[WIFI_ONLY] = on }

    /** Whose downloads these are, for a notification. */
    internal suspend fun title(id: Int, surah: Int) = "${quran.text().chapter(surah)?.name.orEmpty()} · ${Speaker.find(id)?.name.orEmpty()}"

    companion object {
        val WIFI_ONLY = setting("recitations.wifiOnly", true)
        private const val TRIES = 3
        private const val SPARE = 200_000_000L
    }
}
