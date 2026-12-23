package com.mujassir.daura.core.audio.arabic

import android.content.Context
import android.net.Uri
import com.mujassir.daura.core.content.arabic.ArabicContent
import com.mujassir.daura.core.content.arabic.ArabicSound
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.net.Downloader
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The course's clips. Each is kept once it was played or its unit downloaded, outside backups. */
@Singleton
class ArabicClips @Inject constructor(
    @ApplicationContext context: Context, private val downloader: Downloader, private val content: ArabicContent, @AppScope private val scope: CoroutineScope,
) {
    data class State(
        /** How far the download of a unit is, 0 to 1. */
        val progress: Map<String, Float> = emptyMap(),
        /** Units whose every clip is on the phone. */
        val saved: Set<String> = emptySet(),
        /** Units whose download did not finish. */
        val failed: Set<String> = emptySet(),
        val bytes: Long = 0,
    )

    private val folder = File(context.noBackupFilesDir, "ArabicAudio")
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private val jobs = HashMap<String, Job>()
    /** One at a time looks at the whole folder or deletes from it. */
    private val folderTurn = Mutex()
    /** Goes up when all clips are deleted, so that one still on its way is not kept. */
    private val turn = AtomicInteger()

    init { scope.launch { folderTurn.withLock { measure() } } }

    private fun file(name: String) = File(folder, ArabicSound.file(name))
    /** Says that a unit is whole. It is beside the clips, so that both are there or neither, also after a backup is restored. */
    private fun mark(unit: String) = File(folder, "$unit.whole")

    /** The clip on this phone, from the app or downloaded before. */
    fun local(name: String): Uri? =
        ArabicSound.asset(name)?.let { Uri.parse("asset:///$it") } ?: file(name).takeIf { it.exists() }?.let(Uri::fromFile)

    /** The clip, downloaded if it is not here yet. A web page, or a file cut short, is never kept. */
    @Throws(IOException::class)
    suspend fun fetch(name: String): Uri = withContext(Dispatchers.IO) {
        local(name)?.let { return@withContext it }
        val began = turn.get()
        val file = downloader.download(ArabicSound.address(name), file(name), accept = ::isMp3)
        if (began != turn.get()) { file.delete(); throw IOException("The clips were deleted") }
        _state.update { it.copy(bytes = it.bytes + file.length()) }
        Uri.fromFile(file)
    }

    /** Before it is needed. It does not matter if it fails. */
    fun prefetch(name: String) { scope.launch { try { fetch(name) } catch (_: IOException) {} } }

    // A whole unit

    private suspend fun names(unit: String): Set<String> =
        content.lessons(unit).flatMap { it.dialogue + it.words }.mapNotNullTo(LinkedHashSet()) { line -> line.audio?.takeIf { ArabicSound.asset(it) == null } }

    fun download(unit: String): Unit = synchronized(jobs) {
        if (jobs[unit]?.isActive == true) return
        _state.update { it.copy(progress = it.progress + (unit to 0f), failed = it.failed - unit) }
        jobs[unit] = scope.launch(Dispatchers.IO) {
            val whole = try { all(unit) } catch (_: IOException) { false }
            _state.update {
                if (whole) it.copy(progress = it.progress - unit, saved = it.saved + unit) else it.copy(progress = it.progress - unit, failed = it.failed + unit)
            }
        }
    }

    private suspend fun all(unit: String): Boolean {
        val names = names(unit).filter { local(it) == null }
        val next = AtomicInteger()
        val done = AtomicInteger()
        val missing = AtomicInteger()
        coroutineScope {
            repeat(6) {
                launch {
                    // Without a connection: not one by one through hundreds.
                    while (missing.get() < 6) {
                        val name = names.getOrNull(next.getAndIncrement()) ?: break
                        if (!twice(name)) missing.incrementAndGet()
                        val share = done.incrementAndGet().toFloat() / names.size
                        _state.update { if (unit in it.progress) it.copy(progress = it.progress + (unit to maxOf(share, it.progress.getValue(unit)))) else it }
                    }
                }
            }
        }
        if (missing.get() > 0) return false
        folder.mkdirs()
        mark(unit).createNewFile()
        return true
    }

    private suspend fun twice(name: String): Boolean {
        repeat(2) { try { fetch(name); return true } catch (_: IOException) {} }
        return false
    }

    /** What has come stays, and is not downloaded again. */
    fun cancel(unit: String): Unit = synchronized(jobs) {
        jobs.remove(unit)?.cancel()
        _state.update { it.copy(progress = it.progress - unit) }
    }

    /** Takes a unit's clips off the phone, but for those another downloaded unit has too. */
    fun delete(unit: String) {
        scope.launch(Dispatchers.IO) {
            folderTurn.withLock {
                mark(unit).delete()
                val others = (_state.value.saved + _state.value.progress.keys - unit).flatMapTo(HashSet()) { names(it) }
                for (name in names(unit)) if (name !in others) file(name).delete()
                measure()
            }
        }
    }

    fun deleteAll() {
        turn.incrementAndGet()
        val running = synchronized(jobs) { jobs.values.toList().also { jobs.clear() } }
        _state.update { it.copy(progress = emptyMap(), failed = emptySet()) }
        scope.launch(Dispatchers.IO) {
            running.forEach { it.cancel() }
            running.joinAll()
            folderTurn.withLock { folder.deleteRecursively(); measure() }
        }
    }

    private suspend fun measure() = withContext(Dispatchers.IO) {
        val files = folder.listFiles().orEmpty()
        val saved = files.filter { it.extension == "whole" }.mapTo(HashSet()) { it.nameWithoutExtension }
        _state.update { it.copy(saved = saved, bytes = files.filter { file -> file.extension == "mp3" }.sumOf { file -> file.length() }) }
    }

    private fun isMp3(head: ByteArray) = head.size > 3 && (head.decodeToString(0, 3) == "ID3" || head[0] == 0xFF.toByte() && head[1].toInt() and 0xE0 == 0xE0)
}
