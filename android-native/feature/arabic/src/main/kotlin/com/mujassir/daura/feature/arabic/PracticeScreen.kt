package com.mujassir.daura.feature.arabic

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.content.arabic.ArabicLine
import com.mujassir.daura.core.content.arabic.ArabicPart
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraColors
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.rememberHaptics
import com.mujassir.daura.feature.arabic.Practice.Phase
import com.mujassir.daura.reciteengine.SaidWord

internal fun DauraColors.of(word: SaidWord) = when (word) { SaidWord.Right -> green; SaidWord.Doubtful -> goldDeep; SaidWord.Wrong -> red }
/** Text and signs on one of the colours. */
internal val DauraColors.onTint get() = if (isDark) Color.Black else Color.White

/** Practising a dialogue, over the whole screen. */
@Composable
internal fun PracticeScreen(onClose: () -> Unit, model: PracticeModel = hiltViewModel(), course: ArabicModel = hiltViewModel()) {
    val practice = model.practice.collectAsStateWithLifecycle().value
    val options by course.options.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(Daura.colors.canvas)) {
        if (practice == null) return@Box LoadingState("Opening the dialogue…")
        val context = LocalContext.current
        // Practice also works when the answer is no.
        val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { practice.begin() }
        LaunchedEffect(practice) {
            if (model.mayListen) practice.begin() else if (!model.asked) { model.asked = true; microphone.launch(Manifest.permission.RECORD_AUDIO) }
        }
        val activity = LocalActivity.current
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (activity?.isChangingConfigurations != true) practice.pause() }
        // Nobody touches the screen while speaking.
        val view = LocalView.current
        DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
        PracticePage(practice, model.title, options, onClose) {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        CannotPlay(course.player)
    }
}

@Composable
internal fun PracticePage(practice: Practice, title: String, options: ArabicOptions, onClose: () -> Unit, onSettings: () -> Unit) {
    val state by practice.state.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    LaunchedEffect(state.phase) { if (state.phase == Phase.Heard) haptics.success() }
    when {
        state.phase == Phase.Finished -> Finished(practice, state, onClose)
        practice.way == PracticeWay.FaceToFace -> FaceToFace(practice, state, options, onClose, onSettings)
        else -> Together(practice, state, title, options, onClose, onSettings)
    }
}

// On one's own, and Side by Side

@Composable
private fun Together(practice: Practice, state: Practice.State, title: String, options: ArabicOptions, onClose: () -> Unit, onSettings: () -> Unit) = Column(Modifier.fillMaxSize().safeDrawingPadding()) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Control("Close", Icons.Rounded.Close, onClick = onClose)
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(6.dp)) {
            Text("$title · Line ${state.index + 1} of ${practice.items.size}", style = MaterialTheme.typography.labelLarge, color = Daura.colors.muted)
            LinearProgressIndicator({ state.index.toFloat() / practice.items.size }, Modifier.fillMaxWidth(), color = Daura.colors.gold, trackColor = Daura.colors.gold.copy(alpha = 0.16f), drawStopIndicator = {})
        }
        if (practice.way == PracticeWay.SideBySide) Control("Swap places", Icons.Rounded.SwapHoriz, onClick = practice::swap)
    }
    val seats: List<ArabicPart?> = when (practice.way) {
        PracticeWay.Myself -> listOf(ArabicPart.Everyone)
        PracticeWay.Male -> listOf(ArabicPart.Male, null)
        PracticeWay.Female -> listOf(ArabicPart.Female, null)
        else -> listOf(state.far.other, state.far)
    }
    val lines: @Composable (Modifier) -> Unit = { Centered(it) { Lines(practice, state, options) } }
    val controls: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.padding(16.dp).widthIn(max = 620.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth()) { for (part in seats) Box(Modifier.weight(1f), Alignment.TopCenter) { Seat(practice, state, part, seats.size == 1) } }
            TurnLabel(practice, state, speaks = true)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Control("Back", Icons.Rounded.SkipPrevious, state.index > 0, practice::back)
                PlayLine(practice, state)
                PauseControl(practice, state)
                Control("Next Line", Icons.Rounded.SkipNext, onClick = practice::skip)
            }
            if (!state.hasMicrophone) WithoutMicrophone(onSettings)
        }
    }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        // On its side a phone has no room for both, one above the other.
        if (maxHeight < 440.dp && maxWidth > maxHeight) Row(verticalAlignment = Alignment.CenterVertically) {
            lines(Modifier.weight(1f))
            controls(Modifier.weight(1f).verticalScroll(rememberScrollState()))
        } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            lines(Modifier.weight(1f))
            controls(Modifier)
        }
    }
}

