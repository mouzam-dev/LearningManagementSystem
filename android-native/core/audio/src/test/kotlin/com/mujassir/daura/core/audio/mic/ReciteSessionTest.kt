package com.mujassir.daura.core.audio.mic

import android.Manifest
import android.app.Application
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ReciteSessionTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val microphone = Microphone(app)
    private val session = ReciteSession(microphone)
    private fun loud(samples: Int, value: Int = 8000) = ShortArray(samples) { (if (it % 2 == 0) value else -value).toShort() }

    @Test fun `gives the sound in pieces of 0_3 s to 25 s`() {
        session.add(ShortArray(4799))
        assertNull(session.take())
        session.add(shortArrayOf(7))
        val piece = session.take()!!
        assertEquals(4800, piece.size)
        assertEquals(7, piece.last().toInt())
        assertNull(session.take())
        repeat(30) { session.add(ShortArray(16000) { _ -> it.toShort() }) }
        assertEquals(400_000, session.take()!!.size)
        val rest = session.take()!!
        assertEquals(80_000, rest.size)
        assertEquals(25, rest.first().toInt())
    }

    @Test fun `keeps ten minutes, and only when asked`() {
        session.add(loud(16000))
        assertTrue(session.recording.isEmpty)
        session.keeps = true
        repeat(605) { session.add(loud(16000)) }
        assertEquals(600.0, session.recording.seconds, 0.0)
        session.stop()
        assertNull(session.take())
        assertEquals(16000, session.recording.sound(1.0, 2.0).size)
        assertEquals(8000, session.recording.sound(599.5).size)
        assertEquals(0, session.recording.sound(700.0, 800.0).size)
    }

    @Test fun `levels follow the loudest voice so far`() {
        session.add(loud(640))
        assertEquals(1f, session.levels.value.last(), 0.001f)
        session.add(ShortArray(640))
        assertEquals(0.7f, session.levels.value.last(), 0.001f)
        session.add(loud(640, 800)) // 20 dB softer
        assertEquals(0.49f, session.levels.value.last(), 0.001f)
        repeat(30) { session.add(loud(640, 800)) }
        assertEquals(8f / 28, session.levels.value.last(), 0.001f)
        assertEquals(24, session.levels.value.size)
    }

    @Test fun `a part to play is louder and faded`() {
        session.keeps = true
        session.add(loud(16000, 1000))
        val part = Wave.read(session.recording.part(-0.3, 0.5)!!)!!
        assertEquals(8000, part.size)
        assertEquals(0f, part.first(), 0f)
        assertEquals(8000 / 32768f, part[4000], 0.001f)
        assertNull(session.recording.part(0.5, 0.55))
    }

    @Test fun `without permission it does not start`() {
        assertFalse(session.isAllowed)
        assertThrows(MicrophoneUnavailable::class.java) { runBlocking { session.start() } }
        assertFalse(microphone.isRunning)
    }

    @Test fun `listens, reports trouble, and stops`() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        session.keeps = true
        val before = session.recording
        session.start()
        assertTrue(microphone.isRunning)
        assertNotSame(before, session.recording)
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        withTimeout(10_000) { while (session.recording.isEmpty) TimeUnit.MILLISECONDS.sleep(5) }
        val trouble = async(start = CoroutineStart.UNDISPATCHED) { session.trouble.first() }
        val request = audio.lastAudioFocusRequest.audioFocusRequest
        val listener = AudioFocus.listener(request)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertEquals(MicrophoneTrouble.Interrupted, withTimeout(5000) { trouble.await() })
        session.stop()
        assertFalse(microphone.isRunning)
        assertEquals(request, audio.lastAbandonedAudioFocusRequest)
        assertFalse(session.recording.isEmpty)
    }

    private object AudioFocus {
        fun listener(request: android.media.AudioFocusRequest): AudioManager.OnAudioFocusChangeListener =
            request.javaClass.getDeclaredMethod("getOnAudioFocusChangeListener").apply { isAccessible = true }.invoke(request) as AudioManager.OnAudioFocusChangeListener
    }
}
