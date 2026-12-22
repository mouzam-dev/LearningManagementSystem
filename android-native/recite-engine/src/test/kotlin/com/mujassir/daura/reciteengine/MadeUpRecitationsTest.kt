package com.mujassir.daura.reciteengine

import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Recitations that no one recited, with skipped words and ayat, repeats, slips, pauses and talk, followed by the iPhone's
 * own engine (recite/golden/make.sh). Every answer must be the same here, to the word, note and time.
 * For more of them, put the path of a longer file in RECITE_MADE_UP.
 */
class MadeUpRecitationsTest {
    private val all = lines(System.getenv("RECITE_MADE_UP")?.let(::File) ?: File("src/test/resources/made-up.txt.gz"))

    /** "3 7*4" is 3 once and then 7 four times. */
    private fun codes(line: String): FloatArray {
        val runs = line.split(' ').map { it.split('*') }
        val audio = FloatArray(runs.sumOf { it.getOrElse(1) { "1" }.toInt() } * 320)
        var at = 0
        for (run in runs) {
            val count = run.getOrElse(1) { "1" }.toInt() * 320
            audio.fill(MadeUpEar.sample(run[0].toInt()), at, at + count)
            at += count
        }
        return audio
    }

    @Test fun `every answer is the iPhone's`() {
        val wrong = ArrayList<String>()
        var cases = 0
        var feeds = 0
        var time = 0L
        for ((i, line) in all.withIndex()) {
            if (!line.startsWith("case ")) continue
            val head = line.split(' ')
            val want = all.subList(i + 2, i + 2 + head[8].toInt())
            val surah = surah(head[1].toInt()).only((head[2].toInt()..head[3].toInt()).toList())
            val audio = codes(all[i + 1])
            val from = System.nanoTime()
            val answers = Follower(surah, MadeUpEar(), head[4].toInt(), head[5].toBoolean(), head[6].toBoolean()).answers(audio, head[7].toInt())
            time += System.nanoTime() - from
            feeds += answers.size
            val got = brief(answers)
            if (got != want) {
                val first = got.zip(want).indexOfFirst { it.first != it.second }
                wrong += "case $cases ${head.drop(1)}: answer $first\n  want ${want.getOrNull(first)}\n  got  ${got.getOrNull(first)}"
            }
            cases++
        }
        assertTrue("no cases", cases > 0)
        assertEquals("${wrong.size} of $cases differ\n${wrong.take(5).joinToString("\n")}", 0, wrong.size)
        val each = time / 1e6 / feeds
        println("$cases recitations, $feeds pieces of sound, %.2f ms each".format(each))
        assertTrue("Following takes $each ms", each < 40)
    }

    @Test fun `every likeness is the iPhone's`() {
        var cases = 0
        for ((i, line) in all.withIndex()) {
            if (!line.startsWith("likeness ")) continue
            val heard = all.drop(i + 1).takeWhile { it != "end" }.map { MadeUpEar().listen(codes(it)) }
            assertEquals("likeness $cases", line.substringAfter(' '), heard[0].likeness(heard[1], heard.drop(2)).name.lowercase())
            cases++
        }
        println("$cases likenesses")
    }

    /** SplitMix64, as in recite/golden/made-up/main.swift. */
    private class Random(private var state: Long) {
        fun next(): Long {
            state += -0x61c8864680b583ebL
            var z = state
            z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
            z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
            return z xor (z ushr 31)
        }
    }

    @Test fun `every voice gate opens and closes with the iPhone's`() {
        var cases = 0
        for ((i, line) in all.withIndex()) {
            if (!line.startsWith("gate ")) continue
            val head = line.split(' ')
            val random = Random(head[4].toLong())
            val stretches = head[5].split(';').map { stretch -> stretch.split(',').map { it.toDouble() } }
            val audio = FloatArray(stretches.sumOf { (it[0] * 16000).toInt() })
            var n = 0
            for ((seconds, noise, voice, pitch) in stretches) repeat((seconds * 16000).toInt()) {
                val t = n / 16000.0
                val hiss = (random.next() ushr 11).toDouble() / 9007199254740992.0 * 2 - 1
                var tone = 0.0
                if (voice > 0) for (h in 1..4) tone += sin(2 * PI * pitch * h * t) / h
                audio[n++] = (noise * hiss + voice * tone).toFloat()
            }
            val piece = head[3].toInt()
            val gate = VoiceGate(head[1].toDouble(), head[2].toFloatOrNull())
            val events = audio.indices.step(piece).mapNotNull { from ->
                val to = minOf(audio.size, from + piece)
                gate.add(audio.copyOfRange(from, to))?.let { "${it.name.lowercase()}@$to@${gate.voiceStart}" }
            }
            val (room, limit, voice) = all[i + 1].split(' ')
            assertEquals("gate $cases: room", room.toFloat(), gate.room, 0.00002f)
            assertEquals("gate $cases: limit", limit.toDouble(), gate.limit, 0.0501)
            assertEquals("gate $cases: $line", all[i + 1].split(' ').drop(3).filter { it.isNotEmpty() }, events)
            assertEquals("gate $cases: voice", voice.toInt(), gate.voice.size)
            cases++
        }
        println("$cases voice gates")
    }
}
