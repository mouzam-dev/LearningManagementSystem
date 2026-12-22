package com.mujassir.daura.core.media

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTest {
    private fun rgb(r: Int, g: Int, b: Int) = 0xFF shl 24 or (r shl 16) or (g shl 8) or b

    @Test fun coloursComeBackAsTheyWere() {
        for (colors in YuvColors.entries) for (color in listOf(rgb(0, 0, 0), rgb(255, 255, 255), rgb(31, 100, 56), rgb(198, 40, 40), rgb(20, 30, 220))) {
            val picture = YuvPicture(8, 6, colors)
            picture.put(IntArray(48) { color }, 0, 0, 8, 6)
            val back = IntArray(48)
            pixels(ByteBuffer.wrap(picture.y), 8, ByteBuffer.wrap(picture.u), ByteBuffer.wrap(picture.v), 4, 1, 0, 0, 8, 6, colors, back)
            for (shift in listOf(16, 8, 0)) assertTrue("$colors ${Integer.toHexString(color)} ${Integer.toHexString(back[0])}", back.all { abs((it shr shift and 255) - (color shr shift and 255)) <= 3 })
        }
    }

    @Test fun onlyThePartGivenChanges() {
        val picture = YuvPicture(8, 8, YuvColors.Hd)
        picture.put(IntArray(64) { rgb(255, 255, 255) }, 0, 0, 8, 8)
        picture.put(IntArray(4) { rgb(0, 0, 0) }, 4, 2, 2, 2)
        val dark = (0 until 64).filter { picture.y[it].toInt() and 255 == 16 }
        assertEquals(listOf(2 * 8 + 4, 2 * 8 + 5, 3 * 8 + 4, 3 * 8 + 5), dark)
    }

    @Test fun planesWithGaps() {
        val out = ByteBuffer.allocate(20)
        YuvPicture.copy(byteArrayOf(1, 2, 3, 4), 2, 2, out, rowStride = 8, pixelStride = 2)
        assertEquals(listOf(1, 0, 2, 0, 0, 0, 0, 0, 3, 0, 4), out.array().take(11).map { it.toInt() })
    }

    /** A picture standing upright has its bright spot at the top left; in the mirror that is the top right, however the camera lies. */
    @Test fun cameraPicturesAreUprightAndMirrored() {
        // Where the top left of the upright picture is on the sensor's picture, for each turn it needs.
        val corners = mapOf(0 to (0 to 0), 90 to (0 to 7), 180 to (7 to 7), 270 to (7 to 0))
        for ((turn, corner) in corners) {
            val y = ByteArray(12 * 8) { 0 } // 12 wide, 8 high: the middle square begins at 2
            y[corner.second * 12 + 2 + corner.first] = -1
            val into = YuvPicture(8, 8, YuvColors.Small)
            mirrored(ByteBuffer.wrap(y), 12, 1, ByteBuffer.wrap(ByteArray(24) { -128 }), ByteBuffer.wrap(ByteArray(24) { -128 }), 6, 1, 12, 8, turn, into)
            assertEquals("turned by $turn", listOf(7), (0 until 64).filter { into.y[it].toInt() and 255 == 235 })
            assertTrue(into.u.all { it.toInt() and 255 == 128 })
        }
    }

    @Test fun cameraClocks() {
        // Asleep for 5000: the two clocks differ by that.
        assertEquals(900L, LessonCamera.nanos(900, awake = 1000, always = 6000))
        assertEquals(900L, LessonCamera.nanos(5900, awake = 1000, always = 6000))
    }

    @Test fun resampling() {
        val low = FloatArray(44100) { sin(2 * PI * 440 * it / 44100).toFloat() }
        val made = SoundFiles.resampled(low, 44100, 16000)
        assertEquals(16000, made.size)
        for (i in 200 until 15800) assertEquals(sin(2 * PI * 440 * i / 16000), made[i].toDouble(), 0.01)
        // What the new rate cannot hold must go, not come back as another tone.
        val high = SoundFiles.resampled(FloatArray(44100) { sin(2 * PI * 12000 * it / 44100).toFloat() }, 44100, 16000)
        assertTrue(high.drop(200).take(15000).all { abs(it) < 0.01 })
    }

    @Test fun soundStaysWithItsSlide() {
        val slides = listOf(Slide(2.0) {}, Slide(1.7, FloatArray(16000) { 0.5f }) {}, Slide(0.5, FloatArray(16000) { 1f }) {}, Slide(1.0) {})
        val all = VideoMaker.soundtrack(slides)
        assertEquals((5.2 * 16000).toInt(), all.size)
        assertEquals(0, all[31999].toInt())
        assertEquals(16383, all[32000].toInt())
        assertEquals(0, all[48001].toInt())
        assertEquals(32767, all[(3.7 * 16000).toInt() + 1].toInt())
        assertEquals(0, all[(4.2 * 16000).toInt() + 1].toInt()) // cut where the slide ends
    }

    @Test fun wave() {
        assertEquals(0, VideoMaker.peaks(FloatArray(10)).size)
        val peaks = VideoMaker.peaks(FloatArray(4000) { if (it < 2000) 0.5f else 0f })
        assertEquals(1f, peaks[0], 0.001f)
        assertEquals(0.08f, peaks[39], 0.001f)
    }

    @Test fun reportPages() {
        fun block(height: Float) = ReportBlock(height) {}
        assertEquals(listOf(1), Reports.pages(listOf(block(700f))).map { it.size })
        assertEquals(listOf(2, 1), Reports.pages(listOf(block(700f), block(46f), block(10f))).map { it.size })
        assertEquals(listOf(1, 1), Reports.pages(listOf(block(900f), block(10f))).map { it.size })
    }

    @Test fun names() {
        assertEquals("Qaida – A-B – 2026-12-22", SharedFiles.name("Qaida – A/B – 2026-12-22"))
        assertArrayEquals(shortArrayOf(32767, -32767, 0), SoundFiles.shorts(floatArrayOf(2f, -1f, 0f)))
    }
}
