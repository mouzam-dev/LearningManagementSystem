package com.mujassir.daura.reciteengine

import java.io.InputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.IntArraySerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.listSerialDescriptor
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream

/** The numbers in the files are the places in these lists. */
internal enum class PointKind { Madd, Qalqalah, Ikhfa, Iqlab, Ghunnah, IdghamGhunnah, Shadda, Idgham }

internal enum class Madd(val title: String, val teaches: Rule, vararg val allowed: Int) {
    None("", Rule.MaddNatural),
    Natural("natural madd", Rule.MaddNatural, 2),
    Separated("separated madd (munfasil)", Rule.MaddSeparated, 2, 4, 5),
    Joined("joined madd (muttasil)", Rule.MaddJoined, 4, 5, 6),
    JoinedAtStop("joined madd at a stop", Rule.MaddJoined, 4, 5, 6),
    Necessary("necessary madd (lazim)", Rule.MaddNecessary, 6),
    BeforeStop("madd before a stop (ʿarid)", Rule.MaddAtStop, 2, 4, 6),
    Soft("soft madd (lin)", Rule.MaddSoft, 2, 4, 6),
    Badal("madd after a hamza (badal)", Rule.MaddBadal, 2),
    SoftHamza("soft madd before a hamza (lin)", Rule.MaddSoft, 4, 6);

    val isSoft get() = this == Soft || this == SoftHamza
}

/** One thing a teacher listens for, at [s] until [e] of the expected sounds. (The files and iOS call it a unit.) */
internal class Point(val s: Int, val e: Int, val kind: PointKind, val word: Int, val golden: Int, val rule: Madd, val sound: Sound) {
    fun moved(sounds: Int, words: Int) = Point(s + sounds, e + sounds, kind, word + words, golden, rule, sound)
}

/** What a correct recitation of some words sounds like. Word k is the sounds starts[k] until ends[k]. */
internal class Phrase(
    val sounds: ByteArray, val starts: IntArray, val ends: IntArray, val points: List<Point>,
    /** Per word: its place in the passage (a repeated word appears twice). */
    val index: IntArray,
    /** Words a breath ends on. */
    val stops: Set<Int>,
) {
    val words get() = starts.size

    companion object {
        /** [parts] one after the other; the first word of part i is word [first] i of the passage. */
        fun joined(parts: List<Phrase>, first: IntArray): Phrase {
            val sounds = ByteArray(parts.sumOf { it.sounds.size })
            val words = parts.sumOf { it.words }
            val starts = IntArray(words)
            val ends = IntArray(words)
            val index = IntArray(words)
            val points = ArrayList<Point>(parts.sumOf { it.points.size })
            val stops = HashSet<Int>()
            var o = 0
            var w = 0
            parts.forEachIndexed { i, part ->
                part.sounds.copyInto(sounds, o)
                part.points.mapTo(points) { it.moved(o, w) }
                for (k in 0 until part.words) {
                    starts[w + k] = part.starts[k] + o
                    ends[w + k] = part.ends[k] + o
                    index[w + k] = first[i] + k
                }
                o += part.sounds.size
                w += part.words
                stops += w - 1
            }
            return Phrase(sounds, starts, ends, points, index, stops)
        }
    }
}

/**
 * A surah's words and how each sounds, made by recite/export_ios.py. Each word has four forms: alone, first of a
 * breath, last of a breath, and in the middle; a phrase is its words' forms put together. Never changes, so it can be
 * shared between threads.
 */
class SurahSounds private constructor(
    /** The words of each ayah. */
    val ayat: List<List<String>>,
    /** Per word of the surah, four pieces. */
    internal val forms: Array<IntArray>,
    internal val opening: Array<IntArray>,
    internal val joins: Array<IntArray>,
    internal val isBasmala: BooleanArray,
    internal val pieces: List<Piece>,
) {
    /** How many words there are, in all the ayat. */
    val words: Int = ayat.sumOf { it.size }

    /** Some ayat by themselves, counted from 1, to be recited one after the other. Their words are counted from 0. */
    fun only(chosen: List<Int>): SurahSounds {
        val starts = IntArray(ayat.size + 1)
        ayat.forEachIndexed { i, words -> starts[i + 1] = starts[i] + words.size }
        return SurahSounds(
            ayat = chosen.map { ayat[it - 1] },
            forms = chosen.flatMap { forms.slice(starts[it - 1] until starts[it]) }.toTypedArray(),
            opening = opening,
            joins = Array(chosen.size) { joins[chosen[it] - 1] },
            isBasmala = BooleanArray(chosen.size) { isBasmala[chosen[it] - 1] },
            pieces = pieces,
        )
    }

    fun only(ayah: Int) = only(listOf(ayah))

    @Serializable(with = PieceSerializer::class)
    internal class Piece(val sounds: ByteArray, val points: List<Point>)

    @Serializable
    private class File(
        val ayat: List<List<String>>,
        val forms: List<@Serializable(Ints::class) IntArray>,
        val opening: List<@Serializable(Ints::class) IntArray>,
        val joins: List<@Serializable(Ints::class) IntArray>,
        val isBasmala: List<Int>,
        val pieces: List<Piece>,
    )

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Reads one of the recite-sounds files. The caller closes the stream. */
        @OptIn(ExperimentalSerializationApi::class)
        fun read(from: InputStream): SurahSounds = json.decodeFromStream<File>(from).let { file ->
            SurahSounds(
                file.ayat, file.forms.toTypedArray(), file.opening.toTypedArray(), file.joins.toTypedArray(),
                BooleanArray(file.isBasmala.size) { file.isBasmala[it] == 1 }, file.pieces,
            )
        }
    }
}

private object Ints : KSerializer<IntArray> by IntArraySerializer()

