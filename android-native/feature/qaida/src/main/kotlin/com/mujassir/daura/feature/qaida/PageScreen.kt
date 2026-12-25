package com.mujassir.daura.feature.qaida

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.design.rememberHaptics
import com.mujassir.daura.core.media.openAppSettings
import com.mujassir.daura.core.media.rememberMicrophoneAccess
import kotlinx.coroutines.launch

/** The book, a page at a time. Touch a letter or a line to hear it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageScreen(onBack: () -> Unit, model: PageModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val playback by model.playback.collectAsStateWithLifecycle()
    val microphone = rememberMicrophoneAccess(model::microphone)
    var pages by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.askFor) { if (state.askFor != null) microphone.ask() }
    KeepScreenOn(state.running)
    OnLeaving(model::stop)

    DauraScreen("Noorani Qaida", onBack, actions = {
        IconButton({ pages = true }) { Icon(Icons.AutoMirrored.Rounded.List, "Pages and lessons") }
        IconButton({ settings = true }) { Icon(Icons.Rounded.Tune, "Playback") }
    }, bottomBar = { if (state.book != null) PageBar(state, playback, model) { pages = true } }, widest = Dp.Infinity) { padding ->
        if (state.book == null) LoadingState("Opening the Qaida…", Modifier.padding(padding))
        else Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
            Pages(state, model)
            val loading = state.loading
            if (loading != null && !state.large) Surface(Modifier.padding(24.dp), RoundedCornerShape(22.dp), Daura.colors.card, shadowElevation = 8.dp) { AudioLoader(loading, Modifier.padding(18.dp)) }
        }
    }

    if (state.large) {
        BackHandler { model.large(false) }
        LargePlayer(state, model)
    } else if (state.listening) state.active?.let { mark ->
        Dialog(model::skipListening) {
            Surface(Modifier.widthIn(max = 340.dp), RoundedCornerShape(28.dp), Daura.colors.card) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(28.dp), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
                    LargeItem(mark, Modifier.fillMaxWidth().heightIn(max = 180.dp).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp))
                    Listening(state, 84)
                    TextButton(model::skipListening) { Text("Close") }
                }
            }
        }
    }
    if (pages) ModalBottomSheet({ pages = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Daura.colors.canvas) {
        Text("Pages", Modifier.fillMaxWidth().semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        PagesList(state.page) { model.turn(it); pages = false }
    }
    if (settings) ModalBottomSheet({ settings = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Daura.colors.canvas) { PlaybackSheet(playback, model) }
}

@Composable
private fun Pages(state: PageModel.State, model: PageModel) {
    val pager = rememberPagerState(state.page) { QaidaBook.LAST_PAGE + 1 }
    val zoom = remember { ZoomState() }
    LaunchedEffect(state.page) {
        zoom.reset()
        if (pager.currentPage != state.page || pager.targetPage != state.page) pager.animateScrollToPage(state.page)
    }
    LaunchedEffect(pager) {
        // Only a finger turns the page here. What the arrows and the player do comes the other way.
        var dragged = false
        launch { pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) dragged = true } }
        snapshotFlow { pager.isScrollInProgress }.collect { moving -> if (!moving && dragged) { dragged = false; model.turn(pager.currentPage) } }
    }
    // The next page of an Arabic book lies to the left.
    HorizontalPager(pager, Modifier.fillMaxSize(), reverseLayout = true, userScrollEnabled = !zoom.isZoomed, key = { it }) { number ->
        val scroll = rememberScrollState()
        val marks = remember(state.book, number) { state.book?.onPage(number).orEmpty() }
        Zoomable(if (number == state.page) zoom else remember { ZoomState() }, scroll, Modifier.fillMaxSize(), onTurn = { model.turn(state.page + it) }) {
            Box(Modifier.fillMaxSize().verticalScroll(scroll), Alignment.TopCenter) {
                PageCanvas(number, marks, state.active.takeIf { number == state.page }, Modifier.widthIn(max = 760.dp).padding(horizontal = 8.dp).padding(bottom = 12.dp).background(Color.White), onTap = { if (number == state.page) model.play(it) })
            }
        }
    }
}

private fun arabicName(state: PageModel.State) = if (state.page == 0) "الغلاف" else state.book?.lessonOn(state.page)?.arabic ?: "القاعدة"
private fun englishName(state: PageModel.State) = if (state.page == 0) "Cover" else state.book?.lessonOn(state.page)?.english ?: "Qaida"

@Composable
private fun PageBar(state: PageModel.State, playback: Playback, model: PageModel, openPages: () -> Unit) = Surface(color = Daura.colors.card, shadowElevation = 6.dp) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        val error = state.error
        if (error != null) {
            val context = LocalContext.current
            Problem(error)
            if (state.refused) TextButton({ context.openAppSettings() }) { Text("Open Settings") }
        }
        Row(
            Modifier.clip(CircleShape).background(Daura.colors.gold.copy(alpha = 0.10f)).clickable(onClickLabel = "Show all pages", role = Role.Button, onClick = openPages).heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 4.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f, fill = false), horizontalAlignment = Alignment.CenterHorizontally) {
                ArabicLabel(arabicName(state), size = 19.sp, color = Daura.colors.ink)
                Note("${englishName(state)} · Page ${state.page} of 39", align = TextAlign.Center)
            }
            Icon(Icons.Rounded.UnfoldMore, null, Modifier.size(18.dp), tint = Daura.colors.muted)
        }
        val any = state.marks.isNotEmpty()
        Row(Modifier.widthIn(max = 520.dp).fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            FilledTonalIconButton({ model.turn(state.page + 1) }, Modifier.size(48.dp), enabled = state.page < QaidaBook.LAST_PAGE) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Next page") }
            IconButton({ model.large(true) }, Modifier.size(48.dp), enabled = any) { Icon(Icons.Rounded.OpenInFull, "Big letter player") }
            PlayButton(state.running, Icons.Rounded.Stop, if (state.running) "Stop" else "Play page", 64, any, model::togglePage)
            TextButton({ model.set(playback.copy(speed = if (playback.speed < 1) 1.0 else 0.75)) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = if (playback.speed < 1) "Speed slower" else "Speed normal" }) {
                Text(if (playback.speed < 1) "0.75×" else "1×", fontWeight = FontWeight.Bold)
            }
            FilledTonalIconButton({ model.turn(state.page - 1) }, Modifier.size(48.dp), enabled = state.page > 0) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Previous page") }
        }
    }
}

@Composable
private fun PlayButton(running: Boolean, stop: ImageVector, label: String, size: Int, enabled: Boolean, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    FilledIconButton({ haptics.tick(); onClick() }, Modifier.size(size.dp), enabled, colors = IconButtonDefaults.filledIconButtonColors(Daura.colors.gold, Color.White)) {
        Icon(if (running) stop else Icons.Rounded.PlayArrow, label, Modifier.size((size * 0.5f).dp))
    }
}

private val Along.icon get() = when (this) { Along.Heard, Along.Close -> Icons.Rounded.ThumbUp; Along.Right -> Icons.Rounded.CheckCircle; Along.Different -> Icons.Rounded.Hearing }

@Composable
private fun Listening(state: PageModel.State, size: Int) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val sign = state.sign
    ListeningSign(size.dp, sign?.icon, when (sign) { null -> Daura.colors.gold; Along.Heard, Along.Right -> Daura.colors.green; Along.Close -> Daura.colors.goldDeep; Along.Different -> Daura.colors.red })
    Text(state.prompt, Modifier.liveText(), style = MaterialTheme.typography.titleMedium, color = Daura.colors.ink, textAlign = TextAlign.Center)
}

/** The letter being recited, large. It follows the sound and turns the pages itself. */
@Composable
private fun LargePlayer(state: PageModel.State, model: PageModel) = Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).pointerInput(Unit) { detectTapGestures {} }, Alignment.Center) {
    val marks = state.marks
    val mark = state.active ?: marks.firstOrNull()
    val position = marks.indexOf(mark) + 1
    Surface(Modifier.padding(18.dp).widthIn(max = 400.dp).shadow(12.dp, RoundedCornerShape(32.dp)), RoundedCornerShape(32.dp), Daura.colors.card) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    ArabicLabel(arabicName(state), size = 20.sp, color = Daura.colors.ink)
                    Note("Page ${state.page} · $position of ${marks.size}")
                }
                FilledTonalIconButton({ model.large(false) }, Modifier.size(48.dp)) { Icon(Icons.Rounded.Close, "Close big player") }
            }
            val shape = RoundedCornerShape(24.dp)
            val lively = state.running || state.listening
            AnimatedContent(mark, Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 260.dp).clip(shape).background(Color.White).border(if (lively) 3.dp else 1.5.dp, if (state.listening) Daura.colors.green else Daura.colors.gold.copy(alpha = if (lively) 0.7f else 0.3f), shape),
                transitionSpec = { (slideInHorizontally { -it } + fadeIn()) togetherWith (slideOutHorizontally { it } + fadeOut()) }, label = "letter") { shown ->
                if (shown != null) LargeItem(shown, Modifier.fillMaxSize().padding(20.dp))
            }
            LinearProgressIndicator({ position / marks.size.coerceAtLeast(1).toFloat() }, Modifier.fillMaxWidth(), color = Daura.colors.gold, trackColor = Daura.colors.line, drawStopIndicator = {})
            val error = state.error
            val loading = state.loading
            if (error != null) Problem(error) else if (loading != null) AudioLoader(loading)
            if (state.listening) {
                Listening(state, 72)
                TextButton(model::skipListening) { Text("Skip") }
            } else Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(model::next, Modifier.size(56.dp)) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Next letter") }
                PlayButton(state.running, Icons.Rounded.Pause, if (state.running) "Pause" else "Play", 80, true, model::toggleLarge)
                FilledTonalIconButton(model::previous, Modifier.size(56.dp)) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Previous letter") }
            }
        }
    }
}

