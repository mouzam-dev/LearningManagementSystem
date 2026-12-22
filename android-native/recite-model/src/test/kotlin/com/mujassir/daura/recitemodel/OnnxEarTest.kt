package com.mujassir.daura.recitemodel

import com.mujassir.daura.reciteengine.Ear
import com.mujassir.daura.reciteengine.Follower
import com.mujassir.daura.reciteengine.Heard
import com.mujassir.daura.reciteengine.Likeness
import com.mujassir.daura.reciteengine.SurahSounds
import com.mujassir.daura.reciteengine.listen
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The real model on real recitations, against the iPhone's answers. Neither is in the repository: RECITE_MODEL is an .onnx
 * file (either form), and RECITE_CLIPS a folder made by recite/golden/make.sh.
 */
class OnnxEarTest {
    private val model = System.getenv("RECITE_MODEL")?.let(::File)
    private val folder = System.getenv("RECITE_CLIPS")?.let(::File)
    private fun ear(): OnnxEar {
        assumeTrue("RECITE_MODEL is not set", model != null)
        return OnnxEar(model!!)
    }

    @Test fun `silence holds no sounds`() = ear().use { ear ->
        assertTrue(ear.listen(FloatArray(16000)).isEmpty)
        assertTrue(ear.listen(FloatArray(0)).isEmpty)
    }

    private fun pcm(name: String) = ByteBuffer.wrap(File(folder, "$name.pcm").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        .let { pcm -> FloatArray(pcm.remaining()) { pcm[it] / 32768f } }

    @Test fun `likeness of real recitations`() {
        assumeTrue("RECITE_CLIPS is not set", folder != null)
        ear().use { ear ->
            val naba = pcm("naba")
            val one = ear.listen(naba.copyOfRange(0, 80_000))
            val two = ear.listen(pcm("go-ikhlas").copyOfRange(0, 48_000))
            val softer = FloatArray(80_000) { naba[it] * 0.4f }
            assertEquals(Likeness.Same, ear.listen(softer).likeness(one, listOf(two)))
            assertEquals(Likeness.Different, ear.listen(softer).likeness(two, listOf(one)))
        }
    }

    @Test fun `follows as the iPhone does`() {
        assumeTrue("RECITE_CLIPS is not set", folder != null)
        val problems = ArrayList<String>()
        ear().use { ear ->
            for (line in File(folder!!, "cases.txt").readLines().filter { it.isNotBlank() && !it.startsWith("#") }) {
                val (name, sounds, ayat, start, keepGoing) = line.split(' ')
                val file = File(folder, "$sounds.json").takeIf { it.exists() } ?: File("../../ios/Daura/Resources/recite-sounds/$sounds.json")
                val all = file.inputStream().use(SurahSounds::read)
                val surah = if (ayat == "all") all else ayat.split('-').map { it.toInt() }.let { all.only((it[0]..it[1]).toList()) }
                val times = ArrayList<Double>()
                val timed = object : Ear {
                    override fun hear(audio: FloatArray, count: Int): Heard {
                        val from = System.nanoTime()
                        return ear.hear(audio, count).also { times += (System.nanoTime() - from) / 1e6 }
                    }
                }
                val follower = Follower(surah, timed, start.toInt(), keepGoing = keepGoing.toBoolean())
                val audio = pcm(name)
                val want = Result()
                for (answer in File(folder, "$name.answers").readLines()) want.add(answer)
                val got = Result()
                for (from in audio.indices step 4800) {
                    val answer = follower.feed(audio.copyOfRange(from, minOf(audio.size, from + 4800)))
                    got.add(answer)
                    if (answer.state != Follower.State.Listening) break
                }
                times.sort()
                println("%-22s %s; %.0f ms to hear, 95%% below %.0f".format(name, got, times.average(), times[times.size * 95 / 100]))
                if (got.state != want.state || got.done != want.done || got.wrong != want.wrong) problems += "$name\n  want $want\n  got  $got"
                val differ = want.levels.keys.filter { want.levels[it] != got.levels[it] }
                if (differ.isNotEmpty()) println("    levels differ at " + differ.joinToString { "$it: ${want.levels[it]}, here ${got.levels[it]}" })
            }
        }
        assertEquals(problems.joinToString("\n"), 0, problems.size)
    }

    /** How a recitation ended, and the last level of each word. */
    private class Result {
        var state = ""
        var done = 0
        val levels = sortedMapOf<Int, String>()
        val wrong get() = levels.filterValues { it == "likely" || it == "maybe" }

        fun add(line: String) {
            val parts = line.split('\t')
            state = parts[0].substringBefore(' ')
            done = parts[0].split(' ')[1].toInt()
            for (word in parts.drop(1)) word.split('=').let { levels[it[0].toInt()] = it[1] }
        }

        fun add(answer: Follower.Answer) {
            state = answer.state.name.lowercase()
            done = answer.done
            for (word in answer.words) levels[word.index] = word.level.name.lowercase()
        }

        override fun toString() = "$state, $done done, ${levels.values.groupingBy { it }.eachCount()}, wrong $wrong"
    }
}
