package com.mujassir.daura.core.media

import android.media.Image
import java.nio.ByteBuffer

/** Which numbers stand for which colours. Small pictures use one set, HD ones the other. */
internal enum class YuvColors(kr: Double, kb: Double) {
    Small(0.299, 0.114), Hd(0.2126, 0.0722);

    private val kg = 1 - kr - kb
    // 16.16 numbers, for the range 16 to 235 (and 16 to 240 for colour) that players expect.
    val yr = fixed(kr * 219 / 255); val yg = fixed(kg * 219 / 255); val yb = fixed(kb * 219 / 255)
    val ur = fixed(-kr / (1 - kb) / 2 * 224 / 255); val ug = fixed(-kg / (1 - kb) / 2 * 224 / 255); val ub = fixed(0.5 * 224 / 255)
    val vr = fixed(0.5 * 224 / 255); val vg = fixed(-kg / (1 - kr) / 2 * 224 / 255); val vb = fixed(-kb / (1 - kr) / 2 * 224 / 255)
    val ry = fixed(255.0 / 219); val rv = fixed(2 * (1 - kr) * 255 / 224); val bu = fixed(2 * (1 - kb) * 255 / 224)
    val gu = fixed(2 * (1 - kb) * kb / kg * 255 / 224); val gv = fixed(2 * (1 - kr) * kr / kg * 255 / 224)

    private fun fixed(value: Double) = Math.round(value * 65536).toInt()
}

/** One picture as encoders take it: the light of every pixel, and the colour of every four. [width] and [height] are even. */
internal class YuvPicture(val width: Int, val height: Int, private val colors: YuvColors) {
    val y = ByteArray(width * height)
    val u = ByteArray(width * height / 4) { -128 }
    val v = ByteArray(width * height / 4) { -128 }

    /** Changes a part of it, whose place and size are even. [pixels] is that part alone, 0xAARRGGBB row by row. */
    fun put(pixels: IntArray, left: Int, top: Int, wide: Int, high: Int) {
        for (row in 0 until high) {
            var at = row * wide
            var to = (top + row) * width + left
            repeat(wide) {
                val p = pixels[at++]
                y[to++] = (16 + ((colors.yr * (p shr 16 and 255) + colors.yg * (p shr 8 and 255) + colors.yb * (p and 255) + HALF) shr 16)).toByte()
            }
        }
        for (row in 0 until high step 2) {
            var at = row * wide
            var to = (top + row) / 2 * (width / 2) + left / 2
            for (column in 0 until wide step 2) {
                val a = pixels[at]; val b = pixels[at + 1]; val c = pixels[at + wide]; val d = pixels[at + wide + 1]
                val red = ((a shr 16 and 255) + (b shr 16 and 255) + (c shr 16 and 255) + (d shr 16 and 255) + 2) shr 2
                val green = ((a shr 8 and 255) + (b shr 8 and 255) + (c shr 8 and 255) + (d shr 8 and 255) + 2) shr 2
                val blue = ((a and 255) + (b and 255) + (c and 255) + (d and 255) + 2) shr 2
                u[to] = (128 + ((colors.ur * red + colors.ug * green + colors.ub * blue + HALF) shr 16)).toByte()
                v[to++] = (128 + ((colors.vr * red + colors.vg * green + colors.vb * blue + HALF) shr 16)).toByte()
                at += 2
            }
        }
    }

    /** Into the encoder's own picture, however it lies in memory there. */
    fun into(image: Image) {
        val planes = image.planes
        copy(y, width, height, planes[0].buffer, planes[0].rowStride, planes[0].pixelStride)
        copy(u, width / 2, height / 2, planes[1].buffer, planes[1].rowStride, planes[1].pixelStride)
        copy(v, width / 2, height / 2, planes[2].buffer, planes[2].rowStride, planes[2].pixelStride)
    }

    companion object {
        private const val HALF = 1 shl 15

        fun copy(from: ByteArray, wide: Int, high: Int, to: ByteBuffer, rowStride: Int, pixelStride: Int) {
            for (row in 0 until high) {
                val start = row * rowStride
                if (pixelStride == 1) { to.position(start); to.put(from, row * wide, wide) }
                else for (column in 0 until wide) to.put(start + column * pixelStride, from[row * wide + column])
            }
        }
    }
}

/** Decoded pictures as pixels. The planes are as a decoder gives them. */
internal fun pixels(
    y: ByteBuffer, yRow: Int, u: ByteBuffer, v: ByteBuffer, uvRow: Int, uvPixel: Int, left: Int, top: Int, width: Int, height: Int, colors: YuvColors, into: IntArray,
) {
    for (row in 0 until height) {
        val light = (top + row) * yRow + left
        val color = (top + row) / 2 * uvRow
        for (column in 0 until width) {
            val bright = ((y.get(light + column).toInt() and 255) - 16) * colors.ry
            val at = color + (left + column) / 2 * uvPixel
            val blue = (u.get(at).toInt() and 255) - 128
            val red = (v.get(at).toInt() and 255) - 128
            val r = (bright + colors.rv * red + 32768 shr 16).coerceIn(0, 255)
            val g = (bright - colors.gu * blue - colors.gv * red + 32768 shr 16).coerceIn(0, 255)
            val b = (bright + colors.bu * blue + 32768 shr 16).coerceIn(0, 255)
            into[row * width + column] = 0xFF shl 24 or (r shl 16) or (g shl 8) or b
        }
    }
}

/**
 * Takes the middle square of a camera picture, upright and as in a mirror, in the size of [into]. [turn]: how many degrees
 * clockwise the picture has to be turned to stand upright. The camera's full range becomes the range players expect.
 */
internal fun mirrored(
    y: ByteBuffer, yRow: Int, yPixel: Int, u: ByteBuffer, v: ByteBuffer, uvRow: Int, uvPixel: Int, width: Int, height: Int, turn: Int, into: YuvPicture,
) {
    val side = minOf(width, height) and 1.inv()
    val left = (width - side) / 2 and 1.inv()
    val top = (height - side) / 2 and 1.inv()
    fun plane(from: ByteBuffer, row: Int, pixel: Int, left: Int, top: Int, side: Int, out: ByteArray, size: Int, table: ByteArray) {
        val place = IntArray(size) { ((it + 0.5) * side / size).toInt() }
        for (b in 0 until size) for (a in 0 until size) {
            val x = place[size - 1 - a] // unmirrored
            val z = place[b]
            val sx: Int; val sy: Int
            when (turn) {
                90 -> { sx = z; sy = side - 1 - x }
                180 -> { sx = side - 1 - x; sy = side - 1 - z }
                270 -> { sx = side - 1 - z; sy = x }
                else -> { sx = x; sy = z }
            }
            out[b * size + a] = table[from.get((top + sy) * row + (left + sx) * pixel).toInt() and 255]
        }
    }
    plane(y, yRow, yPixel, left, top, side, into.y, into.width, LIGHT)
    plane(u, uvRow, uvPixel, left / 2, top / 2, side / 2, into.u, into.width / 2, COLOR)
    plane(v, uvRow, uvPixel, left / 2, top / 2, side / 2, into.v, into.width / 2, COLOR)
}

private val LIGHT = ByteArray(256) { (16 + (it * 219 + 127) / 255).toByte() }
private val COLOR = ByteArray(256) { (128 + Math.round((it - 128) * 224 / 255f)).toByte() }
