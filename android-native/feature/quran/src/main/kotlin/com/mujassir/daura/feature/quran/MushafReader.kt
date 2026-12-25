package com.mujassir.daura.feature.quran

import com.mujassir.daura.core.content.quran.MarkedWords
import android.util.LruCache
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import androidx.navigation.toRoute
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.quran.MadinahFonts
import com.mujassir.daura.core.content.quran.MadinahWords
import com.mujassir.daura.core.content.quran.MushafKind
import com.mujassir.daura.core.content.quran.MushafLayout
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.content.quran.ReadingPlaces
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.isWide
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class MushafViewModel @Inject constructor(
    saved: SavedStateHandle, private val quran: QuranContent, private val files: ContentFiles, private val fonts: MadinahFonts, private val places: ReadingPlaces,
) : ViewModel() {
    /** Everything a page needs. */
    class Mushaf(val text: QuranText, val layout: MushafLayout, val madinah: MadinahWords?, val faces: MushafFaces, val firstPage: Int)
    sealed interface State { data object Opening : State; data object Missing : State; class Open(val mushaf: Mushaf) : State }

    private val route = saved.toRoute<Routes.Mushaf>()
    val kind = MushafKind.of(route.kind) ?: MushafKind.Fifteen
    private val _state = MutableStateFlow<State>(State.Opening)
    val state: StateFlow<State> = _state
    val pageBookmarks = places.pageBookmarks(kind).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val inks = LruCache<Int, PageInk>(12)

    /** The ayah that was asked for is highlighted. */
    val firstMark = route.verse.takeIf { it >= 0 }
    /** Opened where the recitation is or was. */
    val listens = route.listening
    /** The ayah to begin at when it opens in Reading Mode. */
    fun readingStart(mushaf: Mushaf): Int? = if (route.reading) places.start(mushaf.text, mushaf.layout) else null
    fun heard(mushaf: Mushaf, verse: Int?) = places.saveHeard(verse?.let(mushaf.text::key))
    fun marked(mushaf: Mushaf) = places.marked(mushaf.text)
    fun mark(mushaf: Mushaf, words: MarkedWords?) = places.mark(mushaf.text, words)
    fun setOpen(isOpen: Boolean) = places.setOpen(isOpen)

    init {
        viewModelScope.launch {
            _state.value = try {
                val text = quran.text()
                val layout = quran.layout(kind)
                val madinah = if (kind.isIndoPak) null else quran.madinah()
                val faces = withContext(Dispatchers.IO) { MushafFaces(files.typeface(ContentFiles.INDOPAK), files.typeface(ContentFiles.HAFS)) }
                val page = when {
                    route.page > 0 -> route.page
                    firstMark != null && firstMark < text.verseCount -> layout.pageOfWord(text.firstWord(firstMark))
                    else -> places.page(kind)
                }
                State.Open(Mushaf(text, layout, madinah, faces, page.coerceIn(1, layout.pages)))
            } catch (stop: CancellationException) { throw stop } catch (_: Exception) { State.Missing }
        }
    }

    suspend fun search() = quran.search()
    fun inkNow(page: Int): PageInk? = inks[page]

    /** A page to draw: at once with the bundled letters, and then with the page's own. */
    suspend fun ink(mushaf: Mushaf, page: Int, show: (PageInk) -> Unit) {
        val before = inks[page]
        if (before != null) show(before)
        if (before == null || !kind.isIndoPak && before.faces.page == null) {
            val face = if (kind.isIndoPak) null else fonts.now(page)
            if (before == null) show(make(mushaf, page, face))
            if (!kind.isIndoPak && face == null) fonts.load(page)?.let { show(make(mushaf, page, it)) }
        }
    }

    private suspend fun make(mushaf: Mushaf, page: Int, face: android.graphics.Typeface?): PageInk = withContext(Dispatchers.Default) {
        PageInk.of(mushaf.layout, page, mushaf.text, mushaf.madinah, MushafFaces(mushaf.faces.indoPak, mushaf.faces.hafs, face)).also { inks.put(page, it) }
    }

    fun save(mushaf: Mushaf, page: Int) = places.savePage(kind, page, mushaf.text.key(mushaf.layout.firstVerse(page, mushaf.text)))
    fun toggle(page: Int) { places.togglePage(kind, page) }
}

