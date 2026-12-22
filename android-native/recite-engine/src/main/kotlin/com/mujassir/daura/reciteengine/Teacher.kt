package com.mujassir.daura.reciteengine

import com.mujassir.daura.reciteengine.Change.Kind
import kotlin.math.abs

/** A remark on one word. */
internal class Remark(
    /** A wrong letter, vowel or word; otherwise a fine point of tajweed. */
    val clear: Boolean,
    /** In the expected sounds. */
    val place: Int,
    val rule: Rule,
    val text: String,
    /** The whole word was not heard. */
    val isWord: Boolean = false,
)

/** Compares what was heard with what was expected, the way a teacher would. From the model's own imam.py (Hafs). */
internal object Teacher {
    /** Sounds at the start of a breath that are not judged: often clipped. */
    const val ONSET = 3
    private const val UNSURE_BELOW = 0.3f

    /** place[i]: where in the heard sounds the expected sound i is. */
    fun places(expected: Int, heard: Int, changes: List<Change>): IntArray {
        val place = IntArray(expected + 1)
        for (c in changes) for (k in c.a..c.aEnd) {
            place[k] = c.b + if (c.aCount == 0) 0 else Math.rint(((k - c.a) * c.bCount).toDouble() / c.aCount).toInt()
        }
        place[expected] = heard
        return place
    }

    /** A run of one sound: [n] long, from [s] until [e]. */
    private class Run(val n: Int, val s: Int, val e: Int)

    /** The run of a sound within heard[a until b], grown over its neighbours. */
    private fun run(heard: ByteArray, a: Int, b: Int, sound: Sound): Run {
        var k = a
        val end = minOf(b, heard.size)
        while (k < end && heard[k] != sound) k++
        if (k >= end) return Run(0, a, a)
        var s = k
        var e = k
        while (s > 0 && heard[s - 1] == sound) s--
        while (e < heard.size && heard[e] == sound) e++
        return Run(e - s, s, e)
    }

    /** Seconds a long vowel was held, its short vowel included. */
    private fun held(h: Heard, run: Run): Double {
        val from = if (run.s > 0 && h.sounds[run.s - 1] in Alphabet.vowels) h.times[run.s - 1] else h.times[run.s]
        return maxOf(0.0, h.times[minOf(run.e, h.times.size - 1)] - from)
    }

    /** Seconds per count, from this phrase's natural madds. */
    private fun tempo(ref: Phrase, h: Heard, place: IntArray): Double? {
        val natural = ArrayList<Double>()
        for (p in ref.points) {
            if (p.kind != PointKind.Madd || p.rule != Madd.Natural || p.word in ref.stops) continue
            val run = run(h.sounds, maxOf(0, place[p.s] - 1), minOf(h.sounds.size, place[p.e] + 1), p.sound)
            if (run.n in 1..3) held(h, run).let { if (it > 0.08 && it < 2) natural += it }
        }
        natural.sort()
        return if (natural.size >= 2) natural[natural.size / 2] / 2 else null
    }

    /** Sounds without their lengths. */
    private fun core(sounds: ByteArray, from: Int, to: Int): ByteArray {
        val brief = brief(sounds, from, to)
        var n = 0
        for (sound in brief) if (sound !in (Alphabet.long or Alphabet.lengthMarks)) brief[n++] = sound
        return brief.copyOf(n)
    }

    private fun vowelName(vowel: Sound) = when (vowel) {
        Alphabet.fatha -> "a (fatha)"
        Alphabet.damma -> "u (damma)"
        else -> "i (kasra)"
    }

    private fun ByteArray.count(from: Int, to: Int, sound: Sound): Int {
        var n = 0
        for (i in cut(size, from, to)) if (this[i] == sound) n++
        return n
    }

    private class Lengths(val rule: Madd) {
        val words = ArrayList<Int>()
        val counts = ArrayList<Int>()
    }

