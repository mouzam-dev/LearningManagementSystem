package com.mujassir.daura.core.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.io.IOException
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Sound files read into memory and written from it. In memory, sound is 16 kHz mono, -1 to 1. */
object SoundFiles {
    const val RATE = 16000

    /**
     * Part of any sound file, in seconds. null when it cannot be read. Only that part is decoded, so a letter near the end of
     * a long recording comes as quickly as the first.
     */
    suspend fun read(file: File, from: Double = 0.0, to: Double = Double.MAX_VALUE): FloatArray? = read({ it.setDataSource(file.path) }, from, to)

    /** The same for a file, or an asset of the app (`asset:///`). */
    suspend fun read(context: Context, uri: Uri, from: Double = 0.0, to: Double = Double.MAX_VALUE): FloatArray? {
        val asset = uri.toString().removePrefix("asset:///").takeIf { it != uri.toString() } ?: return read({ it.setDataSource(context, uri, null) }, from, to)
        return read({ source -> context.assets.openFd(asset).use { source.setDataSource(it.fileDescriptor, it.startOffset, it.length) } }, from, to)
    }

    private suspend fun read(open: (MediaExtractor) -> Unit, from: Double, to: Double): FloatArray? = withContext(Dispatchers.IO) {
        val source = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            open(source)
            val track = (0 until source.trackCount).firstOrNull { source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: return@withContext null
            source.selectTrack(track)
            val format = source.getTrackFormat(track)
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            // A little earlier, as a frame of AAC needs the one before it.
            source.seekTo(max(0L, (from * 1e6).toLong() - 100_000), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
            decoder.configure(format, null, null, 0)
            decoder.start()
            val info = MediaCodec.BufferInfo()
            var samples = FloatArray(0)
            var count = 0
            var fed = false
            var idle = 0
            val last = if (to < 1e9) (to * 1e6).toLong() else Long.MAX_VALUE
            loop@ while (true) {
                currentCoroutineContext().ensureActive()
                if (!fed) {
                    val place = decoder.dequeueInputBuffer(WAIT)
                    if (place >= 0) {
                        val size = source.readSampleData(decoder.getInputBuffer(place)!!, 0)
                        val time = source.sampleTime
                        // One frame past the end, for what the decoder keeps back.
                        fed = size < 0 || last != Long.MAX_VALUE && time > last + 100_000
                        decoder.queueInputBuffer(place, 0, max(0, size), max(0, time), if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        source.advance()
                    }
                }
                val out = decoder.dequeueOutputBuffer(info, WAIT)
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    rate = decoder.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = decoder.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (out >= 0) {
                    idle = 0
                    if (info.size > 0) {
                        val piece = decoder.getOutputBuffer(out)!!.apply { position(info.offset); limit(info.offset + info.size) }.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val frames = piece.remaining() / channels
                        val begin = info.presentationTimeUs
                        val skip = max(0L, ((from * 1e6 - begin) * rate / 1e6).toLong()).coerceAtMost(frames.toLong()).toInt()
                        val keep = if (last == Long.MAX_VALUE) frames else ((last - begin) * rate / 1_000_000).coerceIn(skip.toLong(), frames.toLong()).toInt()
                        if (count + keep - skip > samples.size) samples = samples.copyOf(max(samples.size * 2, count + keep - skip + rate))
                        for (frame in skip until keep) {
                            var sum = 0
                            for (channel in 0 until channels) sum += piece[frame * channels + channel]
                            samples[count++] = sum / (32768f * channels)
                        }
                    }
                    decoder.releaseOutputBuffer(out, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break@loop
                } else if (fed && ++idle > 400) break@loop
            }
            if (count == 0) null else resampled(samples.copyOf(count), rate, RATE)
        } catch (_: IOException) { null } catch (_: IllegalStateException) { null } catch (_: IllegalArgumentException) { null } finally {
            codec?.release()
            source.release()
        }
    }

    /** At another rate, without what the new one cannot hold. */
    fun resampled(sound: FloatArray, from: Int, to: Int): FloatArray {
        if (from == to) return sound
        val step = from.toDouble() / to
        val cut = min(1.0, to.toDouble() / from) * 0.95
        val reach = ceil(16 / cut).toInt()
        // The filter for 256 places between two samples: near enough, and quick.
        val filters = Array(PHASES + 1) { phase ->
            val offset = phase.toDouble() / PHASES
            FloatArray(reach * 2) { tap ->
                val x = tap - reach + 1 - offset
                val window = if (abs(x) >= reach) 0.0 else 0.42 + 0.5 * cos(PI * x / reach) + 0.08 * cos(2 * PI * x / reach)
                ((if (abs(x) < 1e-9) cut else sin(PI * x * cut) / (PI * x)) * window).toFloat()
            }
        }
        return FloatArray((sound.size / step).toInt()) { index ->
            val place = index * step
            val whole = place.toInt()
            val filter = filters[((place - whole) * PHASES + 0.5).toInt()]
            var sum = 0f
            for (tap in filter.indices) {
                val at = whole + tap - reach + 1
                if (at in sound.indices) sum += sound[at] * filter[tap]
            }
            sum
        }
    }
    private const val PHASES = 256

    /** 16-bit sound compressed as AAC, whole, in memory. */
    internal suspend fun encode(sound: ShortArray, bits: Int = 64_000): Pair<MediaFormat, List<Packet>> {
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            codec.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, bits)
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val info = MediaCodec.BufferInfo()
            val packets = mutableListOf<Packet>()
            var format: MediaFormat? = null
            var at = 0
            val drain = { ending: Boolean ->
                codec.drain(info, ending, { format = it }) { buffer, about -> packets += Packet(ByteArray(about.size).also(buffer::get), about.presentationTimeUs, about.flags) }
            }
            while (at < sound.size) {
                currentCoroutineContext().ensureActive()
                val place = codec.dequeueInputBuffer(WAIT)
                if (place >= 0) {
                    val buffer = codec.getInputBuffer(place)!!.apply { clear() }.order(ByteOrder.LITTLE_ENDIAN)
                    val count = min(sound.size - at, buffer.remaining() / 2)
                    buffer.asShortBuffer().put(sound, at, count)
                    codec.queueInputBuffer(place, 0, count * 2, at * 1_000_000L / RATE, 0)
                    at += count
                }
                drain(false)
            }
            codec.feedEnd(at * 1_000_000L / RATE) { drain(false) }
            drain(true)
            return (format ?: throw IOException("Nothing was encoded")) to packets
        } finally { codec.release() }
    }

    /** Writes an M4A. The file only gets its name when it is whole. */
    suspend fun writeM4a(sound: FloatArray, into: File): File = withContext(Dispatchers.Default) {
        val (format, packets) = encode(shorts(sound))
        whole(into) { part ->
            val muxer = MediaMuxer(part.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val track = muxer.addTrack(format)
                muxer.start()
                packets.forEach { muxer.write(track, it) }
                muxer.stop()
            } finally { muxer.release() }
        }
    }

    internal fun shorts(sound: FloatArray) = ShortArray(sound.size) { (sound[it].coerceIn(-1f, 1f) * 32767).toInt().toShort() }
}

internal fun MediaMuxer.write(track: Int, packet: Packet) = writeSampleData(track, java.nio.ByteBuffer.wrap(packet.bytes),
    MediaCodec.BufferInfo().apply { set(0, packet.bytes.size, packet.time, packet.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) })

/** Lets [write] fill a temporary file, and names it [into] when that went well. */
internal inline fun whole(into: File, write: (File) -> Unit): File {
    into.parentFile?.mkdirs()
    val part = File(into.parentFile, "making-${into.name}")
    try {
        write(part)
        if (!part.renameTo(into)) throw IOException("Could not save ${into.name}")
        return into
    } finally { part.delete() }
}