/** Pages set line for line like the printed mushaf. */
@Composable
fun MushafReader(nav: NavController, model: MushafViewModel = hiltViewModel(), listen: ListenViewModel = hiltViewModel(), ear: ReadingEar = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    when (val now = state) {
        is MushafViewModel.State.Open -> BoxWithConstraints { OpenMushaf(now.mushaf, nav, model, listen, ear, isSpread = isWide && maxWidth > maxHeight && maxWidth >= 700.dp) }
        else -> Column(Modifier.fillMaxSize().background(Daura.colors.canvas)) {
            ReaderBar(model.kind.title, model.kind.detail, { nav.popBackStack() }) {}
            if (now is MushafViewModel.State.Missing) MessageState("Mushaf unavailable", "The mushaf files are missing from this build.") else LoadingState("Opening the mushaf…")
        }
    }
}

private enum class Over { Index, Search }

@Composable
private fun OpenMushaf(mushaf: MushafViewModel.Mushaf, nav: NavController, model: MushafViewModel, listen: ListenViewModel, ear: ReadingEar, isSpread: Boolean) {
    val (text, layout) = mushaf.text to mushaf.layout
    val scope = rememberCoroutineScope()
    // A wide window shows two pages at once, like the open book: the odd one on the right. A leaf is what the pager turns.
    val span = if (isSpread) 2 else 1
    fun leaf(page: Int) = (page - 1) / span
    fun pagesOf(leaf: Int) = leaf * span + 1..minOf(leaf * span + span, layout.pages)
    /** The ayah that Reading Mode begins at, marked, when the mushaf opens in it. */
    var begin by rememberSaveable { mutableStateOf(model.readingStart(mushaf)) }
    /** The page being read: of two, the first, or the one that was asked for. */
    var page by rememberSaveable { mutableIntStateOf(begin?.let { verse -> layout.pageOfWord(model.marked(mushaf)?.takeIf { it.verse == verse && !ear.isOn.value }?.let { text.wordId(verse, it.position) } ?: text.firstWord(verse)) } ?: mushaf.firstPage) }
    val pager = key(span) { rememberPagerState(leaf(page)) { leaf(layout.pages) + 1 } }
    var selected by rememberSaveable { mutableStateOf(model.firstMark) }
    var held by rememberSaveable { mutableStateOf<Int?>(null) }
    var over by rememberSaveable { mutableStateOf<Over?>(null) }
    var bars by rememberSaveable { mutableStateOf(true) }
    /** Pages turn with the reciter, until the reader turns one themselves. */
    var follows by rememberSaveable { mutableStateOf(model.listens || !listen.player.state.value.forReaders.isOn) }
    /** The page is where the user reads, and not where the reciter has brought it. */
    var reads by rememberSaveable { mutableStateOf(!model.listens) }
    val talkBack = rememberTalkBack()
    /** Reading Mode is open. */
    var reading by rememberSaveable { mutableStateOf(begin != null) }
    LaunchedEffect(Unit) { if (begin != null) listen.player.pause() }
    if (reading) { MushafReading(mushaf, model, listen, ear, page, begin, { page = it; model.save(mushaf, it) }) { pager.requestScrollToPage(leaf(page)); reads = true; reading = false; begin = null }; return }

    val recitation = listen.player.state.collectAsStateWithLifecycle()
    val ayat by listen.ayahBookmarks.collectAsStateWithLifecycle()
    val pages by model.pageBookmarks.collectAsStateWithLifecycle()
    val marked = remember(ayat) { ayat.toSet() }
    val script = model.kind.script
    val marks = remember { derivedStateOf {
        val now = recitation.value.forReaders
        val verse = now.verse
        if (verse == null) PageMarks(selected) else PageMarks(verse, if (now.position > 0) text.wordId(verse, now.position, script) else null)
    } }
    /** The page being recited, or 0. */
    val heard by remember { derivedStateOf { marks.value.word?.let(layout::pageOfWord) ?: recitation.value.forReaders.verse?.let { layout.pageOfWord(text.firstWord(it)) } ?: 0 } }
    val isOn by remember { derivedStateOf { recitation.value.forReaders.isOn } }

    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { if (leaf(page) != it) page = pagesOf(it).first } }
    LaunchedEffect(page, reads) { if (reads) model.save(mushaf, page) }
    LaunchedEffect(isOn, follows) { if (isOn && follows) reads = false }
    LaunchedEffect(pager) { snapshotFlow { pager.isScrollInProgress && !(isOn && follows) }.collect { if (it) reads = true } }
    val open = pagesOf(leaf(page))
    LaunchedEffect(pager) {
        pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) { follows = false; if (!talkBack.value) bars = false } }
    }
    LaunchedEffect(page, heard) { if (heard in open) follows = true }
    LaunchedEffect(pager, heard, follows) { if (heard > 0 && follows && pager.currentPage != leaf(heard)) pager.animateScrollToPage(leaf(heard)) }
    LaunchedEffect(isOn) { if (!isOn) follows = true }

    fun go(goal: Goal) {
        if (!isOn) selected = goal.verse.takeIf { goal.marked } else follows = leaf(goal.page) == leaf(heard)
        reads = true
        page = goal.page
        scope.launch { pager.scrollToPage(leaf(goal.page)) }
    }
    val actions = remember { object : AyahActions {
        override fun tap(verse: Int) {
            when {
                !bars && !talkBack.value -> bars = true
                recitation.value.forReaders.isOn -> { follows = true; listen.player.play(verse) }
                else -> selected = verse.takeIf { it != selected }
            }
        }
        override fun more(verse: Int) { held = verse }
    } }

    Box(Modifier.fillMaxSize().background(Daura.colors.canvas)) {
        val safe = WindowInsets.statusBars.union(WindowInsets.displayCutout).union(WindowInsets.navigationBars).asPaddingValues()
        val density = LocalDensity.current
        var topHeight by remember { mutableIntStateOf(0) }
        var footHeight by remember { mutableIntStateOf(0) }
        val shown = bars || talkBack.value
        val top by animateDpAsState(if (shown && topHeight > 0) with(density) { topHeight.toDp() } else safe.calculateTopPadding(), label = "top")
        val foot by animateDpAsState(maxOf(with(density) { footHeight.toDp() }, safe.calculateBottomPadding()), label = "foot")
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // A phone on its side: lines as wide as the screen, to scroll.
            val large = maxHeight < 480.dp && maxWidth > maxHeight
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                HorizontalPager(pager, Modifier.fillMaxSize(), reverseLayout = true, beyondViewportPageCount = 1, key = { it }) { index ->
                    val sides = safe.calculateStartPadding(LayoutDirection.Ltr) + safe.calculateEndPadding(LayoutDirection.Ltr)
                    Box {
                        if (span == 2) Paper(minOf((this@BoxWithConstraints.maxWidth - sides) / 2, (this@BoxWithConstraints.maxHeight - top - foot) * PAGE_SHAPE) * 2, Modifier.align(Alignment.Center).padding(top = top, bottom = foot))
                        Row {
                            // From the right: the higher page is on the left.
                            for (number in pagesOf(index).reversed()) Box(Modifier.weight(1f)) {
                                val ink by produceState(model.inkNow(number), number) { model.ink(mushaf, number) { value = it } }
                                val now = ink
                                if (now == null) Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                                else OnePage(
                                    now, marks, marked, actions, { bars = !bars || talkBack.value }, large, (this@BoxWithConstraints.maxWidth - sides) / span, this@BoxWithConstraints.maxHeight, top, foot,
                                    if (talkBack.value) { verse -> "Ayah ${text.key(verse)}. ${text.plain(verse)}" } else null,
                                    // The two meet at the fold.
                                    if (span == 1) Alignment.Center else if (number % 2 == 0) Alignment.CenterEnd else Alignment.CenterStart,
                                )
                            }
                        }
                        if (span == 2) Fold(Modifier.align(Alignment.Center).padding(top = top, bottom = foot))
                    }
                }
            }
        }
        AnimatedVisibility(shown, Modifier.align(Alignment.TopCenter), enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it }) {
            Box(Modifier.onSizeChanged { topHeight = it.height }) {
                val at = layout.verseAt(page, text)
                ReaderBar(text.chapterOf(at).name, if (open.first == open.last) "Page $page of ${layout.pages}" else "Pages ${open.first}–${open.last} of ${layout.pages}", { nav.popBackStack() }) {
                    MoreMenu("Search the Mushaf", Icons.Rounded.Search, text.surahOf(at), listen, nav) { over = Over.Search }
                    IndexButton { over = Over.Index }
                    IconButton({ model.toggle(page) }) {
                        if (page in pages) Icon(Icons.Rounded.Bookmark, "Remove Page Bookmark", tint = Daura.colors.goldDeep) else Icon(Icons.Rounded.BookmarkBorder, "Bookmark Page $page")
                    }
                }
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).widthIn(max = 640.dp).fillMaxWidth().onSizeChanged { footHeight = it.height }.padding(horizontal = 12.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
        ) {
            if (isOn && !follows && heard !in open) Button({ follows = true }) { Icon(Icons.Rounded.GraphicEq, null); Text("  Return to recitation") }
            val chosen = selected
            if (chosen != null && !isOn) SelectedAyah(text, chosen) { selected = null }
            if (isOn) TranslationCard(listen, text)
            if (shown) BesideReading(listen, { selected = null; reading = true }) { PlayerBar(listen, text, selected ?: layout.firstVerse(page, text), it) { selected = null; follows = true } }
            Box(Modifier.padding(bottom = safe.calculateBottomPadding() + if (shown || isOn || chosen != null) 6.dp else 0.dp))
        }
        if (shown) ReadingButton(listen, foot) { selected = null; reading = true }
    }

    held?.let { verse ->
        val on = layout.pageOfWord(text.firstWord(verse)).takeIf { it in open } ?: page
        AyahSheet(verse, text, listen, on to (on in pages), { model.toggle(on) }, onPlay = { selected = null; follows = true }) { held = null }
    }
    when (over) {
        Over.Index -> IndexSheet(text, layout, layout.verseAt(page, text), page, ayat, pages, { listen.toggleAyah(it) }, model::toggle, ::go) { over = null }
        Over.Search -> SearchSheet(text, layout, model::search, ::go) { over = null }
        null -> {}
    }
}

