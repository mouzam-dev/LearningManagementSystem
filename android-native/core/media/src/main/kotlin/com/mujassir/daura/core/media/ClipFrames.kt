package com.mujassir.daura.core.media

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import java.io.Closeable
import java.io.File

/** Reads a camera clip picture by picture, forwards only. Blocks: not for the main thread. */
internal class ClipFrames private constructor(private val file: File, private var reader: Reader) : Closeable {
    /** A clip opened, and its decoder. [plain]: Android's own, which computes on the processor. */
    private class Reader(val source: MediaExtractor, val codec: MediaCodec, val plain: Boolean) {
        fun release() { codec.release(); source.release() }
    }

    private val source get() = reader.source
    private val codec get() = reader.codec
    private val info = MediaCodec.BufferInfo()
    private var fed = false
    private var ended = false
    private var colors = YuvColors.Small
    private var pixels = IntArray(0)
    /** The picture shown now, and the one after it, which waits until its time. */
    private var shown: Bitmap? = null
    private var next: Int = -1
    private var nextTime = 0L
    /** Whether [at] gave another picture than the time before. */
    var changed = false
        private set

    /** The picture at a moment of the clip: the last one before it, or the first. null when there is none. */
    fun at(seconds: Double): Bitmap? {
        val time = (seconds * 1e6).toLong()
        changed = false
        return try {
            until(time)
        } catch (error: IllegalStateException) {
            // Some phones' own decoders give up on a clip after they took it. The plain one reads it from its start.
            Log.w("Daura", "A clip's decoder failed", error)
            next = -1
            ended = true
            if (!reader.plain) open(file, plain = true)?.let {
                reader.release()
                reader = it
                fed = false
                ended = false
                runCatching { until(time) }.onFailure { next = -1; ended = true }
            }
            shown
        }
    }

    private fun until(time: Long): Bitmap? {
        while (true) {
            if (next < 0 && !ended) advance()
            if (next < 0 || shown != null && nextTime > time) return shown
            show()
        }
    }

    private fun advance() {
        var idle = 0
        while (next < 0 && !ended) {
            if (!fed) {
                val place = codec.dequeueInputBuffer(WAIT)
                if (place >= 0) {
                    val size = source.readSampleData(codec.getInputBuffer(place)!!, 0)
                    fed = size < 0
                    codec.queueInputBuffer(place, 0, maxOf(0, size), maxOf(0, source.sampleTime), if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    source.advance()
                }
            }
            val out = codec.dequeueOutputBuffer(info, WAIT)
            when {
                out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val format = codec.outputFormat
                    colors = if (format.containsKey(MediaFormat.KEY_COLOR_STANDARD) && format.getInteger(MediaFormat.KEY_COLOR_STANDARD) == MediaFormat.COLOR_STANDARD_BT709) YuvColors.Hd else YuvColors.Small
                }
                out >= 0 -> {
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) ended = true
                    if (info.size > 0) { next = out; nextTime = info.presentationTimeUs } else codec.releaseOutputBuffer(out, false)
                }
                ++idle > 400 -> ended = true
            }
        }
    }

    private fun show() {
        val image = codec.getOutputImage(next)
        if (image != null) {
            val crop = image.cropRect
            val width = crop.width()
            val height = crop.height()
            if (pixels.size != width * height) pixels = IntArray(width * height)
            val (y, u, v) = image.planes
            pixels(y.buffer, y.rowStride, u.buffer, v.buffer, u.rowStride, u.pixelStride, crop.left, crop.top, width, height, colors, pixels)
            val bitmap = shown?.takeIf { it.width == width && it.height == height } ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
            shown = bitmap
            changed = true
        }
        codec.releaseOutputBuffer(next, false)
        next = -1
    }

    override fun close() {
        reader.release()
    }

    companion object {
        /** null when the clip cannot be read: the lesson is then shown without it. */
        fun open(file: File): ClipFrames? = (open(file, plain = false) ?: open(file, plain = true))?.let { ClipFrames(file, it) }

        private fun open(file: File, plain: Boolean): Reader? {
            val source = MediaExtractor()
            var codec: MediaCodec? = null
            return try {
                source.setDataSource(file.path)
                val track = (0 until source.trackCount).first { source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                source.selectTrack(track)
                val format = source.getTrackFormat(track)
                val mime = format.getString(MediaFormat.KEY_MIME)!!
                codec = if (!plain) MediaCodec.createDecoderByType(mime) else MediaCodec.createByCodecName(
                    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                        .first { !it.isEncoder && it.isSoftwareOnly && mime in it.supportedTypes }.name,
                )
                format.setInteger(MediaFormat.KEY_COLOR_FORMAT, android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                codec.configure(format, null, null, 0)
                codec.start()
                Reader(source, codec, plain)
            } catch (error: Exception) {
                Log.w("Daura", "A clip could not be read", error)
                codec?.release()
                source.release()
                null
            }
        }
    }
}
