package com.mujassir.daura.reciteengine

/** One sound of the model's phonetic alphabet, as its place in the model's output (0 is "nothing"). */
internal typealias Sound = Byte

internal object Alphabet {
    /** In the order the model was trained with (config.json). Code points, as vowel signs would merge into letters. */
    val points: IntArray = "ءبتثجحخدذرزسشصضطظعغفقكلمنهويا".codePoints().toArray() + intArrayOf(
        0x06E6, 0x06E5, 0x064E, 0x064F, 0x0650, 0x06EA, 0x0640, 0x0672, 0x0687, 0x06BA, 0x06FE, 0x06DC, 0x0619,
    )

    /** All of them are in U+0600 to U+06FF; 0 is not in the alphabet. */
    private val ids = ByteArray(256).also { ids -> points.forEachIndexed { i, point -> ids[point - 0x600] = (i + 1).toByte() } }

    private fun id(point: Int): Sound = if (point in 0x600..0x6FF) ids[point - 0x600] else 0
    fun knows(point: Int) = id(point) != 0.toByte()

    /** What is not in the alphabet is left out. */
    fun sounds(text: String): ByteArray {
        val out = ByteArray(text.length)
        var n = 0
        for (char in text) { // the whole alphabet fits in single chars
            val id = id(char.code)
            if (id != 0.toByte()) out[n++] = id
        }
        return out.copyOf(n)
    }

    fun text(sounds: ByteArray, from: Int = 0, to: Int = sounds.size) = buildString {
        for (i in from until to) appendCodePoint(points[sounds[i] - 1])
    }

    private fun one(point: Int) = id(point).also { check(it != 0.toByte()) }

    val nun = one('ن'.code)
    val ikhfa = one(0x06BA)
    val iqlab = one(0x06FE)
    val qalqalah = one(0x0687)
    val fatha = one(0x064E)
    val damma = one(0x064F)
    val kasra = one(0x0650)

    // Sets of sounds, a bit for each.
    val long = bit(one('ا'.code)) or bit(one(0x06E5)) or bit(one(0x06E6))
    val vowels = bit(fatha) or bit(damma) or bit(kasra)
    val lengthMarks = bit(ikhfa) or bit(iqlab) or bit(qalqalah)
    val explained = long or lengthMarks or bit(nun) or bit(one('م'.code))

    fun bit(sound: Sound): Long = 1L shl sound.toInt()
}

internal operator fun Long.contains(sound: Sound) = this and Alphabet.bit(sound) != 0L

/** The set of the sounds in a part of a list. */
internal fun ByteArray.set(from: Int, to: Int): Long {
    var set = 0L
    for (i in from until to) set = set or Alphabet.bit(this[i])
    return set
}

/** Without lengths: quick reciters hold a madd for less than the written count, and that is not another word. */
internal fun brief(sounds: ByteArray, from: Int = 0, to: Int = sounds.size): ByteArray {
    val out = ByteArray(maxOf(0, to - from))
    var n = 0
    for (i in from until to) if (n == 0 || out[n - 1] != sounds[i]) out[n++] = sounds[i]
    return if (n == out.size) out else out.copyOf(n)
}

/** Python's a[from:to]: out of range is cut off, and a negative end counts from the back. */
internal fun cut(size: Int, from: Int, to: Int): IntRange {
    val low = minOf(size, maxOf(0, if (from < 0) from + size else from))
    val high = minOf(size, maxOf(0, if (to < 0) to + size else to))
    return low until high
}

// Comparing

internal class Change(val kind: Kind, val a: Int, val aEnd: Int, val b: Int, val bEnd: Int) {
    enum class Kind { Equal, Replace, Insert, Delete }
    val aCount get() = aEnd - a
    val bCount get() = bEnd - b
    override fun toString() = "$kind $a-$aEnd $b-$bEnd"
}

/**
 * How to turn [a] into [b], in blocks. Where several ways are equally short it picks the one the Levenshtein library
 * does, as the limits in the checker were measured with it.
 */