/** In the middle where there is room, and otherwise to scroll. */
@Composable
private fun Centered(modifier: Modifier, content: @Composable () -> Unit) = BoxWithConstraints(modifier) {
    val least = maxHeight
    Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = least), Alignment.Center) { content() }
}

/** The line now, between the last one that was checked and the next. */
@Composable
private fun Lines(practice: Practice, state: Practice.State, options: ArabicOptions) = Column(Modifier.widthIn(max = 620.dp).padding(16.dp), Arrangement.spacedBy(14.dp)) {
    state.said.keys.filter { it < state.index }.maxOrNull()?.let { last -> SaidText(practice.items[last].line, state.said[last], 20.sp, Modifier.padding(horizontal = 16.dp)) }
    AnimatedContent(state.index, transitionSpec = { slideInVertically { it / 2 } + fadeIn() togetherWith fadeOut() }, label = "line") { index ->
        val line = practice.items[index].line
        LineCard(line, Daura.colors.of(practice.way.roles.speaker(line)), state.said[index], options)
    }
    practice.items.getOrNull(state.index + 1)?.let { next ->
        Column(Modifier.padding(horizontal = 16.dp).clearAndSetSemantics {}) {
            Text("Next", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.muted)
            ArabicText(next.line.ar, size = 18.sp, color = Daura.colors.muted)
        }
    }
}

/** The line to say or to hear. [compact]: without the speaker's name, for half of the screen. */
@Composable
private fun LineCard(line: ArabicLine, tint: Color, marks: List<SaidWord?>?, options: ArabicOptions, compact: Boolean = false) =
    DauraCard(Modifier.border(2.dp, tint.copy(alpha = 0.6f), MaterialTheme.shapes.large).semantics(mergeDescendants = true) {}, padding = if (compact) 12.dp else 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
            if (!compact) line.who?.let { ArabicLabel(it, Modifier.align(Alignment.End), size = 18.sp, color = tint) }
            SaidText(line, marks, if (compact) 25.sp else 30.sp)
            val style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge
            line.tr?.takeIf { options.pronunciation }?.let { Text(it, style = style, fontStyle = FontStyle.Italic, color = Daura.colors.goldDeep) }
            MeaningText(line.meaning, options.meaning, style = style)
        }
    }

/** A line with its words in the colour of how they were said. */
@Composable
private fun SaidText(line: ArabicLine, marks: List<SaidWord?>?, size: TextUnit, modifier: Modifier = Modifier) {
    val colors = Daura.colors
    val words = line.spokenWords.mapIndexed { index, word -> word to marks?.getOrNull(index)?.let(colors::of) }
    val missed = line.spokenWords.filterIndexed { index, _ -> marks?.getOrNull(index).let { it != null && it != SaidWord.Right } }
    ArabicText(words, if (marks == null) modifier else modifier.semantics { stateDescription = if (missed.isEmpty()) "All words right" else "Try again: ${missed.joinToString()}" }, size)
}

@Composable
private fun Control(title: String, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) = FilledTonalIconButton(onClick, Modifier.size(48.dp), enabled) { Icon(icon, title) }

@Composable
private fun PauseControl(practice: Practice, state: Practice.State) =
    if (state.phase == Phase.Paused) Control("Continue", Icons.Rounded.PlayArrow, onClick = practice::resume) else Control("Pause", Icons.Rounded.Pause, onClick = practice::pause)

/** For someone who cannot read their line: the app says it, and then the microphone is theirs again. */
@Composable
private fun PlayLine(practice: Practice, state: Practice.State) {
    val speaker = practice.speaker(state)
    Button(
        practice::hearLine, Modifier.heightIn(min = 48.dp), speaker != null && state.phase in setOf(Phase.Listening, Phase.Paused),
        colors = ButtonDefaults.buttonColors(containerColor = Daura.colors.of(speaker), contentColor = Daura.colors.onTint),
    ) {
        Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(20.dp))
        Text("Play", Modifier.padding(start = 6.dp), maxLines = 1)
    }
}

@Composable
private fun WithoutMicrophone(onSettings: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text("Without the microphone, tap Next Line when you have said yours.", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, textAlign = TextAlign.Center)
    TextButton(onSettings) { Text("Open Settings") }
}

/** Whose turn it is. [part]: said to this partner only. */
internal fun turnText(practice: Practice, state: Practice.State, part: ArabicPart? = null): String = when (state.phase) {
    Phase.Ready, Phase.Finished -> ""
    Phase.Paused -> "Paused"
    Phase.Speaking -> if (practice.speaker(state) == null) "Listen" else "Listen, then say it"
    Phase.Heard -> "Heard you!"
    Phase.Listening -> {
        val speaker = practice.speaker(state)
        when {
            speaker == null -> ""
            part != null && speaker != part && speaker != ArabicPart.Everyone -> "Listen to your partner"
            state.hasStarted -> "Listening…"
            speaker == ArabicPart.Everyone && practice.way != PracticeWay.Myself -> "Say it together"
            practice.way == PracticeWay.SideBySide -> "${speaker.title}: say it out loud"
            else -> "Your turn: say it out loud"
        }
    }
}

