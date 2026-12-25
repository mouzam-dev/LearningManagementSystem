package com.mujassir.daura.feature.practice

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HearingDisabled
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.audio.ListenSettings
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.SectionTitle
import com.mujassir.daura.reciteengine.listen
import kotlin.coroutines.resume
import kotlin.math.max
import kotlinx.coroutines.flow.flow

// Ayah by Ayah, and Full Surah.

/** The page of Ayah by Ayah, in free practice, in a lesson ([lesson]) and in a quiz. Its buttons are in [AyahBar]. */
@Composable
internal fun AyahPage(practice: AyahPractice, desk: Desk, modifier: Modifier = Modifier, lesson: QuranLessonPlan? = null, isQuiz: Boolean = false, onSurah: (Int) -> Unit = {}) {
    val state by practice.state.collectAsStateWithLifecycle()
    val recited by practice.recited.collectAsStateWithLifecycle(null)
    val spell = rememberSpelling(desk.tools.quran, state.surah)
    val spelled = remember(state.words, state.ayah, spell) { spell(state.ayah, state.current) }
    var unfolded by rememberSaveable { mutableStateOf(false) }
    var surahs by rememberSaveable { mutableStateOf(false) }
    var ayat by rememberSaveable { mutableStateOf(false) }
    var reciters by rememberSaveable { mutableStateOf(false) }
    val active = state.phase != AyahPhase.Setup
    LaunchedEffect(active) { if (!active) unfolded = false }
    PracticeEffects(desk.tools, state.running, state.phase, practice::pause)

    fun open(one: Try, word: Int) {
        practice.pause()
        desk.show(OpenAyah(state.surah, one.ayah, state.words[one.ayah - 1], one.marks, state.speed) { at -> { practice.voice(one, at) } }, word)
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        item("place") {
            DauraCard(Modifier.widthIn(max = 640.dp), padding = 14.dp) {
                if (active && !unfolded) Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Show the lesson's settings") { unfolded = true }.heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Lesson", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                        Text("${state.name} · ${placeTitle(state)}", style = MaterialTheme.typography.titleSmall, color = Daura.colors.ink)
                    }
                    if (!isQuiz) Note("${state.speed.speedTitle} · ${times(state.times)}")
                    Icon(Icons.Rounded.ExpandMore, null, tint = Daura.colors.muted)
                } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (lesson == null) SurahButton(state.name, state.arabic) { practice.pause(); surahs = true }
                    else Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(state.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
                        ArabicLabel(state.arabic, size = 21.sp, color = Daura.colors.green)
                    }
                    if (state.count > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ArrowButton("Previous ayah", Icons.AutoMirrored.Rounded.KeyboardArrowLeft, state.previous) { practice.go(it) }
                            Text(placeTitle(state), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, color = Daura.colors.ink)
                            ArrowButton("Next ayah", Icons.AutoMirrored.Rounded.KeyboardArrowRight, state.next) { practice.go(it) }
                        }
                        if (lesson == null) Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { practice.pause(); ayat = true }.heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Checklist, null, tint = Daura.colors.green)
                            Column(Modifier.weight(1f)) {
                                Text("Selected ayat", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                                Text(if (state.ticked.isEmpty()) "All ${state.count}" else ranges(state.ticked), style = MaterialTheme.typography.titleSmall, color = Daura.colors.ink)
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)
                        }
                    }
                    if (active) TextButton({ unfolded = false }) { Text("Hide") }
                }
            }
        }
        if (state.phase == AyahPhase.Setup && state.tries.isNotEmpty() && !isQuiz) item("report") {
            val report = remember(state.tries, state.words, spell) { PracticeReport.of(state, spell) }
            val weak = state.weak
            ReportCard(
                report, Modifier.widthIn(max = 640.dp),
                if (weak.isEmpty()) null else (if (weak.size == 1) "Practise Ayah ${weak[0]} Again" else "Practise These ${weak.size} Ayat Again") to { practice.practiseAgain(weak) },
                { row, word -> state.tries.firstOrNull { it.id == row }?.let { open(it, word) } },
            ) { FreeShare(report, if (state.tries.any { it.take >= 0 }) ({ state.tries.filter { it.take >= 0 }.map { one -> { practice.sound(one) } } }) else null) }
        }
        item("ayah") {
            DauraCard(Modifier.widthIn(max = 640.dp)) {
                val error = state.loadError
                if (error != null) CouldNotLoad(error) { practice.open(state.surah) }
                else if (state.count == 0) Waiting()
                else Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val next = if (state.phase == AyahPhase.Reciting && state.heard.isNotEmpty()) (state.heard.keys.max() + 1).takeIf { it < spelled.size } else null
                    // Al-Fatihah has it as its first ayah.
                    if (state.surah != 1 || state.ayah != 1) BismillahLine(state.surah)
                    AyahWords(spelled, state.ayah, state.heard.mapValues { it.value.level }, current = recited ?: next, size = 32.sp, align = TextAlign.Center, follow = true, onWord = if (isQuiz) null else { word ->
                        practice.pause()
                        val last = state.tries.lastOrNull { it.ayah == state.ayah }
                        if (last != null) open(last, word) else desk.show(OpenAyah(state.surah, state.ayah, state.current, speed = state.speed), word)
                    })
                    if (!isQuiz) Text("Tap a word to hear it.", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                }
            }
        }
        if (!isQuiz && (!active || unfolded)) item("settings") {
            DauraCard(Modifier.widthIn(max = 640.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    val reciter = Reciter.find(state.reciter)
                    ReciterRow("Reciter · ${reciter.style}", reciter, desk.photos, { practice.pause(); reciters = true })
                    Option("Speed") { Segments(SPEEDS.map { it to it.speedTitle }, state.speed, onChoose = practice::setSpeed) }
                    if (lesson == null) {
                        Option("Repeat") {
                            Segments(REPEATS.map { it to times(it) }, state.times, onChoose = practice::setTimes)
                            Note(if (state.times == 1) "You recite each ayah once, then the next one begins." else "You recite each ayah ${state.times} times, then the next one begins.")
                        }
                        CheckModeRow(QuranPractice.Nazra, desk.tools.settings, practice::pause)
                    } else Note("${times(state.times)} each ayah · ${state.mode.title} · pass at ${percent(lesson.minimum)}")
                }
            }
        }
        if (state.tries.isNotEmpty() && !isQuiz) {
            item("tries") {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), Arrangement.spacedBy(6.dp)) { SectionTitle("Your Attempts"); MarkLegend(state.mode) }
            }
            items(state.tries.asReversed(), { "try${it.id}" }) { one ->
                DauraCard(Modifier.widthIn(max = 640.dp), padding = 14.dp) {
                    val words = remember(one.ayah, spell) { spell(one.ayah, state.words[one.ayah - 1]) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Ayah ${one.ayah} · Attempt ${one.number}", style = MaterialTheme.typography.labelLarge, color = Daura.colors.muted)
                            Text("${one.correct} of ${words.size} correct", style = MaterialTheme.typography.labelLarge, color = if (one.correct == words.size) Daura.colors.green else Daura.colors.goldDeep)
                        }
                        if (one.take >= 0) HearButton(desk.player, "try${one.id}", "Hear this attempt") { practice.pause(); practice.voice(one) }
                    }
                    AyahWords(words, one.ayah, one.marks.mapValues { it.value.level }, size = 23.sp) { open(one, it) }
                }
            }
            item("footer") { Note(if (lesson == null) "Tap a word to compare it with your own voice. Your recitations are not saved." else "Tap a word to compare it with your own voice.", Modifier.widthIn(max = 640.dp)) }
        }
    }
    if (surahs) SurahSheet(desk.tools.quran, state.surah, onSurah) { surahs = false }
    if (ayat && state.count > 0) {
        val all = remember(state.words, spell) { state.words.mapIndexed { index, words -> spell(index + 1, words).joinToString(" ") } }
        AyahSheet(all, state.ayah, state.ticked, practice::choose) { ayat = false }
    }
    if (reciters) ReciterSheet(state.reciter, desk.photos, practice::setReciter) { reciters = false }
    if (!isQuiz) desk.WordPanel()
}

