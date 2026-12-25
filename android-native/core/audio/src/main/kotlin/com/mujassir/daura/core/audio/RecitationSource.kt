package com.mujassir.daura.core.audio

import android.content.Context
import android.net.Uri
import android.util.LruCache
import com.mujassir.daura.core.audio.offline.OfflineRecitations
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.data.net.BadDownload
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** One surah by one reciter: where its sound is, and when each word is said. */
class SurahAudio(val reciter: Int, val surah: Int, val uri: Uri, val offline: Boolean, val timings: SurahTimings)

/** Finds a surah's recording: the download if there is one, otherwise Quran.com's or, for a few reciters, MP3Quran.net's. */
@Singleton
class RecitationSource @Inject constructor(
    @ApplicationContext private val context: Context, private val http: OkHttpClient, private val quran: QuranContent, private val offline: OfflineRecitations,
) {
    private val folder = File(context.cacheDir, "timings")
    private val recent = LruCache<String, SurahTimings>(16)

    @Throws(IOException::class)
    suspend fun surah(reciter: Int, surah: Int): SurahAudio = withContext(Dispatchers.IO) {
        val saved = offline.recitation(reciter, surah)
        val timings = if (saved != null) read("saved-$reciter-$surah", saved.timings) else null
        if (saved != null && timings != null) return@withContext SurahAudio(reciter, surah, Uri.fromFile(saved.audio), true, timings)
        val key = "$reciter-$surah"
        if (Reciter.find(reciter).isBundled) {
            val timings = recent[key] ?: SurahTimings.parse(context.recitationTimes(http, reciter, surah), quran.text())?.also { recent.put(key, it) }
                ?: throw BadDownload("There is no recording of this surah")
            return@withContext SurahAudio(reciter, surah, Uri.parse(timings.url), false, timings)
        }
        val streamed = recent[key] ?: File(folder, "$key.json").takeIf { it.exists() }?.let { read(key, it) } ?: run {
            val answer = answer(reciter, surah)
            val parsed = SurahTimings.parse(answer, quran.text()) ?: throw BadDownload("There is no recording of this surah")
            folder.mkdirs()
            val part = File.createTempFile(key, ".part", folder)
            part.writeText(answer)
            part.renameTo(File(folder, "$key.json"))
            recent.put(key, parsed)
            parsed
        }
        SurahAudio(reciter, surah, Uri.parse(streamed.url), false, streamed)
    }

    /** The recording was not where it was said to be: ask again next time. */
    fun forget(audio: SurahAudio) {
        recent.remove("${audio.reciter}-${audio.surah}")
        File(folder, "${audio.reciter}-${audio.surah}.json").delete()
    }

    private suspend fun read(key: String, file: File): SurahTimings? = recent[key] ?: try {
        SurahTimings.parse(file.readText(), quran.text())?.also { recent.put(key, it) }
    } catch (_: IOException) { null }

    /** Quran.com's timings as they come. */
    @Throws(IOException::class)
    internal suspend fun answer(reciter: Int, surah: Int): String = context.recitationTimes(http, reciter, surah)

    companion object {
        fun address(reciter: Int, surah: Int) = "https://api.qurancdn.com/api/qdc/audio/reciters/$reciter/audio_files?chapter=$surah&segments=true"
    }
}

/** When a reciter says each word, as Quran.com answers. For a few it comes with the app, in the same form. */
@Throws(IOException::class)
internal suspend fun Context.recitationTimes(http: OkHttpClient, reciter: Int, surah: Int): String =
    if (Reciter.find(reciter).isBundled) runInterruptible(Dispatchers.IO) { assets.open("reciter-times/$reciter/$surah.json").use { it.reader().readText() } }
    else http.text(RecitationSource.address(reciter, surah))

internal suspend fun OkHttpClient.text(url: String): String = runInterruptible(Dispatchers.IO) {
    newCall(Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) it.body.string() else throw BadDownload("The server answered ${it.code}") }
}
