package com.mujassir.daura.core.audio

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.quran.QuranContent
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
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

    @Test fun `the times that come with the app`() {
        for (reciter in Reciter.all.filter { it.isBundled }) {
            val folder = File("../../../ios/Daura/Resources/reciter-times/${reciter.id}")
            assertEquals(114, Json.decodeFromString<List<Long>>(folder.resolve("sizes.json").readText()).count { it > 10_000 })
            var ayat = 0
            for (surah in 1..114) {
                val timings = SurahTimings.parse(folder.resolve("$surah.json").readText(), text)!!
                assertTrue(timings.url.startsWith("https://cdn.mp3quran.net/audio/") && timings.url.endsWith("/%03d.mp3".format(surah)))
                timings.verses.forEachIndexed { index, verse ->
                    val where = "${reciter.name}, surah $surah, ayah ${index + 1}"
                    assertEquals(where, text.verse("$surah:${index + 1}"), verse.verse)
                    assertTrue(where, verse.from < verse.to && (index == 0 || verse.from >= timings.verses[index - 1].from))
                    // Every word has its time, in order (he may go back to say some again).
                    assertEquals(where, (1..verse.segments.maxOf { it.position }).toSet(), verse.segments.map { it.position }.toSet())
                    assertTrue(where, verse.segments.zipWithNext().all { (one, next) -> one.from < next.from } && verse.segments.all { it.from < it.to })
                }
                ayat += timings.verses.size
            }
            assertEquals(6236, ayat)
        }
    }

    @Test fun speakers() {
        assertEquals(14, Reciter.all.size)
        assertEquals(14, Reciter.all.map { it.id }.toSet().size)
        assertNull(Reciter.find(901).photoUrl)
        assertNull(Reciter.find(902).photoUrl)
        for (id in 901..902) assertTrue(File("../../../ios/Daura/Resources/${Reciter.find(id).photo}").length() > 5_000)
        assertEquals(7, Reciter.find(999).id)
        assertTrue(Voice.all.all { it.sizes.size == 114 })
        assertEquals("https://everyayah.com/data/translations/urdu_shamshad_ali_khan_46kbps/002255.mp3", Voice.of(234)!!.url(2, 255))
        assertEquals("Read aloud by Shamshad Ali Khan", Voice.of(234)!!.credit)
        assertEquals("https://d.quranenc.com/data/audio/tamil_omar_brief/002255.mp3", Voice.of(9001)!!.url(2, 255))
        assertEquals("Recording from QuranEnc.com", Voice.of(9001)!!.credit)
        assertNull(Voice.of(203))
        // The Tamil recording reads another translation than this one.
        assertNull(Voice.of(133))
    }
}
