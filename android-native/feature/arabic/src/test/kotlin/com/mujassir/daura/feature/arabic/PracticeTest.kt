package com.mujassir.daura.feature.arabic

import com.mujassir.daura.core.audio.arabic.ArabicPlayer
import com.mujassir.daura.core.audio.mic.MicrophoneUnavailable
import com.mujassir.daura.core.audio.mic.PhoneEnd
import com.mujassir.daura.core.content.arabic.ArabicLine
import com.mujassir.daura.core.content.arabic.ArabicPart
import com.mujassir.daura.feature.arabic.Practice.Phase
import com.mujassir.daura.reciteengine.SaidWord
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The turns of a practice, with a made-up voice and microphone. */
@OptIn(ExperimentalCoroutinesApi::class)
class PracticeTest {
    class Stage : PracticeStage {
        override var mayListen = true
        override var checks = true
        override var playsFirst = false
        var works = true
        var opens = true
        var marks: List<SaidWord?>? = listOf(SaidWord.Right, SaidWord.Wrong)
        val said = mutableListOf<String>()
        val ends = mutableListOf<PhoneEnd?>()
        val checked = mutableListOf<Int>()
        private var ear: ((ShortArray) -> Unit)? = null
        val isOn get() = ear != null

        override suspend fun say(item: ArabicPlayer.Item): Boolean { said += item.id; if (works) delay(1000); return works }
        override fun hush() {}
        override suspend fun listen(end: PhoneEnd?, onSound: (ShortArray) -> Unit) {
            if (!opens) throw MicrophoneUnavailable()
            ends += end
            ear = onSound
        }
        override fun stopListening() { ear = null }
        override suspend fun check(sound: FloatArray, words: List<String>): List<SaidWord?>? { checked += sound.size; delay(400); return marks }

        /** Sound as the microphone gives it, a 440 Hz tone or a quiet room. */
        fun speak(seconds: Double, voice: Boolean = true) = repeat((seconds * 25).toInt()) { part ->
            ear?.invoke(ShortArray(640) { ((if (voice) 6000 else 30) * sin((part * 640 + it) * 440 * 2 * PI / 16000)).toInt().toShort() })
        }
    }

    private val stage = Stage()
    private fun line(part: ArabicPart?) = ArabicLine("هٰذا كِتابٌ", "This is a book", "Yeh kitaab hai", who = part?.name, part = part)
    private val dialogue = listOf(ArabicPart.Male, ArabicPart.Female, ArabicPart.Male, ArabicPart.Everyone)

    private fun TestScope.practice(way: PracticeWay, parts: List<ArabicPart?> = dialogue): Practice =
        Practice(way, parts.mapIndexed { index, part -> ArabicPlayer.Item("$index", line(part)) }, stage, backgroundScope as CoroutineScope)
    private val Practice.now get() = state.value
    /** Says a line and waits until it is over. */
    private fun TestScope.say() { stage.speak(0.4, voice = false); stage.speak(1.0); stage.speak(1.2, voice = false); runCurrent() }

    @Test fun `the app says the other part`() = runTest {
        val practice = practice(PracticeWay.Female)
        practice.begin()
        runCurrent()
        assertEquals(Phase.Speaking, practice.now.phase)
        assertNull(practice.speaker(practice.now))
        assertFalse(stage.isOn)
        advanceTimeBy(1260)
        assertEquals(1 to Phase.Listening, practice.now.index to practice.now.phase)
        assertTrue(stage.isOn)
        stage.speak(0.4)
        runCurrent()
        assertTrue(practice.now.hasStarted && practice.levels.value.last() > 0.12f)
        stage.speak(0.6); stage.speak(1.2, voice = false)
        runCurrent()
        assertEquals(Phase.Heard, practice.now.phase)
        assertFalse(stage.isOn)
        // The colours come while practice goes on.
        advanceTimeBy(500)
        assertEquals(mapOf(1 to stage.marks), practice.now.said)
        advanceTimeBy(900)
        assertEquals(2 to Phase.Speaking, practice.now.index to practice.now.phase)
        // What everyone says is theirs too, and then it is over.
        advanceTimeBy(1260)
        assertEquals(3 to Phase.Listening, practice.now.index to practice.now.phase)
        say()
        advanceTimeBy(1400)
        assertEquals(Phase.Finished, practice.now.phase)
        assertEquals(listOf("0", "2"), stage.said)
        assertEquals(setOf(1, 3), practice.now.said.keys)
        practice.again()
        runCurrent()
        assertEquals(0 to Phase.Speaking, practice.now.index to practice.now.phase)
        assertTrue(practice.now.said.isEmpty())
    }

