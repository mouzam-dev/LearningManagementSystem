package com.mujassir.daura.core.data.lessons

import com.mujassir.daura.core.data.json.InstantSerializer
import com.mujassir.daura.core.data.json.KeepsUnknown
import com.mujassir.daura.core.data.json.UuidSerializer
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonObject

// The Qaida's records, field for field as the iPhone app writes them (document 03, section 20). Only what needs no
// knowledge of the book is here; the rest is in the Qaida feature.

typealias Id = @Serializable(UuidSerializer::class) UUID
typealias Time = @Serializable(InstantSerializer::class) Instant

/** A passing score is compared with this much room, as on iOS. */
const val SCORE_SLACK = 0.0001

@Serializable
enum class PracticeKind { @SerialName("full") Full, @SerialName("missed") Missed }

@Serializable
enum class LessonSpeed(val rate: Double, val title: String) {
    @SerialName("normal") Normal(1.0, "Normal"),
    @SerialName("slower") Slower(0.75, "Slower"),
}

/** How one item of a lesson went. Green 1, brown ½, red or skipped 0. */
@Serializable
enum class QaidaItemResult(val points: Double, val rank: Int, val label: String) {
    @SerialName("right") Right(1.0, 3, "Correct"),
    @SerialName("close") Close(0.5, 2, "Nearly"),
    @SerialName("missed") Missed(0.0, 1, "Listen again"),
    @SerialName("skipped") Skipped(0.0, 0, "Skipped"),
}

@Serializable
data class QaidaItemOutcome(
    val mark: String,
    val result: QaidaItemResult,
    /** How many times the child was heard. */
    val tries: Int,
    /** The file of the best try, in the attempt's folder. */
    val recording: String? = null,
    /** The attempt this is from, where several are put together. Not stored. */
    val attempt: Id? = null,
    val clip: String? = null,
    /** Where in the clip the recording starts, in seconds. */
    val clipStart: Double? = null,
)

@Serializable
data class QaidaAttempt(
    override val id: Id = UUID.randomUUID(),
    override val date: Time = Instant.now(),
    override val kind: PracticeKind = PracticeKind.Full,
    val seconds: Double,
    val items: List<QaidaItemOutcome>,
    @Transient override val raw: JsonObject? = null,
) : KeepsUnknown<QaidaAttempt>, LessonAttempt {
    override fun withRaw(raw: JsonObject?) = copy(raw = raw)
    val score: Double get() = if (items.isEmpty()) 0.0 else items.sumOf { it.result.points } / items.size
    val hasRecordings get() = items.any { it.recording != null }
    val hasClips get() = items.any { it.clip != null && it.recording != null }
    fun count(result: QaidaItemResult) = items.count { it.result == result }
}

@Serializable
data class QaidaLessonSetup(
    val repeats: Int = 1,
    val tries: Int = 2,
    val minimum: Double = 0.7,
    val speed: LessonSpeed = LessonSpeed.Normal,
    val camera: Boolean? = null,
)

/** A lesson closed before its end. It becomes an attempt once every item is done. Never leaves the device. */
@Serializable
data class QaidaUnfinished(
    val id: Id,
    val kind: PracticeKind,
    val date: Time = Instant.now(),
    val seconds: Double,
    val marks: List<String>,
    val items: List<QaidaItemOutcome>,
    val setup: QaidaLessonSetup,
) {
    val expires: Instant get() = date.plusSeconds(KEPT_SECONDS)
    val progress get() = "${items.size} of ${marks.size} done"
    /** [known]: whether the book still has a mark. */
    fun isOpen(now: Instant = Instant.now(), known: (String) -> Boolean = { true }) =
        items.isNotEmpty() && items.size < marks.size && expires > now && marks.all(known)

    companion object { const val KEPT_SECONDS = 7L * 24 * 60 * 60 }
}

@Serializable
data class QaidaQuiz(val ask: Int = 10, val retries: Int = 2, val camera: Boolean = true)

