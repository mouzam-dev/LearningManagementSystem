package com.mujassir.daura.core.media

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File

/** Writes one camera clip: H.264, 480 × 480, 15 pictures a second at most, no sound. For one thread. */
internal class ClipWriter(val file: File) {
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private val muxer: MediaMuxer
    private val info = MediaCodec.BufferInfo()
    private var track = -1
    private var last = 0L
    /** When its first picture was taken, on the clock of [System.nanoTime]; 0 while there is none. */
    var first = 0L
        private set

    init {
        file.parentFile?.mkdirs()
        muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            codec.configure(videoFormat(SIDE, SIDE, FPS, 500_000, 1, YuvColors.Small), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
        } catch (error: Exception) { drop(); throw error }
    }

    /** Whether a picture taken now is wanted, or the last one is too fresh. */
    fun wants(nanos: Long) = first == 0L || nanos - last >= NANOS / FPS * 8 / 10

    fun add(picture: YuvPicture, nanos: Long) {
        if (first == 0L) first = nanos
        last = nanos
        codec.feed(picture, (nanos - first) / 1000) { drain(false) }
        drain(false)
    }

    private fun drain(ending: Boolean) = codec.drain(info, ending, { track = muxer.addTrack(it); muxer.start() }) { buffer, about ->
        muxer.writeSampleData(track, buffer, about)
    }

    /** Closes the file. false: there was nothing to keep, and no file is left. */
    fun finish(): Boolean {
        val made = first != 0L && runCatching {
            codec.feedEnd((last - first) / 1000 + 1_000_000 / FPS) { drain(false) }
            drain(true)
            muxer.stop()
        }.isSuccess
        release()
        if (!made) file.delete()
        return made
    }

    fun drop() {
        release()
        file.delete()
    }

    private fun release() {
        codec.release()
        runCatching { muxer.release() }
    }

    companion object {
        const val SIDE = 480
        private const val FPS = 15
        private const val NANOS = 1_000_000_000L
    }
}