private val SPEEDS = listOf(0.5, 0.75, 1.0)
private val REPEATS = listOf(1, 2, 3, 5)
internal val Double.speedTitle get() = "${if (this == toLong().toDouble()) "${toLong()}" else "$this"}×"

private fun placeTitle(state: AyahState) = if (state.ticked.isEmpty()) "Ayah ${state.ayah} of ${state.count}" else "Ayah ${state.ayah} · ${state.plan.indexOf(state.ayah) + 1} of ${state.plan.size} selected"

@Composable
private fun ArrowButton(title: String, icon: ImageVector, to: Int?, onGo: (Int) -> Unit) = FilledTonalIconButton({ to?.let(onGo) }, enabled = to != null) { Icon(icon, title) }

/** Plays a recording, or stops it. */
@Composable
internal fun HearButton(player: WordPlayer, id: String, title: String, voice: suspend () -> ByteArray?) {
    val state by player.state.collectAsStateWithLifecycle()
    var mine by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.playing) { if (state.playing == null) mine = null }
    val on = mine == id && state.playing != null
    IconButton({ if (on) player.stop() else { player.play(voice); mine = id } }) { Icon(if (on) Icons.Rounded.StopCircle else Icons.Rounded.PlayCircle, if (on) "Stop" else title, Modifier.size(32.dp), tint = Daura.colors.green) }
}

