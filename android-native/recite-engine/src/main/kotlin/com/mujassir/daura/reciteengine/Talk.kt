package com.mujassir.daura.reciteengine

import java.text.Normalizer

// Checking everyday Arabic, such as a line of a dialogue, with the model that was made for recitation. The words need their
// vowel signs. It is lenient where people speak differently: endings may be dropped, lengths do not count, and a word may
// run into the next one. The same as the iPhone app's Talk.swift: change both.

/** How a word of a line was said. */
enum class SaidWord { Right, Doubtful, Wrong }

/** How each word of a line was said; null for one with nothing to say. All null when nothing was heard. */
fun Listening.judge(words: List<String>): List<SaidWord?> {
    val sounds = Talk.simple(heard.sounds)
    if (sounds.isEmpty()) return words.map { null }
    return Talk.distances(words, sounds).map(Talk::mark)
}

internal object Talk {
    /**
     * Measured on the iPhone with the course's own clips, 8,053 words of 1,131 lines: of words said as written 94% are right,
     * 5% doubtful and 1% wrong; of words swapped for another 1%, 7% and 92%. Those are computer voices: learners' voices
     * were not measured.
     */
    const val RIGHT = 0.4f
    const val DOUBTFUL = 0.6f

    private const val AN = '\u064B'
    private const val UN = '\u064C'
    private const val IN = '\u064D'
    private const val A = '\u064E'
    private const val U = '\u064F'
    private const val I = '\u0650'
    private const val DOUBLE = '\u0651'
    private const val NONE = '\u0652'
    private const val SMALL_ALIF = '\u0670'
    private const val WASLA = '\u0671'
    private const val MARKS = "$AN$UN$IN$A$U$I$DOUBLE$NONE$SMALL_ALIF\u0653"
    private const val SUN = "تثدذرزسشصضطظلن"

    private class Letter(val letter: Char, var signs: Set<Char> = emptySet())
    private fun isAlif(letter: Char) = letter == 'ا' || letter == WASLA

    /** The ways a word may sound, or none if there is nothing to say in it (a dash, a number). */
    fun forms(word: String): List<ByteArray> {
        val letters = ArrayList<Letter>()
        for (char in Normalizer.normalize(word, Normalizer.Form.NFC)) {
            if (char in MARKS) letters.lastOrNull()?.let { it.signs += char }
            else if (char in '\u0621'..'\u064A' && char != '\u0640' || char == WASLA) letters += Letter(char)
        }
        if (letters.isEmpty()) return emptyList()

        // Allah is written without its long vowel.
        val plain = letters.map { it.letter }
        if (plain.takeLast(3) == listOf('ل', 'ل', 'ه')) {
            letters[letters.size - 3].signs = setOf(if (letters.size == 3) I else NONE) // لله and الله
            letters[letters.size - 2].signs = setOf(A)
            letters.add(letters.size - 1, Letter('ا'))
        }

        // The article, also after a one-letter word: وَال، بِال، كَال، فَال. After لِ its alif is not written.
        val drops = HashSet<Int>()
        if (letters.size > 3 && plain[0] in "وبكف" && isAlif(plain[1]) && letters[1].signs.isEmpty()) drops += 1
        val article = when {
            letters.size > 2 && isAlif(plain[0]) && plain[1] == 'ل' && letters[0].signs.isEmpty() -> 0
            1 in drops && plain[2] == 'ل' -> 1
            else -> null
        }
        if (article != null && article + 2 < letters.size && DOUBLE in letters[article + 2].signs && plain[article + 2] in SUN) drops += article + 1

        // A word beginning with a bare alif has a vowel only after a pause.
        var openings = listOf("")
        val start = if (isAlif(plain[0])) 1 else 0
        if (start == 1) {
            val sign = letters[0].signs.firstOrNull { it == A || it == U || it == I }
            openings = listOf("", if (article == 0) "ء$A" else if (sign != null) "ء$sign" else if (letters.size > 2 && U in letters[2].signs) "ء$U" else "ء$I")
        }

        val body = StringBuilder()
        var endings = listOf("")
        // The vowel a long letter needs before it, where it is not written.
        fun long(vowel: Char, letter: Char) {
            if (!body.endsWith(vowel)) body.append(vowel)
            body.append(letter)
        }
        for (i in start until letters.size) {
            if (i in drops) continue
            val letter = letters[i].letter
            val signs = letters[i].signs
            val isLast = i == letters.size - 1
            val before = letters.getOrNull(i - 1)
            val after = letters.getOrNull(i + 1)
            // Between vowels و and ي are letters: الرِّياض, الآيات. Not before an alif that is only written: ذَهَبوا.
            val isLetter = after != null && (isAlif(after.letter) || after.letter == 'ى' || after.letter == 'ة') && !(letter == 'و' && i + 2 == letters.size && after.letter == 'ا') ||
                before != null && before.letter in "اآى$WASLA"
            val hasVowel = before != null && before.signs.any { it == A || it == U || it == I }
            // و or ي without signs that only makes the vowel before it long.
            fun lengthens(vowel: Char) = signs.isEmpty() && !isLetter && before != null && (!hasVowel && NONE !in before.signs || vowel in before.signs)
            when {
                letter == 'ا' || letter == 'ى' -> {
                    // After -an an alif is only written; after و at the end it is silent.
                    if (before != null && AN in before.signs || AN in signs) {
                        if (AN in signs) endings = listOf("${A}ن", "${A}ا", "$A")
                    } else if (!(isLast && letter == 'ا' && before?.letter == 'و' && (before.signs.isEmpty() || NONE in before.signs))) long(A, 'ا')
                    continue
                }
                letter == 'آ' -> { body.append("ء${A}ا"); continue }
                letter == 'و' && lengthens(U) -> { long(U, '\u06E5'); continue }
                letter == 'ي' && lengthens(I) -> { long(I, '\u06E6'); continue }
                letter == 'ة' -> {
                    if (!body.endsWith(A) && !body.endsWith('ا')) body.append(A)
                    endings = listOf("ه", "", "ت") + when {
                        AN in signs -> listOf("ت${A}ن")
                        UN in signs -> listOf("ت${U}ن")
                        IN in signs -> listOf("ت${I}ن")
                        else -> listOf(A, U, I).firstOrNull { it in signs }?.let { listOf("ت$it") }.orEmpty()
                    }
                    continue
                }
                letter in "أإؤئء" -> body.append('ء')
                else -> body.append(letter)
            }
            if (letter == 'إ' && I !in signs) body.append(I)
            if (SMALL_ALIF in signs) { body.append("${A}ا"); continue }
            for (vowel in listOf(A, U, I)) if (vowel in signs) if (isLast) endings = listOf("$vowel", "") else body.append(vowel)
            for ((mark, vowel) in listOf(AN to A, UN to U, IN to I)) if (mark in signs) endings = listOf("${vowel}ن", "$vowel", "") + if (mark == AN) listOf("${A}ا") else emptyList()
        }
        val forms = ArrayList<ByteArray>()
        for (opening in openings) for (ending in endings) {
            val form = brief(Alphabet.sounds(opening + body + ending))
            if (form.isNotEmpty() && forms.none { it.contentEquals(form) }) forms += form
        }
        return forms
    }