/** [speaks]: TalkBack says whose turn it is, once for each line, as the microphone would hear it say more. */
@Composable
private fun TurnLabel(practice: Practice, state: Practice.State, part: ArabicPart? = null, speaks: Boolean = false) {
    val speaker = practice.speaker(state)
    val turn = "Line ${state.index + 1}: " + if (speaker == null) "the app speaks" else if (speaker == ArabicPart.Everyone || !practice.way.isShared) "your turn" else "${speaker.title}, your turn"
    Text(
        turnText(practice, state, part), if (!speaks) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite; if (state.phase != Phase.Paused) contentDescription = turn },
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = if (state.phase == Phase.Heard) Daura.colors.green else Daura.colors.ink,
        textAlign = if (part == null) TextAlign.Center else TextAlign.Start, minLines = 1,
    )
}

// Face to Face

@Composable
private fun FaceToFace(practice: Practice, state: Practice.State, options: ArabicOptions, onClose: () -> Unit, onSettings: () -> Unit) = Column(Modifier.fillMaxSize().safeDrawingPadding()) {
    Half(practice, state, state.far, options, Modifier.weight(1f).rotate(180f))
    Column(Modifier.fillMaxWidth().background(Daura.colors.card).padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Control("Close", Icons.Rounded.Close, onClick = onClose)
            Spacer(Modifier.weight(1f))
            PauseControl(practice, state)
            Spacer(Modifier.size(12.dp))
            Control("Next Line", Icons.Rounded.SkipNext, onClick = practice::skip)
            Spacer(Modifier.weight(1f))
            Control("Swap places", Icons.Rounded.SwapVert, onClick = practice::swap)
        }
        if (!state.hasMicrophone) WithoutMicrophone(onSettings)
    }
    Half(practice, state, state.far.other, options, Modifier.weight(1f), speaks = true)
}

/** What one partner sees: the line, bright when it is theirs. */
@Composable
private fun Half(practice: Practice, state: Practice.State, part: ArabicPart, options: ArabicOptions, modifier: Modifier, speaks: Boolean = false) {
    val speaker = practice.speaker(state)
    val isMine = speaker == part || speaker == ArabicPart.Everyone
    val tint = Daura.colors.of(part)
    Column(modifier.fillMaxWidth().background(if (isMine) tint.copy(alpha = 0.12f) else Color.Transparent).padding(12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Centered(Modifier.weight(1f).widthIn(max = 620.dp).alpha(if (isMine) 1f else 0.45f)) { LineCard(practice.line(state), Daura.colors.of(speaker), state.said[state.index], options, compact = true) }
        Row(Modifier.widthIn(max = 620.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Seat(practice, state, part, isAlone = false, size = 44.dp, named = false)
            Column(Modifier.weight(1f)) {
                practice.line(part, state.index)?.who?.let { ArabicLabel(it, size = 17.sp, color = tint) }
                TurnLabel(practice, state, part, speaks)
            }
            if (isMine) PlayLine(practice, state)
        }
    }
}

// The end

@Composable
private fun Finished(practice: Practice, state: Practice.State, onClose: () -> Unit) = Centered(Modifier.fillMaxSize().safeDrawingPadding()) {
    Column(Modifier.widthIn(max = 620.dp).padding(24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.Verified, null, Modifier.size(72.dp), tint = Daura.colors.gold)
        Text("Well done!", Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
        Text("You went through the whole dialogue${if (practice.way.isShared) " together" else ""}.", color = Daura.colors.muted, textAlign = TextAlign.Center)
        Column(Modifier.widthIn(max = 340.dp).padding(top = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            WideButton("Practise Again", Icons.Rounded.Replay, onClick = practice::again)
            if (practice.way.isShared) WideButton("Swap Places", Icons.Rounded.SwapHoriz, first = false) { practice.swap(); practice.again() }
            TextButton(onClose) { Text("Done") }
        }
        if (state.said.isNotEmpty()) DauraCard {
            FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text("Your words", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Key("Right", SaidWord.Right)
                Key("Not sure", SaidWord.Doubtful)
                Key("Different", SaidWord.Wrong)
            }
            for (index in state.said.keys.sorted()) {
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Daura.colors.line)
                SaidText(practice.items[index].line, state.said[index], 22.sp)
            }
        }
    }
}

@Composable
private fun Key(title: String, word: SaidWord, size: Dp = 9.dp) = Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(size).background(Daura.colors.of(word), CircleShape))
    Text(title, style = MaterialTheme.typography.labelMedium, color = Daura.colors.muted)
}
