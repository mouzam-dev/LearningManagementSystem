package com.mujassir.daura.reciteengine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The sound picture Whisper models take in: 80 bands, 100 frames a second. It keeps its memory from one picture to the
 * next, so use one for each ear, and not from two threads.
 */
class MelPicture {
    /** The last picture: one row of [width] for each band. Larger than it needs to be. */
    var values = FloatArray(0)
        private set
    /** Frames in the last picture: even, and at most 3000 (30 s). */
    var width = 0
        private set

    private val re = FloatArray(SIZE)
    private val im = FloatArray(SIZE)
    private val work = FloatArray(2 * SIZE)

    /** Draws the first [count] of [audio], with [lead] samples of silence before and after it. Returns [width]. */
    fun draw(audio: FloatArray, count: Int = audio.size, lead: Int = Ear.LEAD): Int {
        val total = count + 2 * lead
        require(total > HALF) { "Too little sound" }
        width = min(3000, total / HOP / 2 * 2)
        if (values.size < width * BANDS) values = FloatArray(width * BANDS)
        // Two real frames go through one transform, as its real and its imaginary part.
        for (t in 0 until width step 2) {
            frame(audio, count, lead, total, t * HOP - HALF, re)
            frame(audio, count, lead, total, (t + 1) * HOP - HALF, im)
            Fourier.transform(re, im, work)
            bands(t)
        }
        var top = Float.NEGATIVE_INFINITY
        val size = width * BANDS
        for (i in 0 until size) {
            val value = log10(max(values[i], 1e-10f))
            values[i] = value
            if (value > top) top = value
        }
        val floor = top - 8
        for (i in 0 until size) values[i] = (max(values[i], floor) + 4) / 4
        return width
    }

    /** 400 samples from [from] on, shaped by the window. At both ends the sound is mirrored. */
    private fun frame(audio: FloatArray, count: Int, lead: Int, total: Int, from: Int, out: FloatArray) {
        for (i in 0 until SIZE) {
            var at = from + i
            if (at < 0) at = -at else if (at >= total) at = 2 * total - 2 - at
            at -= lead
            out[i] = if (at in 0 until count) audio[at] * WINDOW[i] else 0f
        }
    }

    /** The power of frames [t] and [t] + 1 in each band, out of their shared transform. */
    private fun bands(t: Int) {
        val one = work // both powers, for each step of 40 Hz
        for (k in 0..HALF) {
            val back = if (k == 0) 0 else SIZE - k
            val ar = (re[k] + re[back]) / 2
            val ai = (im[k] - im[back]) / 2
            val br = (im[k] + im[back]) / 2
            val bi = (re[back] - re[k]) / 2
            one[k] = ar * ar + ai * ai
            one[SIZE + k] = br * br + bi * bi
        }
        for (b in 0 until BANDS) {
            val filter = FILTERS[b]
            val start = STARTS[b]
            var x = 0f
            var y = 0f
            for (i in filter.indices) {
                x += filter[i] * one[start + i]
                y += filter[i] * one[SIZE + start + i]
            }
            values[b * width + t] = x
            values[b * width + t + 1] = y
        }
    }

    companion object {
        const val BANDS = 80
        private const val SIZE = 400
        private const val HALF = SIZE / 2
        private const val HOP = 160

        private val WINDOW = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * it / SIZE)).toFloat() }

        // Whisper's mel scale, even steps up to 1 kHz and logarithmic above it. Only the part of each band that is not 0.
        private val STARTS = IntArray(BANDS)
        private val FILTERS: Array<FloatArray>

        init {
            val hz = DoubleArray(BANDS + 2) {
                val mel = 45.245640471924965 * it / (BANDS + 1)
                if (mel < 15) mel * 200 / 3 else 1000 * exp(ln(6.4) / 27 * (mel - 15))
            }
            FILTERS = Array(BANDS) { b ->
                val all = FloatArray(HALF + 1) { k ->
                    val f = k.toDouble() * Ear.RATE / SIZE
                    val up = (f - hz[b]) / (hz[b + 1] - hz[b])
                    val down = (hz[b + 2] - f) / (hz[b + 2] - hz[b + 1])
                    (max(0.0, min(up, down)) * 2 / (hz[b + 2] - hz[b])).toFloat()
                }
                STARTS[b] = max(0, all.indexOfFirst { it > 0 })
                all.copyOfRange(STARTS[b], all.indexOfLast { it > 0 } + 1)
            }
        }
    }
}

/** The Fourier transform of 400 complex numbers, in steps of 4, 4, 5 and 5. */
internal object Fourier {
    private const val SIZE = 400
    private val COS = FloatArray(SIZE) { cos(2 * PI * it / SIZE).toFloat() }
    private val SIN = FloatArray(SIZE) { -sin(2 * PI * it / SIZE).toFloat() }
    private val C1 = cos(2 * PI / 5).toFloat()
    private val C2 = cos(4 * PI / 5).toFloat()
    private val S1 = sin(2 * PI / 5).toFloat()
    private val S2 = sin(4 * PI / 5).toFloat()

