package com.mujassir.daura.core.audio

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.quran.QuranContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SurahTimingsTest {
    private val text = runBlocking { QuranContent(ContentFiles(ApplicationProvider.getApplicationContext()), CoroutineScope(Dispatchers.Default)).text() }
    private fun parse(verses: String) = SurahTimings.parse("""{"audio_files":[{"audio_url":"https://a/1.mp3","duration":-5,"verse_timings":[$verses]}]}""", text)!!

    private val fatihah = parse(
        """{"verse_key":"1:2","timestamp_from":6090,"timestamp_to":11680,"segments":[[1,6025,7025],[2,7025.5,7885],[1],[0,1,2],[3,7885,9000],[2,9000,9500],[4,9500,11000]]},
           {"verse_key":"1:1","timestamp_from":0,"timestamp_to":6090,"segments":[[1,0,500],[2,500]]},
           {"verse_key":"1:3","timestamp_from":11680.0,"timestamp_to":15000}, {"verse_key":"9:999","timestamp_from":1,"timestamp_to":2}""",
    )

    @Test fun `untidy timings are read`() {
        assertEquals("https://a/1.mp3", fatihah.url)
        assertEquals(listOf(0, 1, 2), fatihah.verses.map { it.verse })
        assertEquals(listOf(1, 2, 3, 2, 4), fatihah.verses[1].segments.map { it.position })
        assertEquals(1, fatihah.verses[0].segments.size)
        assertTrue(fatihah.verses[2].segments.isEmpty())
        assertNull(SurahTimings.parse("<html>", text))
        assertNull(SurahTimings.parse("""{"audio_files":[]}""", text))
    }

    @Test fun `the word follows the reciter, also back`() {
        fun at(ms: Double) = fatihah.indexAt(ms).let { it to fatihah.positionAt(it, ms) }
        assertEquals(0 to 1, at(6089.0))
        assertEquals(1 to 1, at(6090.0))
        assertEquals(1 to 1, at(7025.0))
        assertEquals(1 to 2, at(7026.0))
        assertEquals(1 to 3, at(8000.0))
        assertEquals(1 to 2, at(9100.0))
        // It stays until the next begins, also past the end of the last word.
        assertEquals(1 to 4, at(11_500.0))
        assertEquals(2 to 0, at(12_000.0))
    }

    @Test fun `nothing is marked before the first ayah`() {
        val late = parse("""{"verse_key":"2:1","timestamp_from":3080,"timestamp_to":9000,"segments":[[1,3015,9000]]}""")
        assertNull(late.positionAt(0, 3000.0))
        assertEquals(1, late.positionAt(0, 3031.0))
    }

    @Test fun `the Muallim's silence is left out of a lesson`() {
        fun ayah(last: Int, to: Int) = parse("""{"verse_key":"112:1","timestamp_from":0,"timestamp_to":$to,"segments":[[1,0,500],[$last,1500,2000]]}""")
        assertEquals(2900.0, ayah(4, 6000).endOfLesson(0, Reciter.MUALLIM, text), 0.0)
        assertEquals(6000.0, ayah(4, 6000).endOfLesson(0, 7, text), 0.0)
        assertEquals(3500.0, ayah(4, 3500).endOfLesson(0, Reciter.MUALLIM, text), 0.0)
        // Its last timed word is not the ayah's last.
        assertEquals(6000.0, ayah(3, 6000).endOfLesson(0, Reciter.MUALLIM, text), 0.0)
        // 2:181 has 13 words for the reciters and 14 in the text.
        val split = parse("""{"verse_key":"2:181","timestamp_from":0,"timestamp_to":9000,"segments":[[13,1500,2000]]}""")
        assertEquals(2900.0, split.endOfLesson(0, Reciter.MUALLIM, text), 0.0)
    }

    @Test fun `the time of quoted words`() {
        // Words 2 to 3 of 1:2: he goes back to word 2 only later.
        assertEquals(7025.5..9000.0, fatihah.span(1, 2, 1, 3))
        // The last word of an ayah rings on, but not into the next.
        assertEquals(7885.0..11_680.0, fatihah.span(1, 3, 1, 4))
        assertEquals(0.0..7025.0, fatihah.span(0, 1, 1, 1))
        // Words without a time, and ayat without any.
        assertNull(fatihah.span(1, 1, 1, 7))
        assertNull(fatihah.span(1, 1, 2, 1))
        assertNull(fatihah.span(9, 1, 9, 2))
    }

    @Test fun speakers() {
        assertEquals(12, Reciter.all.size)
        assertEquals(7, Reciter.find(999).id)
        assertTrue(Voice.all.all { it.sizes.size == 114 })
        assertEquals("https://everyayah.com/data/translations/urdu_shamshad_ali_khan_46kbps/002255.mp3", Voice.of(234)!!.url(2, 255))
        assertNull(Voice.of(203))
    }
}