    /** The remarks for each word of [ref]. */
    fun listen(ref: Phrase, h: Heard, diff: List<Change>, place: IntArray): List<List<Remark>> {
        val heard = h.sounds
        val expected = ref.sounds
        val remarks = Array(ref.words) { ArrayList<Remark>(2) }
        val covered = BooleanArray(expected.size)

        fun unsure(s: Int, e: Int): Boolean {
            for (i in cut(h.sure.size, maxOf(0, s - 1), minOf(h.sure.size, e + 1))) if (h.sure[i] < UNSURE_BELOW) return true
            return false
        }
        fun letter(sound: Sound) = Alphabet.text(byteArrayOf(sound))
        fun moreNun(p: Point, s: Int, e: Int) =
            heard.count(maxOf(0, s - 2), e, Alphabet.nun) > expected.count(maxOf(0, p.s - 2), p.e, Alphabet.nun)

        val seen = ArrayList<Lengths>()
        val unit = tempo(ref, h, place)
        for (p in ref.points) {
            // Lengths and qalqalah are fine points: they never excuse another letter.
            val fine = p.kind == PointKind.Qalqalah || p.kind == PointKind.Madd && p.sound in Alphabet.long
            if (!fine) covered.fill(true, p.s, p.e)
            val s = place[p.s]
            val e = place[p.e]
            fun add(clear: Boolean, rule: Rule, text: String) {
                if (!unsure(s, e)) remarks[p.word] += Remark(clear, p.s, rule, text)
            }
            val near = run(heard, maxOf(0, s - 1), minOf(heard.size, e + 1), p.sound)
            when (p.kind) {
                PointKind.Madd -> {
                    val madd = p.rule
                    var n = near.n
                    if (madd.isSoft && n > 0) n++
                    (seen.firstOrNull { it.rule == madd } ?: Lengths(madd).also(seen::add)).run { words += p.word; counts += n }
                    if (unit != null && (n == 4 || n == 5)) { // the model stops at 4: the clock says 4, 5 or 6
                        val counted = held(h, near) / unit
                        n = if (counted >= 8.3) 6 else if (counted >= 7) 5 else 4
                    }
                    // Written as 3 or 4 even when good reciters hold all 6 (measured), so only a clearly short one is remarked on.
                    if (madd == Madd.Necessary && near.n >= 3) n = 6
                    val closest = madd.allowed.minBy { abs(it - n) }
                    if (n == 0 && !madd.isSoft) {
                        add(false, madd.teaches, "${madd.title} dropped: the vowel must be lengthened")
                    } else if (abs(n - closest) > 1) {
                        val want = if (p.golden in madd.allowed) p.golden else closest
                        add(false, madd.teaches, "${madd.title} too ${if (n > closest) "long" else "short"}: $n counts instead of $want counts")
                    }
                }
                PointKind.Qalqalah -> if (heard.count(maxOf(0, s - 1), e + 1, Alphabet.qalqalah) == 0) {
                    add(false, Rule.Qalqalah, "qalqalah missing on ${if (p.s > 0) letter(expected[p.s - 1]) else ""}: let it bounce")
                }
                PointKind.Ikhfa -> {
                    val n = run(heard, s, maxOf(e, s + 1), Alphabet.ikhfa).n
                    if (n == 0 && heard.count(s, e + 1, Alphabet.nun) > 0) {
                        add(false, Rule.Ikhfa, "ikhfaʾ: the nun was pronounced clearly; hide it with ghunnah")
                    } else if (n > 0 && n < p.golden - 1) {
                        add(false, Rule.Ikhfa, "ikhfaʾ: the ghunnah is too short")
                    }
                }
                PointKind.Iqlab -> if (heard.count(maxOf(0, s - 1), e + 1, Alphabet.iqlab) == 0) {
                    add(false, Rule.Iqlab, "iqlab: the nun becomes a hidden mim with ghunnah before ب")
                }
                PointKind.Ghunnah -> if (near.n < p.golden) {
                    add(false, Rule.Ghunnah, "ghunnah too short: hold the nasal sound for 2 counts")
                }
                PointKind.IdghamGhunnah -> if (p.sound != Alphabet.nun && moreNun(p, s, e)) {
                    add(false, Rule.IdghamGhunnah, "idgham: the nun was pronounced; merge it into ${letter(p.sound)}")
                } else if (near.n < p.golden) {
                    add(false, Rule.IdghamGhunnah, "idgham with ghunnah: the ghunnah is missing")
                }
                PointKind.Shadda, PointKind.Idgham -> if (p.kind == PointKind.Idgham && moreNun(p, s, e)) {
                    add(false, Rule.Idgham, "idgham: the nun was pronounced; merge it into ${letter(p.sound)}")
                } else if (near.n == 1) {
                    add(true, Rule.Shadda, "the shadda on ${letter(p.sound)} was not pronounced")
                }
            }
        }

        // Whatever the rules did not explain: other letters, other vowels, dropped or added sounds.
        for (c in diff) {
            if (c.kind == Kind.Equal) continue
            val want = expected.set(c.a, c.aEnd)
            val got = heard.set(c.b, c.bEnd)
            if (c.aCount > 0 && (c.a until c.aEnd).all { covered[it] } && got and (Alphabet.explained or want).inv() == 0L) continue
            val at = c.a
            if (c.kind == Kind.Insert && ref.points.any {
                    it.kind == PointKind.Madd && it.s <= at && at <= it.e && got and Alphabet.bit(it.sound).inv() == 0L
                }) continue
            if (at < ONSET) continue
            val wantCore = core(expected, c.a, c.aEnd)
            val gotCore = core(heard, c.b, c.bEnd)
            if (wantCore.contentEquals(gotCore) || unsure(c.b, c.bEnd)) continue
            val word = (0 until ref.words).firstOrNull { ref.starts[it] <= at && at < ref.ends[it] } ?: (ref.words - 1)
            fun add(clear: Boolean, rule: Rule, text: String) { remarks[word] += Remark(clear, at, rule, text) }
            fun wanted() = Alphabet.text(expected, c.a, c.aEnd)
            fun said() = Alphabet.text(heard, c.b, c.bEnd)
            when (c.kind) {
                Kind.Replace ->
                    if (wantCore.size == 1 && gotCore.size == 1 && wantCore[0] in Alphabet.vowels && gotCore[0] in Alphabet.vowels) {
                        add(true, Rule.Vowel, "wrong vowel: ${vowelName(gotCore[0])} instead of ${vowelName(wantCore[0])}")
                    } else {
                        add(true, Rule.Letter, "pronounced ${said()} instead of ${wanted()}")
                    }
                Kind.Delete -> if (c.aCount != 1 || expected[at] !in (Alphabet.long or Alphabet.vowels)) {
                    add(true, Rule.Letter, "a sound was dropped: ${wanted()}")
                }
                Kind.Insert -> if (at != 0 && at != expected.size) {
                    if (got and Alphabet.long.inv() == 0L) {
                        if (c.bCount >= 2) add(false, Rule.MaddExtra, "a vowel lengthened where there is no madd")
                    } else if (c.bCount != 1 || heard[c.b] !in Alphabet.vowels) {
                        add(true, Rule.Letter, "an extra sound: ${said()}")
                    }
                }
                Kind.Equal -> {}
            }
        }

        // A word whose sounds are almost all missing was skipped.
        for (k in 0 until ref.words) {
            val s = ref.starts[k]
            val e = ref.ends[k]
            if (e > s && place[e] - place[s] <= maxOf(0, (e - s) / 4)) {
                remarks[k] = arrayListOf(Remark(true, s, Rule.Word, "this word was not heard", isWord = true))
            }
        }

        // The same kind of madd must keep the same length.
        for (lengths in seen) {
            if (lengths.rule !in EVEN || lengths.counts.size < 2) continue
            val said = lengths.counts.filter { it > 0 }
            if (said.isEmpty() || said.max() - said.min() < 2) continue
            val usual = Math.rint(said.sum().toDouble() / said.size).toInt()
            val far = lengths.counts.maxOf { abs(it - usual) }
            val word = lengths.words[lengths.counts.indexOfFirst { abs(it - usual) == far }]
            remarks[word] += Remark(false, 0, Rule.MaddEven, "${lengths.rule.title}: keep the same length every time (${said.joinToString(" / ")})")
        }
        return remarks.asList()
    }

    private val EVEN = setOf(Madd.Separated, Madd.Joined, Madd.BeforeStop, Madd.Badal)
}
