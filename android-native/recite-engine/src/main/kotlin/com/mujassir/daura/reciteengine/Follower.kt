package com.mujassir.daura.reciteengine

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Follows a continuous recitation word by word and stops at the first clear mistake. Give it sound as it arrives.
 * The same decisions as recite/follower.py, which explains how the limits were measured, and as the iPhone app.
 *
 * It waits through background noise until the recitation begins, however long that takes.
 *
 * With [keepGoing] it never stops: a wrong word is marked, and when the reciter leaves words or whole ayat out it
 * finds where they are now and marks what they missed. Going back to recite a missed part clears its marks.
 *
 * Word numbers are counted through all the ayat of the [SurahSounds] given, from 0. Not safe from two threads at once.
 *
 * @param start the word to begin from. At the start of an ayah the isti'adha and basmala may come first; elsewhere a
 *   reciter may go on from the start of that ayah or a few words back.
 * @param strict also stop at words that are only doubtful.
 * @param keepGoing mark mistakes and missed words, and never stop for them.
 */
class Follower(
    surah: SurahSounds, private val ear: Ear, start: Int = 0, private val strict: Boolean = false, private val keepGoing: Boolean = false,
) {
    enum class State { Listening, Mistake, Lost, Finished }

    enum class Level {
        /** Right. */
        Ok,
        /** The right word, with a fine point of tajweed. */
        Tip,
        /** Doubtful. */
        Maybe,
        /** A clear mistake, or missed. */
        Likely,
    }

    /**
     * How one word was said. A word can be given again later with another level; the last one counts.
     * [rules] has what each of the [notes] is about.
     * [time]: when it was said, in seconds of all the sound given; null if it was not heard.
     */
    data class Word(
        val index: Int, val level: Level, val notes: List<String> = emptyList(), val rules: List<Rule> = emptyList(),
        val time: ClosedFloatingPointRange<Double>? = null,
    )

    data class Answer(
        val state: State,
        /** Words judged so far; after a mistake or when lost, the word to go on from. */
        val done: Int,
        /** The word being recited now, a little ahead of [done]. */
        val at: Int,
        /** The words judged, or judged again, by this piece of sound. */
        val words: List<Word>,
        /** Whether the recitation was recognized yet; until then there may only be background noise. */
        val begun: Boolean,
    )

    private val passage: Passage
    /** What to add to a word of the passage to count it in the surah. */
    private val before: Int
    private var done: Int
    private var at: Int
    /** Words the audio held may begin at, in order. */
    private var starts: IntArray
    private val audio = Samples()
    /** Where in all the sound given so far each stretch of [audio] is from. */
    private var origins = listOf(Origin(0, 0))
    private var given = 0
    private var suspect = -1
    private var leap = -1
    private var misses = 0
    private var begun = keepGoing // which finds the reciter by itself
    /** Words left out, when keeping going. */
    private val missed = HashSet<Int>()

    private class Origin(val at: Int, val real: Int)

    init {
        require(start in 0 until surah.words) { "The surah has no word $start" }
        var first = 0
        var skipped = 0
        while (start >= skipped + surah.ayat[first].size) skipped += surah.ayat[first++].size
        passage = Passage(surah, first)
        val intro = passage.intro
        before = skipped - intro
        done = start - before
        at = done
        starts = (if (start == skipped) sortedSetOf(0, Passage.ISTIADHA, intro)
            else sortedSetOf(intro).apply { addAll(maxOf(intro, done - BACK)..done) }).toIntArray()
    }

    /** 16 kHz mono sound, from -1 to 1. Throws when the model fails. */
    fun feed(chunk: FloatArray): Answer {
        audio.add(chunk)
        given += chunk.size
        val step = if (audio.size >= Ear.RATE) judge() else Step(State.Listening)
        return Answer(step.state, done + before, maxOf(at, passage.intro) + before, step.words.map { it.copy(index = it.index + before) }, begun)
    }

    /** What a piece of sound led to; words counted in the passage. */
    private class Step(val state: State, val words: List<Word> = emptyList())

    private fun drop(count: Int) {
        val n = count.coerceIn(0, audio.size)
        val first = origins.last { it.at <= n }
        origins = listOf(Origin(0, first.real + n - first.at)) + origins.filter { it.at > n }.map { Origin(it.at - n, it.real) }
        audio.dropFirst(n)
    }

    private fun keepLast(count: Int) = drop(audio.size - count)

    private fun keepFirst(count: Int) {
        if (count >= audio.size) return
        audio.keepFirst(count)
        origins = origins.filter { it.at < count } + Origin(count, given)
        if (origins[0].at > 0) origins = listOf(Origin(0, given))
    }

    /** A time in [audio], as a time in all the sound given. */
    private fun real(seconds: Double): Double {
        val place = samples(seconds)
        val origin = origins.last { it.at <= place }
        return (origin.real + place - origin.at).toDouble() / Ear.RATE
    }

    private fun samples(seconds: Double) = (maxOf(0.0, seconds) * Ear.RATE).toInt()

    private fun hear() = ear.hear(audio.values, audio.size)

    private fun judge(): Step {
        if (begun) return follow()
        // Nothing is marked, and nobody is told they were lost, before it is clear that someone is reciting.
        val h = hear()
        if (h.sounds.size < AFTER) {
            keepLast(2 * Ear.RATE)
            return Step(State.Listening)
        }
        val runs = runs(h.sounds)
        val opening = opening(brief(h.sounds))
        if (opening.score < SURE) {
            val seconds = audio.size / Ear.RATE
            if (seconds >= 20 || seconds >= 8 && opening.score < 4) keepLast(4 * Ear.RATE)
            return Step(State.Listening)
        }
        if (opening.heard >= 3) drop(samples(h.times[runs[opening.heard]] - 0.1)) // leave out the noise before it
        begun = true
        return if (audio.size >= Ear.RATE) follow() else Step(State.Listening)
    }

    private class Opening(val score: Int, val heard: Int)

    /**
     * How well the last sounds heard fit the beginning of the recitation (+1 for each that matches, -1 for each that
     * does not), and where in them it begins.
     */
    private fun opening(heard: ByteArray): Opening {
        val n = heard.size
        var best = Opening(0, n)
        val score = IntArray(n + 1)
        val from = IntArray(n + 1)
        for (a in starts) {
            score.fill(0)
            for (j in 0..n) from[j] = j
            for (sound in passage.sounds(a, minOf(passage.count, a + 25))) {
                var cornerScore = score[0]
                var cornerFrom = from[0]
                score[0]--
                for (j in 0 until n) {
                    var s = cornerScore + if (sound == heard[j]) 1 else -1
                    var f = cornerFrom
                    if (score[j + 1] - 1 > s) { s = score[j + 1] - 1; f = from[j + 1] }
                    if (score[j] - 1 > s) { s = score[j] - 1; f = from[j] }
                    cornerScore = score[j + 1]
                    cornerFrom = from[j + 1]
                    score[j + 1] = s
                    from[j + 1] = f
                }
                if (score[n] > best.score) best = Opening(score[n], from[n])
            }
        }
        return best
    }

    private fun follow(): Step {
        if (audio.size > LONGEST * Ear.RATE) {
            if (!keepGoing) return Step(State.Lost)
            keepLast(15 * Ear.RATE) // nothing could be judged for long: look for the reciter afresh
            misses = 0
            val h = hear()
            locate(h)?.let { return Step(State.Listening, jump(it, h)) }
            keepLast(4 * Ear.RATE)
            return Step(State.Listening)
        }
        val h = hear()
        val heard = h.sounds
        if (heard.size < AFTER) {
            keepLast(2 * Ear.RATE) // nothing recited yet
            return Step(State.Listening)
        }
        val silent = silences()
        val short = brief(heard)
        val aligned = align(short, pauses(h, silent))
        val parts = aligned.parts
        val differ = aligned.differ
        if (heard.size >= 12 && differ > LOST) {
            misses++
            if (!keepGoing) return Step(if (misses >= 4) State.Lost else State.Listening)
            val found = if (misses >= 2) locate(h) else null
            if (found == null) return Step(State.Listening)
            val end = lastSaid(found, h, done + 12)
            val said = (done until maxOf(done, end)).map { Word(it, Level.Ok) }
            return Step(State.Listening, said + jump(found, h, end))
        }
        misses = 0
        val reached = parts.last().b - 1
        if (!(at - 2 <= reached && reached < at)) at = reached // a word or two back is doubt, not a repeat
        val ref = Phrase.joined(parts.map { passage.phrase(it.a, it.b) }, IntArray(parts.size) { parts[it].a })
        val diff = changes(ref.sounds, heard)
        val place = Teacher.places(ref.sounds.size, heard.size, diff)
        val said = Teacher.listen(ref, h, diff, place)

        val unheard = audio.size.toDouble() / Ear.RATE - h.times.last()
        val quiet = unheard >= QUIET && (unheard > 3 || mostlySilent(silent))
        if (quiet) keepFirst(maxOf(0, ((h.times.last() + 2) * Ear.RATE).toInt())) // a long pause must not fill the window

        val judged = ArrayList<Word>()
        var doubt = -1
        val last = ref.words - 1
        for (k in 0..last) {
            val index = ref.index[k]
            val enough = if (k == last) quiet else heard.size - place[ref.ends[k]] >= AFTER
            if (keepGoing && index > done && k > 0 && ref.index[k - 1] + 1 == done) { // went on with a later ayah
                if (!enough) break
                if (leap != index) { // heard once: make sure with a little more audio
                    leap = index
                    return Step(State.Listening, judged)
                }
                return Step(State.Listening, judged + jump(Place(index, minOf(place[ref.starts[k]], h.times.size - 1)), h))
            }
            // Already judged, or said again later: judge the last time.
            val again = index != done && index in missed
            if (index != done && !again || (k + 1..last).any { ref.index[it] == index }) continue
            // The last word may still be going on, and the first sounds of the next one can look like its mistakes.
            if (!enough || k == last && !complete(ref, k, place, heard)) break
            val word = rate(index, said[k], ref, k, place, h, breath = k == 0 || k - 1 in ref.stops)
            if (again) { // went back to recite what was missed
                if (word.level != Level.Likely) {
                    missed -= index
                    judged += word
                }
                continue
            }
            if (word.level == Level.Likely) {
                if (suspect != index) { // heard once: make sure with a little more audio
                    doubt = index
                    break
                }
                val gap = gap(parts, short, differ)
                if (keepGoing) {
                    if (gap != null) return Step(State.Listening, over(gap, judged, h, short))
                    locate(h, unlessAt = index)?.let { return Step(State.Listening, judged + jump(it, h, lastSaid(it, h, done))) }
                    judged += word
                    done++
                    continue
                }
                if (gap != null) {
                    done = gap.p
                    return Step(State.Mistake, judged.filter { it.index < gap.p } + skipped(gap.p))
                }
                return Step(State.Mistake, judged + word)
            }
            judged += word
            done++
        }
        suspect = doubt
        if (done == passage.count) return Step(State.Finished, judged)
        if (keepGoing && quiet && done < parts.last().b) {
            // They have stopped, and the last words do not fit: no more sound may come to prove that some were left out.
            gap(parts, short, differ)?.let { return Step(State.Listening, over(it, judged, h, short)) }
            locate(h, unlessAt = done)?.let { return Step(State.Listening, judged + jump(it, h, lastSaid(it, h, done))) }
        }
        trim(ref, place, h, parts.last().b)
        return Step(State.Listening, judged)
    }

    /** Whether nearly all of word [k] was heard. */
    private fun complete(ref: Phrase, k: Int, place: IntArray, heard: ByteArray): Boolean {
        val said = cut(heard.size, place[ref.starts[k]], place[ref.ends[k]])
        return brief(heard, said.first, said.last + 1).size >= 0.7 * brief(ref.sounds, ref.starts[k], ref.ends[k]).size
    }

    private fun skipped(index: Int) = Word(index, Level.Likely, listOf("skipped"), listOf(Rule.Word))

    /** Goes on after a gap, with the words judged before it. */
    private fun over(gap: Gap, judged: List<Word>, h: Heard, short: ByteArray): List<Word> {
        val found = Place(gap.q, runs(h.sounds)[minOf(gap.heard, short.size - 1)])
        return judged.filter { it.index < gap.p } + jump(found, h, gap.p)
    }

    // Which words were recited

    /** The words [a] until [b], said in one go. */
    private class Part(val a: Int, val b: Int)

    private class Aligned(val parts: List<Part>, val differ: Double)

    /** Which words were recited so far, with stops and repeats, and the share of sounds that differ. */
    private fun align(heard: ByteArray, pauses: IntArray): Aligned {
        val limit = minOf(passage.count, starts.max() + heard.size / 3 + 3)
        val order = if (keepGoing) passage.stops else IntArray(0)
        val apart = Apart(heard)

        // Part i is the words froms[i] until tos[i].
        fun cost(froms: IntArray, tos: IntArray, count: Int): Double {
            var penalty = 0.0
            var length = 0
            apart.clear()
            for (n in 0 until count) {
                val a = froms[n]
                if (n > 0) {
                    // Going back: the nearest place with these words. Stopping at the end of an ayah is usual;
                    // elsewhere we need to hear the silence, or 3 sounds must prove it.
                    val k = tos[n - 1]
                    penalty += when {
                        a > k -> LEAPING + 0.3 * order.count { k < it && it < a }
                        a < k -> 3 + 0.1 * (k - a)
                        passage.isStop(k) -> -1.0
                        pauses.any { abs(length - it) <= 4 } -> 0.5
                        else -> 3.0
                    }
                }
                val sounds = passage.sounds(a, tos[n])
                length += sounds.size
                apart.add(sounds)
            }
            return apart.count() + penalty
        }

        var froms = IntArray(1)
        var tos = IntArray(1)
        var best = Double.POSITIVE_INFINITY
        val oneFrom = IntArray(1)
        val oneTo = IntArray(1)
        for (a in starts) for (b in a + 1..limit) {
            oneFrom[0] = a
            oneTo[0] = b
            val c = cost(oneFrom, oneTo, 1)
            if (c < best) {
                best = c
                froms[0] = a
                tos[0] = b
            }
        }
        while (true) {
            // One part more than now: part i cut at k, and a new one from j after it.
            val count = froms.size + 1
            val optionFroms = IntArray(count)
            val optionTos = IntArray(count)
            var newFroms = froms
            var newTos = tos
            var newBest = Double.POSITIVE_INFINITY
            for (i in froms.indices) {
                val a = froms[i]
                val b = tos[i]
                val last = i == froms.size - 1
                for (n in froms.indices) {
                    val into = if (n > i) n + 1 else n
                    optionFroms[into] = froms[n]
                    optionTos[into] = tos[n]
                }
                for (k in a + 1..b) {
                    optionTos[i] = k
                    fun from(j: Int) {
                        optionFroms[i + 1] = j
                        val reach = if (j > k) minOf(passage.count, j + heard.size / 3 + 3) else limit
                        for (end in if (last) j + 1..reach else b..b) {
                            if (j >= end) continue
                            optionTos[i + 1] = end
                            val c = cost(optionFroms, optionTos, count)
                            if (c < newBest) {
                                newBest = c
                                newFroms = optionFroms.copyOf()
                                newTos = optionTos.copyOf()
                            }
                        }
                    }
                    for (j in maxOf(0, k - BACK)..k) from(j)
                    // At the end of an ayah they may also go on with a later one, having forgotten what comes between.
                    if (passage.isStop(k) && k > passage.intro) {
                        var tried = 0
                        for (stop in order) if (stop > k && stop < passage.count && tried++ < 3) from(stop)
                    }
                }
            }
            if (newBest >= best) {
                cost(froms, tos, froms.size)
                return Aligned(List(froms.size) { Part(froms[it], tos[it]) }, apart.count().toDouble() / heard.size)
            }
            froms = newFroms
            tos = newTos
            best = newBest
        }
    }

    /** The words [p] until [q] were left out; [q] starts at [heard] in the sounds without lengths. */
    private class Gap(val p: Int, val q: Int, val heard: Int)

    /** The words left out, if that explains the audio clearly better. */
    private fun gap(parts: List<Part>, heard: ByteArray, differ: Double): Gap? {
        val a = parts.last().a
        val apart = Apart(heard)
        var best = Int.MAX_VALUE
        var bestP = 0
        var bestQ = 0
        var bestEnd = 0
        fun begin(p: Int): Apart {
            apart.clear()
            for (i in 0 until parts.size - 1) apart.add(passage.sounds(parts[i].a, parts[i].b))
            return apart.add(passage.sounds(a, p))
        }
        // After a stop, the first word of the next part can be the one left out.
        val low = maxOf(if (keepGoing && parts.size > 1) a else a + 1, done - 1, passage.intro)
        for (p in low..done + 1) for (q in p + 1 until minOf(passage.count, p + 11)) for (end in q + 1..minOf(passage.count, q + 8)) {
            val c = begin(p).add(passage.sounds(q, end)).count()
            // In this order an equal one is never better.
            if (c < best) { best = c; bestP = p; bestQ = q; bestEnd = end }
        }
        if (best == Int.MAX_VALUE || best > differ * heard.size - 2) return null
        if (!keepGoing) return Gap(bestP, bestQ, 0)
        val first = (0 until parts.size - 1).map { passage.sounds(parts[it].a, parts[it].b) } + passage.sounds(a, bestP)
        val head = first.fold(ByteArray(0)) { all, sounds -> all + sounds }.let { brief(it) }
        val all = brief(head + passage.sounds(bestQ, bestEnd))
        return Gap(bestP, bestQ, Teacher.places(all.size, heard.size, changes(all, heard))[head.size])
    }

    // Finding the reciter again

    /** A word of the passage, and where it starts in the heard sounds. */
    private class Place(val word: Int, val heard: Int)

    /** The whole surah's sounds without lengths, and the word each belongs to. */
    private class Track(val sounds: ByteArray, val word: IntArray)

    private val track: Track by lazy(LazyThreadSafetyMode.NONE) {
        var sounds = ByteArray(4096)
        var word = IntArray(4096)
        var n = 0
        var from = passage.intro
        for (stop in passage.stops) { // reciters usually stop at the end of an ayah
            if (stop <= from) continue
            val phrase = passage.phrase(from, stop)
            for (k in 0 until phrase.words) for (i in phrase.starts[k] until phrase.ends[k]) {
                if (n > 0 && sounds[n - 1] == phrase.sounds[i]) continue
                if (n == sounds.size) { sounds = sounds.copyOf(2 * n); word = word.copyOf(2 * n) }
                sounds[n] = phrase.sounds[i]
                word[n++] = from + k
            }
            from = stop
        }
        Track(sounds.copyOf(n), word.copyOf(n))
    }

    /** Where in [sounds] each run of the same sound starts. */
    private fun runs(sounds: ByteArray): IntArray {
        val out = IntArray(sounds.size)
        var n = 0
        for (i in sounds.indices) if (i == 0 || sounds[i] != sounds[i - 1]) out[n++] = i
        return out.copyOf(n)
    }

    /**
     * Finds what was recited last anywhere in the surah. The Quran repeats phrases, so the further away a place is, the
     * more sounds must match. [unlessAt]: null if the reciter simply went on through this word.
     */
    private fun locate(h: Heard, unlessAt: Int = -1): Place? {
        val runs = runs(h.sounds).let { it.copyOfRange(maxOf(0, it.size - 80), it.size) }
        val m = runs.size
        val ref = track.sounds
        val words = track.word
        if (m < 12 || ref.isEmpty()) return null
        val heard = ByteArray(m) { h.sounds[runs[it]] }
        // Local alignment: +1 for a sound that matches, -1 for one that differs, is extra or is missing.
        val score = IntArray(m + 1)
        val refs = IntArray(m + 1)
        val heards = IntArray(m + 1) { it }
        var bestRank = 0.0
        var start = -1
        var from = 0
        var end = 0
        for (i in ref.indices) {
            val sound = ref[i]
            var cornerScore = score[0]
            var cornerRef = refs[0]
            var cornerHeard = heards[0]
            score[0] = 0
            refs[0] = i + 1
            heards[0] = 0
            for (j in 1..m) {
                var s = cornerScore + if (sound == heard[j - 1]) 1 else -1
                var r = cornerRef
                var g = cornerHeard
                if (score[j] - 1 > s) { s = score[j] - 1; r = refs[j]; g = heards[j] }
                if (score[j - 1] - 1 > s) { s = score[j - 1] - 1; r = refs[j - 1]; g = heards[j - 1] }
                if (s <= 0) { s = 0; r = i + 1; g = j }
                cornerScore = score[j]
                cornerRef = refs[j]
                cornerHeard = heards[j]
                score[j] = s
                refs[j] = r
                heards[j] = g
                // It must reach what was said last; the final sounds may still be unclear.
                if (j >= m - 2 && s >= 12) {
                    val away = words[r] - done
                    val rank = s - minOf(10.0, abs(away).toDouble() / 12) - if (away < 0) 2 else 0
                    if (rank >= 12 && rank > bestRank) { bestRank = rank; start = r; from = g; end = i }
                }
            }
        }
        if (start < 0) return null
        if (unlessAt >= 0 && words[start] <= unlessAt && unlessAt <= words[end] + 1) return null
        var wordStart = start
        while (wordStart > 0 && words[wordStart - 1] == words[start]) wordStart--
        var wordEnd = start
        while (wordEnd < words.size && words[wordEnd] == words[start]) wordEnd++
        val into = start - wordStart
        if (into <= maxOf(2, (wordEnd - wordStart) / 2)) { // its first sounds were not clear
            from = maxOf(0, from - into)
        } else {
            if (wordEnd > end) return null
            val part = ref.copyOfRange(start, end + 1)
            val said = heard.copyOfRange(from, m)
            from += Teacher.places(part.size, said.size, changes(part, said))[wordEnd - start]
            start = wordEnd
        }
        return Place(words[start], runs[minOf(from, m - 1)])
    }

    /** The word after the last one said before a jump. Short words at the edge may have been judged too kindly, or not yet. */
    private fun lastSaid(place: Place, h: Heard, limit: Int): Int {
        val heard = brief(h.sounds, 0, place.heard)
        if (heard.size < 3 || place.word <= done) return done
        var best = (heard.size * 0.4).toInt()
        var bestEnd = done
        for (a in starts) {
            val low = maxOf(a, done - 3, passage.intro)
            for (end in low..maxOf(low - 1, minOf(place.word, limit))) {
                val cost = changes(passage.sounds(a, end), heard).sumOf { if (it.kind == Change.Kind.Equal) 0 else maxOf(it.aCount, it.bCount) }
                if (cost < best) { best = cost; bestEnd = end }
            }
        }
        return bestEnd
    }

    /** Goes on from another word, and marks the words in between as missed. */
    private fun jump(to: Place, h: Heard, first: Int = done): List<Word> {
        drop(samples(h.times[to.heard] - 0.1))
        starts = intArrayOf(to.word)
        at = to.word
        misses = 0
        suspect = -1
        leap = -1
        if (to.word <= first) return emptyList()
        done = maxOf(done, to.word)
        missed += first until to.word
        return (first until to.word).map(::skipped)
    }

    // Silence

    /** Per 0.1 s: did the sound really drop? A long madd also gives the model nothing new for a while. */
    private fun silences(): BooleanArray {
        val values = audio.values
        val levels = FloatArray(audio.size / TENTH) { n ->
            var energy = 0f
            for (i in n * TENTH until (n + 1) * TENTH) energy += values[i] * values[i]
            sqrt(energy / TENTH)
        }
        if (levels.isEmpty()) return BooleanArray(0)
        val sorted = levels.copyOf().apply { sort() }
        val place = 0.75 * (sorted.size - 1)
        val low = place.toInt()
        val high = minOf(low + 1, sorted.size - 1)
        val loud = sorted[low].toDouble() + (sorted[high].toDouble() - sorted[low].toDouble()) * (place - low)
        return BooleanArray(levels.size) { levels[it] < 0.25 * loud }
    }

    /** Whether more than 70% of the last 0.8 s is silent. */
    private fun mostlySilent(silent: BooleanArray): Boolean {
        val from = maxOf(0, silent.size - 8)
        return (from until silent.size).count { silent[it] }.toDouble() / maxOf(1, silent.size - from) > 0.7
    }

    /** The places in the heard sounds, without lengths, where the reciter was silent. */
    private fun pauses(h: Heard, silent: BooleanArray): IntArray {
        val places = ArrayList<Int>()
        var n = 1
        for (i in 1 until h.sounds.size) {
            val between = cut(silent.size, maxOf(0, (h.times[i - 1] * 10).toInt()), (h.times[i] * 10).toInt() + 1)
            if (between.count { silent[it] } >= 3) places += n
            if (h.sounds[i] != h.sounds[i - 1]) n++
        }
        return places.toIntArray()
    }

    // One word

    /**
     * The model's first guess flags many good learners, so a mistake counts only if it fits the audio clearly better than
     * the right word.
     */
    private fun rate(index: Int, remarks: List<Remark>, ref: Phrase, k: Int, place: IntArray, h: Heard, breath: Boolean): Word {
        val s = ref.starts[k]
        val from = place[s]
        val to = place[ref.ends[k]]
        val serious = remarks.filter { it.clear }
        var notes = remarks.filter { !it.clear }
        var level = Level.Ok
        if (serious.isNotEmpty()) {
            // A madd or ghunnah held for less than its full count is not a wrong letter, so try shorter ones too.
            val word = ref.sounds.copyOfRange(s, ref.ends[k])
            val head = h.sounds.copyOfRange(0, from)
            val tail = h.sounds.copyOfRange(to, h.sounds.size)
            val right = intArrayOf(2, 4, 6).map { shorten(word, it).asList() }.distinct()
            val gap = h.reading - right.maxOf { h.likelihood(head + it.toByteArray() + tail) }
            if (gap > MAYBE) {
                // The first sounds after a breath are often clipped by the microphone: never stop for those alone.
                val clipped = breath && serious.all { !it.isWord && it.place < s + Teacher.ONSET }
                notes = serious
                level = if ((gap > LIKELY || strict) && !clipped) Level.Likely else Level.Maybe
            }
        }
        if (level == Level.Ok && notes.isNotEmpty()) level = Level.Tip
        val start = real(h.times[from])
        val end = real(h.times[to])
        return Word(index, level, notes.map { it.text }, notes.map { it.rule }, if (start < end) start..end else null)
    }

    /** With no sound written more than [limit] times in a row. */
    private fun shorten(word: ByteArray, limit: Int): ByteArray {
        val out = ByteArray(word.size)
        var n = 0
        var run = 0
        for (i in word.indices) {
            run = if (i > 0 && word[i - 1] == word[i]) run + 1 else 1
            if (run <= limit) out[n++] = word[i]
        }
        return out.copyOf(n)
    }

    private fun trim(ref: Phrase, place: IntArray, h: Heard, reached: Int) {
        val kept = minOf(done, reached - 1) - KEEP
        val k = ref.index.lastIndexOf(kept)
        if (audio.size < WINDOW * Ear.RATE || k < 0) return
        drop(samples(maxOf(0.0, h.times[place[ref.starts[k]]] - 0.1)))
        starts = intArrayOf(kept)
    }

    private companion object {
        // How much better the audio must fit the mistake than the right word.
        const val LIKELY = 30.0
        const val MAYBE = 12.0
        /** Sounds heard after a word before it is judged, so it is never judged half-said. */
        const val AFTER = 4
        /** Seconds of silence that end the last word. */
        const val QUIET = 0.8
        /** Words a reciter may go back to repeat. */
        const val BACK = 10
        /** Seconds kept before older, finished words are dropped. */
        const val WINDOW = 10
        /** Seconds the model can take in, less a margin. */
        const val LONGEST = 28
        /** Finished words kept in front, so the next word is heard in context. */
        const val KEEP = 2
        /** How well the first sounds must fit before the recitation has begun. */
        const val SURE = 8
        /** Share of sounds that may differ before we say we cannot follow. */
        const val LOST = 0.5
        /** How many sounds must fit better before an ayah counts as left out. */
        const val LEAPING = 1.0
        /** Samples in 0.1 s. */
        const val TENTH = 1600
    }
}
