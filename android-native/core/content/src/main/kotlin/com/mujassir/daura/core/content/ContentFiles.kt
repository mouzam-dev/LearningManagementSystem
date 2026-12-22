package com.mujassir.daura.core.content

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Typeface
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json

/** Reads the files that come with the app, off the main thread. Names are as in `ios/Daura/Resources`. */
@Singleton
class ContentFiles @Inject constructor(@ApplicationContext context: Context) {
    val assets: AssetManager = context.assets
    private val json = Json { ignoreUnknownKeys = true }
    private val faces = ConcurrentHashMap<String, Typeface>()

    suspend fun bytes(name: String): ByteArray = withContext(Dispatchers.IO) { assets.open(name).use { it.readBytes() } }
    suspend fun text(name: String): String = bytes(name).decodeToString()
    suspend fun <T> json(name: String, of: DeserializationStrategy<T>): T {
        val text = text(name)
        return withContext(Dispatchers.Default) { json.decodeFromString(of, text) }
    }
    suspend fun has(name: String): Boolean = withContext(Dispatchers.IO) {
        try { assets.open(name).close(); true } catch (_: FileNotFoundException) { false }
    }

    /** A bundled font, for drawing on a canvas. */
    fun typeface(name: String): Typeface = faces.getOrPut(name) { Typeface.createFromAsset(assets, name) }

    companion object {
        const val INDOPAK = "IndoPakNastaleeq.ttf"
        const val HAFS = "UthmanicHafs.ttf"
    }
}
