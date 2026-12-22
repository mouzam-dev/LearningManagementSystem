package com.mujassir.daura.feature.family

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.mujassir.daura.core.data.family.FamilyMedia
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** The phone's own codecs, for the small copies the family gets. What is on the device that made them stays as it was. */
class DeviceMedia @Inject constructor(@ApplicationContext private val context: Context) : FamilyMedia {
    override suspend fun smallVoice(wave: File, into: File): Boolean = work("make a voice small") {
        RandomAccessFile(wave, "r").use { file ->
            val sound = WaveInfo.read(file) ?: return@use false
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sound.rate, 1).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, 32_000)
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            val muxer = MediaMuxer(into.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var track = -1
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()
                file.seek(sound.start)
                var left = sound.size
                var frames = 0L
                run(codec, feed = { buffer ->
                    val bytes = ByteArray(minOf(left, (buffer.remaining() / (2 * sound.channels) * (2 * sound.channels)).toLong(), 8192L * sound.channels).toInt())
                    file.readFully(bytes)
                    left -= bytes.size
                    val mono = mono(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN), sound.channels)
                    buffer.put(mono)
                    Fed(mono.size, frames * 1_000_000 / sound.rate, last = left <= 0).also { frames += mono.size / 2 }
                }, changed = { track = muxer.addTrack(it); muxer.start() }, take = { buffer, info ->
                    if (track >= 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) muxer.writeSampleData(track, buffer, info)
                })
                if (track >= 0) muxer.stop()
            } finally {
                codec.release()
                muxer.release()
            }
            track >= 0
        }
    }

    override suspend fun keepVoice(sound: File, into: File): Boolean = work("open a voice") {
        val source = MediaExtractor()
        try {
            source.setDataSource(sound.path)
            val index = (0 until source.trackCount).firstOrNull { source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return@work false
            source.selectTrack(index)
            val format = source.getTrackFormat(index)
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            into.outputStream().buffered().use { made ->
                made.write(ByteArray(WaveInfo.HEADER))
                try {
                    codec.configure(format, null, null, 0)
                    codec.start()
                    run(codec, feed = { buffer ->
                        val size = source.readSampleData(buffer, 0)
                        if (size < 0) Fed(0, 0, last = true) else Fed(size, source.sampleTime, last = false).also { source.advance() }
                    }, changed = { rate = it.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = it.getInteger(MediaFormat.KEY_CHANNEL_COUNT) },
                        take = { buffer, _ -> made.write(mono(buffer.order(ByteOrder.LITTLE_ENDIAN), channels)) })
                } finally { codec.release() }
            }
            val size = into.length() - WaveInfo.HEADER
            if (size <= 0) return@work false
            RandomAccessFile(into, "rw").use { it.write(WaveInfo.header(rate, size)) }
            true
        } finally { source.release() }
    }

    /** Just big enough for the corner of a shared video and the review screen. */
    @OptIn(UnstableApi::class)
    override suspend fun smallClip(clip: File, into: File): Boolean {
        val made = withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { waiting ->
                val transformer = Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H265)
                    .setEncoderFactory(DefaultEncoderFactory.Builder(context).setRequestedVideoEncoderSettings(
                        VideoEncoderSettings.Builder().setBitrate(70_000).setiFrameIntervalSeconds(1f).build()).build())
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, result: ExportResult) { if (waiting.isActive) waiting.resume(true) }
                        override fun onError(composition: Composition, result: ExportResult, error: ExportException) {
                            Log.w("Daura", "Could not make a clip small", error)
                            if (waiting.isActive) waiting.resume(false)
                        }
                    }).build()
                waiting.invokeOnCancellation { context.mainExecutor.execute(transformer::cancel) }
                transformer.start(EditedMediaItem.Builder(MediaItem.fromUri(android.net.Uri.fromFile(clip))).setRemoveAudio(true)
                    .setEffects(Effects(emptyList(), listOf(Presentation.createForWidthAndHeight(SIDE, SIDE, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)))).build(), into.path)
            }
        }
        // A clip that was small already goes as it is.
        return withContext(Dispatchers.IO) { if (made && clip.length() <= into.length()) clip.copyTo(into, overwrite = true); made }
    }

    private class Fed(val size: Int, val time: Long, val last: Boolean)

    private suspend fun run(codec: MediaCodec, feed: (ByteBuffer) -> Fed, changed: (MediaFormat) -> Unit, take: (ByteBuffer, MediaCodec.BufferInfo) -> Unit) {
        val info = MediaCodec.BufferInfo()
        var fed = false
        var waited = 0
        while (true) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (!fed) {
                val place = codec.dequeueInputBuffer(WAIT)
                if (place >= 0) {
                    val piece = feed(codec.getInputBuffer(place)!!.apply { clear() })
                    codec.queueInputBuffer(place, 0, piece.size, piece.time, if (piece.last) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    fed = piece.last
                }
            }
            val out = codec.dequeueOutputBuffer(info, WAIT)
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) changed(codec.outputFormat)
            else if (out >= 0) {
                waited = 0
                if (info.size > 0) take(codec.getOutputBuffer(out)!!.apply { position(info.offset); limit(info.offset + info.size) }, info)
                codec.releaseOutputBuffer(out, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            } else if (fed && ++waited > 500) error("The codec stopped answering")
        }
    }

    private suspend fun work(what: String, work: suspend () -> Boolean): Boolean = withContext(Dispatchers.IO) {
        try { work() } catch (stopped: CancellationException) { throw stopped } catch (error: Exception) { Log.w("Daura", "Could not $what", error); false }
    }

    private companion object {
        /** The corner of the shared video is 236 pixels. */
        const val SIDE = 240
        const val WAIT = 10_000L
    }
}

