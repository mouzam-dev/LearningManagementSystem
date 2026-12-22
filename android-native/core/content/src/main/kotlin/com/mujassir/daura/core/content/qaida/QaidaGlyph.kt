package com.mujassir.daura.core.content.qaida

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Makes a piece of a page fit to be shown large: without the page's table lines, three times the size, with black ink on
 * white paper. Pixels are 0xAARRGGBB, row by row.
 */
internal object QaidaGlyph {
    const val FACTOR = 3

    /**
     * Paints white what is left of a ruled line near the edges: a row or column that is dark along nearly all of it.
     * Letter strokes are short in comparison, so they are left alone.
     */
    fun withoutLines(pixels: IntArray, width: Int, height: Int) {
        if (width <= 8 || height <= 8) return
        val luma = FloatArray(pixels.size) { i ->
            val p = pixels[i]
            0.299f * (p shr 16 and 255) + 0.587f * (p shr 8 and 255) + 0.114f * (p and 255)
        }
        val rows = lines(height, width) { row, at -> luma[row * width + at] }
        val columns = lines(width, height) { column, at -> luma[at * width + column] }
        for (y in rows) pixels.fill(WHITE, y * width, (y + 1) * width)
        for (x in columns) for (y in 0 until height) pixels[y * width + x] = WHITE
    }

    private fun lines(count: Int, length: Int, luma: (Int, Int) -> Float): Set<Int> {
        fun share(line: Int, below: Float): Float {
            var dark = 0
            for (at in 0 until length) if (luma(line, at) < below) dark++
            return dark.toFloat() / length
        }
        fun run(line: Int, below: Float): Float {
            var best = 0
            var now = 0
            for (at in 0 until length) { now = if (luma(line, at) < below) now + 1 else 0; best = max(best, now) }
            return best.toFloat() / length
        }
        val band = max(3, (count * 0.18).toInt())
        val found = mutableSetOf<Int>()
        for (line in (0 until min(band, count)) + (max(band, count - band) until count)) {
            // A black rule, or the thin grey second rule of a double border.
            val ruled = share(line, 140f) >= 0.88f && run(line, 160f) >= 0.8f || share(line, 248f) >= 0.92f && run(line, 248f) >= 0.88f
            if (!ruled) continue
            found += line
            for (step in intArrayOf(-1, 1)) {
                var next = line + step
                var spread = 0
                while (next in 0 until count && spread < 4 && share(next, 235f) >= 0.3f) { found += next; next += step; spread++ }
            }
        }
        // A faint grey sliver right at the edge.
        for (line in intArrayOf(0, 1, 2, count - 3, count - 2, count - 1)) if (line in 0 until count && share(line, 248f) >= 0.85f) found += line
        return found
    }

    /** Lanczos enlargement and a slight blur in one step, for each of the [FACTOR] places between two pixels. */
    private val kernels: Array<FloatArray> = Array(FACTOR) { phase ->
        val offset = (phase + 0.5) / FACTOR - 0.5
        val weights = DoubleArray(2 * REACH + 1) { tap ->
            var sum = 0.0
            for (u in -5..5) sum += exp(-u * u / (2 * SIGMA * SIGMA)) * lanczos(tap - REACH - offset + u.toDouble() / FACTOR)
            sum
        }
        val total = weights.sum()
        FloatArray(weights.size) { (weights[it] / total).toFloat() }
    }

    private fun lanczos(x: Double): Double = when {
        abs(x) < 1e-9 -> 1.0
        abs(x) >= 3 -> 0.0
        else -> 3 * sin(PI * x) * sin(PI * x / 3) / (PI * PI * x * x)
    }

    /** Ink turns black and paper white; a gentle ramp between them keeps the outline smooth. */
    private val curve = IntArray(256) { level -> (((level - 70) / 175.0).coerceIn(0.0, 1.0).pow(1.35) * 255).roundToInt() }

    /** [FACTOR] times as wide and high. */
    fun enlarged(pixels: IntArray, width: Int, height: Int): IntArray {
        val wide = width * FACTOR
        val high = height * FACTOR
        val out = IntArray(wide * high) { 0xFF shl 24 }
        // Nearly all of the book is black on white, and then one colour is enough.
        val plain = pixels.all { p -> abs((p shr 16 and 255) - (p and 255)) < 12 && abs((p shr 8 and 255) - (p and 255)) < 12 }
        for (shift in if (plain) intArrayOf(8) else intArrayOf(16, 8, 0)) {
            val across = FloatArray(wide * height)
            for (y in 0 until height) for (x in 0 until wide) {
                val kernel = kernels[x % FACTOR]
                val from = x / FACTOR - REACH
                var sum = 0f
                for (tap in kernel.indices) sum += kernel[tap] * (pixels[y * width + (from + tap).coerceIn(0, width - 1)] shr shift and 255)
                across[y * wide + x] = sum
            }
            val row = FloatArray(wide)
            for (y in 0 until high) {
                val kernel = kernels[y % FACTOR]
                val from = y / FACTOR - REACH
                row.fill(0f)
                for (tap in kernel.indices) {
                    val weight = kernel[tap]
                    val source = (from + tap).coerceIn(0, height - 1) * wide
                    for (x in 0 until wide) row[x] += weight * across[source + x]
                }
                for (x in 0 until wide) {
                    val value = curve[row[x].roundToInt().coerceIn(0, 255)]
                    out[y * wide + x] = out[y * wide + x] or if (plain) value shl 16 or (value shl 8) or value else value shl shift
                }
            }
        }
        return out
    }

    /** A box on a picture of another size, on whole pixels: left, top, width, height. null when nothing is left of it. */
    fun place(box: List<Int>, width: Int, height: Int): IntArray? {
        if (box.size != 4) return null
        val sx = width / QaidaBook.WIDTH.toDouble()
        val sy = height / QaidaBook.HEIGHT.toDouble()
        val left = floor(box[0] * sx).toInt().coerceIn(0, width)
        val top = floor(box[1] * sy).toInt().coerceIn(0, height)
        val right = ceil(box[2] * sx).toInt().coerceIn(0, width)
        val bottom = ceil(box[3] * sy).toInt().coerceIn(0, height)
        return if (right - left > 1 && bottom - top > 1) intArrayOf(left, top, right - left, bottom - top) else null
    }

    private const val REACH = 5
    private const val SIGMA = 1.35
    private const val WHITE = -1
}
