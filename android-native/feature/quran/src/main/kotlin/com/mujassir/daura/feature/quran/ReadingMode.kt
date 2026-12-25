package com.mujassir.daura.feature.quran

import androidx.compose.ui.layout.onPlaced
import com.mujassir.daura.core.content.quran.MarkedWords
import com.mujassir.daura.core.design.isWide
import androidx.compose.ui.graphics.Color
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mujassir.daura.core.content.quran.Script
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatLineSpacing
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.audio.Recitation
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.WholeWindow
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * How fast the page moves in Reading Mode. The steps are lines of the printed mushaf in a minute, so one step reads at the same
 * pace in a mushaf and ayah by ayah, on a phone and on a tablet. The numbers are those of the iPhone app.
 */
object ReadingSpeed {
    private val lines = listOf(4, 6, 8, 11, 14, 18, 23, 29, 36, 45)
    val steps = 1..lines.size

    fun linesPerSecond(step: Int) = lines[step.coerceIn(steps) - 1] / 60f

    /** How much of the page one printed line's words take ayah by ayah, where the text has a size of its own. */
    fun lineHeight(line: Float, size: Float, width: Float, translated: Boolean): Float {
        val wordsInLine = maxOf(1f, width / (size * 2.4f))
        return line * 9 / wordsInLine * if (translated) 1.5f else 1f
    }
}

/**
 * The Qur'an over the whole screen, moving up by itself, with only its speed to set. A tap on the page stops it, and shows
 * the way out. [lineHeight]: the height of one printed line's words. [isWhole]: nothing comes after the [rows] there are.
 */
