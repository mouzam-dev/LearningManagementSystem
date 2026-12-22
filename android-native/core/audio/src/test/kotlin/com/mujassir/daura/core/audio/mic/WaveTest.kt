package com.mujassir.daura.core.audio.mic

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveTest {
    private fun tone(samples: Int, loud: Double = 0.1) = FloatArray(samples) { (loud * sin(2 * PI * 200 * it / 16000)).toFloat() }

    @Test fun `trims the quiet but keeps a little`() {
        val sound = FloatArray(16000) + tone(8000) + FloatArray(16000)
        assertEquals(16000 - 3200, Wave.lead(sound))
        assertEquals(8000 + 6400, Wave.trimmed(sound).size)
        val quiet = FloatArray(16000)
        assertSame(quiet, Wave.trimmed(quiet))
        assertEquals(0, Wave.lead(quiet))
        assertEquals(0, Wave.trimmed(FloatArray(0)).size)
    }

    @Test fun `makes quiet sound louder, but not without end`() {
        assertEquals(0.9f, Wave.normalized(tone(16000, 0.3)).max(), 0.001f)
        assertEquals(0.08f, Wave.normalized(tone(16000, 0.01)).max(), 0.001f)
        val sound = Wave.normalized(FloatArray(1000) { 0.9f })
        assertEquals(0f, sound.first(), 0f)
        assertEquals(0f, sound.last(), 0f)
        assertEquals(0.45f, sound[80], 0.001f)
        assertEquals(0, Wave.normalized(FloatArray(0)).size)
    }

    @Test fun `writes and reads a file`() {
        assertNull(Wave.bytes(FloatArray(800)))
        val sound = tone(1600, 0.5)
        val file = Wave.bytes(sound)!!
        assertEquals(44 + 3200, file.size)
        assertEquals("RIFF", String(file, 0, 4))
        assertEquals("WAVEfmt ", String(file, 8, 8))
        assertEquals("data", String(file, 36, 4))
        assertArrayEquals(byteArrayOf(0x80.toByte(), 0x3E, 0, 0, 0, 0x7D, 0, 0, 2, 0, 16, 0), file.copyOfRange(24, 36))
        assertArrayEquals(sound, Wave.read(file)!!, 0.0001f)
        assertNull(Wave.read(ByteArray(44)))
        assertEquals(8000, Wave.silence(0.5).size)
    }
}
