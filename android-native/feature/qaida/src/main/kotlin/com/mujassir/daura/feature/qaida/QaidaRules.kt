package com.mujassir.daura.feature.qaida

import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaLesson
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.data.lessons.LessonPlanner
import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QaidaItemResult
import com.mujassir.daura.core.data.lessons.QaidaLessonPlan
import com.mujassir.daura.core.data.lessons.QaidaLessonSetup
import com.mujassir.daura.core.data.lessons.LessonSpeed
import com.mujassir.daura.core.data.lessons.QaidaQuiz
import com.mujassir.daura.core.data.lessons.QaidaTrack
import com.mujassir.daura.core.data.lessons.QaidaUnfinished
import com.mujassir.daura.core.data.lessons.day
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.design.EarlierContent
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

// The rules of the Qaida's lessons (document 03), without a screen, a store or a clock of their own.

// A lesson and the book

internal fun QaidaBook.items(lesson: QaidaLessonPlan): List<QaidaMark> = lesson.chosen?.mapNotNull(::mark) ?: range(lesson.from, lesson.to)

/** The attempt to go on with: closed before its end in the last week, and the book still has all of it. */
internal fun QaidaBook.unfinished(lesson: QaidaLessonPlan, now: Instant = Instant.now()): QaidaUnfinished? =
    lesson.started?.takeIf { it.isOpen(now) { id -> mark(id) != null } }

/** A lesson always, a quiz while it has a turn left or one to go on with. */
internal fun QaidaBook.canStart(lesson: QaidaLessonPlan) = !lesson.isQuiz || lesson.quizLeft > 0 || unfinished(lesson) != null

/** What was not right the last time, back to and with the last full attempt, in the order of the lesson. */
internal fun QaidaBook.missed(lesson: QaidaLessonPlan): List<QaidaMark> {
    val latest = HashMap<String, QaidaItemResult>()
    for (attempt in lesson.attempts.asReversed()) {
        for (item in attempt.items) latest.putIfAbsent(item.mark, item.result)
        if (attempt.kind == PracticeKind.Full) break
    }
    return items(lesson).filter { latest[it.id].let { result -> result != null && result != QaidaItemResult.Right } }
}

/** The lowest average over every attempt, weakest first. */
internal fun QaidaBook.weakest(lesson: QaidaLessonPlan): List<QaidaMark> {
    val points = lesson.attempts.flatMap { it.items }.groupBy({ it.mark }, { it.result.points }).mapValues { it.value.average() }
    return items(lesson).filter { (points[it.id] ?: 1.0) < 0.999 }.sortedBy { points[it.id] }.take(8)
}

private fun QaidaBook.bookLesson(lesson: QaidaLessonPlan): QaidaLesson? = lessonOf(mark(lesson.from))

/** What it is about, such as "Joined letters". */
internal fun QaidaBook.topic(lesson: QaidaLessonPlan): String =
    lesson.quick ?: ((if (lesson.isQuiz) "Quiz · " else "") + (bookLesson(lesson)?.english ?: "Lesson"))
internal fun QaidaBook.arabic(lesson: QaidaLessonPlan): String? = bookLesson(lesson)?.arabic
/** The child's name, or else what it is about. */
internal fun QaidaBook.name(lesson: QaidaLessonPlan): String = lesson.quick ?: lesson.child.trim().ifEmpty { topic(lesson) }

/** Such as "Pages 5–6 · 10 words". */
internal fun QaidaBook.rangeText(lesson: QaidaLessonPlan): String {
    val items = items(lesson)
    if (items.isEmpty()) return ""
    return "${pagesText(items.minOf { it.page }, items.maxOf { it.page })} · ${QaidaBook.describe(items)}"
}

internal fun pagesText(first: Int, last: Int) = if (first == last) "Page $first" else "Pages $first–$last"

internal val QaidaLessonSetup.summary: String
    get() = "Plays $repeats× · $tries ${if (tries == 1) "try" else "tries"} · pass at ${percent(minimum)}" +
        (if (speed == LessonSpeed.Slower) " · slower" else "") + (if (camera == true) " · camera" else "")