@Composable
private fun ReadingRoll(list: LazyListState, listen: ListenViewModel, ear: ReadingEar, text: QuranText, places: ReadingPlace, lineHeight: Dp, isWhole: Boolean, /** The ayah to mark at first. */ begin: Int?, /** The ayah heard, or null once the page is moved in another way. */ onHeard: (Int?) -> Unit, /** The words marked to come back to. */ marked: () -> MarkedWords?, onMark: (MarkedWords?) -> Unit, onOpen: (Boolean) -> Unit, onClose: () -> Unit, rows: LazyListScope.() -> Unit) {
    val withMic by ear.isOn.collectAsStateWithLifecycle()
    val isOpen by ear.isOpen.collectAsStateWithLifecycle()
    val problem by ear.problem.collectAsStateWithLifecycle()
    val step by listen.readingSpeed.collectAsStateWithLifecycle()
    val talkBack by rememberTalkBack()
    var isMoving by rememberSaveable { mutableStateOf(false) }
    var wasStarted by rememberSaveable { mutableStateOf(false) }
    var hint by rememberSaveable { mutableStateOf<String?>(null) }
    val keep = rememberUpdatedState(onHeard)
    fun move(on: Boolean) { isMoving = on; hint = if (on) null else "Tap the page to go on" }

    FullScreen()
    LaunchedEffect(Unit) { onOpen(true) }
    /** The app went away while it listened, and listens again when it comes back. */
    var isAway by rememberSaveable { mutableStateOf(false) }
    var blinks by remember { mutableIntStateOf(if (begin != null && !isMoving) 1 else 0) }
    // Without the microphone the mark goes away after it.
    LaunchedEffect(blinks) { if (blinks > 0) { places.mark.blink(); if (!ear.isOn.value) places.mark.hide() } else places.mark.glow = 1f }
    /** Grows with every mark, for its tick; 0 for none. */
    var ticks by remember { mutableIntStateOf(0) }
    LaunchedEffect(ticks) { if (ticks > 0) { delay(1_750); ticks = 0 } }
    /** Words were marked since it opened. They stay to be seen. */
    var hasMarked by rememberSaveable { mutableStateOf(false) }
    fun showGloss() { blinks = 0; places.mark.glow = 1f }
    LaunchedEffect(places) { ear.words.collect { places.mark.words = it } }
    val view = LocalView.current
    DisposableEffect(view, isMoving) { view.keepScreenOn = isMoving; onDispose { view.keepScreenOn = false } }

    // A page that moves by itself would run away from TalkBack.
    LaunchedEffect(Unit) {
        if (!wasStarted) {
            wasStarted = true
            begin?.let { verse -> marked()?.takeIf { it.verse == verse && !ear.isOn.value }?.let(ear::show) ?: ear.begin(verse, text) }
            if (!talkBack) { hint = if (ear.isOn.value) READ_ALOUD else "Tap the page to stop"; delay(1_000); isMoving = true }
        }
        else if (hasMarked && !ear.isOn.value) marked()?.let(ear::show)
        if (isMoving) { delay(3_000); if (isMoving) hint = null }
    }
    val speed = rememberUpdatedState(with(LocalDensity.current) { lineHeight.toPx() } * ReadingSpeed.linesPerSecond(step))
    val where = rememberUpdatedState(places)
    /** Where the word being read is on the screen, from 0 at its top to 1. null: its row is not there. */
    fun wordPlace(): Float? = ear.reading.value.takeIf { it.position > 0 }?.let { where.value.height(it) }?.let { (it - list.layoutInfo.viewportStartOffset) / list.layoutInfo.viewportSize.height.coerceAtLeast(1) }
    /** Goes on from the word they were at, or from the top of the screen once the page was moved away from it. */
    fun listen() {
        val verse = ear.reading.value.verse?.takeIf { wordPlace()?.let { it in 0f..1f } == true }
        ear.start(verse ?: where.value.verseAtTop(), text)
    }
    var isPlaced by remember { mutableStateOf(begin == null || isMoving) }
    // The word to begin with may be far down a page of the mushaf, which comes a moment later with its letters.
    LaunchedEffect(Unit) {
        if (!isPlaced) withTimeoutOrNull(900) {
            while (wordPlace() == null) withFrameNanos {}
            // Just above the middle, with what comes before it in view; a surah begins at the top.
            val isTop = text.ayahOf(begin!!) == 1
            wordPlace()?.takeIf { !isTop || it > 0.6f }?.let { list.scrollBy((it - WORD_AT) * list.layoutInfo.viewportSize.height) }
        }
        isPlaced = true
    }
    LaunchedEffect(Unit) { ear.reading.collect { now -> if (ear.isOpen.value && now.position > 0) keep.value(now.verse) } }
    LaunchedEffect(isMoving, withMic) { if (isMoving && !withMic) keep.value(null) }
    fun close() {
        if (!withMic || wordPlace()?.let { it in 0f..1f } != true) keep.value(null)
        onOpen(false)
        onClose()
    }
    val asking = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) listen() else ear.refused() }
    BackHandler { close() }
    LaunchedEffect(isMoving, withMic) {
        when {
            !isMoving || !withMic -> ear.close()
            ear.model.value.ready && !ear.isAllowed -> asking.launch(Manifest.permission.RECORD_AUDIO)
            else -> listen()
        }
    }
    DisposableEffect(Unit) { onDispose { ear.forget() } }
    LaunchedEffect(problem) { if (problem != null) { isMoving = false; hint = null } }
    LaunchedEffect(Unit) { ear.trouble.collect { if (ear.isOn.value && isMoving) move(false) } }
    // The end of the Qur'an.
    LaunchedEffect(Unit) { ear.isOpen.drop(1).collect { if (!it && ear.isOn.value && ear.problem.value == null && isMoving && ear.reading.value.verse == text.verse(114, 6)) move(false) } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (withMic && isMoving) { move(false); isAway = true } }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { if (isAway) { isAway = false; if (withMic && !isMoving) { move(true); blinks++ } } }

    // The word being read is left where it is, after a finger moved the page, until the next one.
    var isHeld by remember { mutableStateOf(false) }
    var isTouched by remember { mutableStateOf(false) }
    LaunchedEffect(list, isMoving, withMic) {
        isTouched = false
        if (isMoving && !withMic) list.roll { time -> speed.value * time }
        if (isMoving && withMic) list.roll(onTouch = { isTouched = true }, onFinger = { isTouched = false; isHeld = true; if (wordPlace()?.let { it in 0f..1f } != true) listen() }) { time ->
            val place = if (isHeld) null else wordPlace()
            // Fast when it is far, then ever slower, so that the page glides at the reader's pace. A repeat a few lines up needs no move.
            if (place == null || place in 0.08f..WORD_AT) 0f else (place - WORD_AT) * list.layoutInfo.viewportSize.height * minOf(1f, time * 1.4f)
        }
    }
    LaunchedEffect(list) {
        ear.reading.collect { now ->
            if (isTouched || !ear.isOn.value) return@collect
            isHeld = false
            // They read on somewhere that is not on the screen yet.
            if (now.position > 0 && isMoving && wordPlace() == null) where.value.row(now)?.let { list.requestScrollToItem(it, -list.layoutInfo.viewportSize.height / 5) }
        }
    }
    val isAtEnd by remember(list) { derivedStateOf { !list.canScrollForward && list.layoutInfo.totalItemsCount > 0 } }
    // With the microphone the last lines are still to be read then.
    LaunchedEffect(isAtEnd, isWhole, isMoving, withMic) { if (isAtEnd && isWhole && isMoving && !withMic) move(false) }

    BoxWithConstraints(Modifier.fillMaxSize().background(Daura.colors.canvas)) {
        /** For the microphone's whole name between the close button and the speed. */
        val roomy = maxWidth >= 440.dp * LocalDensity.current.fontScale
        val safe = WindowInsets.displayCutout.asPaddingValues()
        val onTap = rememberUpdatedState { if (problem == null) move(!isMoving) }
        val touch = LocalHapticFeedback.current
        /** Marks the words under a finger that is held, or takes its mark away, and waits there. */
        val onHold = rememberUpdatedState { at: Offset ->
            val y = at.y + list.layoutInfo.viewportStartOffset
            val row = list.layoutInfo.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }
            val words = if (withMic || problem != null || row == null) null else places.wordsAt(row.index, Offset(at.x, y - row.offset), list.layoutInfo.viewportSize.width.toFloat(), at)
            if (words != null) {
                touch.performHapticFeedback(HapticFeedbackType.LongPress)
                move(false)
                keep.value(null)
                // Either of the marked words takes the mark away, if it is to be seen.
                val isNew = ear.reading.value.position == 0 || places.mark.glow == 0f || marked()?.let { it.verse == words.verse && words.position in it.position until it.position + it.words } != true
                showGloss()
                hasMarked = isNew
                onMark(words.takeIf { isNew })
                if (isNew) { ear.show(words); ticks++ } else { ear.forget(); ticks = 0 }
                hint = if (isNew) "Marked. You will go on from here" else "Mark removed"
            }
        }
        CompositionLocalProvider(LocalReadingMark provides places.mark) {
            LazyColumn(
                Modifier.fillMaxSize().onPlaced { places.mark.page = it }.graphicsLayer { alpha = if (isPlaced) 1f else 0f }.pointerInput(Unit) { detectTaps({ onTap.value() }) { onHold.value(it) } }, list,
                PaddingValues(top = safe.calculateTopPadding(), bottom = 96.dp), content = rows,
            )
        }
        if (ticks > 0) key(ticks) { RingTick(Modifier.align(Alignment.Center)) }
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            hint?.let { Surface(shape = CircleShape, color = Daura.colors.card, shadowElevation = 3.dp) { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge, color = Daura.colors.ink) } }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!isMoving) Surface(shape = CircleShape, color = Daura.colors.card, shadowElevation = 3.dp) { IconButton({ close() }) { Icon(Icons.Rounded.Close, "Close Reading Mode", tint = Daura.colors.ink) } }
                MicButton(withMic, isOpen, name = HIGHLIGHT.takeIf { !isMoving && (withMic || roomy) } ?: "Highlight".takeIf { !isMoving }) {
                    ear.use(!withMic)
                    showGloss()
                    hasMarked = false
                    move(true)
                    if (!withMic) hint = READ_ALOUD
                }
                // The reader sets the pace themselves with the microphone.
                if (!withMic) Surface(shape = CircleShape, color = Daura.colors.card, shadowElevation = 3.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ listen.setReadingSpeed(step - 1) }, enabled = step > ReadingSpeed.steps.first) { Icon(Icons.Rounded.Remove, "Slower") }
                        Text(
                            "$step", Modifier.widthIn(min = 28.dp).semantics { contentDescription = "Speed $step of ${ReadingSpeed.steps.last}" },
                            style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = Daura.colors.ink,
                        )
                        IconButton({ listen.setReadingSpeed(step + 1) }, enabled = step < ReadingSpeed.steps.last) { Icon(Icons.Rounded.Add, "Faster") }
                    }
                }
            }
        }
        problem?.takeIf { withMic }?.let { ReadingEarHelp(ear, it, onRetry = { move(true) }, onTurnOff = { ear.use(false); move(true) }, Modifier.align(Alignment.Center)) }
    }
}

