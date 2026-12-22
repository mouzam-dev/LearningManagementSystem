package com.mujassir.daura.core.data.lessons

import com.mujassir.daura.core.data.json.KeepsUnknown
import com.mujassir.daura.core.data.people.Stage
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonObject

// The records of Nazra and Hifz, field for field as the iPhone app writes them (document 04, section 14).

@Serializable
enum class QuranPractice(val key: String, val stage: Stage) {
    @SerialName("nazra") Nazra("nazra", Stage.Nazra),
    @SerialName("hifz") Hifz("hifz", Stage.Hifz);

    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } }
}

/** How one word was recited. */
@Serializable
enum class WordLevel {
    @SerialName("ok") Ok,
    @SerialName("tip") Tip,
    @SerialName("maybe") Maybe,
    @SerialName("likely") Likely;

    /** Right, also with a tajweed tip. */
    val isRight get() = this == Ok || this == Tip
}

@Serializable
data class QuranAyahOutcome(
    val ayah: Int,
    val levels: List<WordLevel>,
    /** The place of a word in the ayah, from 0 → the rules it had tips on. */
    val tips: Map<Int, List<String>>? = null,
    val tries: Int,
    val recording: String? = null,
    /** The attempt this is from, where several are put together. Not stored. */
    val attempt: Id? = null,
    /** When each word begins in the recording, in seconds; Hifz only. */
    val starts: List<Double?>? = null,
    /** When the recording begins: seconds since 1 January 2001 UTC. */
    val at: Double? = null,
) {
    val correct get() = levels.count { it.isRight }
    val isRight get() = levels.isNotEmpty() && correct == levels.size
}

@Serializable
data class QuranAttempt(
    override val id: Id = UUID.randomUUID(),
    override val date: Time = Instant.now(),
    override val kind: PracticeKind = PracticeKind.Full,
    val seconds: Double,
    val ayat: List<QuranAyahOutcome>,
    val tajweed: Boolean? = null,
    val flow: Boolean? = null,
    @Transient override val raw: JsonObject? = null,
) : KeepsUnknown<QuranAttempt>, LessonAttempt {
    override fun withRaw(raw: JsonObject?) = copy(raw = raw)
    val words get() = ayat.sumOf { it.levels.size }
    val correct get() = ayat.sumOf { it.correct }
    val score: Double get() = if (words == 0) 0.0 else correct.toDouble() / words
}

@Serializable
data class QuranLessonSetup(
    val repeats: Int = 1,
    val minimum: Double = 0.7,
    val reciter: Int = 12,
    val speed: Double = 1.0,
    val tajweed: Boolean = false,
    val shown: Int = 0,
)

@Serializable
data class QuranLessonPlan(
    override val id: Id = UUID.randomUUID(),
    override val created: Time = Instant.now(),
    val practice: QuranPractice,
    override val child: String = "",
    override val childID: Id? = null,
    val surah: Int,
    val surahName: String,
    val from: Int,
    val to: Int,
    /** Its length in lines, to show. */
    val lines: Double? = null,
    val repeats: Int = 1,
    val minimum: Double = 0.7,
    val reciter: Int? = null,
    val speed: Double? = null,
    val tajweed: Boolean? = null,
    val shown: Int? = null,
    override val attempts: List<QuranAttempt> = emptyList(),
    override val due: Time? = null,
    /** The quiz this is a question of. Such a lesson stays on this device. */
    val quiz: Id? = null,
    val picked: List<Int>? = null,
    val lead: Int? = null,
    @Transient override val raw: JsonObject? = null,
) : KeepsUnknown<QuranLessonPlan>, LessonPlan<QuranAttempt> {
    override fun withRaw(raw: JsonObject?) = copy(raw = raw)

    val setup get() = QuranLessonSetup(repeats, minimum, reciter ?: 12, speed ?: 1.0, tajweed ?: false, shown ?: 0)
    fun with(setup: QuranLessonSetup) = copy(
        repeats = setup.repeats, minimum = setup.minimum, reciter = setup.reciter, speed = setup.speed, tajweed = setup.tajweed, shown = setup.shown,
    )
    val ayat: List<Int> get() = picked ?: (minOf(from, to)..maxOf(from, to)).toList()
    val fullAttempts get() = attempts.filter { it.kind == PracticeKind.Full }
    val best: QuranAttempt? get() = attempts.map(::complete).maxByOrNull { it.score }
    val passed: Boolean get() = attempts.isNotEmpty() && passes(best?.score ?: 0.0)
    fun passes(score: Double) = score >= minimum - SCORE_SLACK

    /** The whole lesson as it stood after an attempt: each ayah keeps its better result. */
    fun complete(attempt: QuranAttempt): QuranAttempt = QuranCompletion.complete(this, attempt)

    fun number(attempt: QuranAttempt): Int =
        maxOf(1, attempts.take(attempts.indexOfFirst { it.id == attempt.id } + 1).count { it.kind == PracticeKind.Full })
}

@Serializable
data class QuranTrack(
    val surah: Int? = null,
    val ayah: Int? = null,
    val startSet: Time? = null,
    /** Tenths of a line. */
    val amount: Int? = null,
    /** 1 is Sunday. Kept sorted. */
    val daysOff: List<Int>? = null,
    val setup: QuranLessonSetup? = null,
    @Transient override val raw: JsonObject? = null,
) : KeepsUnknown<QuranTrack> {
    override fun withRaw(raw: JsonObject?) = copy(raw = raw)
}

/** A Nazra or Hifz quiz. It stays on this phone (agreed rule A11). */
@Serializable
data class QuranQuiz(
    val id: Id = UUID.randomUUID(),
    val created: Time = Instant.now(),
    val practice: QuranPractice = QuranPractice.Nazra,
    val child: String = "",
    val childID: Id? = null,
    val scope: Scope = Scope.Surah,
    /** The first and last ayah it covers, counted through the whole Qur'an from 0. */
    val from: Int,
    val to: Int,
    /** A second stretch: [first, last]. */
    val also: List<Int>? = null,
    val name: String,
    val ask: Int = 5,
    val minimum: Double = 0.7,
    val retries: Int = 2,
    val camera: Boolean = true,
    val due: Time? = null,
    val tajweed: Boolean = false,
    val reciter: Int = 12,
    val carry: Int = 3,
    val takes: List<Take> = emptyList(),
    /** How many times a set of questions was shown (agreed rule A7). */
    val turns: Int = 0,
) {
    @Serializable
    enum class Scope(val title: String) {
        @SerialName("surah") Surah("Ayat"),
        @SerialName("surahs") Surahs("Surahs"),
        @SerialName("parah") Parah("Parah"),
    }

    /** One question: the lesson that holds it, and its words. */
    @Serializable data class Part(val lesson: Id, val words: Int)

    @Serializable data class Take(
        val id: Id = UUID.randomUUID(), val date: Time = Instant.now(), val seconds: Double = 0.0, val parts: List<Part>,
    )
}