/** How it is practised, or what a quiz asks. */
internal fun QaidaBook.setupText(lesson: QaidaLessonPlan): String {
    val quiz = lesson.quiz ?: return lesson.setup.summary
    return "Asks ${min(quiz.ask, items(lesson).size)} at random · pass at ${percent(lesson.minimum)} · ${retries(quiz.retries)}" + if (quiz.camera) " · camera" else ""
}

internal fun retries(count: Int) = "$count ${if (count == 1) "retry" else "retries"}"

/** What a quiz says about its turns. */
internal fun quizTurns(lesson: QaidaLessonPlan): String {
    val quiz = lesson.quiz ?: return ""
    return when {
        lesson.passed -> "Passed. The quiz is over."
        lesson.quizLeft == 0 -> "Not passed, and no retries are left."
        lesson.attempts.isEmpty() && lesson.turns == 0 -> "It can be taken ${1 + quiz.retries} times in all."
        else -> "${retries(lesson.quizLeft)} left."
    }
}

/** Picked at random from the range, each once. */
internal fun quizItems(items: List<QaidaMark>, ask: Int, random: Random = Random.Default): List<QaidaMark> =
    items.shuffled(random).take(ask.coerceIn(1, maxOf(1, items.size)))

// Progress

/** How far somebody is in the book, worked out from everything they practised. */
internal class QaidaProgress(
    private val book: QaidaBook, lessons: List<QaidaLessonPlan>, private val track: QaidaTrack, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault(),
) {
    /** The place in the book where they began. All before it counts as known. */
    private val startsAt = track.start?.let(book::order) ?: 0
    /** Recited right at least once. */
    private val right = HashSet<String>()
    /** Red or brown the last time, latest first. */
    val weak: List<QaidaMark>
    /** The last seven days, today last, with the seconds practised. */
    val week: List<Pair<LocalDate, Double>>
    val streak: Int
    /** Book lessons with enough recited right, or marked by a parent, and since when. */
    val completed: Map<Int, Instant>
    val known: Set<Int>
    val started: Instant?
    val days: Int
    val seconds: Double

    init {
        // A practice in which nothing was recited does not count.
        val attempts = lessons.flatMap { it.attempts }.filter { one -> one.items.any { it.result != QaidaItemResult.Skipped } }.sortedBy { it.date }
        val counts = HashMap<Int, Int>()
        known = if (startsAt == 0) emptySet() else QaidaBook.lessons.map { it.number }.filter { number ->
            val items = book.items[number].orEmpty()
            counts[number] = items.count { before(it.id) }
            val all = items.ifEmpty { book.inLesson(number) }
            all.isNotEmpty() && all.all { before(it.id) }
        }.toSet()
        val completed = HashMap<Int, Instant>()
        for (attempt in attempts) for (item in attempt.items) {
            if (item.result != QaidaItemResult.Right || !right.add(item.mark) || before(item.mark)) continue
            val number = book.mark(item.mark)?.lesson ?: continue
            val count = (counts[number] ?: 0) + 1
            counts[number] = count
            // Less a hair, since 0.8 is a little more than eight tenths in a computer.
            if (number !in completed && number !in known && book.checkable(number) && count >= book.items[number].orEmpty().size * ENOUGH - 1e-9) completed[number] = attempt.date
        }
        for ((number, date) in track.marked) if (number !in known) completed[number] = minOf(date, completed[number] ?: date)
        this.completed = completed

        val seen = HashSet<String>()
        weak = attempts.asReversed().flatMap { it.items }
            .filter { it.result != QaidaItemResult.Skipped && seen.add(it.mark) && it.result != QaidaItemResult.Right }.mapNotNull { book.mark(it.mark) }

        val practised = attempts.groupBy { it.date.day(zone) }.mapValues { day -> day.value.sumOf { it.seconds } }
        started = attempts.firstOrNull()?.date
        days = practised.size
        seconds = attempts.sumOf { it.seconds }
        week = (6L downTo 0L).map { today.minusDays(it) }.map { it to (practised[it] ?: 0.0) }
        var day = if (today in practised) today else today.minusDays(1)
        var row = 0
        while (day in practised) { row++; day = day.minusDays(1) }
        streak = row
    }

    private fun before(id: String) = (book.order(id) ?: 0) < startsAt
    fun isLearnt(id: String) = id in right || before(id)
    fun learnt(marks: List<QaidaMark>) = marks.count { isLearnt(it.id) }
    val learnt: Int by lazy { learnt(book.all) }
    fun isDone(number: Int) = number in completed || number in known
    fun isMarked(number: Int) = number in track.marked
    val doneCount get() = completed.size + known.size
    /** The first book lesson not completed; null once all are. */
    val current: QaidaLesson? = QaidaBook.lessons.firstOrNull { !isDone(it.number) }
    /** Rounded up. */
    val minutesThisWeek: Int get() = kotlin.math.ceil(week.sumOf { it.second } / 60).toInt()

    /** The next items not learnt from this page on, or the page itself once all are. */
    fun next(page: Int, count: Int = 10): List<QaidaMark> =
        book.all.filter { it.page >= page && !isLearnt(it.id) }.take(count).ifEmpty { book.onPage(page).filter { it.practisable }.take(count) }
    fun next(lesson: QaidaLesson, count: Int = 10): List<QaidaMark> {
        val items = book.items[lesson.number].orEmpty()
        return items.filter { !isLearnt(it.id) }.ifEmpty { items }.take(count)
    }

    companion object { const val ENOUGH = 0.8 }
}