/** What is happening, and the buttons. [onNext]: in a quiz, after its answer is kept. */
@Composable
internal fun AyahBar(practice: AyahPractice, desk: Desk, isLesson: Boolean = false, quizNext: Pair<String, () -> Unit>? = null, onDone: (() -> Unit)? = null) = PracticeBar {
    val state by practice.state.collectAsStateWithLifecycle()
    val model by desk.tools.model.state.collectAsStateWithLifecycle()
    val loading by practice.loadingReciter.collectAsStateWithLifecycle(false)
    val colors = Daura.colors
    if (state.running) {
        when (state.phase) {
            AyahPhase.Reciting -> LiveMicrophone(desk.tools.session.levels, state.hearing)
            AyahPhase.Marked -> StageCircle(if (state.heard.isEmpty()) Icons.Rounded.HearingDisabled else if (state.allCorrect) Icons.Rounded.Check else Icons.Rounded.PriorityHigh, if (state.allCorrect) colors.green else colors.goldDeep)
            else -> StageCircle(Icons.AutoMirrored.Rounded.VolumeUp, colors.green)
        }
        StageText(
            when (state.phase) {
                AyahPhase.Listening -> if (loading) "Loading the reciter…" else "Listen to the reciter"
                AyahPhase.Reciting -> if (!state.hearing) "Get ready…" else if (state.heard.isEmpty()) "Your turn: recite now" else "Listening to you…"
                else -> state.message.orEmpty()
            },
            if (state.phase == AyahPhase.Marked && !state.allCorrect || state.phase == AyahPhase.Reciting) colors.goldDeep else colors.green,
        )
        if (state.times > 1 && quizNext == null) Note("Time ${minOf(state.round, state.times)} of ${state.times}")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (quizNext == null) LessonButton("Stop", Icons.Rounded.Stop, colors.red, Modifier.weight(1f)) { practice.stop() }
            LessonButton("Pause", Icons.Rounded.Pause, colors.green, Modifier.weight(1f)) { practice.pause() }
        }
        return@PracticeBar
    }
    if (state.phase == AyahPhase.Paused) {
        StageText("Paused", colors.muted)
        Problem(state.problem)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (quizNext == null) LessonButton("Stop", Icons.Rounded.Stop, colors.red, Modifier.weight(1f)) { practice.stop() }
            LessonButton("Continue", Icons.Rounded.PlayArrow, colors.green, Modifier.weight(1f)) { practice.resume() }
        }
        return@PracticeBar
    }
    if (!model.ready) return@PracticeBar SpeechDownload(desk.tools.model)
    Problem(state.problem)
    if (state.micOff) SettingsButton()
    state.message?.let { StageText(it, colors.green) }
    if (state.saved != null) {
        if (quizNext != null) LessonButton(quizNext.first, if (quizNext.first == NEXT) Icons.AutoMirrored.Rounded.ArrowForward else Icons.Rounded.Check, colors.green, Modifier.fillMaxWidth(), onClick = quizNext.second)
        else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LessonButton("Try Again", Icons.Rounded.Refresh, colors.quiet, Modifier.weight(1f)) { practice.startOver() }
            LessonButton("Done", Icons.Rounded.Check, colors.green, Modifier.weight(1f)) { onDone?.invoke() }
        }
        return@PracticeBar
    }
    if (isLesson) Note("The score is saved when every ayah is done.", align = TextAlign.Center)
    LessonButton("Start", Icons.Rounded.PlayArrow, colors.green, Modifier.fillMaxWidth(), enabled = state.count > 0) { practice.start() }
}
internal const val NEXT = "Next Question"

