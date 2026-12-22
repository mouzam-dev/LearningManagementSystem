package com.mujassir.daura.core.audio

import java.io.ByteArrayOutputStream

/** Frames of 128 kbit/s, or of 64 in the first half and 192 in the second, after a tag with a table that knows nothing of it. */
internal fun mp3(variable: Boolean, frames: Int = 20_000): ByteArray {
    val out = ByteArrayOutputStream()
    val rates = mapOf(5 to 64, 9 to 128, 11 to 192)
    fun size(rate: Int, padded: Boolean) = 144_000 * rates.getValue(rate) / 44_100 + if (padded) 1 else 0
    fun header(rate: Int, padded: Boolean) = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), (rate shl 4 or if (padded) 2 else 0).toByte(), 0)
    var debt = 0.0
    val sound = ByteArrayOutputStream()
    for (number in 0 until frames) {
        val rate = if (!variable) 9 else if (number < frames / 2) 5 else 11
        debt += 144_000.0 * rates.getValue(rate) / 44_100 % 1
        val padded = debt >= 1
        if (padded) debt -= 1
        val bytes = ByteArray(size(rate, padded))
        header(rate, padded).copyInto(bytes)
        for (at in 0..3) bytes[40 + at] = (number shr (at * 7) and 0x7F).toByte()
        sound.write(bytes)
    }
    val tag = ByteArray(size(9, false))
    header(9, false).copyInto(tag)
    (if (variable) "Xing" else "Info").toByteArray().copyInto(tag, 36)
    val total = sound.size() + tag.size
    tag[43] = 7
    for ((at, value) in listOf(44 to frames, 48 to total)) for (byte in 0..3) tag[at + byte] = (value shr (24 - byte * 8)).toByte()
    for (step in 0 until 100) tag[52 + step] = (step * 256 / 100).toByte()
    out.write(tag)
    out.write(sound.toByteArray())
    return out.toByteArray()
}
