package com.mujassir.daura.core.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * One slide of a lesson's video. [draw] paints it on 360 × 640 points when its turn comes, and [later] what takes its place
 * after so many seconds: a word lighting up as it is said. Times are in seconds.
 */
class Slide(
    val seconds: Double,
    /** 16 kHz mono sound that starts with the slide. What is longer than the slide is cut off. */
    val sound: FloatArray? = null,
    /** Draw the sound as a wave that fills as it plays ([VideoMaker.WAVE]). */
    val wave: Boolean = false,
    /** A camera clip in the corner ([VideoMaker.CORNER]). */
    val film: Film? = null,
    /** In order of time. */
    val later: List<Later> = emptyList(),
    val draw: (Canvas) -> Unit,
) {
    class Later(val from: Double, val draw: (Canvas) -> Unit)

    /**
     * [start]: where in the clip the slide begins. [still]: one picture throughout. The same clip in slides that follow each
     * other is read on, never back.
     */
    class Film(val clip: File, val start: Double, val still: Boolean = false)
}

/**
 * Makes the video of a lesson to share: 720 × 1280, 15 pictures a second, H.264 and AAC. Whatever a slide shows, picture and
 * sound are both counted from the start of the video, so they stay together to the end.
 */
object VideoMaker {
    /** In points; the video has twice as many pixels. */
    const val WIDTH = 360
    const val HEIGHT = 640
    /** Where the wave is drawn, and the child, in points. Slides leave these free. */
    val WAVE = RectF(40f, 316f, 320f, 356f)
    val CORNER = RectF(20f, 462f, 138f, 580f)

    private const val SCALE = 2
    private const val FPS = 15
    private const val BARS = 40

    /** [progress]: 0 to 1. Cancelling stops it and leaves no file. */
    suspend fun make(slides: List<Slide>, into: File, progress: (Float) -> Unit = {}): File = withContext(Dispatchers.Default) {
        val (soundFormat, packets) = SoundFiles.encode(soundtrack(slides))
        whole(into) { part -> Making(part, soundFormat, packets).use { it.make(slides, progress) } }.also { progress(1f) }
    }

    /** All the sound, each piece where its slide begins. */
    internal fun soundtrack(slides: List<Slide>): ShortArray {
        val all = ShortArray((slides.sumOf { it.seconds } * SoundFiles.RATE).toInt())
        var start = 0.0
        for (slide in slides) {
            val at = (start * SoundFiles.RATE).roundToLong().toInt()
            slide.sound?.let { sound ->
                val most = min(all.size - at, (slide.seconds * SoundFiles.RATE).toInt())
                SoundFiles.shorts(if (sound.size > most) sound.copyOf(max(0, most)) else sound).copyInto(all, at)
            }
            start += slide.seconds
        }
        return all
    }

    /** How loud each of the wave's bars is, against the loudest. */
    internal fun peaks(sound: FloatArray, bars: Int = BARS): FloatArray {
        if (sound.size < bars) return FloatArray(0)
        val part = sound.size / bars
        val levels = FloatArray(bars) { bar ->
            var energy = 0f
            for (i in bar * part until (bar + 1) * part) energy += sound[i] * sound[i]
            sqrt(energy / part)
        }
        val top = max(levels.max(), 0.001f)
        return FloatArray(bars) { max(0.08f, levels[it] / top) }
    }

    private class Making(file: File, soundFormat: MediaFormat, private val sound: List<Packet>) : AutoCloseable {
        private val width = WIDTH * SCALE
        private val height = HEIGHT * SCALE
        private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        private val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        private val soundTrack = muxer.addTrack(soundFormat)
        private var pictureTrack = -1
        private var soundAt = 0
        private val info = MediaCodec.BufferInfo()

        private val yuv = YuvPicture(width, height, YuvColors.Hd)
        private val slide = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        private val screen = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        private val canvas = Canvas(screen)
        private val pixels = IntArray(width * height)
        private val whole = Rect(0, 0, width, height)
        private val waveArea = WAVE.pixels()
        private val cornerArea = CORNER.pixels().apply { inset(-6, -6) }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        private var film: ClipFrames? = null
        private var filmFile: File? = null

        private fun RectF.pixels() = Rect((left * SCALE).toInt(), (top * SCALE).toInt(), (right * SCALE).toInt(), (bottom * SCALE).toInt())