    // Comparing

    /** What the model marks for tajweed is an ordinary letter here. */
    fun simple(heard: ByteArray): ByteArray = brief(ByteArray(heard.size) { plain(heard[it]) }.filter { it != Alphabet.qalqalah }.toByteArray())

    private fun plain(sound: Byte) = if (sound == Alphabet.ikhfa) Alphabet.nun else if (sound == Alphabet.iqlab) Alphabet.one('م'.code) else sound

    /** The same, with when each was heard first and last, in seconds. */
    fun timed(heard: Heard): List<Timed> {
        val out = ArrayList<Timed>()
        heard.sounds.forEachIndexed { index, one ->
            if (one == Alphabet.qalqalah) return@forEachIndexed
            val sound = plain(one)
            val time = heard.times[index]
            if (out.lastOrNull()?.sound == sound) out.last().last = time else out += Timed(sound, time, time)
        }
        return out
    }
    class Timed(val sound: Byte, val first: Double, var last: Double)

    private val near = listOf("سصث", "تط", "دض", "ذظز", "هح", "قك", "ءع", "نم", "حخ", "غخ", "ضظ").map { Alphabet.sounds(it).toSet() }
    private val weak = Alphabet.long or Alphabet.vowels

    /** How much one sound counts when it is left out or added: a vowel less than a letter, and a length hardly at all. */
    private val weight = FloatArray(Heard.LABELS) { index ->
        val sound = index.toByte()
        if (sound in Alphabet.long) 0.25f else if (sound in Alphabet.vowels) 0.5f
        else if (sound == Alphabet.nun || sound == Alphabet.one('ء'.code) || sound == Alphabet.one('ه'.code)) 0.7f else 1f
    }
    private val swap = Array(Heard.LABELS) { x ->
        FloatArray(Heard.LABELS) { y ->
            val a = x.toByte()
            val b = y.toByte()
            when {
                a == b -> 0f
                a in weak && b in weak -> 0.5f
                (a in weak) != (b in weak) -> 1.2f
                else -> if (near.any { a in it && b in it }) 0.6f else 1f
            }
        }
    }

    /** How far each word is from what was heard, from 0; null for a word with nothing to say. */
    fun distances(words: List<String>, heard: ByteArray): List<Float?> = compare(words, heard, whole = true).distances

    /** The same while the line is still being said: only for its first words, as many as fit what was heard so far. */
    fun follow(words: List<String>, heard: ByteArray): Fit = compare(words, heard, whole = false)

    /** Which of the sounds heard belong to each word; null for a word that was not heard. */
    fun spans(words: List<String>, heard: ByteArray): List<IntRange?> = compare(words, heard, whole = true).spans