// The plan

/** What to do today. */
internal sealed interface QaidaToday {
    /** [late]: how many open lessons are of an earlier day. */
    data class Lesson(val lesson: QaidaLessonPlan, val late: Int) : QaidaToday
    data class Done(val lesson: QaidaLessonPlan) : QaidaToday
    data class Free(val next: QaidaLessonPlan) : QaidaToday
    data object Nothing : QaidaToday
}

/** Neither a quick practice nor a quiz: those have no place in the plan. */
private val QaidaLessonPlan.isPlanned get() = quick == null && !isQuiz

internal fun planned(lessons: List<QaidaLessonPlan>, child: UUID?) =
    lessons.filter { it.isPlanned && it.childID == child && it.due != null && !it.passed }.sortedBy { it.due }

internal fun todayOf(lessons: List<QaidaLessonPlan>, child: UUID?, today: LocalDate = LocalDate.now()): QaidaToday {
    val planned = planned(lessons, child)
    val open = planned.filter { it.due!!.day() <= today }
    if (open.isNotEmpty()) return QaidaToday.Lesson(open.first(), open.count { it.due!!.day() != today })
    lessons.lastOrNull { it.isPlanned && it.childID == child && it.due != null && it.attempts.lastOrNull()?.date?.day() == today && it.passed }?.let { return QaidaToday.Done(it) }
    return planned.firstOrNull()?.let { QaidaToday.Free(it) } ?: QaidaToday.Nothing
}

/** Where new lessons go on from: after the furthest one made since the start was set, or the first item not learnt. */
internal fun QaidaBook.position(lessons: List<QaidaLessonPlan>, track: QaidaTrack, child: UUID?): Int {
    val start = track.start?.let(::place) ?: 0
    val last = lessons.filter { it.isPlanned && it.childID == child && it.created >= (track.startSet ?: Instant.MIN) }
        .maxOfOrNull { maxOf(place(it.to) ?: -1, place(it.from) ?: -1) } ?: -1
    return min(maxOf(start, last + 1), all.size - 1)
}

/** How much to do each day. */
internal enum class Pace(val title: String, val amount: Int) { Easy("Easy", 5), Steady("Steady", 10), More("More", 15) }