internal fun changes(a: ByteArray, b: ByteArray): List<Change> {
    var front = 0
    while (front < a.size && front < b.size && a[front] == b[front]) front++
    var back = 0
    while (back < a.size - front && back < b.size - front && a[a.size - 1 - back] == b[b.size - 1 - back]) back++
    val n = a.size - front - back
    val m = b.size - front - back

    val w = m + 1
    val d = IntArray((n + 1) * w)
    for (j in 0..m) d[j] = j
    for (i in 1..n) {
        val row = i * w
        val above = row - w
        d[row] = i
        val sound = a[front + i - 1]
        for (j in 1..m) {
            val swap = d[above + j - 1] + if (sound == b[front + j - 1]) 0 else 1
            d[row + j] = minOf(swap, d[above + j] + 1, d[row + j - 1] + 1)
        }
    }

    // The steps, from the last to the first: kind, place in a, place in b.
    val steps = IntArray(3 * (n + m))
    var count = 0
    fun step(kind: Change.Kind, i: Int, j: Int) {
        steps[3 * count] = kind.ordinal
        steps[3 * count + 1] = i + front
        steps[3 * count + 2] = j + front
        count++
    }
    var i = n
    var j = m
    while (i > 0 && j > 0) {
        if (d[i * w + j] - d[(i - 1) * w + j] == 1) {
            i--
            step(Change.Kind.Delete, i, j)
        } else {
            j--
            if (j > 0 && d[i * w + j] - d[(i - 1) * w + j] == -1) {
                step(Change.Kind.Insert, i, j)
            } else {
                i--
                if (a[front + i] != b[front + j]) step(Change.Kind.Replace, i, j)
            }
        }
    }
    while (i > 0) { i--; step(Change.Kind.Delete, i, j) }
    while (j > 0) { j--; step(Change.Kind.Insert, i, j) }

    val out = ArrayList<Change>()
    var x = 0
    var y = 0
    var k = count - 1
    while (k >= 0) {
        val kind = Change.Kind.entries[steps[3 * k]]
        val si = steps[3 * k + 1]
        val sj = steps[3 * k + 2]
        if (x < si || y < sj) out += Change(Change.Kind.Equal, x, si, y, sj)
        x = si
        y = sj
        do {
            if (kind != Change.Kind.Insert) x++
            if (kind != Change.Kind.Delete) y++
            k--
        } while (k >= 0 && steps[3 * k] == kind.ordinal && steps[3 * k + 1] == x && steps[3 * k + 2] == y)
        out += Change(kind, si, x, sj, y)
    }
    if (x < a.size || y < b.size) out += Change(Change.Kind.Equal, x, a.size, y, b.size)
    return out
}

/**
 * How many sounds of an expected list differ from [heard], when the last word may be only half said.
 *
 * The follower asks this for thousands of lists in a row, most of which begin like the one before. So the rows of the
 * edit-distance table are kept, and only those from the first new sound on are worked out again.
 */
internal class Apart(private val heard: ByteArray) {
    private val n = heard.size
    private val width = n + 1
    private var text = ByteArray(128)
    private var rows = IntArray((text.size + 1) * width).also { for (j in 0..n) it[j] = j }
    private var known = 0 // sounds whose rows are right
    private var length = 0

    /** Begins another list. */
    fun clear() { length = 0 }

    /** Adds sounds; one equal to the sound before it is left out. */
    fun add(sounds: ByteArray): Apart {
        for (sound in sounds) if (length == 0 || text[length - 1] != sound) add(sound)
        return this
    }

    /** Adds a sound, also when it is equal to the one before. */
    fun add(sound: Sound) {
        val at = length++
        if (at < known && text[at] == sound) return
        if (at == text.size) {
            text = text.copyOf(2 * at)
            rows = rows.copyOf((text.size + 1) * width)
        }
        text[at] = sound
        known = length
        val rows = rows
        val heard = heard
        var above = at * width
        var here = above + width
        var corner = rows[above]
        var left = at + 1
        rows[here] = left
        for (j in 0 until n) {
            val up = rows[++above]
            val swap = if (sound == heard[j]) corner else corner + 1
            val gap = (if (up < left) up else left) + 1
            left = if (swap < gap) swap else gap
            rows[++here] = left
            corner = up
        }
    }

    fun count(): Int {
        if (n == 0) return if (length == 0) 0 else 1
        var best = rows[length * width + n] // all of it was said
        for (cut in maxOf(0, n - 4)..minOf(length, n + 1)) best = minOf(best, rows[cut * width + n] + 1)
        return best
    }
}

internal fun apart(expected: ByteArray, heard: ByteArray): Int = Apart(heard).also { for (sound in expected) it.add(sound) }.count()