/** A page in the room between the bars, or larger than the screen when the phone is on its side. */
@Composable
private fun OnePage(
    ink: PageInk, marks: State<PageMarks>, bookmarked: Set<Int>, actions: AyahActions, onBlank: () -> Unit, large: Boolean, width: Dp, height: Dp, top: Dp, foot: Dp,
    describe: ((Int) -> String)?, at: Alignment = Alignment.Center,
) {
    val density = LocalDensity.current.density
    if (!large) {
        val room = height - top - foot
        // On a wide screen a page keeps the shape of a page.
        val across = min(width, room * PAGE_SHAPE)
        val geometry = remember(ink, across, room) { PageGeometry(ink, across.value * density, room.value * density, density) }
        Box(Modifier.fillMaxSize().padding(top = top, bottom = foot), at) { MushafPage(geometry, marks, bookmarked, actions = actions, onBlank = onBlank, describe = describe) }
        return
    }
    val across = min(width, 900.dp).value * density
    val geometry = remember(ink, across) { PageGeometry(ink, across, PageGeometry.tall(ink, across, density), density) }
    val scroll = rememberScrollState()
    // The line being recited stays in sight.
    val line by remember(geometry) { derivedStateOf { marks.value.word?.let(geometry::cell)?.line } }
    val above = rememberUpdatedState(with(LocalDensity.current) { top.toPx() })
    LaunchedEffect(geometry, line) { line?.let { scroll.animateScrollTo((geometry.centerOf(it) + above.value - scroll.viewportSize * 0.45f).toInt().coerceAtLeast(0)) } }
    Box(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = top, bottom = foot), Alignment.TopCenter) {
        MushafPage(geometry, marks, bookmarked, actions = actions, onBlank = onBlank, describe = describe)
    }
}

