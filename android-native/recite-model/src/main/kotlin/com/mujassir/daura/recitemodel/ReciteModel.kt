package com.mujassir.daura.recitemodel

import android.content.Context
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.net.BadDownload
import com.mujassir.daura.core.data.net.Downloader
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One edition of the speech model, and where it is. A new edition needs a new [version]. */
internal data class ReciteSource(val version: String, val url: String, val sha256: String, val bytes: Long) {
    companion object {
        /**
         * HisnLabs Tajweed v2 (Apache-2.0), Hafs only, with its weights in half precision. Made by
         * recite/export_model_android.py. To change it, upload the new file under a new name and change these four values.
         */
        val current = ReciteSource(
            version = "android-v1",
            url = "https://audio.mujassir.com/speech-models/recite/model-android-v1.onnx",
            sha256 = "77c6e6b59202cfe84ffbdaada70de0effaffb87180436055ff63718bbc4aeb44",
            bytes = 41_353_601,
        )
    }
}

/**
 * The speech model that checks recitations. It is downloaded once, the first time someone wants to recite. Nothing recited
 * leaves the phone.
 */
@Singleton
class ReciteModel internal constructor(
    private val source: ReciteSource, private val folder: File, private val downloader: Downloader, private val scope: CoroutineScope,
    private val pause: Long,
) {
    @Inject constructor(@ApplicationContext context: Context, downloader: Downloader, @AppScope scope: CoroutineScope) :
        this(ReciteSource.current, File(context.noBackupFilesDir, "recite-model"), downloader, scope, pause = 2000)

    /**
     * [ready]: the model is on the phone. [progress]: 0 to 1 while downloading, otherwise null. [error]: why the last
     * download failed, to show.
     */
    data class State(val ready: Boolean, val progress: Float? = null, val error: String? = null)

    private val file = File(folder, "${source.version}.onnx")
    private val _state = MutableStateFlow(State(ready = file.exists()))
    val state: StateFlow<State> = _state

    /** The size of the download, to show: "41 MB". */
    val size: String = "${(source.bytes / 1e6).roundToInt()} MB"

    /** The model, or null if it has not been downloaded. */
    internal val saved: File? get() = file.takeIf { it.exists() }

    /**
     * Goes on when the screen is left, so the model is there next time. After a failure, calling it again goes on from where
     * it stopped. Does nothing when the model is there or on its way.
     */
    fun download() {
        val before = _state.value
        if (before.ready || before.progress != null || !_state.compareAndSet(before, State(false, 0f))) return
        scope.launch {
            val error = try {
                fetch()
                null
            } catch (reason: CancellationException) {
                _state.value = State(file.exists())
                throw reason
            } catch (_: BadDownload) {
                LATER
            } catch (_: IOException) {
                if (roomFor(MARGIN)) UNFINISHED else LATER
            } catch (_: Exception) {
                LATER
            }
            _state.value = State(ready = error == null, error = error)
        }
    }

    private suspend fun fetch() = withContext(Dispatchers.IO) {
        folder.mkdirs()
        // Older editions, which this version of the app does not use.
        folder.listFiles()?.filter { !it.name.startsWith(file.name) }?.forEach { it.delete() }
        if (!roomFor(source.bytes - File("${file.path}.part").length() + MARGIN)) throw BadDownload("The phone is full")
        var tries = 0
        while (true) {
            try {
                downloader.download(source.url, file, source.sha256) { value ->
                    _state.update { if (it.progress != null) it.copy(progress = value) else it }
                }
                return@withContext
            } catch (reason: IOException) {
                // A connection that breaks for a moment, such as when leaving Wi-Fi, is not worth an error.
                if (reason is BadDownload || ++tries == 3) throw reason
                delay(pause)
            }
        }
    }

    private fun roomFor(bytes: Long) = folder.usableSpace > bytes

    /** Called when the model does not open. If its file was damaged it is deleted, so that it can be downloaded again. */
    internal fun checkFile(): Boolean {
        val whole = file.exists() && hash(file).equals(source.sha256, ignoreCase = true)
        if (!whole) {
            file.delete()
            _state.value = State(ready = false)
        }
        return whole
    }

    private fun hash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val MARGIN = 10_000_000L
        const val UNFINISHED = "The download did not finish. Check your internet connection and try again."
        const val LATER = "The speech checker could not be downloaded. Please try again later."
    }
}
