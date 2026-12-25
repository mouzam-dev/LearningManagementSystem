package com.mujassir.daura.feature.quran

import androidx.compose.runtime.DisposableEffect
import com.mujassir.daura.core.content.quran.MarkedWords
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.onPlaced
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import androidx.navigation.toRoute
import com.mujassir.daura.core.audio.Recitation
import com.mujassir.daura.core.content.quran.Chapter
import com.mujassir.daura.core.content.quran.MadinahFonts
import com.mujassir.daura.core.content.quran.MushafKind
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.content.quran.ReadingPlaces
import com.mujassir.daura.core.content.quran.Script
import com.mujassir.daura.core.content.quran.Translation
import com.mujassir.daura.core.content.quran.TranslationTexts
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.AyahNumber
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.HeroCard
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.LocalArabicFont
import com.mujassir.daura.core.design.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

/** The written translation of a surah. */
sealed interface Written {
    data object Loading : Written
    data object Failed : Written
    data class Ready(val ayat: List<String>) : Written
}

@HiltViewModel
class FlowingViewModel @Inject constructor(
    private val saved: SavedStateHandle, private val quran: QuranContent, private val texts: TranslationTexts, private val fonts: MadinahFonts, private val places: ReadingPlaces,
) : ViewModel() {
    val text: StateFlow<QuranText?> = flow { emit(quran.text()) }.stateIn(viewModelScope, SharingStarted.Eagerly, quran.textNow)
    private val _madinah = MutableStateFlow<MadinahSet?>(null)
    val madinah: StateFlow<MadinahSet?> = _madinah

    /** The surah shown and the ayah it opens at: 0 is the top, with the surah's card. */
    data class Place(val surah: Int, val ayah: Int)
    private val _place: MutableStateFlow<Place>
    val place: StateFlow<Place>
    /** Opened where the recitation is or was. */
    val listens: Boolean
    private val route = saved.toRoute<Routes.FlowingReader>()
    /** The ayah to begin at when it opens in Reading Mode. */
    fun readingStart(text: QuranText): Int? = if (route.reading) places.start(text) else null
    fun heard(text: QuranText, verse: Int?) = places.saveHeard(verse?.let(text::key))
    fun marked(text: QuranText) = places.marked(text)
    fun mark(text: QuranText, words: MarkedWords?) = places.mark(text, words)
    fun setOpen(isOpen: Boolean) = places.setOpen(isOpen)

    init {
        val (lastSurah, lastAyah) = places.flowing()
        val surah = (saved.get<Int>(SURAH) ?: route.surah).takeIf { it in 1..114 }
        val ayah = saved.get<Int>(AYAH) ?: route.ayah
        _place = MutableStateFlow(if (surah == null) Place(lastSurah.coerceIn(1, 114), lastAyah) else Place(surah, ayah))
        place = _place
        listens = route.listening
        reached(_place.value.surah, _place.value.ayah, reads = !listens)
    }

    /** Another place, which is the reading place at once, also when nobody scrolls. [reads]: not when the reciter went there. */
    fun open(surah: Int, ayah: Int = 1, reads: Boolean = true) {
        if (surah !in 1..114) return
        _place.value = Place(surah, ayah)
        reached(surah, ayah, reads)
    }

    /** An ayah came to the top. */
    fun reached(surah: Int, ayah: Int, reads: Boolean = true) {
        saved[SURAH] = surah
        saved[AYAH] = maxOf(1, ayah)
        if (reads) places.saveFlowing(surah, maxOf(1, ayah))
    }

    suspend fun loadMadinah() { if (_madinah.value == null) _madinah.value = MadinahSet(quran.madinah(), quran.layout(MushafKind.Madinah), fonts) }

    fun writtenNow(surah: Int, translation: Translation): Written = texts.now(surah, translation.id)?.let(Written::Ready) ?: Written.Loading
    suspend fun written(surah: Int, translation: Translation): Written = try { Written.Ready(texts.surah(surah, translation.id)) } catch (_: IOException) { Written.Failed }

    private companion object { const val SURAH = "shown.surah"; const val AYAH = "shown.ayah" }
}