/** A piece is a list of different things: its sounds, then a list of what to listen for, each a list again. */
@OptIn(ExperimentalSerializationApi::class)
private object PieceSerializer : KSerializer<SurahSounds.Piece> {
    override val descriptor: SerialDescriptor = listSerialDescriptor(String.serializer().descriptor)
    private val points = ListSerializer(PointSerializer)

    override fun deserialize(decoder: Decoder): SurahSounds.Piece = decoder.decodeStructure(descriptor) {
        val sounds = Alphabet.sounds(decodeStringElement(descriptor, next(descriptor)))
        SurahSounds.Piece(sounds, decodeSerializableElement(descriptor, next(descriptor), points)).also { end(descriptor) }
    }

    override fun serialize(encoder: Encoder, value: SurahSounds.Piece) = throw UnsupportedOperationException()
}

@OptIn(ExperimentalSerializationApi::class)
private object PointSerializer : KSerializer<Point> {
    override val descriptor: SerialDescriptor = listSerialDescriptor(Int.serializer().descriptor)

    override fun deserialize(decoder: Decoder): Point = decoder.decodeStructure(descriptor) {
        val numbers = IntArray(6) { decodeIntElement(descriptor, next(descriptor)) }
        val sound = Alphabet.sounds(decodeStringElement(descriptor, next(descriptor))).firstOrNull() ?: 0
        Point(numbers[0], numbers[1], PointKind.entries[numbers[2]], numbers[3], numbers[4], Madd.entries[numbers[5]], sound).also { end(descriptor) }
    }

    override fun serialize(encoder: Encoder, value: Point) = throw UnsupportedOperationException()
}

private fun CompositeDecoder.next(descriptor: SerialDescriptor) =
    decodeElementIndex(descriptor).also { check(it != CompositeDecoder.DECODE_DONE) { "A sounds file is not whole" } }

private fun CompositeDecoder.end(descriptor: SerialDescriptor) =
    check(decodeElementIndex(descriptor) == CompositeDecoder.DECODE_DONE) { "A sounds file has more in it than expected" }

/** The words a recitation from one ayah on may hold: the isti'adha, the basmala, then the surah from that ayah. */
internal class Passage(private val surah: SurahSounds, private val first: Int) {
    val intro = if (surah.isBasmala[first]) ISTIADHA else surah.opening.size
    /** Words of the surah before this passage. */
    val skipped = (0 until first).sumOf { surah.ayat[it].size }
    /** Places where an ayah, or part of the opening, ends, in order. */
    val stops: IntArray
    val count: Int
    private val isStop: BooleanArray

    init {
        val ends = sortedSetOf(ISTIADHA, intro)
        var at = intro
        for (i in first until surah.ayat.size) { at += surah.ayat[i].size; ends += at }
        stops = ends.toIntArray()
        count = at
        isStop = BooleanArray(count + 1).also { for (stop in stops) it[stop] = true }
    }

    fun isStop(word: Int) = isStop[word]

    private val phrases = HashMap<Long, Phrase>()
    // By first word, then by number of words: asked for thousands of times a check.
    private val briefs = arrayOfNulls<Array<ByteArray?>>(count + 1)
    private var kept = 0

    /** The piece for word [i] of the words [a] until [b], said in one breath. */
    private fun piece(i: Int, a: Int, b: Int): SurahSounds.Piece {
        val before = i > a
        val after = i + 1 < b
        val form = (if (before) 2 else 0) + (if (after) 1 else 0)
        return surah.pieces[when {
            i < intro -> if (i == intro - 1 && after) surah.joins[first][if (before) 3 else 2] else surah.opening[i][form]
            i == intro && before -> surah.joins[first][if (after) 1 else 0]
            else -> surah.forms[skipped + i - intro][form]
        }]
    }

    fun phrase(a: Int, b: Int): Phrase {
        val key = a.toLong() shl 32 or b.toLong()
        phrases[key]?.let { return it }
        val pieces = Array(b - a) { piece(a + it, a, b) }
        val sounds = ByteArray(pieces.sumOf { it.sounds.size })
        val starts = IntArray(pieces.size)
        val ends = IntArray(pieces.size)
        val points = ArrayList<Point>()
        var o = 0
        pieces.forEachIndexed { k, piece ->
            piece.sounds.copyInto(sounds, o)
            piece.points.mapTo(points) { it.moved(o, k) }
            starts[k] = o
            o += piece.sounds.size
            ends[k] = o
        }
        if (phrases.size > 4096) phrases.clear()
        return Phrase(sounds, starts, ends, points, IntArray(pieces.size) { a + it }, emptySet()).also { phrases[key] = it }
    }

    private var scratch = ByteArray(256)

    /** The words' sounds without lengths. */
    fun sounds(a: Int, b: Int): ByteArray {
        val size = b - a
        briefs[a]?.let { row -> if (size < row.size) row[size]?.let { return it } }
        var n = 0
        for (i in a until b) {
            val sounds = piece(i, a, b).sounds
            if (n + sounds.size > scratch.size) scratch = scratch.copyOf(2 * (n + sounds.size))
            for (sound in sounds) if (n == 0 || scratch[n - 1] != sound) scratch[n++] = sound
        }
        val out = scratch.copyOf(n)
        if (kept > 8192) { briefs.fill(null); kept = 0 }
        val row = briefs[a].let { row ->
            if (row != null && size < row.size) row
            else (row?.copyOf(maxOf(size + 1, 2 * row.size)) ?: arrayOfNulls(maxOf(size + 1, 16))).also { briefs[a] = it }
        }
        row[size] = out
        kept++
        return out
    }

    companion object {
        const val ISTIADHA = 5
    }
}
