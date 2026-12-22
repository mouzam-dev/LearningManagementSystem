package com.mujassir.daura.core.audio

import android.app.Application
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A seek must land where the timings say, or the wrong word is marked. The files are made up: each frame holds its own number. */
@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RecitationExtractorTest {
    /** Milliseconds in a frame of 44.1 kHz. */
    private val frame = 1152 * 1000 / 44_100.0

    private class Reader(private val file: ByteArray, var at: Int) : DataReader {
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (at >= file.size) return C.RESULT_END_OF_INPUT
            val count = minOf(length, file.size - at)
            file.copyInto(buffer, offset, at, at + count)
            at += count
            return count
        }
    }

    private class Track : TrackOutput {
        val held = ByteArrayOutputStream()
        val samples = mutableListOf<Pair<Long, Int>>()
        override fun format(format: Format) {}
        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
            val bytes = ByteArray(length)
            val count = input.read(bytes, 0, length)
            if (count > 0) held.write(bytes, 0, count)
            return count
        }
        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) { ByteArray(length).also { data.readBytes(it, 0, length); held.write(it) } }
        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
            val bytes = held.toByteArray()
            samples += timeUs to (0..3).sumOf { bytes[bytes.size - offset - size + 40 + it].toInt() shl (it * 7) }
            held.reset()
        }
    }

    /** What is heard first at or after a moment: when it is said to be, and when it really is. */
    private fun seek(file: ByteArray, ms: Long): Pair<Double, Double> {
        val track = Track()
        var map: SeekMap? = null
        val extractor: Extractor = RecitationExtractor()
        extractor.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int) = track
            override fun endTracks() {}
            override fun seekMap(seekMap: SeekMap) { map = seekMap }
        })
        var input = DefaultExtractorInput(Reader(file, 0), 0, file.size.toLong())
        val holder = PositionHolder()
        fun step() {
            if (extractor.read(input, holder) == Extractor.RESULT_SEEK) input = DefaultExtractorInput(Reader(file, holder.position.toInt()), holder.position, file.size.toLong())
        }
        while (map == null || track.samples.isEmpty()) step()
        val point = map!!.getSeekPoints(ms * 1000).first
        extractor.seek(point.position, ms * 1000)
        track.samples.clear()
        track.held.reset()
        input = DefaultExtractorInput(Reader(file, point.position.toInt()), point.position, file.size.toLong())
        while (track.samples.none { it.first >= ms * 1000 }) step()
        return track.samples.first { it.first >= ms * 1000 }.let { it.first / 1000.0 to it.second * frame }
    }

    @Test fun `one bit rate`() {
        val file = mp3(variable = false)
        for (ms in listOf(5_000L, 123_456L, 400_000L)) seek(file, ms).let { (said, real) -> assertTrue("$ms: said $said, is $real", abs(said - real) < 60 && abs(said - ms) < 60) }
    }

    @Test fun `a variable rate`() {
        val file = mp3(variable = true)
        for (ms in listOf(5_000L, 200_000L, 400_000L)) seek(file, ms).let { (said, real) -> assertTrue("$ms: said $said, is $real", abs(said - real) < 60 && abs(said - ms) < 60) }
    }
}