/** The reciter of the Qur'an itself, who reads what is listened to first. */
@Composable
internal fun chosenReciter(tools: PracticeTools): Reciter = Reciter.find(tools.settings.flow(ListenSettings.reciter).collectAsStateWithLifecycle(tools.settings[ListenSettings.reciter]).value)

/** Full Surah: the whole surah as running text. Its buttons are in [SurahBar]. */
@Composable
internal fun SurahPage(practice: SurahPractice, desk: Desk, modifier: Modifier = Modifier, onSurah: (Int) -> Unit) {
    val state by practice.state.collectAsStateWithLifecycle()
    val recited by practice.recited.collectAsStateWithLifecycle(null)
    val spell = rememberSpelling(desk.tools.quran, state.surah)
    val player = desk.tools.player
    var surahs by rememberSaveable { mutableStateOf(false) }
    var reciters by rememberSaveable { mutableStateOf(false) }
    val running = state.phase == SurahPhase.Opening || state.phase == SurahPhase.Reciting
    val list = rememberLazyListState()
    PracticeEffects(desk.tools, running, state.phase, practice::pause)
    LaunchedEffect(state.phase) { if (state.phase == SurahPhase.Ended && state.heard.isNotEmpty()) list.animateScrollToItem(1) }

    fun open(place: Int, word: Int) {
        val first = state.passage.starts[place]
        val marks = state.passage.range(place).mapNotNull { at -> state.heard[at]?.let { at - first to it } }.toMap()
        desk.show(OpenAyah(state.surah, state.passage.ayat[place], state.passage.words[place], marks) { at -> { practice.voice(first + at) } }, word)
    }

    LazyColumn(modifier.fillMaxSize(), list, PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        item("settings") {
            DauraCard(Modifier.widthIn(max = 640.dp), padding = 14.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SurahButton(if (state.name.isEmpty()) "Choose a surah" else "${state.surah}. ${state.name}", state.arabic) { practice.pause(); surahs = true }
                    val reciter = chosenReciter(desk.tools)
                    ReciterRow("Reciter", reciter, desk.photos, { practice.pause(); reciters = true }) {
                        FilledTonalButton({ if (state.listening) practice.stopListening() else practice.listen(1) }, enabled = state.total > 0) {
                            Icon(if (state.listening) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.listening) "Stop" else "Listen")
                        }
                    }
                    if (!running) CheckModeRow(QuranPractice.Nazra, desk.tools.settings, practice::pause)
                }
            }
        }
        if (state.phase == SurahPhase.Ended && state.heard.isNotEmpty()) item("report") {
            val report = remember(state.heard, state.passage, spell) { PracticeReport.of(state, spell) }
            ReportCard(report, Modifier.widthIn(max = 640.dp), onWord = ::open) { FreeShare(report, if (practice.hasSound) ({ practice.sound().map { { it } } }) else null) }
        }
        val error = state.loadError
        if (error != null) item("error") { CouldNotLoad(error) { practice.open(state.surah) } }
        else if (state.total == 0) item("loading") { Waiting() }
        else {
            item("count") {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                    Text("${state.heard.size} of ${state.total} words", style = MaterialTheme.typography.labelLarge, color = Daura.colors.muted)
                    if (state.heard.isNotEmpty()) MarkLegend(state.mode)
                    if (state.surah != 1) BismillahLine(state.surah)
                }
            }
            items(state.passage.ayat.size, { "ayah$it" }) { place ->
                val range = state.passage.range(place)
                val levels = remember(state.heard, place) { range.mapNotNull { at -> state.heard[at]?.let { at - range.first to it.level } }.toMap() }
                val words = remember(state.passage, place, spell) { spell(state.passage.ayat[place], state.passage.words[place]) }
                val current = (recited ?: state.place.takeIf { state.phase == SurahPhase.Reciting || state.phase == SurahPhase.Paused })?.takeIf { it in range }?.let { it - range.first }
                AyahWords(words, state.passage.ayat[place], levels, Modifier.widthIn(max = 640.dp), current, 27.sp) { word ->
                    // While it runs a tap would only disturb. After it, a word is compared; before, its ayah is heard.
                    if (state.phase == SurahPhase.Ended && word in levels || state.phase == SurahPhase.Paused && word in levels) open(place, word) else if (!running) practice.listen(state.passage.ayat[place], state.passage.ayat[place])
                }
            }
            if (!running) item("hint") { Note(if (state.phase == SurahPhase.Ended && state.heard.isNotEmpty()) "Tap a word to compare it with your own voice." else "Tap any word to hear its ayah recited.", Modifier.widthIn(max = 640.dp)) }
        }
    }
    // The place being recited stays in sight.
    LaunchedEffect(state.place, running) {
        if (!running || state.total == 0) return@LaunchedEffect
        val index = 2 + state.passage.place(state.place)
        if (list.layoutInfo.visibleItemsInfo.none { it.index == index }) list.animateScrollToItem(index)
    }
    if (surahs) SurahSheet(desk.tools.quran, state.surah, onSurah) { surahs = false }
    if (reciters) ReciterSheet(chosenReciter(desk.tools).id, desk.photos, { player.choose(Reciter.find(it)) }) { reciters = false }
    desk.WordPanel()
}

