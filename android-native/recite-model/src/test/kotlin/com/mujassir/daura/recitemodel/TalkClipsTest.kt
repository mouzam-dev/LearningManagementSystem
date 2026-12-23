package com.mujassir.daura.recitemodel

import com.mujassir.daura.reciteengine.SaidWord
import com.mujassir.daura.reciteengine.judge
import com.mujassir.daura.reciteengine.listen
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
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
}
