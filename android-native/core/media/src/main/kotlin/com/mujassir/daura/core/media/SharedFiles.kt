package com.mujassir.daura.core.media

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/** Files made for sharing. They are in the cache, and gone some time after, or when a result is deleted. */
object SharedFiles {
    private const val FOLDER = "shared"

    /** A new, empty folder. What was made more than an hour ago goes; an app that was just sent a file may still be reading it. */
    fun folder(context: Context): File {
        val all = File(context.cacheDir, FOLDER)
        val old = System.currentTimeMillis() - 60 * 60 * 1000
        all.listFiles()?.filter { it.lastModified() < old }?.forEach { it.deleteRecursively() }
        return File(all, UUID.randomUUID().toString().take(8)).apply { mkdirs() }
    }

    fun clear(context: Context) { File(context.cacheDir, FOLDER).deleteRecursively() }

    /** Without what a file name cannot have. */
    fun name(text: String) = text.replace(Regex("[/\\\\:*?\"<>|\\p{Cntrl}]"), "-").trim().take(120)

    /** Opens the phone's own list of apps to send a file with. */
    fun share(context: Context, file: File, type: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TITLE, file.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(file.name, uri)
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