@Serializable
data class QaidaLessonPlan(
    override val id: Id = UUID.randomUUID(),
    override val created: Time = Instant.now(),
    /** The child's name, so history stays readable after the child is removed. */
    override val child: String = "",
    override val childID: Id? = null,
    val from: String,
    val to: String,
    val repeats: Int = 1,
    val tries: Int = 2,
    val minimum: Double = 0.7,
    val speed: LessonSpeed = LessonSpeed.Normal,
    val camera: Boolean? = null,
    override val attempts: List<QaidaAttempt> = emptyList(),
    /** The name of a quick practice, which is not one of the parent's lessons. */
    val quick: String? = null,
    val chosen: List<String>? = null,
    /** The day it is for, at noon. */
    override val due: Time? = null,
    /** false follows Lesson Setup until it is practised; missing is an old lesson, which keeps its own. */
    val own: Boolean? = null,
    val quiz: QaidaQuiz? = null,
    @Transient override val raw: JsonObject? = null,
    /** Kept in a row of its own, and never sent. */
    @Transient val started: QaidaUnfinished? = null,
    /** How many times a set of questions was shown on this device (agreed rule A7). Never sent. */
    @Transient val turns: Int = 0,
) : KeepsUnknown<QaidaLessonPlan>, LessonPlan<QaidaAttempt> {
    override fun withRaw(raw: JsonObject?) = copy(raw = raw)

    val isQuiz get() = quiz != null
    val setup get() = QaidaLessonSetup(repeats, tries, minimum, speed, camera)
    fun with(setup: QaidaLessonSetup) =
        copy(repeats = setup.repeats, tries = setup.tries, minimum = setup.minimum, speed = setup.speed, camera = setup.camera)

    val fullAttempts get() = attempts.filter { it.kind == PracticeKind.Full }
    /** The best result of the whole lesson, with the missed ones practised after it. */
    val best: QaidaAttempt? get() = attempts.map(::complete).maxByOrNull { it.score }
    val passed: Boolean get() = passes(best?.score ?: 0.0)
    fun passes(score: Double) = score >= minimum - SCORE_SLACK

    /** A turn is used when a new set of questions is shown, here or, as far as is known, on another device. */
    val quizLeft: Int get() = quiz?.let { if (passed) 0 else maxOf(0, 1 + it.retries - maxOf(turns, fullAttempts.size)) } ?: 0

    /**
     * The whole lesson as it stood after an attempt. Practising the missed ones completes the full attempt before it:
     * what was right stays, and each item keeps its better result, with the recording of it.
     */
    fun complete(attempt: QaidaAttempt): QaidaAttempt {
        if (attempt.kind != PracticeKind.Missed) return attempt
        val end = attempts.indexOfFirst { it.id == attempt.id }
        val start = if (end < 0) -1 else attempts.subList(0, end).indexOfLast { it.kind == PracticeKind.Full }
        if (start < 0) return attempt
        val items = attempts[start].items.map { it.copy(attempt = attempts[start].id) }.toMutableList()
        var seconds = attempts[start].seconds
        for (later in attempts.subList(start + 1, end + 1)) {
            seconds += later.seconds
            for (item in later.items) {
                val index = items.indexOfFirst { it.mark == item.mark }
                if (index < 0) continue
                val old = items[index]
                // As good as before: the later one, unless only the earlier has a recording.
                val better = item.result.rank > old.result.rank ||
                    item.result.rank == old.result.rank && (item.recording != null || old.recording == null)
                if (better) items[index] = item.copy(attempt = later.id)
            }
        }
        return attempt.copy(items = items, seconds = seconds)
    }

    /** The number of a full attempt, or of the one whose missed items were practised, counting from 1. */
    fun number(attempt: QaidaAttempt): Int =
        maxOf(1, attempts.take(attempts.indexOfFirst { it.id == attempt.id } + 1).count { it.kind == PracticeKind.Full })
    fun title(attempt: QaidaAttempt) =
        "${if (isQuiz) "Quiz" else "Attempt"} ${number(attempt)}${if (attempt.kind == PracticeKind.Missed) " + missed ones" else ""}"
}

/** What is kept for each child besides lessons. */
@Serializable
data class QaidaTrack(
    val page: Int? = null,
    /** The book lessons a parent marked complete. */
    val marked: Map<Int, Time> = emptyMap(),
    /** The first item not learnt yet, as the parent set it. */
    val start: String? = null,
    val startSet: Time? = null,
    val amount: Int? = null,
    /** 1 is Sunday. Kept sorted. */
    val daysOff: List<Int>? = null,
    @Transient override val raw: JsonObject? = null,
) : KeepsUnknown<QaidaTrack> {
    override fun withRaw(raw: JsonObject?) = copy(raw = raw)
}