private const val READ_ALOUD = "Read aloud. The page follows you"
/** The part of the screen above the word being read. */
private const val WORD_AT = 0.4f

/** How the page finds what is read. */
private class ReadingPlace(
    val verseAtTop: () -> Int,
    /** The row of a word. */ val row: (Recitation) -> Int?,
    /** Where a word is in the list, in pixels, when its row is there. */ val height: (Recitation) -> Float?,
    /** The words to mark at a place in a row, in a list of a width, and at the same place in the list. null: beside the text. */ val wordsAt: (Int, Offset, Float, Offset) -> MarkedWords?,
    val mark: ReadingMark = ReadingMark(),
)

/** Where Reading Mode stopped, for the reader to go on at the same place: the row at the top of the screen, by its first word, and how much of it is above, in pixels. */
internal class ReadingLeft(val verse: Int, /** 0 for the surah's card. */ val word: Int, val into: Int)

/** Whether a height in the list is on the screen. */
private fun LazyListState.shows(height: Float?) = height != null && height >= layoutInfo.viewportStartOffset && height <= layoutInfo.viewportEndOffset

private fun LazyListState.shown(row: Int?) = row?.let { index -> layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } }

/** Its [name] shows while the page stands still. Brown while it is on, as the open microphone is everywhere in the app. */
@Composable
private fun MicButton(isOn: Boolean, isOpen: Boolean, name: String?, onClick: () -> Unit) {
    val (back, front) = if (isOn) Daura.colors.gold to Color.White else Daura.colors.card to Daura.colors.green
    val breath = if (isOpen) rememberInfiniteTransition(label = "listening").animateFloat(1f, 0.45f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "listening") else null
    Surface(checked = isOn, onCheckedChange = { onClick() }, Modifier.semantics { contentDescription = HIGHLIGHT }, shape = CircleShape, color = back, contentColor = front, shadowElevation = 3.dp) {
        Row(Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).padding(horizontal = if (name != null) 16.dp else 0.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Icon(Icons.Rounded.Mic, null, Modifier.graphicsLayer { alpha = breath?.value ?: 1f })
            if (name != null) Text(name, maxLines = 1, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** On a phone, Reading Mode's button is right above a reader's play button. It floats over the page, [above] what is at its foot. */
@Composable
internal fun BoxScope.ReadingButton(listen: ListenViewModel, above: Dp, onRead: () -> Unit) {
    if (!isWide) Box(Modifier.align(Alignment.BottomCenter).widthIn(max = 640.dp).fillMaxWidth().padding(start = 21.dp, bottom = above + 2.dp)) {
        ReadingButton(listen, Modifier.size(46.dp, 40.dp), onRead)
    }
}

/** On a tablet it is to the right of the [bar] of the reciter and the translation. */
@Composable
internal fun BesideReading(listen: ListenViewModel, onRead: () -> Unit, bar: @Composable (Modifier) -> Unit) {
    if (isWide) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        bar(Modifier.weight(1f))
        ReadingButton(listen, Modifier.size(64.dp), onRead)
    } else bar(Modifier)
}

@Composable
private fun ReadingButton(listen: ListenViewModel, modifier: Modifier, onRead: () -> Unit) =
    Surface({ listen.player.pause(); onRead() }, modifier, shape = CircleShape, color = Daura.colors.card, shadowElevation = 4.dp) {
        Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.FormatLineSpacing, "Reading Mode", tint = Daura.colors.green) }
    }

/** Moves the list with every frame, by the pixels of [step] for the seconds since the last one. A finger on it goes first. */
private suspend fun LazyListState.roll(onTouch: () -> Unit = {}, onFinger: () -> Unit = {}, step: (Float) -> Float) = coroutineScope {
    var wasTouched = false
    launch { interactionSource.interactions.collect { if (it is DragInteraction.Start) { wasTouched = true; onTouch() } } }
    while (true) {
        try {
            scroll {
                var last = withFrameNanos { it }
                while (true) {
                    val now = withFrameNanos { it }
                    // The list keeps the fraction of a pixel for the next time.
                    step(minOf(now - last, 100_000_000L) / 1e9f).let { if (it != 0f) scrollBy(it) }
                    last = now
                }
            }
        } catch (stop: CancellationException) {
            currentCoroutineContext().ensureActive()
        }
        // A finger that holds the list refuses this at once, so without a pause it would be asked for ever.
        withFrameNanos {}
        snapshotFlow { isScrollInProgress }.first { !it }
        if (wasTouched) { wasTouched = false; onFinger() }
    }
}

/** Taps, seen before the list sees them: a list that moves takes every touch as a wish to stop it, and passes no tap on. */
private suspend fun PointerInputScope.detectTaps(onTap: () -> Unit, onHold: (Offset) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    /** Whether it was a tap; null while the finger stays. */
    val isTap = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        while (true) {
            val finger = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull()?.takeIf { it.id == down.id } ?: return@withTimeoutOrNull false
            if ((finger.position - down.position).getDistance() > viewConfiguration.touchSlop) return@withTimeoutOrNull false
            if (!finger.pressed) return@withTimeoutOrNull true
        }
        @Suppress("UNREACHABLE_CODE") false
    }
    if (isTap == null) onHold(down.position) else if (isTap) onTap()
}

