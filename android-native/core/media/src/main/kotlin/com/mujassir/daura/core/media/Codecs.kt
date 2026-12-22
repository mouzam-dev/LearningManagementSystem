package com.mujassir.daura.core.media

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import java.io.IOException
import java.nio.ByteBuffer

/** How long to wait for a codec, in microseconds, before looking at its other side. */
internal const val WAIT = 5_000L

/** One compressed frame of sound or picture. */
internal class Packet(val bytes: ByteArray, val time: Long, val flags: Int)

/** Hands out what the codec has ready. [ending]: wait for the last of it. true once the end was reached. */
internal inline fun MediaCodec.drain(info: MediaCodec.BufferInfo, ending: Boolean, changed: (MediaFormat) -> Unit, take: (ByteBuffer, MediaCodec.BufferInfo) -> Unit): Boolean {
    var waited = 0
    while (true) {
        val out = dequeueOutputBuffer(info, if (ending) WAIT * 2 else 0)
        when {
            out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> changed(outputFormat)
            out >= 0 -> {
                waited = 0
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    take(getOutputBuffer(out)!!.apply { position(info.offset); limit(info.offset + info.size) }, info)
                }
                releaseOutputBuffer(out, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
            }
            !ending -> return false
            ++waited > 400 -> throw IOException("The codec stopped answering")
        }
    }
}

/** H.264 in the form every chat app plays. */
internal fun videoFormat(width: Int, height: Int, rate: Int, bits: Int, keySeconds: Int, colors: YuvColors) =
    MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        setInteger(MediaFormat.KEY_BIT_RATE, bits)
        setInteger(MediaFormat.KEY_FRAME_RATE, rate)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, keySeconds)
        setInteger(MediaFormat.KEY_COLOR_STANDARD, if (colors == YuvColors.Hd) MediaFormat.COLOR_STANDARD_BT709 else MediaFormat.COLOR_STANDARD_BT601_NTSC)
        setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
    }

/** Gives the encoder one picture. Waits until it has room, handing out what is ready meanwhile. */
internal inline fun MediaCodec.feed(picture: YuvPicture, time: Long, relieve: () -> Unit) {
    var waited = 0
    while (true) {
        val place = dequeueInputBuffer(WAIT)
        if (place >= 0) {
            val image = getInputImage(place) ?: throw IOException("The encoder takes no pictures")
            picture.into(image)
            queueInputBuffer(place, 0, picture.width * picture.height * 3 / 2, time, 0)
            return
        }
        relieve()
        if (++waited > 800) throw IOException("The encoder stopped answering")
    }
}

internal inline fun MediaCodec.feedEnd(time: Long, relieve: () -> Unit) {
    var waited = 0
    while (true) {
        val place = dequeueInputBuffer(WAIT)
        if (place >= 0) { queueInputBuffer(place, 0, 0, time, MediaCodec.BUFFER_FLAG_END_OF_STREAM); return }
        relieve()
        if (++waited > 800) throw IOException("The encoder stopped answering")
    }
}
