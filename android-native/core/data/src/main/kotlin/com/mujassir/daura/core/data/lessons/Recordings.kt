package com.mujassir.daura.core.data.lessons

import android.content.Context
import com.mujassir.daura.core.data.json.key
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** The recordings and camera clips of lessons, one folder for each attempt. They stay out of backups. */
@Singleton
class Recordings @Inject constructor(@ApplicationContext context: Context) {
    val root = File(context.noBackupFilesDir, "recordings")

    fun folder(attempt: UUID) = File(root, attempt.key)

    /** The file, if it is on this device. */
    fun file(attempt: UUID, name: String?): File? = name?.let { File(folder(attempt), it) }?.takeIf { it.isFile }
    fun voice(item: QaidaItemOutcome, attempt: UUID) = file(item.attempt ?: attempt, item.recording)
    fun clip(item: QaidaItemOutcome, attempt: UUID) = file(item.attempt ?: attempt, item.clip)
    fun voice(ayah: QuranAyahOutcome, attempt: UUID) = file(ayah.attempt ?: attempt, ayah.recording)

    /** Writes a file under a temporary name first, so that a recording that exists is whole. Returns its name, or null. */
    fun keep(attempt: UUID, name: String, bytes: ByteArray): String? = runCatching {
        val folder = folder(attempt).apply { mkdirs() }
        val part = File(folder, "$name.part")
        part.writeBytes(bytes)
        check(part.renameTo(File(folder, name)))
        name
    }.getOrNull()

    /** Moves a finished file, such as a camera clip, into the attempt's folder. */
    fun keep(attempt: UUID, name: String, file: File): String? = runCatching {
        val target = File(folder(attempt).apply { mkdirs() }, name)
        if (!file.renameTo(target)) { file.copyTo(target, overwrite = true); file.delete() }
        name
    }.getOrNull()

    fun size(attempt: UUID): Long = folder(attempt).walkBottomUp().filter { it.isFile }.sumOf { it.length() }
    fun delete(attempt: UUID) { folder(attempt).deleteRecursively() }

    companion object {
        /** Such as 003.wav: the item's place in the lesson, or the ayah. */
        fun wave(number: Int) = "%03d.wav".format(java.util.Locale.ROOT, number)
        fun film(number: Int) = "%03d.mp4".format(java.util.Locale.ROOT, number)
    }
}