    @Test fun `only about a second before the voice is kept`() = runTest {
        val practice = practice(PracticeWay.Myself)
        practice.begin()
        runCurrent()
        stage.speak(20.0, voice = false)
        say()
        assertEquals(Phase.Heard, practice.now.phase)
        assertTrue("${stage.checked}", stage.checked.single() / 16000.0 in 2.5..4.0)
        // Not checked when it is turned off, and then it goes on sooner.
        stage.checks = false
        advanceTimeBy(1310)
        say()
        assertEquals(1 to Phase.Heard, practice.now.index to practice.now.phase)
        advanceTimeBy(460)
        assertEquals(2, practice.now.index)
        assertEquals(1, stage.checked.size)
    }

    @Test fun `each partner has their own end of the phone`() = runTest {
        val practice = practice(PracticeWay.FaceToFace)
        // Whoever begins holds the near end.
        assertEquals(ArabicPart.Female, practice.now.far)
        practice.begin()
        runCurrent()
        say(); advanceTimeBy(1310)
        say(); advanceTimeBy(1310)
        assertEquals(listOf(PhoneEnd.Bottom, PhoneEnd.Top, PhoneEnd.Bottom), stage.ends)
        practice.swap()
        runCurrent()
        assertEquals(PhoneEnd.Top, stage.ends.last())
        assertEquals(listOf("Female", "Male"), listOf(practice.line(ArabicPart.Female, 2), practice.line(ArabicPart.Male, 2)).map { it!!.part!!.name.replace("Everyone", "Female") })
        assertEquals("Listen to your partner", turnText(practice, practice.now, ArabicPart.Female))
        assertEquals("Your turn: say it out loud", turnText(practice, practice.now, ArabicPart.Male))
        assertTrue(stage.said.isEmpty())
    }

    @Test fun `paused, back, skipped and said first`() = runTest {
        stage.playsFirst = true
        val practice = practice(PracticeWay.SideBySide)
        practice.begin()
        runCurrent()
        assertEquals("Listen, then say it", turnText(practice, practice.now))
        advanceTimeBy(1010)
        assertEquals("Male: say it out loud", turnText(practice, practice.now))
        stage.speak(0.6)
        runCurrent()
        practice.pause()
        assertFalse(stage.isOn)
        stage.speak(3.0, voice = false)
        advanceTimeBy(10_000)
        assertEquals(0 to Phase.Paused, practice.now.index to practice.now.phase)
        practice.resume()
        advanceTimeBy(1010)
        stage.speak(0.6)
        runCurrent()
        // Skipping checks what was said until then.
        practice.skip()
        runCurrent()
        assertEquals(1, practice.now.index)
        assertEquals(1, stage.checked.size)
        advanceTimeBy(410)
        assertEquals(setOf(0), practice.now.said.keys)
        // A line said again loses its colours first.
        practice.back()
        advanceTimeBy(1010)
        assertEquals(0 to Phase.Listening, practice.now.index to practice.now.phase)
        assertTrue(practice.now.said.isEmpty())
        practice.hearLine()
        advanceTimeBy(1010)
        assertEquals(Phase.Listening, practice.now.phase)
        practice.close()
        stage.speak(3.0)
        advanceTimeBy(5000)
        assertFalse(stage.isOn)
        assertEquals(0, practice.now.index)
    }

    @Test fun `a line that cannot be said pauses, and without a microphone one taps`() = runTest {
        stage.works = false
        val practice = practice(PracticeWay.Female)
        practice.begin()
        advanceTimeBy(5000)
        assertEquals(0 to Phase.Paused, practice.now.index to practice.now.phase)
        stage.works = true
        stage.opens = false
        practice.resume()
        advanceTimeBy(1260)
        assertEquals(1 to Phase.Listening, practice.now.index to practice.now.phase)
        assertFalse(practice.now.hasMicrophone)
        practice.skip()
        // Allowed meanwhile, in Settings.
        stage.opens = true
        practice.back()
        runCurrent()
        assertTrue(practice.now.hasMicrophone && stage.isOn)
    }

    @Test fun `loudness in decibels`() {
        assertEquals(-100.0, Practice.loudness(ShortArray(640)), 0.1)
        assertEquals(-3.0, Practice.loudness(ShortArray(16000) { (32767 * sin(it * 440 * 2 * PI / 16000)).toInt().toShort() }), 0.1)
    }
}
