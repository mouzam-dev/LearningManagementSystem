package com.mujassir.daura.feature.prayer

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.mujassir.daura.core.content.prayer.PrayerBooks
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The pictures of the prayer book. */
@Singleton
class Books @Inject constructor(@ApplicationContext private val context: Context, val texts: PrayerBooks) {
    private val pictures = LruCache<String, ImageBitmap>(12)

    /** Width by height of each picture, so that the page does not jump when they appear. */
    suspend fun shapes(files: Set<String>): Map<String, Float> = withContext(Dispatchers.IO) {
        files.mapNotNull { file ->
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching { open(file).use { BitmapFactory.decodeStream(it, null, size) } }
            if (size.outWidth > 0 && size.outHeight > 0) file to size.outWidth.toFloat() / size.outHeight else null
        }.toMap()
    }

    fun ready(file: String): ImageBitmap? = pictures[file]
    suspend fun picture(file: String): ImageBitmap? = pictures[file] ?: withContext(Dispatchers.IO) {
        runCatching { open(file).use(BitmapFactory::decodeStream) }.getOrNull()?.asImageBitmap()?.also { pictures.put(file, it) }
    }

    /** The book names them .png, and they are kept as .jpg. */
    private fun open(file: String): InputStream = context.assets.open("salah/${file.substringBeforeLast('.')}.jpg")
}
