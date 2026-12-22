package com.mujassir.daura.feature.practice

import android.content.Context
import android.media.MediaMetadataRetriever
import kotlin.math.min
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.data.lessons.QuranAttempt
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.Recordings
import com.mujassir.daura.core.media.SharedFiles
import com.mujassir.daura.core.media.SoundFiles
import java.io.File
import kotlin.jvm.optionals.getOrNull
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What was kept of an attempt to play back: the sound of each ayah, and the film of a quiz question. */
class AttemptSound(
    /** By ayah: 16 kHz. */ val sounds: Map<Int, FloatArray>, /** When each word begins in its ayah's sound, where that was heard. */ val starts: Map<Int, List<Double?>> = emptyMap(),
    /** One take, whose pieces follow each other without a gap. */ val flow: Boolean = false, /** When each sound begins: seconds since 2001, as [filmStart]. */ val at: Map<Int, Double> = emptyMap(),
    val film: File? = null, val filmStart: Double? = null,
) {
    fun seconds(ayah: Int) = (sounds[ayah]?.size ?: 0).toDouble() / Wave.RATE

    companion object {
        const val FILM = "camera.mp4"
        /** When the film's first picture was taken: seconds since 2001. */
        const val FILM_START = "camera.txt"

        suspend fun load(recordings: Recordings, lesson: QuranLessonPlan, attempt: QuranAttempt): AttemptSound = withContext(Dispatchers.IO) {
            val flow = lesson.isFlow(attempt)
            val sounds = mutableMapOf<Int, FloatArray>()
            val starts = mutableMapOf<Int, List<Double?>>()
            val at = mutableMapOf<Int, Double>()
            for (ayah in lesson.complete(attempt).ayat) {
                val file = recordings.voice(ayah, attempt.id) ?: continue
                val sound = (Wave.read(file) ?: SoundFiles.read(file))?.takeIf { it.isNotEmpty() } ?: continue
                val heard = ayah.starts
                if (heard != null) {
                    // One loudness for a whole take: it was set when it was saved.
                    sounds[ayah.ayah] = if (flow) sound else Wave.normalized(sound)
                    starts[ayah.ayah] = heard
                    ayah.at?.let { at[ayah.ayah] = it }
                } else {
                    sounds[ayah.ayah] = Wave.normalized(Wave.trimmed(sound))
                    ayah.at?.let { at[ayah.ayah] = it + Wave.lead(sound).toDouble() / Wave.RATE }
                }
            }
            val film = if (lesson.quiz == null) null else recordings.file(attempt.id, FILM)
            AttemptSound(sounds, starts, flow, at, film, film?.let { recordings.file(attempt.id, FILM_START)?.readText()?.trim()?.toDoubleOrNull() })
        }
    }
}

/** When each word of an ayah begins, estimated by its letters, where it was not heard by itself. */
internal fun estimatedStarts(words: List<String>, seconds: Double): List<Double> {
    // Letters only: the signs above and below take no time of their own.
    val weights = words.map { word -> word.codePoints().filter { Character.getType(it) == Character.OTHER_LETTER.toInt() }.count() + 1.5 }
    val total = max(1.0, weights.sum())
    val quiet = min(0.2, seconds / 4)
    var before = 0.0
    return weights.map { weight -> (quiet + (seconds - 2 * quiet) * before / total).also { before += weight } }
}

/** When each word takes its colour. A word that was not heard takes it with the next one heard. */
internal fun wordTimes(words: List<String>, seconds: Double, heard: List<Double?>?): List<Double> {
    if (heard == null) return estimatedStarts(words, seconds)
    var next = max(0.0, seconds - 0.1)
    return words.indices.reversed().map { place -> heard.getOrNull(place)?.let { next = max(0.0, it) }; next }.reversed()
}

/** One ayah with a recording, in the whole of what is played: [row] of the report. [filmStart]: where in the film it begins. */
data class ReviewPart(val row: Int, val from: Double, val length: Double, val words: List<Double>, val filmStart: Double? = null) {
    fun said(time: Double) = if (time < from) 0 else if (time - from >= length - 0.05) words.size else words.count { it <= time - from }
}

/** Lays the ayat one after another. [filmed]: how long the film is. */
internal fun reviewParts(rows: List<PracticeReport.Row>, sound: AttemptSound, gap: Double, filmed: Double = 0.0): List<ReviewPart> {
    var from = 0.0
    val parts = rows.withIndex().filter { (_, row) -> sound.seconds(row.ayah) > 0 }.map { (index, row) ->
        val length = sound.seconds(row.ayah)
        ReviewPart(index, from, length, wordTimes(row.words, length, sound.starts[row.ayah])).also { from += length + gap }
    }
    if (sound.film == null) return parts
    var shown = 0.0
    return parts.mapIndexed { place, part ->
        val known = sound.filmStart?.let { start -> sound.at[rows[part.row].ayah]?.minus(start) }
        // Without the time it was taken, the film is taken to end with the last ayah.
        val start = max(shown, known ?: (filmed - parts.drop(place).sumOf { it.length } - 0.5))
        shown = start + part.length
        part.copy(filmStart = start)
    }
}

internal fun joined(rows: List<PracticeReport.Row>, sound: AttemptSound, gap: Double): FloatArray {
    val pieces = rows.mapNotNull { sound.sounds[it.ayah] }
    val quiet = Wave.silence(gap).size
    val all = FloatArray(pieces.sumOf { it.size + quiet })
    var at = 0
    for (piece in pieces) { piece.copyInto(all, at); at += piece.size + quiet }
    return all
}
/** Half a second between the ayat, unless they are one take. */
internal val AttemptSound.gap get() = if (flow) 0.0 else 0.5

internal fun filmSeconds(film: File?): Double = if (film == null) 0.0 else runCatching {
    MediaMetadataRetriever().use { it.setDataSource(film.path); (it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) / 1000.0 }
}.getOrDefault(0.0)

internal suspend fun audioFile(context: Context, report: PracticeReport, sound: AttemptSound): File {
    check(sound.sounds.isNotEmpty()) { "Nothing was recorded" }
    return SoundFiles.writeM4a(withContext(Dispatchers.Default) { joined(report.rows, sound, sound.gap) }, File(SharedFiles.folder(context), "${SharedFiles.name(report.fileName)}.m4a"))
}