    /** In place; [work] has room for 800. */
    fun transform(re: FloatArray, im: FloatArray, work: FloatArray) {
        // Each step goes from one place to the other; after four of them the result is back in re and im.
        four(re, im, 0, 0, work, work, 0, SIZE, 1)
        four(work, work, 0, SIZE, re, im, 0, 0, 4)
        five(re, im, 0, 0, work, work, 0, SIZE, 16)
        five(work, work, 0, SIZE, re, im, 0, 0, 80)
    }

    // Stockham's order: `done` is the length of the transforms finished so far. xi and yi are where a list starts.

    private fun four(
        xr: FloatArray, xi: FloatArray, xro: Int, xio: Int, yr: FloatArray, yi: FloatArray, yro: Int, yio: Int, done: Int,
    ) {
        val quarter = SIZE / 4
        val turn = SIZE / (4 * done)
        for (i in 0 until quarter) {
            val k = i % done
            val w = k * turn
            val ar = xr[xro + i]
            val ai = xi[xio + i]
            var r = xr[xro + i + quarter]
            var m = xi[xio + i + quarter]
            val br = r * COS[w] - m * SIN[w]
            val bi = r * SIN[w] + m * COS[w]
            r = xr[xro + i + 2 * quarter]
            m = xi[xio + i + 2 * quarter]
            val cr = r * COS[2 * w] - m * SIN[2 * w]
            val ci = r * SIN[2 * w] + m * COS[2 * w]
            r = xr[xro + i + 3 * quarter]
            m = xi[xio + i + 3 * quarter]
            val dr = r * COS[3 * w] - m * SIN[3 * w]
            val di = r * SIN[3 * w] + m * COS[3 * w]
            val o = (i - k) * 4 + k
            val sr = ar + cr
            val si = ai + ci
            val tr = ar - cr
            val ti = ai - ci
            val ur = br + dr
            val ui = bi + di
            val vr = br - dr
            val vi = bi - di
            yr[yro + o] = sr + ur
            yi[yio + o] = si + ui
            yr[yro + o + done] = tr + vi
            yi[yio + o + done] = ti - vr
            yr[yro + o + 2 * done] = sr - ur
            yi[yio + o + 2 * done] = si - ui
            yr[yro + o + 3 * done] = tr - vi
            yi[yio + o + 3 * done] = ti + vr
        }
    }

    private fun five(
        xr: FloatArray, xi: FloatArray, xro: Int, xio: Int, yr: FloatArray, yi: FloatArray, yro: Int, yio: Int, done: Int,
    ) {
        val fifth = SIZE / 5
        val turn = SIZE / (5 * done)
        for (i in 0 until fifth) {
            val k = i % done
            val w = k * turn
            val ar = xr[xro + i]
            val ai = xi[xio + i]
            var r = xr[xro + i + fifth]
            var m = xi[xio + i + fifth]
            val br = r * COS[w] - m * SIN[w]
            val bi = r * SIN[w] + m * COS[w]
            r = xr[xro + i + 2 * fifth]
            m = xi[xio + i + 2 * fifth]
            val cr = r * COS[2 * w] - m * SIN[2 * w]
            val ci = r * SIN[2 * w] + m * COS[2 * w]
            r = xr[xro + i + 3 * fifth]
            m = xi[xio + i + 3 * fifth]
            val dr = r * COS[3 * w] - m * SIN[3 * w]
            val di = r * SIN[3 * w] + m * COS[3 * w]
            r = xr[xro + i + 4 * fifth]
            m = xi[xio + i + 4 * fifth]
            val er = r * COS[4 * w] - m * SIN[4 * w]
            val ei = r * SIN[4 * w] + m * COS[4 * w]
            val beR = br + er
            val beI = bi + ei
            val bmR = br - er
            val bmI = bi - ei
            val cdR = cr + dr
            val cdI = ci + di
            val cmR = cr - dr
            val cmI = ci - di
            val pr = ar + C1 * beR + C2 * cdR
            val pi = ai + C1 * beI + C2 * cdI
            val qr = ar + C2 * beR + C1 * cdR
            val qi = ai + C2 * beI + C1 * cdI
            val sr = S1 * bmR + S2 * cmR
            val si = S1 * bmI + S2 * cmI
            val tr = S2 * bmR - S1 * cmR
            val ti = S2 * bmI - S1 * cmI
            val o = (i - k) * 5 + k
            yr[yro + o] = ar + beR + cdR
            yi[yio + o] = ai + beI + cdI
            yr[yro + o + done] = pr + si
            yi[yio + o + done] = pi - sr
            yr[yro + o + 2 * done] = qr + ti
            yi[yio + o + 2 * done] = qi - tr
            yr[yro + o + 3 * done] = qr - ti
            yi[yio + o + 3 * done] = qi + tr
            yr[yro + o + 4 * done] = pr - si
            yi[yio + o + 4 * done] = pi + sr
        }
    }
}
