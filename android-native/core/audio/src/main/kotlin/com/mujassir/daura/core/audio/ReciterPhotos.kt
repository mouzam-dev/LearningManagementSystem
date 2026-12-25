package com.mujassir.daura.core.audio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.LruCache
import com.mujassir.daura.core.data.net.Downloader
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The reciters' photos from Quran.com, kept so that they also show offline. */
@Singleton
class ReciterPhotos @Inject constructor(@ApplicationContext private val context: Context, private val downloader: Downloader) {
    private val folder = File(context.cacheDir, "reciters")
    private val recent = LruCache<String, Bitmap>(16)

    fun now(reciter: Reciter): Bitmap? = if (reciter.photo.isEmpty()) null else recent[reciter.photo]
    /** The file, if the photo was loaded before in this run of the app. Reads no disk. */
    internal fun saved(reciter: Reciter): File? = file(reciter).takeIf { now(reciter) != null }
    private fun file(reciter: Reciter) = File(folder, reciter.photo.replace('/', '-'))

    /** null when offline for the first time, or when there is no photo. */
    suspend fun load(reciter: Reciter): Bitmap? = now(reciter) ?: withContext(Dispatchers.IO) {
        try {
            val file = if (reciter.hasOwnPhoto) file(reciter).also { file ->
                folder.mkdirs()
                context.assets.open(reciter.photo).use { from -> file.outputStream().use(from::copyTo) }
            } else downloader.download(reciter.photoUrl ?: return@withContext null, file(reciter))
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                val scale = maxOf(1f, minOf(info.size.width, info.size.height) / 256f)
                decoder.setTargetSize((info.size.width / scale).toInt(), (info.size.height / scale).toInt())
            }.also { recent.put(reciter.photo, it) }
        } catch (_: IOException) { null }
    }
}
