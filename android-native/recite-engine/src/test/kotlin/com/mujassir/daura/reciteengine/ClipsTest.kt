package com.mujassir.daura.reciteengine

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Real recitations, with what the iPhone's model heard in them: the pictures and every answer must be the iPhone's.
 * They are not in the repository. recite/golden/make.sh makes them; RECITE_CLIPS says where they are.
 */
class ClipsTest {
    private val folder = System.getenv("RECITE_CLIPS")?.let(::File)

    private class Case(line: String, val folder: File) {
        private val parts = line.split(' ')
        val name = parts[0]
        val surah: SurahSounds = (File(folder, "${parts[1]}.json").takeIf { it.exists() } ?: File(sounds, "${parts[1]}.json"))
            .inputStream().use(SurahSounds::read).let { surah ->
                if (parts[2] == "all") surah else parts[2].split('-').map { it.toInt() }.let { surah.only((it[0]..it[1]).toList()) }
            }
        val start = parts[3].toInt()
        val keepGoing = parts[4].toBoolean()
        fun bytes(kind: String): ByteBuffer = ByteBuffer.wrap(File(folder, "$name.$kind").readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val audio: FloatArray = bytes("pcm").asShortBuffer().let { pcm -> FloatArray(pcm.remaining()) { pcm[it] / 32768f } }
        val answers = File(folder, "$name.answers").readLines()
    }

    private fun cases(): List<Case> {
        assumeTrue("RECITE_CLIPS is not set", folder != null)
        return File(folder!!, "cases.txt").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { Case(it, folder) }
    }

    @Test fun `every answer is the iPhone's`() {
        for (case in cases()) {
            val heard = case.bytes("heard")
            val ear = object : Ear {
                override fun hear(audio: FloatArray, count: Int): Heard {
                    assertEquals("${case.name}: sound held", heard.getInt(), count)
                    val frames = heard.getInt()
                    val chances = FloatArray(frames * Heard.LABELS) { heard.getFloat() }
                    return Heard.decode(chances, frames, count + 2 * Ear.LEAD)
                }
            }
            val follower = Follower(case.surah, ear, case.start, keepGoing = case.keepGoing)
            assertEquals(case.name, case.answers, follower.answers(case.audio, 4800))
        }
    }

    @Test fun `every picture is the iPhone's`() {
        val picture = MelPicture()
        for (case in cases()) {
            val want = case.bytes("mel")
            val width = picture.draw(case.audio, minOf(320_000, case.audio.size))
            assertEquals(want.getInt(), width)
            var worst = 0f
            for (i in 0 until 80 * width) worst = maxOf(worst, abs(want.getFloat() - picture.values[i]))
            println("${case.name}: pictures differ by $worst at most")
            assertTrue("${case.name}: $worst", worst < 0.001f)
        }
    }

    @Test fun `how long the engine takes`() {
        for (round in 1..2) for (case in cases()) {
            val heard = case.bytes("heard")
            val picture = MelPicture()
            var mel = 0L
            val ear = object : Ear {
                override fun hear(audio: FloatArray, count: Int): Heard {
                    val from = System.nanoTime()
                    picture.draw(audio, count)
                    heard.getInt()
                    val frames = heard.getInt()
                    val result = Heard.decode(FloatArray(frames * Heard.LABELS) { heard.getFloat() }, frames, count + 2 * Ear.LEAD)
                    mel += System.nanoTime() - from
                    return result
                }
            }
            val follower = Follower(case.surah, ear, case.start, keepGoing = case.keepGoing)
            val times = ArrayList<Double>()
            for (from in case.audio.indices step 4800) {
                val at = System.nanoTime()
                val answer = follower.feed(case.audio.copyOfRange(from, minOf(case.audio.size, from + 4800)))
                times += (System.nanoTime() - at) / 1e6
                if (answer.state != Follower.State.Listening) break
            }
            if (round == 2) {
                times.sort()
                println("%s: %.1f ms a check, 95%% below %.1f, longest %.1f; of it the picture %.1f".format(
                    case.name, times.average(), times[times.size * 95 / 100], times.last(), mel / 1e6 / times.size))
                assertTrue("${case.name} is slow", times.average() < 100)
            }
        }
    }
}
