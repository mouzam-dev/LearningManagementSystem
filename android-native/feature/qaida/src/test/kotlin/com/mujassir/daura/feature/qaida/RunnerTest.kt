package com.mujassir.daura.feature.qaida

import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.data.lessons.*
import com.mujassir.daura.core.media.LessonCamera
import com.mujassir.daura.feature.qaida.QaidaRunner.Phase
import com.mujassir.daura.reciteengine.Likeness
import com.mujassir.daura.recitemodel.ModelMissing
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A lesson from start to end without a phone. */
@OptIn(ExperimentalCoroutinesApi::class)
class RunnerTest {
    /** Plays and listens for a second each. */
    private inner class Stage(private val test: TestScope) : LessonStage {
        val answers = ArrayDeque<Likeness?>()
        val played = mutableListOf<String>()
        val judged = mutableListOf<String>()
        val unreadable = mutableSetOf<String>()
        val saved = mutableListOf<QaidaUnfinished>()
        val kept = mutableListOf<Pair<Int, Best>>()
        val dropped = mutableListOf<LessonCamera.Clip>()
        var turns = 0
        var done: QaidaAttempt? = null
        var trouble: CameraTrouble? = null
        var offline = false
        var judgeFails: Exception? = null
        var rests = 0
        private var clips = 0

        override suspend fun play(mark: QaidaMark, speed: Double): Long { delay(1000); played += mark.id; return nanos() }
        override suspend fun open() {}
        override suspend fun listen(length: Double, from: Long): Heard? {
            delay(1000)
            return if (answers.isNotEmpty() && answers.first() == null) { answers.removeFirst(); null } else Heard(FloatArray(2000) { 0.1f }, nanos())
        }
        override fun rest() { rests++ }
        override suspend fun canCheck(mark: QaidaMark): Boolean { if (offline) throw IOException(); return mark.id !in unreadable }
        override suspend fun prepare(mark: QaidaMark) {}
        override suspend fun judge(sound: FloatArray, mark: QaidaMark): Likeness { judgeFails?.let { throw it }; judged += mark.id; return answers.removeFirstOrNull() ?: Likeness.Same }
        override suspend fun openCamera() = trouble
        override fun closeCamera() {}
        override fun film() {}
        override suspend fun filmed() = LessonCamera.Clip(File("clip${clips++}"), 0)
        override suspend fun keep(attempt: UUID, index: Int, best: Best): Kept { kept += index to best; return Kept("$index.wav", best.clip?.let { "$index.mp4" }, best.clip?.let { 0.5 }) }
        override fun drop(clip: LessonCamera.Clip) { dropped += clip }
        override fun quizBegun(lesson: UUID) { turns++ }
        override fun save(unfinished: QaidaUnfinished, lesson: UUID) { saved += unfinished }
        override fun finish(attempt: QaidaAttempt, lesson: UUID) { done = attempt }
        override fun nanos() = test.testScheduler.currentTime * 1_000_000
    }

    private val items = book.all.take(3)
    private val plan = QaidaLessonPlan(from = items.first().id, to = items.last().id)
    private fun TestScope.runner(stage: Stage, plan: QaidaLessonPlan = this@RunnerTest.plan, kind: PracticeKind = PracticeKind.Full, fresh: Boolean = false) = QaidaRunner(book, plan, kind, fresh, stage, backgroundScope, Random(1))

    @Test fun allRight() = runTest {
        val stage = Stage(this)
        val runner = runner(stage)
        assertEquals("Press Start. Listen, then recite.", prompt(runner, runner.state.value))
        runner.start()
        advanceUntilIdle(); advanceTimeBy(60_000)
        assertEquals(Phase.Finished, runner.state.value.phase)
        val done = stage.done!!
        assertEquals(items.map { it.id }, done.items.map { it.mark })
        assertEquals(1.0, done.score, 0.0)
        assertEquals(listOf("0.wav", "1.wav", "2.wav"), done.items.map { it.recording })
        // Each item: a second to play, a second to listen, 0.9 to see the answer.
        assertEquals(3 * 2.9, done.seconds, 0.01)
        // The last item makes it an attempt and is not saved as unfinished.
        assertEquals(listOf(1, 2), stage.saved.map { it.items.size })
        assertTrue(stage.saved.all { it.id == done.id })
    }