/** Without the system's bars; a swipe from the edge shows them for a moment. */
@Composable
private fun FullScreen() {
    val activity = LocalActivity.current
    val view = LocalView.current
    DisposableEffect(activity, view) {
        val bars = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

/** A mushaf's pages under one another. [onPlace] is called with every page that comes to the top. */
@Composable
internal fun MushafReading(mushaf: MushafViewModel.Mushaf, model: MushafViewModel, listen: ListenViewModel, ear: ReadingEar, start: Int, begin: Int?, onPlace: (Int) -> Unit, onClose: () -> Unit) = BoxWithConstraints {
    WholeWindow()
    val list = remember { LazyListState(start - 1) }
    val place = rememberUpdatedState(onPlace)
    LaunchedEffect(list) { 
        // The page being read: the one in the middle of the screen.
        snapshotFlow { list.layoutInfo.let { shown -> shown.visibleItemsInfo.firstOrNull { it.offset + it.size > shown.viewportEndOffset / 2 }?.index } }.collect { if (it != null) place.value(it + 1) }
     }
    val width = min(maxWidth, WIDEST)
    // The same for every page, so that the page does not jump when its letters arrive.
    val height = width * PAGE_HEIGHT
    val density = LocalDensity.current.density
    val reading by ear.reading.collectAsStateWithLifecycle()
    val script = if (mushaf.layout.kind.isIndoPak) Script.IndoPak else Script.Madinah
    fun word(at: Recitation) = at.verse?.takeIf { at.position > 0 }?.let { mushaf.text.wordId(it, at.position, script) }
    val marks = rememberUpdatedState(PageMarks(null, word(reading)))
    val drawn = remember { mutableMapOf<Int, PageGeometry>() }
    val places = remember { ReadingPlace(
        verseAtTop = { mushaf.layout.verseAt(list.firstVisibleItemIndex + 1, mushaf.text) },
        row = { at -> word(at)?.let { mushaf.layout.pageOfWord(it) - 1 } },
        height = { at -> word(at)?.let { id ->
            val page = mushaf.layout.pageOfWord(id)
            list.shown(page - 1)?.let { row -> drawn[page]?.let { geometry -> geometry.cell(id)?.let { row.offset + geometry.box(it).center.y } } }
        } },
        wordsAt = { row, at, wide, _ -> drawn[row + 1]?.let { page -> page.wordAt(Offset(at.x - (wide - page.width) / 2, at.y))?.let { word ->
            val first = mushaf.text.firstWord(word.verse)
            markedPair(word.verse, word.id - first + 1, page.lineOf(word.id).map { it - first + 1 }.filter { it > 0 }, script, mushaf.text)
        } } },
    ) }
    fun close() {
        ear.reading.value.takeIf { ear.isOn.value && list.shows(places.height(it)) }?.let(::word)?.let { onPlace(mushaf.layout.pageOfWord(it)) }
        onClose()
    }
    ReadingRoll(list, listen, ear, mushaf.text, places, height / mushaf.layout.linesPerPage, isWhole = true, begin, { model.heard(mushaf, it) }, { model.marked(mushaf) }, { model.mark(mushaf, it) }, model::setOpen, ::close) {
        items(mushaf.layout.pages, { it + 1 }) { index ->
            val ink by produceState(model.inkNow(index + 1), index) { model.ink(mushaf, index + 1) { value = it } }
            Box(Modifier.fillMaxWidth().height(height), Alignment.Center) {
                val now = ink
                if (now == null) CircularProgressIndicator()
                else MushafPage(remember(now, width) { PageGeometry(now, width.value * density, height.value * density, density).also { drawn[index + 1] = it } }, marks, emptySet(), actions = null, onBlank = {})
            }
        }
    }
}

/** Wider than this the lines are too long to follow. */
private val WIDEST = 900.dp
/** A page's height for its width. */
private const val PAGE_HEIGHT = 1.55f

/** Ayah by ayah, one surah after the other. [onPlace] is called with every ayah that comes to the top. */
@Composable
internal fun FlowingReading(
    text: QuranText, start: Int, /** The start is the surah's card. */ atCard: Boolean, /** The start is marked at first. */ marked: Boolean, model: FlowingViewModel, listen: ListenViewModel, ear: ReadingEar, font: ArabicFont, madinah: MadinahSet?,
    letters: TajweedLetters?, look: TajweedLook, onPlace: (Int) -> Unit, onClose: (ReadingLeft?) -> Unit,
) = BoxWithConstraints(Modifier.background(Daura.colors.canvas)) {
    // Also while the text is being set for the width that this gives.
    WholeWindow()
    val listening by listen.listening.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The running text is set for one width. After a turn of the phone it starts again, from the ayah being read.
    val setting = rememberSetting(listening, font, madinah, letters != null, min(maxWidth, WIDTH) - 32.dp)
    if (font == ArabicFont.Madinah && madinah == null) { Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }; return@BoxWithConstraints }
    val at = remember { mutableStateOf(start to atCard) }
    val begin = remember { start.takeIf { marked } }
    key(setting) {
    val (start, atCard) = remember { at.value }
    val first = remember { text.surahOf(start) }
    // A surah is added whole, with its translation: text that came later would move the page.
    val parts = remember { mutableStateListOf<Pair<FlowingRows, Written>>() }
    val list = remember { LazyListState() }
    val top by remember { derivedStateOf {
        var row = list.firstVisibleItemIndex
        var verse = start
        for ((rows, _) in parts) {
            if (row <= rows.size) { verse = rows.chapter.firstVerse + maxOf(rows.ayahAt(row), 1) - 1; break }
            row -= rows.size + 1
        }
        verse
    } }
    val place = rememberUpdatedState(onPlace)
    LaunchedEffect(Unit) { snapshotFlow { top to parts.size }.collect { (verse, count) ->
        if (count > 0) { at.value = verse to (list.firstVisibleItemIndex == 0); place.value(verse) }
        // Always enough ayat below to fill the screen.
        while (true) {
            val next = first + parts.size
            val after = parts.filter { it.first.chapter.id > text.surahOf(top) }.sumOf { it.first.size }
            if (next > 114 || parts.isNotEmpty() && after >= 25) break
            val written = model.writtenNow(next, listening.translation).takeIf { it is Written.Ready || !listening.isShown || setting != null }
                ?: withTimeoutOrNull(6_000) { model.written(next, listening.translation) } ?: Written.Failed
            val rows = rowsOf(text.chapter(next)!!, text, setting, madinah, context)
            // The marked words may be some lines into their ayah.
            val words = model.marked(text)?.takeIf { begin == start && it.verse == start && setting != null && !ear.isOn.value }?.let { rows.rowOf(start, text.wordAt(start, it.position, setting!!.script)) }
            if (parts.isEmpty()) list.requestScrollToItem(if (atCard) 0 else maxOf(words ?: rows.rowOf(text.ayahOf(start)), 1))
            parts += rows to written
        }
    } }
    val heard = ear.reading.collectAsStateWithLifecycle()
    /** A surah's rows, and the row in them, for a row of the list. */
    fun rowAt(index: Int): Pair<FlowingRows, Int>? {
        var row = index
        for ((rows, _) in parts) { if (row <= rows.size) return rows to row; row -= rows.size + 1 }
        return null
    }
    val density = LocalDensity.current
    val places = remember {
        val mark = ReadingMark()
        fun row(at: Recitation): Int? {
            val verse = at.verse ?: return null
            var before = 0
            for ((rows, _) in parts) {
                rows.rowOf(verse, text.wordAt(verse, at.position, rows.setting?.script ?: Script.IndoPak))?.let { return before + it }
                before += rows.size + 1
            }
            return null
        }
        ReadingPlace({ top }, ::row, { at ->
            list.shown(row(at))?.let { row ->
                // As far down as the word is through the ayah.
                if (setting != null) row.offset + row.size / 2f
                else row.offset + with(density) { 14.dp.toPx() } + mark.arabic * ((at.position - 0.5f) / maxOf(at.position, text.uthmani(at.verse!!).size))
            }
        }, { index, at, wide, finger ->
            rowAt(index)?.takeIf { it.second > 0 }?.let { (rows, row) ->
                // The line stands in the middle of the screen.
                val line = rows.lines?.get(row - 1)
                if (line != null) line.wordAt(at.x - (wide - rows.setting!!.width) / 2, rows.setting.width).let { word -> markedPair(word.verse, word.place, line.words.filter { it.verse == word.verse }.map { it.place }, rows.setting.script, text) }
                else (rows.chapter.firstVerse + row - 1).let { verse -> mark.page?.let { mark.texts[verse]?.marked(verse, finger, it, text) } }
            }
        }, mark)
    }
    fun left(): ReadingLeft? {
        val (rows, row) = rowAt(list.firstVisibleItemIndex) ?: return null
        // The reader has one surah at a time: the one being read, which may have begun further down the screen.
        val middle = list.layoutInfo.let { shown -> shown.visibleItemsInfo.lastOrNull { it.offset <= (shown.viewportStartOffset + shown.viewportEndOffset) / 2 } }
        val surah = ear.reading.value.takeIf { ear.isOn.value && it.position > 0 && list.shows(places.height(it)) }?.verse?.let(text::surahOf) ?: middle?.let { rowAt(it.index) }?.first?.chapter?.id ?: rows.chapter.id
        if (surah != rows.chapter.id) return ReadingLeft(text.chapter(surah)!!.firstVerse, 0, 0)
        val into = list.firstVisibleItemScrollOffset
        if (row == 0) return ReadingLeft(rows.chapter.firstVerse, 0, into)
        return rows.lines?.get(row - 1)?.words?.first()?.let { ReadingLeft(it.verse, it.place, into) } ?: ReadingLeft(rows.chapter.firstVerse + row - 1, 1, into)
    }
    if (parts.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() } else {
    val line = ReadingSpeed.lineHeight(listening.arabicSize * font.lineHeight() * listening.look.factor, listening.arabicSize.toFloat(), min(maxWidth, WIDTH).value - 32, listening.isShown && setting == null)
    ReadingRoll(list, listen, ear, text, places, line.dp, isWhole = parts.last().first.chapter.id == 114, begin.takeIf { it == start }, { model.heard(text, it) }, { model.marked(text) }, { model.mark(text, it) }, model::setOpen, { onClose(left()) }) {
        for ((rows, written) in parts) {
            val chapter = rows.chapter
            item("card ${chapter.id}", "card") { Box(Modifier.fillMaxWidth(), Alignment.Center) { SurahCard(chapter, Modifier.widthIn(max = WIDTH).padding(16.dp)) } }
            if (rows.lines != null) items(rows.lines, { it.words.first().id }, { "line" }) { line ->
                LineRow(line, rows.setting!!, listening.look.factor, text, null, emptySet(), heard, letters, look, onTap = null, onHold = null)
            } else items(chapter.ayat, { -1 - chapter.firstVerse - it }, { "ayah" }) { index ->
                AyahRow(chapter.firstVerse + index, text, listening, written, font, madinah, marked = false, selected = false, heard, letters, look, onTap = null, onHold = null)
            }
        }
    }
    }
    }
}