@Composable
internal fun SurahBar(practice: SurahPractice, desk: Desk) = PracticeBar {
    val state by practice.state.collectAsStateWithLifecycle()
    val model by desk.tools.model.state.collectAsStateWithLifecycle()
    val colors = Daura.colors
    val running = state.phase == SurahPhase.Opening || state.phase == SurahPhase.Reciting
    if (!model.ready) return@PracticeBar SpeechDownload(desk.tools.model)
    if (running) LiveMicrophone(desk.tools.session.levels, state.phase == SurahPhase.Reciting)
    StageText(if (state.phase == SurahPhase.Opening) "Getting ready…" else state.status, if (state.atMistake || state.micOff) colors.goldDeep else if (state.phase == SurahPhase.Paused) colors.muted else colors.green)
    if (state.micOff) SettingsButton()
    if (state.phase == SurahPhase.Paused && state.atMistake) TextButton(practice::itWasRight) { Icon(Icons.Rounded.Check, null); Spacer(Modifier.width(8.dp)); Text("It Was Right") }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (running) {
            LessonButton("Stop", Icons.Rounded.Stop, colors.red, Modifier.weight(1f), state.phase == SurahPhase.Reciting) { practice.stop() }
            LessonButton("Pause", Icons.Rounded.Pause, colors.green, Modifier.weight(1f), state.phase == SurahPhase.Reciting) { practice.pause() }
        } else if (state.phase == SurahPhase.Paused) {
            LessonButton("Stop", Icons.Rounded.Stop, colors.red, Modifier.weight(1f)) { practice.stop() }
            LessonButton("Continue", Icons.Rounded.PlayArrow, colors.green, Modifier.weight(1f)) { practice.resume() }
        } else {
            val ended = state.phase == SurahPhase.Ended
            LessonButton(if (ended) "Start Again" else "Start", if (ended) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow, colors.green, Modifier.weight(1f), state.total > 0) { practice.start() }
        }
    }
}