/** One surah, ayah by ayah, with its translation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlowingReader(nav: NavController, model: FlowingViewModel = hiltViewModel(), listen: ListenViewModel = hiltViewModel(), tajweed: TajweedViewModel = hiltViewModel(), ear: ReadingEar = hiltViewModel()) {
    val quran by model.text.collectAsStateWithLifecycle()
    val place by model.place.collectAsStateWithLifecycle()
    val text = quran
    if (text == null) { LoadingState("Opening the Qur'an…", Modifier.background(Daura.colors.canvas)); return }
    val chapter = text.chapter(place.surah)!!
    val font = LocalArabicFont.current
    if (font == ArabicFont.Madinah) LaunchedEffect(Unit) { model.loadMadinah() }

    val selected = rememberSaveable { mutableStateOf<Int?>(null) }
    // Opened to read while something plays elsewhere, it stays where it is.
    val follows = rememberSaveable { mutableStateOf(model.listens || !listen.player.state.value.forReaders.isOn) }
    /** The page is where the user reads, and not where the reciter has brought it. */
    val reads = rememberSaveable { mutableStateOf(!model.listens) }
    // Out here they stay open when the text is set in another way.
    var sizing by rememberSaveable { mutableStateOf(false) }
    /** The ayah that Reading Mode has come to, while it is open. */
    var reading by rememberSaveable { mutableStateOf(model.readingStart(text)) }
    var fromCard by rememberSaveable { mutableStateOf(reading?.let { text.ayahOf(it) == 1 } == true) }
    /** It opened in Reading Mode, which has no player, and marks the ayah it begins at. */
    var opened by rememberSaveable { mutableStateOf(reading != null) }
    LaunchedEffect(Unit) { if (opened) listen.player.pause() }
    /** Where it stopped, until the list is there. */
    var left by remember { mutableStateOf<ReadingLeft?>(null) }

    val listening by listen.listening.collectAsStateWithLifecycle()
    val madinah by model.madinah.collectAsStateWithLifecycle()
    val coloured = tajweed.isOn.collectAsStateWithLifecycle().value && TajweedLetters.covers(font)
    BoxWithConstraints(Modifier.background(Daura.colors.canvas)) {
        val setting = rememberSetting(listening, font, madinah, coloured, min(maxWidth, WIDTH) - 32.dp)
        key(place) {
            /** The ayah at the top, which stays there when the text is set in another way. */
            val current = rememberSaveable { mutableIntStateOf(place.ayah) }
            val verse = reading
            // It takes the whole window, which on a tablet is wider: it may not depend on the rows for this width.
            if (verse != null) {
                val letters = tajweed.rememberLetters(coloured).takeIf { coloured }
                val profile by tajweed.profile.collectAsStateWithLifecycle()
                FlowingReading(
                    text, verse, atCard = fromCard && text.ayahOf(verse) == 1, marked = opened, model, listen, ear, font, madinah, letters, remember(profile) { TajweedLook(profile) },
                    onPlace = { reading = it; model.reached(text.surahOf(it), text.ayahOf(it)) },
                ) { at ->
                    reading = null
                    opened = false
                    reads.value = true
                    left = at
                    val end = at?.verse ?: verse
                    val ayah = text.ayahOf(end)
                    if (text.surahOf(end) == chapter.id) { current.intValue = ayah; model.reached(chapter.id, ayah) } else model.open(text.surahOf(end), ayah)
                }
            } else {
                val rows = rememberRows(chapter, text, setting, madinah)
                if (rows == null) LoadingState("Opening ${chapter.name}…")
                // A new list for each place that is opened and each setting of the text; the same one through a rotation if it can be.
                else key(rows.setting?.toString()) {
                    val list = left?.takeIf { text.surahOf(it.verse) == chapter.id }.let { at ->
                        // To the very line where Reading Mode stopped, or to the start of an ayah.
                        rememberLazyListState(if (at == null) rows.rowOf(current.intValue) else if (at.word == 0) 0 else rows.rowOf(at.verse, at.word) ?: 0, at?.into ?: 0)
                    }
                    LaunchedEffect(list) { left = null }
                    Surah(text, chapter, rows, list, current, selected, follows, reads, onLook = { sizing = true }, onRead = { fromCard = list.firstVisibleItemIndex == 0; reading = it }, nav, model, listen, tajweed, font)
                }
            }
        }
    }
    if (sizing) ViewOptionsSheet(listen, listening) { sizing = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Surah(
    text: QuranText, chapter: Chapter, rows: FlowingRows, list: LazyListState, current: MutableIntState, selection: MutableState<Int?>, following: MutableState<Boolean>, reading: MutableState<Boolean>, onLook: () -> Unit, onRead: (Int) -> Unit, nav: NavController, model: FlowingViewModel,
    listen: ListenViewModel, tajweed: TajweedViewModel, font: ArabicFont,
) {
    var selected by selection
    /** The list goes with the reciter, until the reader scrolls it. */
    var follows by following
    var reads by reading
    val scope = rememberCoroutineScope()
    val listening by listen.listening.collectAsStateWithLifecycle()
    val bookmarks by listen.ayahBookmarks.collectAsStateWithLifecycle()
    val madinah by model.madinah.collectAsStateWithLifecycle()
    var held by rememberSaveable { mutableStateOf<Int?>(null) }
    var ruled by rememberSaveable { mutableStateOf<Int?>(null) }
    val coloured = tajweed.isOn.collectAsStateWithLifecycle().value && TajweedLetters.covers(font)
    val profile by tajweed.profile.collectAsStateWithLifecycle()
    val letters = tajweed.rememberLetters(coloured).takeIf { coloured }
    val look = remember(profile) { TajweedLook(profile) }
    var tries by rememberSaveable { mutableIntStateOf(0) }

    val recitation = listen.player.state.collectAsStateWithLifecycle()
    val heard by remember { derivedStateOf { recitation.value.forReaders.verse } }
    val isOn by remember { derivedStateOf { recitation.value.forReaders.isOn } }
    val top by remember { derivedStateOf { rows.ayahAt(list.firstVisibleItemIndex) } }
    val written by produceState(model.writtenNow(chapter.id, listening.translation), listening.translation, listening.isShown, tries) {
        value = model.writtenNow(chapter.id, listening.translation)
        if (listening.isShown && value !is Written.Ready) value = model.written(chapter.id, listening.translation)
    }

    LaunchedEffect(list) { snapshotFlow { top }.collectLatest { current.intValue = it; delay(300); model.reached(chapter.id, it, reads) } }
    LaunchedEffect(isOn, follows) { if (isOn && follows) reads = false }
    LaunchedEffect(list) { snapshotFlow { list.isScrollInProgress && !(isOn && follows) }.collect { if (it) { reads = true; model.reached(chapter.id, top) } } }
    // The list follows the reciter, also into the next surah, until the reader scrolls away.
    LaunchedEffect(list) { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) { follows = false; model.heard(text, null) } } }
    fun inSight(verse: Int) = list.layoutInfo.visibleItemsInfo.any { rows.has(it.index, verse) }
    LaunchedEffect(heard, isOn) { if (!isOn || heard?.let(::inSight) == true) follows = true }
    // The running text goes line by line, as an ayah may be longer than the screen.
    val heardRow by remember { derivedStateOf { recitation.value.forReaders.let { now -> now.verse?.let { rows.rowOf(it, maxOf(1, text.wordAt(it, now.position, rows.setting?.script ?: Script.IndoPak))) } } } }
    LaunchedEffect(heard, heardRow, follows) {
        val verse = heard ?: return@LaunchedEffect
        if (!follows) return@LaunchedEffect
        if (text.surahOf(verse) != chapter.id) model.open(text.surahOf(verse), text.ayahOf(verse), reads = false)
        // The first row is shown with the surah's card, if it fits.
        else heardRow?.let { row -> if (!(row == 1 && list.firstVisibleItemIndex == 0 && inSight(verse))) list.animateScrollToItem(row) }
    }

    fun read() = onRead(chapter.firstVerse + maxOf(top, 1) - 1)
    val start = selected?.takeIf { text.surahOf(it) == chapter.id } ?: (chapter.firstVerse + maxOf(top, 1) - 1)
    var foot by remember { mutableIntStateOf(0) }
    Scaffold(
        topBar = {
            SurahBar(chapter, top, { nav.popBackStack() }) {
                MoreMenu(
                    "View Options", Icons.Rounded.FormatSize, chapter.id, listen, nav,
                    colours = Colours(coloured, tajweed::turn).takeIf { TajweedLetters.covers(font) } ?: Colours(false, null),
                ) { onLook() }
             }
        },
        containerColor = Daura.colors.canvas,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = with(LocalDensity.current) { foot.toDp() } + 12.dp)) {
                item(contentType = "card") {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        SurahCard(chapter, Modifier.widthIn(max = WIDTH).padding(16.dp))
                        if (listening.isShown && rows.lines == null && written is Written.Failed) {
                            Text("The translation needs internet the first time.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
                            TextButton({ tries++ }) { Text("Try Again") }
                        }
                    }
                }
                fun choose(verse: Int) { if (isOn) { follows = true; listen.player.play(verse) } else selected = verse.takeIf { it != selected } }
                if (rows.lines != null) items(rows.lines, { it.words.first().id }, { "line" }) { line ->
                    LineRow(line, rows.setting!!, listening.look.factor, text, selected.takeIf { !isOn }, bookmarks, recitation, letters, look, onTap = ::choose, onHold = { held = it })
                } else items(chapter.ayat, { it + 1 }, { "ayah" }) { index ->
                    val verse = chapter.firstVerse + index
                    AyahRow(
                        verse, text, listening, written, font, madinah, verse in bookmarks, verse == selected && !isOn, recitation, letters, look,
                        onTap = { choose(verse) },
                        onHold = { held = verse },
                    )
                }
                item(contentType = "foot") {
                    Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp)) {
                        text.chapter(chapter.id - 1)?.let { before ->
                            OutlinedButton({ if (isOn) follows = false; reads = true; model.open(before.id) }, Modifier.weight(1f)) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Previous surah"); Text(before.name, Modifier.padding(start = 8.dp))
                            }
                        }
                        text.chapter(chapter.id + 1)?.let { next ->
                            Button({ if (isOn) follows = false; reads = true; model.open(next.id) }, Modifier.weight(1f)) {
                                Text(next.name, Modifier.padding(end = 8.dp)); Icon(Icons.AutoMirrored.Rounded.ArrowForward, "Next surah")
                            }
                        }
                    }
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).widthIn(max = 640.dp).fillMaxWidth().onSizeChanged { foot = it.height }.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
            ) {
                if (isOn && !follows) Button({ follows = true }) { Icon(Icons.Rounded.GraphicEq, null); Text("  Return to recitation") }
                BesideReading(listen, ::read) { PlayerBar(listen, text, start, it) { selected = null; follows = true } }
            }
            ReadingButton(listen, with(LocalDensity.current) { foot.toDp() }, ::read)
        }
    }

    held?.let { verse -> AyahSheet(verse, text, listen, canShare = true, onRules = if (letters == null) null else ({ ruled = verse }), onPlay = { selected = null; follows = true }) { held = null } }
    if (letters != null) ruled?.let { TajweedAyahSheet(it, text, letters, font, profile) { ruled = null } }
}