    @Test fun theBestTryCounts() = runTest {
        val stage = Stage(this).apply { answers.addAll(listOf(Likeness.Close, Likeness.Different)) }
        val runner = runner(stage, plan.copy(repeats = 3))
        runner.start()
        advanceTimeBy(60_000)
        val first = stage.done!!.items[0]
        assertEquals(QaidaItemResult.Close, first.result)
        assertEquals(2, first.tries)
        // Three plays, then one after the try that was not right.
        assertEquals(4, stage.played.count { it == items[0].id })
    }

    @Test fun silenceUsesATryButIsNotCounted() = runTest {
        val stage = Stage(this).apply { answers.addAll(listOf(null, null)) }
        runner(stage).start()
        advanceTimeBy(60_000)
        val first = stage.done!!.items[0]
        assertEquals(QaidaItemResult.Skipped, first.result)
        assertEquals(0, first.tries)
        assertNull(first.recording)
        assertEquals(QaidaItemResult.Right, stage.done!!.items[1].result)
    }

    @Test fun pausingKeepsTheTriesAtTheItem() = runTest {
        val stage = Stage(this).apply { answers.add(Likeness.Close) }
        val runner = runner(stage)
        runner.start()
        advanceTimeBy(2_500) // the first answer is on the screen
        assertEquals(Phase.Verdict(QaidaItemResult.Close), runner.state.value.phase)
        runner.pause()
        advanceTimeBy(60_000)
        assertEquals(Phase.Paused, runner.state.value.phase)
        assertEquals(1, runner.state.value.tryNumber)
        stage.answers.add(Likeness.Different)
        runner.start()
        advanceTimeBy(60_000)
        assertEquals(QaidaItemResult.Close, stage.done!!.items[0].result)
        assertEquals(2, stage.done!!.items[0].tries)
        assertTrue(stage.done!!.seconds < 20) // the pause is not practice
    }

    @Test fun skipping() = runTest {
        val stage = Stage(this)
        val runner = runner(stage)
        runner.start()
        advanceTimeBy(500)
        runner.skip()
        runCurrent()
        assertEquals(1, runner.state.value.index)
        advanceTimeBy(60_000)
        assertEquals(listOf(QaidaItemResult.Skipped, QaidaItemResult.Right, QaidaItemResult.Right), stage.done!!.items.map { it.result })
    }

    @Test fun goingOnLater() = runTest {
        val before = QaidaUnfinished(UUID.randomUUID(), PracticeKind.Full, seconds = 30.0, marks = items.map { it.id }, items = listOf(QaidaItemOutcome(items[0].id, QaidaItemResult.Close, 1)), setup = QaidaLessonSetup(tries = 1))
        val stage = Stage(this)
        val runner = runner(stage, plan.copy(started = before))
        assertTrue(runner.isContinued)
        assertEquals("Press Start to go on.", prompt(runner, runner.state.value))
        assertEquals(1, runner.lesson.tries)
        runner.start()
        advanceTimeBy(60_000)
        val done = stage.done!!
        assertEquals(before.id, done.id)
        assertEquals(listOf(QaidaItemResult.Close, QaidaItemResult.Right, QaidaItemResult.Right), done.items.map { it.result })
        assertEquals(30 + 2 * 2.9, done.seconds, 0.01)
        assertFalse(items[0].id in stage.played)
    }

    @Test fun whatCannotBeCheckedIsNeverScored() = runTest {
        val stage = Stage(this).apply { unreadable += items[1].id; judgeFails = IllegalStateException() }
        val runner = runner(stage)
        runner.start()
        advanceTimeBy(60_000)
        assertEquals(Phase.Paused, runner.state.value.phase)
        assertNotNull(runner.state.value.problem)
        assertEquals(0, runner.state.value.tryNumber)
        stage.judgeFails = null
        runner.start()
        advanceTimeBy(60_000)
        assertEquals(listOf(items[0].id, items[2].id), stage.done!!.items.map { it.mark })
    }

