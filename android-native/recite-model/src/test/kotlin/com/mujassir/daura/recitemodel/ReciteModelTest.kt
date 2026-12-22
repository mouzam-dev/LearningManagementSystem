package com.mujassir.daura.recitemodel

import com.mujassir.daura.core.data.net.Downloader
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReciteModelTest {
    @get:Rule val temporary = TemporaryFolder()
    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val bytes = ByteArray(300_000) { (it * 31 % 251).toByte() }
    private val folder get() = File(temporary.root, "recite-model")

    @Before fun start() = server.start()
    @After fun stop() { scope.cancel(); server.close() }

    private fun model(version: String = "v1") = ReciteModel(
        ReciteSource(version, server.url("/$version.onnx").toString(), MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }, bytes.size.toLong()),
        folder, Downloader(OkHttpClient()), scope, pause = 1,
    )
    private fun ReciteModel.settle() = runBlocking { withTimeout(20_000) { state.first { it.progress == null } } }
    private fun answer(body: ByteArray, code: Int = 200) = MockResponse.Builder().code(code).body(Buffer().write(body)).build()

    @Test fun `downloads once and removes older models`() {
        folder.mkdirs()
        File(folder, "v0.onnx").writeText("old")
        server.enqueue(answer(bytes))
        val model = model()
        assertEquals(ReciteModel.State(false), model.state.value)
        assertNull(model.saved)
        model.download()
        model.download() // a second tap
        assertEquals(ReciteModel.State(true), model.settle())
        assertArrayEquals(bytes, model.saved!!.readBytes())
        assertEquals(listOf("v1.onnx"), folder.list()!!.toList())
        model.download()
        assertEquals(1, server.requestCount)
        assertTrue(model().state.value.ready) // the next time the app starts
        assertFalse(model("v2").state.value.ready)
    }

    @Test fun `a changed byte is refused, and it can be downloaded again`() {
        server.enqueue(answer(bytes.copyOf().also { it[1234]++ }))
        val model = model()
        model.download()
        val state = model.settle()
        assertEquals("The speech checker could not be downloaded. Please try again later.", state.error)
        assertFalse(state.ready)
        assertEquals(0, folder.list()!!.size)
        server.enqueue(answer(bytes))
        model.download()
        assertEquals(ReciteModel.State(true), model.settle())
    }

    @Test fun `goes on from where it stopped`() {
        folder.mkdirs()
        File(folder, "v1.onnx.part").writeBytes(bytes.copyOf(100_000))
        server.enqueue(answer(bytes.copyOfRange(100_000, bytes.size), 206))
        val model = model()
        model.download()
        assertEquals(ReciteModel.State(true), model.settle())
        assertEquals("bytes=100000-", server.takeRequest().headers["Range"])
        assertArrayEquals(bytes, model.saved!!.readBytes())
    }

    @Test fun `without internet it says so, and a bad server says something else`() {
        server.enqueue(answer(ByteArray(0), 500))
        val model = model()
        model.download()
        assertEquals("The speech checker could not be downloaded. Please try again later.", model.settle().error)
        server.close()
        model.download()
        assertEquals("The download did not finish. Check your internet connection and try again.", model.settle().error)
    }

    @Test fun `a damaged file is deleted`() {
        folder.mkdirs()
        File(folder, "v1.onnx").writeBytes(bytes)
        val model = model()
        assertTrue(model.checkFile() && model.state.value.ready)
        File(folder, "v1.onnx").writeBytes(bytes.copyOf(1000))
        assertFalse(model.checkFile())
        assertFalse(model.state.value.ready)
        assertNull(model.saved)
    }
}