/** The pace to suggest, and why: how the last lessons went, or else the child's age. */
internal fun suggestedPace(lessons: List<QaidaLessonPlan>, child: UUID?, age: Int?): Pair<Pace, String> {
    val last = lessons.filter { it.quick == null && it.childID == child }.flatMap { it.fullAttempts }.sortedBy { it.date }.takeLast(3)
    if (last.size == 3) {
        val average = last.map { it.score }.average()
        return when {
            average < 0.65 -> Pace.Easy to "the last lessons were hard"
            average >= 0.9 -> Pace.More to "the last lessons went very well"
            else -> Pace.Steady to "the last lessons went well"
        }
    }
    if (age == null) return Pace.Steady to "a good start for most"
    return (if (age <= 5) Pace.Easy else if (age <= 9) Pace.Steady else Pace.More) to "age $age"
}

/** The first day a new plan can have: today, unless its lesson is done, or after what is planned. */
internal fun firstFreeDay(lessons: List<QaidaLessonPlan>, child: UUID?, today: LocalDate = LocalDate.now()): LocalDate {
    val first = if (todayOf(lessons, child, today) is QaidaToday.Done) today.plusDays(1) else today
    val last = planned(lessons, child).maxOfOrNull { it.due!!.day() }
    return if (last != null && last >= first) last.plusDays(1) else first
}

/** The next lesson for somebody, from where they are. */
internal fun QaidaBook.nextLesson(lessons: List<QaidaLessonPlan>, track: QaidaTrack, child: Child?, defaults: QaidaLessonSetup): QaidaLessonPlan {
    val start = position(lessons, track, child?.id)
    val end = LessonPlanner.end(start, track.amount ?: suggestedPace(lessons, child?.id, child?.age).first.amount, weights, numbers)
    return QaidaLessonPlan(child = child?.name.orEmpty(), childID = child?.id, from = all[start].id, to = all[end - 1].id, own = false).with(defaults)
}

/** A quiz on everything they had lessons on, or else on the book lesson they are in. */
internal fun QaidaBook.newQuiz(lessons: List<QaidaLessonPlan>, track: QaidaTrack, child: Child?): QaidaLessonPlan {
    val place = position(lessons, track, child?.id)
    var from = min(track.start?.let(::place) ?: 0, place)
    var to = place - 1
    if (to < from) {
        from = numbers.indexOf(numbers[place])
        to = numbers.lastIndexOf(numbers[place])
    }
    return QaidaLessonPlan(child = child?.name.orEmpty(), childID = child?.id, from = all[from].id, to = all[to].id, own = true, tries = 1, repeats = 1, quiz = QaidaQuiz(ask = min(10, to - from + 1)))
}

/** What comes before a child's place, for a quiz on what they are taken to know. null at the beginning, or when that quiz was made. */
internal fun QaidaBook.earlier(lessons: List<QaidaLessonPlan>, start: String?, child: UUID): EarlierContent? {
    val place = start?.let(::place) ?: return null
    if (place == 0) return null
    val items = all.subList(0, place)
    if (lessons.any { it.isQuiz && it.childID == child && it.from == items.first().id && it.to == items.last().id }) return null
    return EarlierContent(pagesText(items.first().page, items.last().page), QaidaBook.describe(items), items.size, min(10, items.size))
}

// Words

/** "today", "tomorrow", "yesterday" or "Tue 22 Dec". */
internal fun dayName(day: LocalDate?, today: LocalDate = LocalDate.now()): String = when (day) {
    null -> ""
    today -> "today"
    today.plusDays(1) -> "tomorrow"
    today.minusDays(1) -> "yesterday"
    else -> day.format(WEEKDAY)
}

private val WEEKDAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM")
internal val SHORT_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM")
internal val LONG_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")
internal val LAST_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMM")

/** "45 s", "3 min" or "3 min 20 s". */
internal fun duration(seconds: Double): String {
    val total = seconds.roundToInt()
    if (total < 60) return "$total s"
    return "${total / 60} min" + if (total % 60 == 0) "" else " ${total % 60} s"
}