        suspend fun make(slides: List<Slide>, progress: (Float) -> Unit) {
            codec.configure(videoFormat(width, height, FPS, 900_000, 2, YuvColors.Hd), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val total = slides.sumOf { it.seconds }
            var start = 0.0
            var frame = 0
            for (one in slides) {
                val end = start + one.seconds
                val peaks = if (one.wave && one.sound != null) peaks(one.sound) else FloatArray(0)
                val length = (one.sound?.size ?: 0) / SoundFiles.RATE.toDouble()
                var part = -1
                var filled = -1
                open(one.film)
                paint(one.draw)
                var fresh = true
                while (frame.toDouble() / FPS < end) {
                    currentCoroutineContext().ensureActive()
                    val at = frame.toDouble() / FPS - start
                    val now = one.later.indexOfLast { it.from <= at }
                    if (now != part) { part = now; paint(one.later[now].draw); fresh = true }
                    val done = if (length > 0) (0 until peaks.size).count { (it + 0.5) / BARS <= at / length } else 0
                    val face = one.film?.let { film?.at(it.start + if (it.still) 0.0 else at) }
                    if (fresh) show(whole, peaks, done, face)
                    else {
                        if (done != filled && peaks.isNotEmpty()) show(waveArea, peaks, done, face)
                        if (film?.changed == true) show(cornerArea, peaks, done, face)
                    }
                    fresh = false
                    filled = done
                    codec.feed(yuv, frame * 1_000_000L / FPS) { drain(false) }
                    drain(false)
                    frame++
                    if (frame % 5 == 0) progress((frame.toDouble() / FPS / total).coerceIn(0.0, 0.99).toFloat())
                }
                start = end
            }
            codec.feedEnd(frame * 1_000_000L / FPS) { drain(false) }
            drain(true)
            writeSound(Long.MAX_VALUE)
            muxer.stop()
        }

        private fun open(wanted: Slide.Film?) {
            if (wanted?.clip == filmFile) return
            film?.close()
            filmFile = wanted?.clip
            film = wanted?.let { ClipFrames.open(it.clip) }
        }

        private fun paint(draw: (Canvas) -> Unit) = Canvas(slide).run {
            drawColor(BACKGROUND)
            scale(SCALE.toFloat(), SCALE.toFloat())
            draw(this)
        }

        /** Paints a part of the picture afresh, and only that. */
        private fun show(area: Rect, peaks: FloatArray, done: Int, face: Bitmap?) {
            canvas.save()
            canvas.clipRect(area)
            canvas.drawBitmap(slide, 0f, 0f, null)
            if (peaks.isNotEmpty() && Rect.intersects(area, waveArea)) {
                val step = waveArea.width() / BARS.toFloat()
                peaks.forEachIndexed { index, peak ->
                    paint.color = if (index < done) 0xFFA3751F.toInt() else 0xFFD1CCBF.toInt()
                    val x = waveArea.left + index * step + step * 0.2f
                    val tall = waveArea.height() * peak / 2
                    canvas.drawRoundRect(x, waveArea.exactCenterY() - tall, x + step * 0.6f, waveArea.exactCenterY() + tall, step * 0.3f, step * 0.3f, paint)
                }
            }
            if (face != null && Rect.intersects(area, cornerArea)) {
                val frame = CORNER.pixels()
                val round = frame.width() * 0.2f
                val shape = Path().apply { addRoundRect(RectF(frame), round, round, Path.Direction.CW) }
                canvas.save()
                canvas.clipPath(shape)
                // Filled, and cut at the sides when it is not square.
                val side = min(face.width, face.height)
                val from = Rect((face.width - side) / 2, (face.height - side) / 2, (face.width + side) / 2, (face.height + side) / 2)
                canvas.drawBitmap(face, from, frame, paint)
                canvas.restore()
                paint.color = -1
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 5f
                canvas.drawPath(shape, paint)
                paint.style = Paint.Style.FILL
            }
            canvas.restore()
            screen.getPixels(pixels, 0, area.width(), area.left, area.top, area.width(), area.height())
            yuv.put(pixels, area.left, area.top, area.width(), area.height())
        }

        private fun drain(ending: Boolean) = codec.drain(info, ending, { pictureTrack = muxer.addTrack(it); muxer.start() }) { buffer, about ->
            writeSound(about.presentationTimeUs)
            muxer.writeSampleData(pictureTrack, buffer, about)
        }

        /** The sound up to a moment, so that both lie side by side in the file. */
        private fun writeSound(until: Long) {
            while (soundAt < sound.size && sound[soundAt].time <= until) muxer.write(soundTrack, sound[soundAt++])
        }

        override fun close() {
            film?.close()
            codec.release()
            muxer.release()
        }
    }

    /** The paper behind every slide. */
    const val BACKGROUND = 0xFFF6F4EE.toInt()
}
