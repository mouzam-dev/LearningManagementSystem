package com.mujassir.daura.core.data.net

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** The server's answer was not the file asked for. Trying again at once will not help. */
class BadDownload(message: String) : IOException(message)

/**
 * Downloads one file. It goes on from where it stopped, checks what arrived, and gives the file its name only when it is
 * whole, so a file that exists can be trusted.
 */
@Singleton
class Downloader @Inject constructor(private val http: OkHttpClient) {
    private val locks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    /**
     * [sha256]: checked when given. [accept]: looks at the first bytes otherwise; a Wi-Fi sign-in page answers with 200
     * too, so web pages are always refused. [progress]: 0 to 1, when the size is known.
     */
    suspend fun download(
        url: String, into: File, sha256: String? = null, accept: (ByteArray) -> Boolean = { true }, progress: (Float) -> Unit = {},
    ): File = locks.getOrPut(into.path) { Mutex() }.withLock {
        withContext(Dispatchers.IO) {
            if (into.exists()) return@withContext into
            into.parentFile?.mkdirs()
            val part = File(into.path + ".part")
            fetch(url, part, resume = true, progress)
            val head = part.inputStream().use { input -> ByteArray(64).let { it.copyOf(input.read(it).coerceAtLeast(0)) } }
            if (looksLikeWebPage(head) || !accept(head) || sha256 != null && !hash(part).equals(sha256, ignoreCase = true)) {
                part.delete()
                throw BadDownload("The file from ${url.substringBefore('?')} is not the one expected")
            }
            if (!part.renameTo(into)) throw IOException("Could not save ${into.name}")
            progress(1f)
            into
        }
    }

    private suspend fun fetch(url: String, part: File, resume: Boolean, progress: (Float) -> Unit) {
        val have = if (resume) part.length() else 0
        val request = Request.Builder().url(url).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
        val call = http.newCall(request)
        val restart = runInterruptible {
            call.execute()
        }.use { response ->
            // The part is already whole, or belongs to an older file.
            if (response.code == 416) { part.delete(); return@use true }
            if (response.code != 200 && response.code != 206) throw BadDownload("The server answered ${response.code}")
            val from = if (response.code == 206) have else 0
            val length = response.body.contentLength()
            val total = if (length >= 0) from + length else -1
            RandomAccessFile(part, "rw").use { out ->
                out.setLength(from)
                out.seek(from)
                val buffer = ByteArray(64 * 1024)
                var done = from
                val input = response.body.byteStream()
                while (true) {
                    coroutineContext.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    out.write(buffer, 0, count)
                    done += count
                    if (total > 0) progress((done.toFloat() / total).coerceIn(0f, 1f))
                }
                if (total in 0..Long.MAX_VALUE && done != total) throw IOException("The download stopped early")
            }
            false
        }
        if (restart) fetch(url, part, resume = false, progress)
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

    private fun looksLikeWebPage(head: ByteArray): Boolean {
        val text = head.decodeToString().trimStart().lowercase()
        return text.startsWith("<!doctype html") || text.startsWith("<html")
    }
}
