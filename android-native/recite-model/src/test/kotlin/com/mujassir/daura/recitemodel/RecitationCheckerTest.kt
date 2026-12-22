package com.mujassir.daura.recitemodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.data.net.Downloader
import com.mujassir.daura.reciteengine.Follower
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class RecitationCheckerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val file = File(app.noBackupFilesDir, "recite-model/${ReciteSource.current.version}.onnx")
    private fun model() = ReciteModel(app, Downloader(OkHttpClient()), scope)

    @Test fun `reads the surahs from the app's own files`() = runBlocking {
        val checker = RecitationChecker(app, model(), scope)
        val surah = checker.surah(112)
        assertEquals(listOf(4, 2, 4, 5), surah.ayat.map { it.size })
        assertSame(surah, checker.surah(112))
        assertEquals(6117, checker.surah(2).words)
    }

    @Test fun `says when the model is missing or damaged`() {
        val missing = RecitationChecker(app, model(), scope)
        assertThrows(ModelMissing::class.java) { runBlocking { missing.prepare() } }
        file.parentFile!!.mkdirs()
        file.writeText("not a model")
        val model = model()
        val damaged = RecitationChecker(app, model, scope)
        assertThrows(ModelMissing::class.java) { runBlocking { damaged.begin(damaged.surah(112), keepGoing = true) } }
        assertFalse(model.state.value.ready)
        assertFalse(file.exists())
    }

    @Test fun `late pieces of an earlier recitation are dropped`() {
        val real = System.getenv("RECITE_MODEL")?.let(::File)
        assumeTrue("RECITE_MODEL is not set", real != null)
        real!!.copyTo(file, overwrite = true)
        val checker = RecitationChecker(app, model(), scope)
        runBlocking {
            checker.prepare()
            val first = checker.begin(checker.surah(112), keepGoing = false)
            assertEquals(Follower.State.Listening, checker.feed(ShortArray(16000), first)?.state)
            val second = checker.begin(checker.surah(1), from = 4, keepGoing = true)
            assertNull(checker.feed(ShortArray(16000), first))
            assertNotNull(checker.feed(ShortArray(16000), second))
        }
    }
}