/** 16-bit sound with one channel, whatever it came with. */
internal fun mono(from: ByteBuffer, channels: Int): ByteArray {
    val frames = from.remaining() / (2 * channels)
    val made = ByteBuffer.allocate(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
    repeat(frames) {
        var sum = 0
        repeat(channels) { sum += from.short }
        made.putShort((sum / channels).toShort())
    }
    return made.array()
}

/** Where the 16-bit sound is in a WAV file. */
internal class WaveInfo(val rate: Int, val channels: Int, val start: Long, val size: Long) {
    companion object {
        const val HEADER = 44

        /** null when it is not a 16-bit WAV with something in it. */
        fun read(file: RandomAccessFile): WaveInfo? {
            val head = ByteArray(12)
            if (file.length() < HEADER) return null
            file.seek(0); file.readFully(head)
            if (String(head, 0, 4, Charsets.US_ASCII) != "RIFF" || String(head, 8, 4, Charsets.US_ASCII) != "WAVE") return null
            var rate = 0
            var channels = 0
            while (file.filePointer + 8 <= file.length()) {
                val box = ByteArray(8).also(file::readFully)
                val size = ByteBuffer.wrap(box, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xffffffffL
                val at = file.filePointer
                when (String(box, 0, 4, Charsets.US_ASCII)) {
                    "fmt " -> {
                        val format = ByteBuffer.wrap(ByteArray(16).also(file::readFully)).order(ByteOrder.LITTLE_ENDIAN)
                        channels = format.getShort(2).toInt()
                        rate = format.getInt(4)
                        if (format.getShort(14).toInt() != 16) return null
                    }
                    "data" -> {
                        // A recording that was cut short may name more than there is.
                        val whole = minOf(size, file.length() - at).let { if (channels > 0) it - it % (2 * channels) else 0 }
                        return if (rate > 0 && whole > 0) WaveInfo(rate, channels, at, whole) else null
                    }
                }
                file.seek(at + size + size % 2)
            }
            return null
        }

        fun header(rate: Int, size: Long): ByteArray = ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt((36 + size).toInt()); put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(rate); putInt(rate * 2); putShort(2); putShort(16); put("data".toByteArray()); putInt(size.toInt())
        }.array()
    }
}
