package com.mujassir.daura.core.data.family

import com.mujassir.daura.core.data.BuildConfig
import com.mujassir.daura.core.data.json.DauraJson
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.serializer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Something the family service would not do. [message] is for people; [code] is to act on. */
sealed class FamilyError(message: String) : IOException(message) {
    class Server(val status: Int, val code: String, message: String) : FamilyError(message)
    class Offline : FamilyError("No connection. Check the internet and try again.")
    /** This build has no family service to talk to. */
    class NotSetUp : FamilyError("Family sharing is not available in this version.")

    val reason: String? get() = (this as? Server)?.code
    /** The key is no longer good: the parent's session ended, or this device was disconnected. */
    val isSignedOut get() = this is Server && status == 401
}

/** Where the service is. Empty hides everything about families: the app stays whole on one device without an account. */
class FamilyAddress(url: String) {
    val base: HttpUrl? = url.takeIf { it.isNotBlank() }?.toHttpUrlOrNull()
    val isSetUp get() = base != null

    companion object { val built get() = FamilyAddress(BuildConfig.FAMILY_API_URL) }
}

/** The only server the family features talk to. [key]: the parent's or the device's; null to sign in or connect. */
@Singleton
class FamilyApi @Inject constructor(private val http: OkHttpClient, val address: FamilyAddress) {
    @Serializable private data class Failure(val error: Detail) { @Serializable data class Detail(val code: String, val message: String) }

    suspend inline fun <reified T> get(path: String, key: String?): T = read(serializer<T>(), request("GET", path, key, null))
    suspend inline fun <reified B, reified T> send(method: String, path: String, key: String?, body: B): T =
        read(serializer<T>(), request(method, path, key, json(body.toBody(serializer<B>()))))
    /** A request whose answer does not matter beyond having worked. */
    suspend inline fun <reified B> tell(method: String, path: String, key: String?, body: B) =
        request(method, path, key, json(body.toBody(serializer<B>()))).let { text(it); Unit }
    suspend fun delete(path: String, key: String?) { text(request("DELETE", path, key, null)) }

    /** The whole request has its length, which the service asks for. */
    suspend fun upload(path: String, key: String?, file: File, type: String) { text(request("PUT", path, key, file.asRequestBody(type.toMediaType()))) }

    suspend fun download(path: String, key: String?, into: File) = withContext(Dispatchers.IO) {
        perform(request("GET", path, key, null)).use { response ->
            try {
                into.outputStream().use { response.body.byteStream().copyTo(it) }
            } catch (_: IOException) {
                into.delete()
                throw FamilyError.Offline()
            }
        }
    }

    @PublishedApi internal fun <B> B.toBody(serializer: KSerializer<B>): String = DauraJson.encodeToString(serializer, this)
    @PublishedApi internal fun json(text: String): RequestBody = text.toRequestBody(JSON)

    @PublishedApi internal fun request(method: String, path: String, key: String?, body: RequestBody?): Request {
        val base = address.base ?: throw FamilyError.NotSetUp()
        return Request.Builder().url(base.newBuilder().addPathSegments(path).build()).method(method, body)
            .apply { if (key != null) header("Authorization", "Bearer $key") }.build()
    }

    @PublishedApi internal suspend fun <T> read(serializer: KSerializer<T>, request: Request): T {
        val text = text(request)
        return try {
            DauraJson.decodeFromString(serializer, text)
        } catch (_: IllegalArgumentException) {
            throw FamilyError.Server(500, "server_error", UNKNOWN)
        }
    }

    @PublishedApi internal suspend fun text(request: Request): String = withContext(Dispatchers.IO) {
        perform(request).use { response -> try { response.body.string() } catch (_: IOException) { throw FamilyError.Offline() } }.ifEmpty { "{}" }
    }

    private suspend fun perform(request: Request): Response {
        val response = try {
            http.newCall(request).await()
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (_: IOException) {
            throw FamilyError.Offline()
        }
        if (response.isSuccessful) return response
        val text = response.use { runCatching { it.body.string() }.getOrDefault("") }
        val failure = runCatching { DauraJson.decodeFromString(Failure.serializer(), text) }.getOrNull()?.error
        // A 401 that is not the service's own, such as a Wi-Fi sign-in page's, must not disconnect the device.
        if (failure == null && response.code == 401) throw FamilyError.Offline()
        throw FamilyError.Server(response.code, failure?.code ?: "server_error", failure?.message ?: UNKNOWN)
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (waiting.isActive) waiting.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) = waiting.resume(response) { _, late, _ -> late.close() }
        })
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
        const val UNKNOWN = "Something went wrong. Try again."
    }
}