/** A page's width for its height. On a wide screen it keeps this shape. */
private const val PAGE_SHAPE = 0.74f

/** The sheet under the two pages of the open book. */
@Composable
private fun Paper(width: Dp, modifier: Modifier) = Surface(modifier.width(width).fillMaxHeight(), RoundedCornerShape(6.dp), Daura.colors.card, shadowElevation = 6.dp) {}

/** The shade where the two pages of the open book meet. */
@Composable
private fun Fold(modifier: Modifier) = Box(modifier.width(36.dp).fillMaxHeight().background(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.07f), Color.Transparent))))

/** The highlighted ayah, while nothing plays. */
@Composable
private fun SelectedAyah(text: QuranText, verse: Int, onClose: () -> Unit) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Surface(Modifier.fillMaxWidth(), shape = CircleShape, color = Daura.colors.card, shadowElevation = 3.dp) {
        Row(Modifier.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text.reference(verse), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Daura.colors.ink)
            IconButton({ scope.launch { clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText("Ayah", text.copied(verse)))) } }) { Icon(Icons.Rounded.ContentCopy, "Copy Ayah", tint = Daura.colors.green) }
            IconButton(onClose) { Icon(Icons.Rounded.Close, "Clear", tint = Daura.colors.muted) }
        }
    }
}

/** Whether the screen is explored by touch. */
@Composable
internal fun rememberTalkBack(): State<Boolean> {
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    return produceState(manager?.isTouchExplorationEnabled == true, manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { value = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        awaitDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
}
