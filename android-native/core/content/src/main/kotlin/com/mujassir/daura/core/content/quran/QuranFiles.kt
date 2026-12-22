package com.mujassir.daura.core.content.quran

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.nio.ByteBuffer

// Reads what CopyContent in this module's build.gradle.kts writes. Change both together.

internal object QuranFiles {
    fun words(file: ByteArray): Words {
        val buffer = ByteBuffer.wrap(file)
        val offsets = ints(buffer, buffer.getInt() + 1)
        return Words(offsets, file.copyOfRange(buffer.position(), file.size))
    }

    private fun ints(buffer: ByteBuffer, count: Int) = IntArray(count).also {
        buffer.asIntBuffer().get(it)
        buffer.position(buffer.position() + count * 4)
    }

    fun text(index: ByteArray, indoPak: ByteArray, uthmani: ByteArray): QuranText {
        val buffer = ByteBuffer.wrap(index)
        val count = buffer.getInt()
        val rows = ints(buffer, count * 4)
        val spoken = words(uthmani)
        val surahs = IntArray(count) { rows[it * 4] }
        val starts = IntArray(116)
        for (verse in count - 1 downTo 0) starts[surahs[verse]] = verse
        val rest = DataInputStream(ByteArrayInputStream(index, buffer.position(), index.size - buffer.position()))
        val chapters = List(rest.readInt()) {
            val id = rest.readInt()
            Chapter(id, rest.readUTF(), rest.readUTF(), rest.readInt(), rest.readUTF(), rest.readBoolean(), starts[id])
        }
        val juz = List(rest.readInt()) {
            val (number, surah, ayah) = List(3) { rest.readInt() }
            Juz(number, surah, ayah, starts[surah] + ayah - 1)
        }
        return QuranText(
            words(indoPak), spoken, surahs, IntArray(count) { rows[it * 4 + 1] }, IntArray(count) { rows[it * 4 + 2] },
            IntArray(count + 1) { if (it < count) rows[it * 4 + 3] else spoken.size + 1 }, chapters, juz,
        )
    }

    fun layout(kind: MushafKind, file: ByteArray): MushafLayout {
        val buffer = ByteBuffer.wrap(file)
        val pages = List(buffer.getInt()) { mutableListOf<MushafLine>() }
        val lines = buffer.getInt()
        val count = buffer.getInt()
        val rows = ints(buffer, count * 7)
        for (at in 0 until count * 7 step 7) pages[rows[at] - 1] += MushafLine(
            MushafLine.Kind.entries[rows[at + 2]], rows[at + 3] == 1, rows[at + 4], rows[at + 5], rows[at + 6],
        )
        return MushafLayout(kind, lines, pages)
    }
}
