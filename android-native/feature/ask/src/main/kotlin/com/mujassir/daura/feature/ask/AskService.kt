package com.mujassir.daura.feature.ask

import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.setting
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** The day's questions are used up. */
class AskLimit : IOException("The day's limit is reached")

/** Asks the search service (search/ in the repository), which asks Claude, where in the app a question is covered. */
class AskService(private val http: OkHttpClient, private val settings: AppSettings, private val address: String, private val library: String) {
    @Inject constructor(http: OkHttpClient, settings: AppSettings) : this(http, settings, BuildConfig.ASK_API_URL, "https://duare-shariye.fly.dev/api/library/search")

    /** Where a build has no service, the app searches by words on the phone. */
    val exists get() = address.isNotEmpty()

    /** An earlier question and the places found for it, sent along so that a follow-up can be understood. */
    @Serializable data class Turn(val question: String, val places: List<String>)
    @Serializable private class Question(val question: String, val device: String, val earlier: List<Turn>, val shown: List<String>)
    @Serializable private class Reply(val places: List<String>, val more: Boolean, val broad: Boolean, val count: Boolean)
    /**
     * [more]: there are more places than these. [broad]: the question names nothing to look for. [count]: it asks for a number,
     * which the AI is not trusted with.
     */
    class Answer(val places: List<AskPlace>, val more: Boolean = false, val broad: Boolean = false, val count: Boolean = false)

    /** A number made for this alone, so the service can limit how much one phone asks. It says nothing about the person. */
    private val device: String get() = settings[DEVICE].ifEmpty { UUID.randomUUID().toString().also { settings[DEVICE] = it } }
    private val patient = http.newBuilder().callTimeout(20, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()

    /** [shown]: the places already found for the same question, to get others. */
    @Throws(IOException::class)
    suspend fun ask(question: String, earlier: List<Turn>, shown: List<AskPlace> = emptyList()): Answer {
        if (!exists) throw IOException("This build has no search service")
        val body = json.encodeToString(Question(question, device, earlier, shown.map { it.id })).toRequestBody("application/json".toMediaType())
        val reply = read<Reply>(patient, Request.Builder().url(address.trimEnd('/') + "/v1/ask").post(body).build())
        return Answer(reply.places.mapNotNull(AskPlace::of), reply.more, reply.broad, reply.count)
    }

    @Serializable private class Found(val quran: List<Ayah> = emptyList()) { @Serializable class Ayah(val surah: Int, val ayah: Int) }

    /** Ayat whose translation has these words, which Daura's own server knows. */
    @Throws(IOException::class)
    suspend fun translated(words: String): List<AskPlace> {
        val url = library.toHttpUrl().newBuilder().addQueryParameter("q", words).addQueryParameter("scope", "quran").build()
        return read<Found>(http, Request.Builder().url(url).build()).quran.map { AskPlace.Ayah(it.surah, it.ayah) }
    }

    private suspend inline fun <reified T> read(client: OkHttpClient, request: Request): T = try {
        runInterruptible(Dispatchers.IO) {
            client.newCall(request).execute().use {
                if (it.code == 429) throw AskLimit()
                if (!it.isSuccessful) throw IOException("The server answered ${it.code}")
                try { json.decodeFromString<T>(it.body.string()) } catch (wrong: SerializationException) { throw IOException(wrong) }
            }
        }
    } catch (problem: IOException) {
        // A question that was given up is not one that failed: it must not show anything over the next one.
        currentCoroutineContext().ensureActive()
        throw problem
    }

    companion object {
        const val LONGEST = 300
        /** Places for one question, however often more are asked for. */
        const val MOST = 20
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }
        private val DEVICE = setting("ask.device", "")
    }
}
