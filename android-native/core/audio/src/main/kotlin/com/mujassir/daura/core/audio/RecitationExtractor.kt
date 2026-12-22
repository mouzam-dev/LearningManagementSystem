package com.mujassir.daura.core.audio

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ForwardingExtractorInput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.mp3.Mp3Extractor

/**
 * Reads an MP3 so that a seek lands exactly where the timings say. Most recitations have one bit rate, where the place of
 * any moment can be worked out. A few have a variable rate, whose own table of 100 places is off by up to half a minute in
 * a long surah: the table is hidden, and the file is read through up to the place, which is exact, and slower while streaming.
 */
@OptIn(UnstableApi::class)
internal class RecitationExtractor : Extractor {
    private var real: Mp3Extractor? = null
    private var output: ExtractorOutput? = null
    /** Where the variable file says that it has a table. */
    private var table = -1L

    override fun init(output: ExtractorOutput) { this.output = output }
    override fun sniff(input: ExtractorInput) = true

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val extractor = real ?: run {
            table = findTable(input)
            Mp3Extractor(if (table >= 0) Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING else Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING).also { real = it; it.init(output!!) }
        }
        return extractor.read(if (table >= 0 && input.position <= table) WithoutTable(input, table) else input, seekPosition)
    }

    override fun seek(position: Long, timeUs: Long) { real?.seek(position, timeUs) }
    override fun release() { real?.release() }
    override fun getUnderlyingImplementation(): Extractor = real ?: this

    private fun findTable(input: ExtractorInput): Long = try {
        val head = ByteArray(10)
        var start = input.position
        var more = input.peekFully(head, 0, 10, true)
        while (more && head.decodeToString(0, 3) == "ID3") {
            val size = (6..9).fold(0) { total, at -> total shl 7 or (head[at].toInt() and 0x7F) }
            start += 10 + size
            more = input.advancePeekPosition(size, true) && input.peekFully(head, 0, 10, true)
        }
        val frame = ByteArray(190)
        val at = if (more && input.peekFully(frame, 0, frame.size, true)) tableIn(frame) else -1
        if (at < 0) -1 else start + 10 + at
    } finally {
        input.resetPeekPosition()
    }

    /** The same bytes, but for the bit that says there is a table. */
    private class WithoutTable(input: ExtractorInput, private val table: Long) : ForwardingExtractorInput(input) {
        private fun hide(bytes: ByteArray, offset: Int, from: Long, count: Int) {
            val at = table - from
            if (at in 0 until count) (offset + at.toInt()).let { bytes[it] = (bytes[it].toInt() and TABLE.inv()).toByte() }
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int { val from = position; return super.read(buffer, offset, length).also { hide(buffer, offset, from, it) } }
        override fun readFully(target: ByteArray, offset: Int, length: Int, allowEndOfInput: Boolean): Boolean {
            val from = position
            return super.readFully(target, offset, length, allowEndOfInput).also { if (it) hide(target, offset, from, length) }
        }
        override fun readFully(target: ByteArray, offset: Int, length: Int) { val from = position; super.readFully(target, offset, length); hide(target, offset, from, length) }
        override fun peek(target: ByteArray, offset: Int, length: Int): Int { val from = peekPosition; return super.peek(target, offset, length).also { hide(target, offset, from, it) } }
        override fun peekFully(target: ByteArray, offset: Int, length: Int, allowEndOfInput: Boolean): Boolean {
            val from = peekPosition
            return super.peekFully(target, offset, length, allowEndOfInput).also { if (it) hide(target, offset, from, length) }
        }
        override fun peekFully(target: ByteArray, offset: Int, length: Int) { val from = peekPosition; super.peekFully(target, offset, length); hide(target, offset, from, length) }
    }

    companion object {
        private const val TABLE = 4

        /** "Xing" in the first frame marks a variable rate; "Info" is the same table for a constant one. Its last flag byte, or -1. */
        fun tableIn(frame: ByteArray): Int = String(frame, Charsets.ISO_8859_1).indexOf("Xing").let { if (it < 0 || it + 7 >= frame.size) -1 else it + 7 }
    }
}
