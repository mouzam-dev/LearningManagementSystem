package com.mujassir.daura.reciteengine

import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.zip.GZIPInputStream
import kotlin.math.ln

/** The app's own files, read from the iPhone app's folder as the build does. */
val sounds = File("../../ios/Daura/Resources/recite-sounds")
fun surah(number: Int) = File(sounds, "recite-%03d.json".format(number)).inputStream().use(SurahSounds::read)

/** An ear that needs no model: every 20 ms of "sound" is one number that says what to hear. As recite/golden/MadeUpEar.swift. */
class MadeUpEar : Ear {
    override fun hear(audio: FloatArray, count: Int): Heard {
        val total = count + 2 * Ear.LEAD
        val frames = total / 320
        val chances = FloatArray(frames * Heard.LABELS)
        for (t in 0 until frames) {
            val at = t * 320 + 160 - Ear.LEAD
            val value = if (at in 0 until count) audio[at] else 0f
            val code = if (value == 0f) 1849 * 7 else Math.round(value * 20000) - 2000
            val sure = SURENESS[code / 1849]
            val row = t * Heard.LABELS
            chances.fill(ln((1 - sure) * 0.1 / 41).toFloat(), row, row + Heard.LABELS)
            chances[row + code / 43 % 43] = ln((1 - sure) * 0.9).toFloat()
            chances[row + code % 43] = ln(sure).toFloat()
        }
        return Heard.decode(chances, frames, total)
    }

    companion object {
        private val SURENESS = doubleArrayOf(0.25, 0.4, 0.55, 0.7, 0.8, 0.9, 0.97, 0.99)
        fun sample(code: Int) = if (code < 0) 0f else (code + 2000) / 20000f
    }
}

/** An answer, written the way recite/golden/main.swift does. */
fun Follower.Answer.line() = (listOf("${state.name.lowercase()} $done $at $begun") + words.map { word ->
    val time = word.time?.let { "${short(it.start)}:${short(it.endInclusive)}" } ?: "-"
    "${word.index}=${word.level.name.lowercase()}=$time=${word.rules.joinToString(",") { it.key }}=${word.notes.joinToString("|")}"
}).joinToString("\t")

/** Four places, with halves rounded as Swift does. */
private fun short(value: Double) = BigDecimal(value).setScale(4, RoundingMode.HALF_EVEN).toPlainString()

fun Follower.answers(audio: FloatArray, piece: Int): List<String> {
    val lines = ArrayList<String>()
    for (from in audio.indices step piece) {
        val answer = feed(audio.copyOfRange(from, minOf(audio.size, from + piece)))
        lines += answer.line()
        if (answer.state != Follower.State.Listening) break
    }
    return lines
}

/** Each line once, with how many times in a row it came. */
fun brief(lines: List<String>): List<String> {
    val out = ArrayList<Pair<String, Int>>()
    for (line in lines) if (out.lastOrNull()?.first == line) out[out.size - 1] = line to out.last().second + 1 else out += line to 1
    return out.map { "${it.second}\t${it.first}" }
}

fun lines(file: File) = file.inputStream().let { if (file.name.endsWith(".gz")) GZIPInputStream(it) else it }.bufferedReader().readLines()