/** The text's widest, for tablets. */
internal val WIDTH = 720.dp

@Composable
internal fun SurahCard(chapter: Chapter, modifier: Modifier) {
    val font = LocalArabicFont.current
    HeroCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(chapter.meaning, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("Surah ${chapter.id} · ${chapter.ayat} ayat", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
            }
            ArabicLabel(chapter.arabic, size = 30.sp, color = Color.White, font = ArabicFont.System)
        }
        // Al-Fatihah has it as its first ayah, and At-Tawbah has none.
        if (chapter.id != 1 && chapter.id != 9) ArabicLabel(font.bismillah, Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp), size = 26.sp, color = Color.White)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AyahRow(
    verse: Int, text: QuranText, listening: Listening, written: Written, font: ArabicFont, madinah: MadinahSet?, marked: Boolean, selected: Boolean, recitation: State<Recitation>,
    /** null: not coloured. */ letters: TajweedLetters?, look: TajweedLook,
    /** Both null where a tap is for the page. */ onTap: (() -> Unit)?, onHold: (() -> Unit)?,
) {
    val colors = Daura.colors
    val ayah = text.ayahOf(verse)
    // Each row looks only for itself, so that a new word touches one row.
    val heard by remember(verse) { derivedStateOf { recitation.value.forReaders.verse == verse } }
    val translating by remember(verse) { derivedStateOf { recitation.value.forReaders.let { it.verse == verse && it.translating } } }
    val position = remember(verse) { derivedStateOf { recitation.value.forReaders.let { if (it.verse == verse) it.position else 0 } } }
    val mark = LocalReadingMark.current
    val tint = when { heard && mark == null -> colors.gold.copy(alpha = 0.10f); selected -> colors.gold.copy(alpha = 0.14f); ayah % 2 == 0 -> colors.stripe; else -> Color.Transparent }
    Box(
        Modifier.fillMaxWidth().background(tint)
            .then(if (onTap == null) Modifier else Modifier.combinedClickable(onLongClickLabel = "More for this ayah", onLongClick = onHold, onClickLabel = "Choose", onClick = onTap))
            .semantics { if (selected) stateDescription = "Chosen" },
        Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = WIDTH).fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(8.dp)) {
            val size = listening.arabicSize.sp
            // The number and the bookmark stand in the corner, beside the Arabic.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (listening.look.numbers || marked) Column(Modifier.padding(top = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                    if (listening.look.numbers) AyahNumber(ayah)
                    if (marked) Icon(Icons.Rounded.Bookmark, "Bookmarked", tint = colors.gold)
                }
                Box(Modifier.weight(1f).then(if (mark != null && heard) Modifier.onPlaced { mark.arabic = it.size.height } else Modifier)) {
            /** For a finger held on a word in Reading Mode. */
            val read = if (mark == null) null else remember(verse, font, letters != null, madinah != null) { ReadText(if (font == ArabicFont.IndoPak) Script.IndoPak else if (font == ArabicFont.Madinah && (letters != null || madinah != null)) Script.Madinah else Script.Uthmani) }
            if (read != null) DisposableEffect(read) { mark!!.texts[verse] = read; onDispose { if (mark.texts[verse] === read) mark.texts.remove(verse) } }
            val said = Modifier.semantics { contentDescription = text.plain(verse) }.then(if (read == null) Modifier else Modifier.onPlaced { read.at = it })
            if (letters != null) {
                val words = remember(verse, letters, font) { (text.firstWord(verse)..text.lastWord(verse)).mapNotNull { letters.word(it, font) } }
                val script = if (font == ArabicFont.IndoPak) Script.IndoPak else Script.Madinah
                InkText(words, letters, look, size, said, factor = listening.look.factor, read = read) { position.value.takeIf { it > 0 }?.let { text.wordAt(verse, it, script) - 1 } }
            } else {
                val family = bundledFamily(font)
                val faces = rememberFaces(verse, text, madinah.takeIf { font == ArabicFont.Madinah })
                val set = remember(verse, font, size, madinah, faces, listening.look.factor, colors) { setAyah(verse, text, font, size, family, madinah, faces, listening.look.factor, colors.goldDeep) }
                AyahText(set, size, text, position, said, read)
            }
                }
            }
            if (listening.isShown) when (written) {
                is Written.Ready -> written.ayat.getOrNull(ayah - 1)?.let { TranslationText(it, listening.translation, if (translating) colors.green else colors.muted) }
                Written.Loading -> Placeholder(text.words(verse).size)
                Written.Failed -> {}
            }
        }
    }
}

/** Grey lines about as long as the translation will be. */
@Composable
private fun Placeholder(words: Int) {
    val lines = (words / 4).coerceIn(1, 12)
    Column(Modifier.fillMaxWidth().semantics { contentDescription = "Loading the translation" }, Arrangement.spacedBy(8.dp)) {
        repeat(lines) { Box(Modifier.fillMaxWidth(if (it == lines - 1) 0.6f else 1f).height(12.dp).background(Daura.colors.line, RoundedCornerShape(6.dp))) }
    }
}