@Composable
private fun PlaybackSheet(value: Playback, model: PageModel) {
    val checker by model.checker.collectAsStateWithLifecycle()
    // Asked for with the switch, so that the first letter is not interrupted by it.
    val microphone = rememberMicrophoneAccess { given -> model.set(value.copy(reciteAlong = given)); if (!given) model.microphoneRefused() }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), Arrangement.spacedBy(8.dp)) {
        Text("Playback", Modifier.fillMaxWidth().semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        SettingsGroup { ChoiceLine("Speed", listOf(1.0, 0.75), value.speed, name = { if (it < 1) "Slower" else "Normal" }) { model.set(value.copy(speed = it)) } }
        SettingsGroup {
            ChoiceLine("Repeat", listOf(1, 2, 3), value.repeat, if (value.reciteAlong) "How many times each letter plays before Daura listens." else "How many times each letter plays before the next one.", name = { if (it == 1) "1 time" else "$it times" }) { model.set(value.copy(repeat = it)) }
        }
        SettingsGroup(footer = if (value.reciteAlong) null else "After each letter plays, Daura listens for your recitation, then plays the next letter.") {
            SwitchLine("Recite along", value.reciteAlong) { if (it) microphone.ask() else model.set(value.copy(reciteAlong = false)) }
            if (value.reciteAlong) {
                Divide()
                SwitchLine("Check my recitation", value.check, "Compares your try with the teacher’s, on this device: a green tick when it matches, a brown thumbs-up when it is nearly right, and a red ear when it is different.") { model.set(value.copy(check = it)) }
                if (value.check) CheckerDownload(checker, model.checkerSize, Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp), model::download)
                Divide()
                SwitchLine("Voice Instructions", value.instructions, "Voice Instructions speaks prompts such as “Now you try”, “Very nice”, “You are doing good”, and “Next”.") { model.set(value.copy(instructions = it)) }
            }
        }
        if (!value.reciteAlong) SettingsGroup("Pause between letters") {
            for (delay in Playback.DELAYS) Row(
                Modifier.fillMaxWidth().selectable(value.delay == delay, role = Role.RadioButton) { model.set(value.copy(delay = delay)) }.heightIn(min = 52.dp).padding(horizontal = 16.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                RadioButton(value.delay == delay, null)
                Text(when (delay) { 0.0 -> "None - no pause"; 1.0 -> "Small - 1 sec"; 2.5 -> "Medium - 2.5 sec"; else -> "Long - 5 sec" }, style = MaterialTheme.typography.bodyLarge, color = Daura.colors.ink)
            }
        }
    }
}
