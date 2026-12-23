package com.mujassir.daura.core.audio.arabic

import android.app.Application
import android.os.Looper
import androidx.annotation.OptIn
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.RenderersFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.audio.RecitationPlayer
import com.mujassir.daura.core.audio.RecitationPlayerTest
import com.mujassir.daura.core.audio.RecitationSource
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.audio.mp3
import com.mujassir.daura.core.audio.offline.OfflineRecitations
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.arabic.ArabicContent
import com.mujassir.daura.core.content.arabic.ArabicLine
import com.mujassir.daura.core.content.arabic.ArabicQuote
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.ReadingPlaces
import com.mujassir.daura.core.content.quran.TranslationTexts
import com.mujassir.daura.core.data.AppMessages
import com.mujassir.daura.core.data.db.DauraDatabase
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.net.Downloader
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.settings.AppSettings
import java.io.File
import java.io.IOException
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Which voice says what, and what is kept, with made-up clips. No sound, no internet. */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ArabicPlayerTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val asked = CopyOnWriteArrayList<String>()
    /** What the internet answers. null: there is none. */
    @Volatile private var answer: ByteArray? = mp3(false, 40)
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url.toString()
        asked += url
        val bytes = answer?.takeIf { "arabic" in url } ?: throw IOException("No internet")
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(bytes.toResponseBody()).build()
    }.build()
    private val db = Room.inMemoryDatabaseBuilder(context, DauraDatabase::class.java).build()
    private val settings = AppSettings(PreferenceDataStoreFactory.create { File(context.cacheDir, "settings-${System.nanoTime()}.preferences_pb") }, scope)
    private val files = ContentFiles(context)
    private val quran = QuranContent(files, scope)
    private val messages = AppMessages()
    private val downloader = Downloader(http)
    private val offline = OfflineRecitations(context, http, downloader, quran, TranslationTexts(context, http, quran), settings, messages, scope)
    private val places = ReadingPlaces(settings, People(db.docs(), DocWriter(db.docs(), scope), settings, db.prayers(), scope), quran)
    private val recitation = RecitationPlayer(context, http, RecitationSource(context, http, quran, offline), offline, quran, places, settings, messages, ReciterPhotos(context, downloader))
    private val clips = ArabicClips(context, downloader, ArabicContent(files), scope)
    private val voice = object : ArabicVoice {
        val said = mutableListOf<String>()
        var works = true
        override suspend fun speak(text: String): Heard { said += text; return if (works) Heard.Whole else Heard.Failed }
        override fun stop() {}
    }
    private val player = ArabicPlayer(context, clips, voice, recitation, settings)
    private val state get() = player.state.value
    private val folder = File(context.noBackupFilesDir, "ArabicAudio")

    private fun item(name: String?, quran: List<ArabicQuote>? = null) = ArabicPlayer.Item("id-$name", ArabicLine("نَصّ $name", "text", "matn", audio = name, quran = quran))
    private val ayah = item("b1u01-9", listOf(ArabicQuote(112, listOf(1, 1), listOf(1, 2), "Al-Ikhlas")))

    @Before fun prepare() {
        shadowOf(context).declareActionUnbindable("androidx.media3.session.MediaSessionService")
        val silence = RenderersFactory { _, _, _, _, _ -> arrayOf(RecitationPlayerTest.Silence()) }
        player.renderers = silence
        recitation.renderers = silence
    }
    @After fun quiet() { player.stop(); recitation.stop(); run(100) }

    private fun run(ms: Long) = repeat((ms / 10).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10)); Thread.sleep(1) }
    private fun until(what: String, ms: Long = 20_000, done: () -> Boolean) {
        var left = ms
        while (!done()) { if (left <= 0) error("$what never came: $state ${clips.state.value}"); run(20); left -= 20 }
    }

    @Test fun `a clip is downloaded once`() {
        player.toggle(item("b1u01-1"))
        assertEquals("id-b1u01-1", state.current)
        until("its end") { state.current == null }
        assertEquals(listOf("https://duare-shariye.fly.dev/learn-arabic/audio/b1u01-1.mp3"), asked)
        assertTrue(clips.state.value.bytes > 0)
        answer = null
        player.toggle(item("b1u01-1"))
        until("its end") { state.current == null }
        assertEquals(1, asked.size)
        assertTrue(voice.said.isEmpty())
        assertNull(state.error)
    }

    @Test fun `a second tap stops it`() {
        player.toggle(item("b1u01/x"))
        until("sound") { !state.isLoading && clips.local("b1u01/x") != null }
        assertEquals("https://audio.mujassir.com/arabic/b1u01/x.mp3", asked.single())
        run(100)
        assertNotNull(state.current)
        player.toggle(item("b1u01/x"))
        assertNull(state.current)
    }

    @Test fun `practice waits for a line's end, and hears when there was none`() {
        val ends = mutableListOf<Boolean>()
        fun say(item: ArabicPlayer.Item) = CoroutineScope(Dispatchers.Main.immediate).launch { ends += player.playToEnd(item) }
        say(item("b1u01-1"))
        run(20)
        assertTrue(ends.isEmpty())
        until("its end") { ends.size == 1 }
        assertNull(state.current)
        say(item("b1u01-1"))
        run(40)
        player.stop()
        until("the stop") { ends.size == 2 }
        answer = null
        say(ayah)
        until("the message") { ends.size == 3 }
        assertNotNull(state.error)
        assertEquals(listOf(true, false, false), ends)
    }

    @Test fun `without the clip the phone's voice reads, or it says why not`() {
        for (bad in listOf(null, "<!DOCTYPE html><p>Sign in to the Wi-Fi".toByteArray())) {
            answer = bad
            player.toggle(item("b1u01-2"))
            until("the end") { state.current == null }
            assertNull(clips.local("b1u01-2"))
            assertNull(state.error)
        }
        assertEquals(2, voice.said.size)
        voice.works = false
        player.toggle(item("b1u01-2"))
        until("a message") { state.error != null }
        assertEquals("This needs an internet connection.", state.error)
        player.seen()
        assertNull(state.error)
    }

    @Test fun `no other voice ever reads the Qur'an`() {
        answer = null
        player.toggle(ayah)
        until("a message") { state.error != null }
        assertNull(state.current)
        // Not even the course's own clip.
        answer = mp3(false, 40)
        player.playAll(listOf(ayah, item("b1u01-1")))
        until("the end") { state.current == null }
        assertTrue(voice.said.isEmpty())
        // The dialogue ended there; at most the next clip was fetched ahead.
        assertTrue("$asked", asked.none { "b1u01-9" in it })
        assertNotNull(state.error)
    }

    @Test fun `the reciter says a quote in the middle of a text`() {
        val words = (1..4).joinToString(",") { "[$it,${(it - 1) * 100},${it * 100}]" }
        val sounds = File(context.noBackupFilesDir, "Recitations/12").apply { mkdirs() }
        File(sounds, "112.mp3").writeBytes(mp3(false, 80))
        File(sounds, "112.json").writeText("""{"audio_files":[{"audio_url":"https://none/x.mp3","verse_timings":[{"verse_key":"112:1","timestamp_from":0,"timestamp_to":2000,"segments":[$words]}]}]}""")
        val order = mutableListOf<String>()
        player.playAll(listOf(item("b1u01-1"), ayah, item("b1u01-2")))
        until("the end") { state.current?.let { if (order.lastOrNull() != it) order += it; assertTrue(state.isPlayingAll) }; state.current == null }
        assertEquals(listOf("id-b1u01-1", "id-b1u01-9", "id-b1u01-2"), order)
        assertNull(state.error)
        assertTrue(voice.said.isEmpty())
        // Another line takes over from the reciter.
        player.toggle(ayah)
        until("the reciter") { recitation.state.value.lesson && !state.isLoading }
        player.toggle(item("b1u01-1"))
        run(60)
        assertEquals("id-b1u01-1", state.current)
        assertFalse(recitation.state.value.isOn)
    }

    @Test fun `a unit is saved, and shared clips stay with the other`() {
        clips.download("b1u01")
        until("the unit", 60_000) { "b1u01" in clips.state.value.saved }
        val count = asked.size
        assertTrue("$count", count > 50 && asked.distinct().size == count)
        clips.download("b1u01")
        until("again") { clips.state.value.progress.isEmpty() }
        assertEquals(count, asked.size)
        // A new start of the app finds it.
        val again = ArabicClips(context, downloader, ArabicContent(files), scope)
        until("the folder") { again.state.value.saved == setOf("b1u01") && again.state.value.bytes == clips.state.value.bytes }
        clips.delete("b1u01")
        until("an empty folder") { clips.state.value.saved.isEmpty() && clips.state.value.bytes == 0L }
        assertTrue(folder.listFiles().orEmpty().none { it.extension == "mp3" })
    }

    @Test fun `a download without a connection fails, and goes on later`() {
        answer = null
        clips.download("b1u01")
        until("the failure") { "b1u01" in clips.state.value.failed }
        // It does not ask for hundreds of clips one by one.
        assertTrue("${asked.size}", asked.size <= 24)
        answer = mp3(false, 2)
        clips.download("b1u01")
        until("the unit", 60_000) { "b1u01" in clips.state.value.saved }
        clips.deleteAll()
        until("nothing") { clips.state.value == ArabicClips.State() && !folder.exists() }
    }
}
