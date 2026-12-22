package com.mujassir.daura.core.content.quran

import android.content.Context
import android.graphics.Typeface
import android.util.LruCache
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.net.Downloader
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

/**
 * The Madinah Mushaf's own lettering (King Fahd Complex, QPC V2). Every page has its own font, in which each word is one
 * drawing. A font is downloaded when its page is first shown, and kept. Until it is there, or offline, the bundled
 * `UthmanicHafs.ttf` stands in. A wrong font would show real but wrong words, so only whole files are used.
 */
@Singleton
class MadinahFonts @Inject constructor(
    @ApplicationContext private val context: Context, private val downloader: Downloader, @AppScope private val scope: CoroutineScope,
) {
    private val faces = LruCache<Int, Typeface>(32)

    /** The page's font, if it was used lately. */
    fun now(page: Int): Typeface? = faces[page]

    /** The page's font, downloaded if need be. null: not now; ask again when the page is next shown. Leaving does not stop it. */
    suspend fun load(page: Int): Typeface? {
        if (page !in 1..MushafKind.Madinah.pages) return null
        faces[page]?.let { return it }
        return scope.async {
            try {
                val file = File(context.noBackupFilesDir, "MadinahFont/v2-$page.ttf")
                downloader.download("https://quran.com/fonts/quran/hafs/v2/ttf/p$page.ttf", file, accept = ::isTrueType)
                withContext(Dispatchers.IO) { Typeface.Builder(file).build() }?.also { faces.put(page, it) } ?: run { file.delete(); null }
            } catch (_: IOException) { null } catch (_: RuntimeException) { null }
        }.await()
    }

    private fun isTrueType(head: ByteArray) = head.size > 4 && head[0].toInt() == 0 && head[1].toInt() == 1 && head[2].toInt() == 0 && head[3].toInt() == 0
}
