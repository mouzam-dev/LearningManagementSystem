package com.mujassir.daura.feature.practice

import android.content.Context
import com.mujassir.daura.core.audio.mic.Recording
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.json.key
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

/**
 * What was recited in one practice, kept as files, so that a long one does not fill the memory. Takes are numbered from 0.
 * [scope] must outlive the screen, so that the last one is still written.
 */
class Voices(val folder: File, private val scope: CoroutineScope, count: Int = 0) {
    /** Still on its way to its file. */
    private val fresh = ConcurrentHashMap<Int, Recording>()
    private val writing = ConcurrentHashMap<Int, Job>()
    @Volatile var count = count
        private set

    private fun file(take: Int) = File(folder, "%03d.wav".format(java.util.Locale.ROOT, take))

    /** Its number; -1 for a recording without sound. */
    fun keep(recording: Recording): Int {
        if (recording.isEmpty) return -1
        val take = count++
        fresh[take] = recording
        writing[take] = scope.launch(Dispatchers.IO) {
            val written = runCatching {
                folder.mkdirs()
                file(take).writeBytes(Wave.file(recording.sound()))
            }.isSuccess
            // On a full phone it stays in memory.
            if (written) fresh.remove(take)
        }
        return take
    }

    suspend fun settle() = writing.values.toList().joinAll()

    fun samples(take: Int): Int = fresh[take]?.size ?: max(0, ((file(take).length() - HEAD) / 2).toInt())

    /** Not on the main thread. Cut off at the recording's ends. */
    fun sound(take: Int, from: Int, to: Int): ShortArray {
        val (start, end) = max(0, from) to min(to, samples(take))
        if (end <= start) return ShortArray(0)
        fresh[take]?.let { return it.sound(start.toDouble() / Wave.RATE, end.toDouble() / Wave.RATE) }
        val bytes = ByteArray((end - start) * 2)
        return runCatching {
            RandomAccessFile(file(take), "r").use { it.seek(HEAD + start * 2L); it.readFully(bytes) }
            ShortArray(end - start).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
        }.getOrDefault(ShortArray(0))
    }

    /** A part of one take, ready to play; null when it is too short to hear. */
    suspend fun part(take: Int, span: ClosedRange<Double>): ByteArray? = withContext(Dispatchers.IO) {
        voiceFile(sound(take, (span.start * Wave.RATE).toInt(), (span.endInclusive * Wave.RATE).toInt()))
    }

    /** A part of all takes put one after the other. */
    fun joined(from: Int, to: Int): ShortArray {
        val pieces = mutableListOf<ShortArray>()
        var offset = 0
        for (take in 0 until count) {
            val size = samples(take)
            if (to > offset && from < offset + size) pieces += sound(take, from - offset, to - offset)
            offset += size
        }
        val all = ShortArray(pieces.sumOf { it.size })
        var at = 0
        for (piece in pieces) { piece.copyInto(all, at); at += piece.size }
        return all
    }

    /** The most a part of the whole can be raised by. Read a minute at a time. */
    fun gain(from: Int, to: Int): Float {
        var peak = 1
        for (start in from until to step Wave.RATE * 60) peak = max(peak, joined(start, min(to, start + Wave.RATE * 60)).maxOfOrNull { abs(it.toInt()) } ?: 1)
        return min(8f, 29000f / peak)
    }

    fun delete() { scope.launch(Dispatchers.IO) { settle(); folder.deleteRecursively() } }

    companion object {
        private const val HEAD = 44
        private const val EDGE = 160
        /** The shortest piece worth playing. */
        const val LEAST = 800

        /** Sound as a file: a quiet voice made louder, and faded in and out so that it does not click. */
        fun voiceFile(sound: ShortArray, gain: Float = min(8f, 29000f / max(1, sound.maxOfOrNull { abs(it.toInt()) } ?: 1)), fade: Boolean = true): ByteArray? {
            if (sound.size <= LEAST) return null
            return Wave.file(ShortArray(sound.size) { i ->
                val edge = if (fade) min(1f, min(i, sound.size - 1 - i).toFloat() / EDGE) else 1f
                (sound[i] * gain * edge).coerceIn(-32767f, 32767f).toInt().toShort()
            })
        }
    }
}

/** A lesson that was left before its end. */
@Serializable
class NazraDraft(val kind: PracticeKind, val ayat: List<Int>, val ayah: Int, val round: Int, val seconds: Double, val tries: List<Try>, val takes: Int)
@Serializable
class HifzDraft(val ayat: List<Int>, val marks: Map<Int, Mark>, val hints: Set<Int>, val passed: Int, val seconds: Double, val began: List<Double>, val takes: Int)

/** Which lesson, and whether the whole of it or only the ayat missed before. */
data class DraftKey(val lesson: UUID, val kind: PracticeKind) {
    val folder get() = "${lesson.key}-${kind.name.lowercase()}"
}

/** Keeps running lessons with their sound, so that a lesson goes on after the app was closed. Out of backups, like all recordings. */
@Singleton
class Drafts @Inject constructor(@ApplicationContext context: Context, private val store: QuranLessonStore, @AppScope private val scope: CoroutineScope) {
    private val root = File(context.noBackupFilesDir, "practice-drafts")
    private val line = Dispatchers.IO.limitedParallelism(1)
    private val _kept = MutableStateFlow<Set<DraftKey>>(emptySet())
    /** Lessons that can be continued. */
    val kept: StateFlow<Set<DraftKey>> = _kept

    init {
        scope.launch(line) {
            if (!store.awaitLoaded()) return@launch
            val found = root.listFiles().orEmpty().mapNotNull { folder ->
                val key = PracticeKind.entries.firstNotNullOfOrNull { kind ->
                    val id = folder.name.removeSuffix("-${kind.name.lowercase()}")
                    if (id == folder.name) null else runCatching { DraftKey(UUID.fromString(id), kind) }.getOrNull()
                }
                if (key != null && store.now.lesson(key.lesson) != null && File(folder, FILE).exists()) key else { folder.deleteRecursively(); null }
            }
            _kept.update { it + found }
        }
    }

    fun folder(key: DraftKey) = File(root, key.folder)

    suspend fun <T> read(key: DraftKey, type: KSerializer<T>): T? = withContext(line) {
        runCatching { DauraJson.decodeFromString(type, File(folder(key), FILE).readText()) }.getOrNull()
    }

    /** [voices]: written before the draft that needs them. */
    fun <T> write(key: DraftKey, type: KSerializer<T>, draft: T, voices: Voices) {
        _kept.update { it + key }
        scope.launch(line) {
            voices.settle()
            if (key !in _kept.value) return@launch
            runCatching {
                val part = File(folder(key).apply { mkdirs() }, "$FILE.part")
                part.writeText(DauraJson.encodeToString(type, draft))
                part.renameTo(File(folder(key), FILE))
            }
        }
    }

    /** The lesson was saved: there is nothing to continue. Its sound stays until [delete]. */
    fun forget(key: DraftKey) {
        _kept.update { it - key }
        scope.launch(line) { if (key !in _kept.value) File(folder(key), FILE).delete() }
    }

    fun delete(key: DraftKey) {
        _kept.update { it - key }
        scope.launch(line) { if (key !in _kept.value) folder(key).deleteRecursively() }
    }

    private companion object { const val FILE = "draft.json" }
}
