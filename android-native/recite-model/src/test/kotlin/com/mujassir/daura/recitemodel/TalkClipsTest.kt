package com.mujassir.daura.recitemodel

import com.mujassir.daura.reciteengine.LineTurn
import com.mujassir.daura.reciteengine.SaidWord
import com.mujassir.daura.reciteengine.judge
import com.mujassir.daura.reciteengine.listen
import com.mujassir.daura.reciteengine.parts
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The real model on clips of Learn Arabic's lines. Neither is in the repository: RECITE_MODEL is an .onnx file, and
 * TALK_CLIPS a folder with lines.txt (a name, a tab and the line) and for each name a .pcm of 16 kHz, 16-bit mono sound.
 */
class TalkClipsTest {
    @Test fun `words said as written are right, and others are not`() {
        val model = System.getenv("RECITE_MODEL")?.let(::File)
        val folder = System.getenv("TALK_CLIPS")?.let(::File)
        assumeTrue("RECITE_MODEL and TALK_CLIPS are not set", model != null && folder != null)
        val lines = File(folder!!, "lines.txt").readLines().map { it.split('\t') }.map { (name, text) -> name to text.split(' ') }
        val said = IntArray(4)
        val swapped = IntArray(4)
        fun IntArray.count(word: SaidWord?) { this[word?.ordinal ?: 3]++ }
        OnnxEar(model!!).use { ear ->
            lines.forEachIndexed { at, (name, words) ->
                val pcm = ByteBuffer.wrap(File(folder, "$name.pcm").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                val heard = ear.listen(FloatArray(pcm.remaining()) { pcm[it] / 32768f })
                heard.judge(words).forEach { said.count(it) }
                // One word in the middle of the text becomes a long enough one from another line.
                val place = words.size / 2
                val other = lines[(at + 7) % lines.size].second.maxBy { it.length }
                if (other !in words) swapped.count(heard.judge(words.toMutableList().also { it[place] = other })[place])
            }
        }
        fun show(name: String, counts: IntArray) = println("$name: " + counts.take(3).sum().let { all -> "%d words, right %.1f%%, doubtful %.1f%%, wrong %.1f%%".format(all, counts[0] * 100.0 / all, counts[1] * 100.0 / all, counts[2] * 100.0 / all) })
        show("said as written", said)
        show("another word", swapped)
        assertTrue(said[0] > said.take(3).sum() * 0.9)
        assertTrue(swapped[2] > swapped.take(3).sum() * 0.85)
    }

    /** Clips said in a room of their own, a tenth of a second at a time, as in a practice. */
    @Test fun `hears when a line has been said, word by word`() {
        val model = System.getenv("RECITE_MODEL")?.let(::File)
        val folder = System.getenv("TALK_CLIPS")?.let(::File)
        assumeTrue("RECITE_MODEL and TALK_CLIPS are not set", model != null && folder != null)
        val lines = File(folder!!, "lines.txt").readLines().map { it.split('\t') }.let { all -> all.filterIndexed { index, _ -> index % (all.size / 24) == 0 } }
        OnnxEar(model!!).use { ear ->
            for ((room, loud) in listOf("quiet" to 0.0005f, "fan" to 0.01f)) {
                val random = Random(7)
                var inTime = 0
                var early = 0
                var followed = 0
                val waits = ArrayList<Double>()
                for ((name, text) in lines) {
                    val pcm = ByteBuffer.wrap(File(folder, "$name.pcm").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val clip = FloatArray(pcm.remaining()) { pcm[it] / 32768f }
                    val spoken = 16000 + (clip.indices.last { abs(clip[it]) > 0.02f })
                    val turn = LineTurn(text.split(' '))
                    var at = 0
                    var over = false
                    while (!over && at < clip.size + 16000 * 9) {
                        var hum = 0f
                        val piece = FloatArray(1600) { i -> hum = hum * 0.6f + (random.nextFloat() - 0.5f) * loud * 3; hum + (clip.getOrNull(at + i - 16000) ?: 0f) * 0.5f }
                        at += piece.size
                        turn.add(piece)
                        if (turn.isDue) { turn.willCheck(); val sound = turn.sound; over = turn.check(ear.listen(sound), sound.size) }
                    }
                    val wait = (at - spoken) / 16000.0
                    if (over && wait < 0) early++ else if (over && wait < 3) { inTime++; waits += wait }
                    if (turn.progress.said == text.split(' ').size) followed++
                }
                println("$room room: %d of %d lines heard in time, %d too early, after %.1f s, %d followed to the last word".format(inTime, lines.size, early, waits.average(), followed))
                assertTrue(inTime >= lines.size * 0.9)
                // Next to a loud fan the last word is often not sure, and then it is not followed to its end.
                assertTrue(followed >= lines.size * if (room == "quiet") 0.85 else 0.5)
            }
        }
    }

    /** A word cut out of its line is still that word. */
    @Test fun `words by themselves`() {
        val model = System.getenv("RECITE_MODEL")?.let(::File)
        val folder = System.getenv("TALK_CLIPS")?.let(::File)
        assumeTrue("RECITE_MODEL and TALK_CLIPS are not set", model != null && folder != null)
        val counts = IntArray(3)
        OnnxEar(model!!).use { ear ->
            for ((name, text) in File(folder!!, "lines.txt").readLines().map { it.split('\t') }.take(60)) {
                val words = text.split(' ')
                val pcm = ByteBuffer.wrap(File(folder, "$name.pcm").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                val clip = FloatArray(pcm.remaining()) { pcm[it] / 32768f }
                val heard = ear.listen(clip)
                val marks = heard.judge(words)
                heard.parts(words, clip.size).forEachIndexed { place, part ->
                    if (part != null && marks[place] == SaidWord.Right) counts[ear.listen(clip.copyOfRange(part.first, part.last + 1)).judge(listOf(words[place]))[0]?.ordinal ?: 2]++
                }
            }
        }
        println("words of the lines by themselves: ${counts.sum()}, right ${counts[0]}, doubtful ${counts[1]}, wrong ${counts[2]}")
        assertTrue(counts[0] > counts.sum() * 0.6)
    }
}