    /** [said]: how many of the words were compared, from the first one. */
    class Fit(val said: Int, val distances: List<Float?>, val spans: List<IntRange?>)

    private fun compare(words: List<String>, heard: ByteArray, whole: Boolean): Fit {
        val forms = words.map(::forms)
        val n = heard.size
        val spoken = forms.indices.filter { forms[it].isNotEmpty() }
        // Sounds before the first word and after the last one cost little: a cough, or a word said again.
        var cost = FloatArray(n + 1) { it * 0.3f }
        val from = ArrayList<IntArray>()
        val price = ArrayList<FloatArray>()
        // While the line is being said, sounds after the last word are more likely the next word than a cough.
        val extra = if (whole) 0.3f else 0.6f
        /** Where the last word so far ends, for the best fit to all that was heard, and what that costs. */
        fun rest(cost: FloatArray): Pair<Int, Float> = (0..n).minBy { cost[it] + (n - it) * extra }.let { it to cost[it] + (n - it) * extra }
        var count = 0
        var (_, least) = rest(cost)
        var end = 0
        for (index in spoken) {
            val next = FloatArray(n + 1) { Float.POSITIVE_INFINITY }
            val start = IntArray(n + 1)
            val own = next.copyOf()
            for (form in forms[index]) {
                val reach = form.size * 2 + 6
                for (i in 0..n) {
                    if (cost[i] == Float.POSITIVE_INFINITY) continue
                    val width = minOf(n - i, reach)
                    val row = FloatArray(width + 1)
                    for (j in 1..width) row[j] = row[j - 1] + weight[heard[i + j - 1].toInt()]
                    for (sound in form) {
                        val its = weight[sound.toInt()]
                        var corner = row[0]
                        row[0] += its
                        for (j in 1..width) {
                            val above = row[j]
                            val other = heard[i + j - 1].toInt()
                            row[j] = minOf(corner + swap[sound.toInt()][other], above + its, row[j - 1] + weight[other])
                            corner = above
                        }
                    }
                    for (j in 0..width) if (cost[i] + row[j] < next[i + j]) {
                        next[i + j] = cost[i] + row[j]
                        start[i + j] = i
                        own[i + j] = row[j]
                    }
                }
            }
            from += start
            price += own
            cost = next
            val (place, fit) = rest(cost)
            if (whole || fit < least) { count = from.size; least = fit; end = place }
        }
        val out = arrayOfNulls<Float>(words.size)
        val spans = arrayOfNulls<IntRange>(words.size)
        for (k in (0 until count).reversed()) {
            val size = forms[spoken[k]].minOf { form -> form.sumOf { weight[it.toInt()].toDouble() } }.toFloat()
            out[spoken[k]] = price[k][end] / maxOf(2.2f, size)
            if (from[k][end] < end) spans[spoken[k]] = from[k][end] until end
            end = from[k][end]
        }
        // A dash or a number after a word is passed with it.
        return Fit(if (count == 0) 0 else if (count == spoken.size) words.size else spoken[count], out.toList(), spans.toList())
    }

    fun mark(distance: Float?) = distance?.let { if (it <= RIGHT) SaidWord.Right else if (it <= DOUBTFUL) SaidWord.Doubtful else SaidWord.Wrong }
}

/** How far someone is with their line, while they say it. */
data class LineProgress(
    /** Words said so far. The one after them is being said, or comes next. */
    val said: Int = 0,
    /** How each word was said; null for those still to come. */
    val marks: List<SaidWord?> = emptyList(),
)

/**
 * Where each word of a line is in the 16 kHz sound of [count] samples that was listened to, to hear it by itself; null for one
 * that was not heard. Words run into each other, so each gets a little of its neighbours.
 *
 * The iPhone app's rules, measured there on 1,483 words of the course's own clips that were right in their line: by themselves
 * the model finds 75% right, 16% doubtful and 7% wrong, mostly very short ones.
 */
fun Listening.parts(words: List<String>, count: Int): List<IntRange?> {
    val sounds = Talk.timed(heard)
    // The model hears a sound near its beginning, so a word ends closer to the next one.
    fun between(a: Double, b: Double) = a + (b - a) * 0.7
    return Talk.spans(words, ByteArray(sounds.size) { sounds[it].sound }).map { span ->
        if (span == null) return@map null
        val first = sounds[span.first].first
        val last = sounds[span.last].last
        val from = if (span.first > 0) maxOf(first - 0.3, between(sounds[span.first - 1].last, first) - 0.03) else first - 0.3
        val to = if (span.last + 1 < sounds.size) minOf(last + 0.4, between(last, sounds[span.last + 1].first) + 0.03) else last + 0.4
        val start = maxOf(0, (from * Ear.RATE).toInt())
        val end = minOf(count, (to * Ear.RATE).toInt())
        if (end - start > 800) start until end else null
    }
}