    @Test fun withoutTheCheckerItAsksForIt() = runTest {
        val stage = Stage(this).apply { judgeFails = ModelMissing() }
        val runner = runner(stage)
        runner.start()
        advanceTimeBy(60_000)
        assertTrue(runner.state.value.needsChecker)
        assertNull(runner.state.value.problem)
    }

    @Test fun withoutTheMicrophoneItDoesNotStart() = runTest {
        val stage = Stage(this)
        val runner = runner(stage)
        runner.start(microphone = false)
        assertEquals("Allow the microphone in Settings to practise a lesson.", runner.state.value.problem)
        assertTrue(stage.played.isEmpty())
    }

    private val quiz = QaidaLessonPlan(from = book.all[0].id, to = book.all[39].id, tries = 1, quiz = QaidaQuiz(ask = 5, camera = true))

    @Test fun aQuiz() = runTest {
        val stage = Stage(this).apply { answers.addAll(listOf(Likeness.Different, null)); unreadable += book.all.take(20).map { it.id } }
        val runner = runner(stage, quiz)
        assertTrue(runner.state.value.items.isEmpty()) // not shown before Start
        runner.start()
        runCurrent()
        assertEquals(1, stage.turns)
        assertEquals(5, runner.state.value.items.distinct().size)
        advanceTimeBy(60_000)
        val done = stage.done!!
        assertTrue(stage.played.isEmpty())
        assertEquals(listOf(QaidaItemResult.Missed, QaidaItemResult.Skipped, QaidaItemResult.Right, QaidaItemResult.Right, QaidaItemResult.Right), done.items.map { it.result })
        // Only items the phone can check are asked.
        assertTrue(done.items.none { it.mark in stage.unreadable })
        assertNotNull(done.items[0].clip)
        assertEquals(1, stage.turns)
    }

    @Test fun aQuizThatCannotStartUsesNoTurn() = runTest {
        val stage = Stage(this).apply { trouble = CameraTrouble.Refused }
        val runner = runner(stage, quiz)
        runner.start()
        advanceTimeBy(10_000)
        assertEquals("This quiz has to be filmed. Allow the camera for Daura in Settings, then start again.", runner.state.value.problem)
        stage.trouble = null
        stage.offline = true
        runner.start()
        advanceTimeBy(10_000)
        assertEquals("This lesson needs internet the first time it is played. Check your connection and try again.", runner.state.value.problem)
        assertTrue(runner.state.value.items.isEmpty())
        assertEquals(0, stage.turns)
    }

    @Test fun aLessonGoesOnWithoutItsCamera() = runTest {
        val stage = Stage(this).apply { trouble = CameraTrouble.Refused }
        runner(stage, plan.copy(camera = true)).start()
        advanceTimeBy(60_000)
        assertEquals(3, stage.done!!.items.size)
        assertTrue(stage.done!!.items.all { it.clip == null })
    }

    @Test fun onlyTheMissedOnes() = runTest {
        val full = QaidaAttempt(seconds = 9.0, items = items.mapIndexed { index, mark -> QaidaItemOutcome(mark.id, if (index == 1) QaidaItemResult.Missed else QaidaItemResult.Right, 1) })
        val stage = Stage(this)
        runner(stage, plan.copy(attempts = listOf(full)), PracticeKind.Missed, fresh = true).start()
        advanceTimeBy(60_000)
        assertEquals(PracticeKind.Missed, stage.done!!.kind)
        assertEquals(listOf(items[1].id), stage.done!!.items.map { it.mark })
    }

    @Test fun aQuickPracticeIsNotKept() = runTest {
        val stage = Stage(this)
        val runner = runner(stage, plan.copy(quick = "Quick practice", chosen = items.map { it.id }))
        assertFalse(runner.canContinueLater)
        runner.start()
        advanceTimeBy(60_000)
        assertTrue(stage.saved.isEmpty() && stage.kept.isEmpty())
        assertEquals(3, stage.done!!.items.size)
    }
}
