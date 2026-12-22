package com.mujassir.daura.feature.quran

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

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

    init {
        val route = saved.toRoute<Routes.FlowingReader>()
        val (lastSurah, lastAyah) = places.flowing()
        val surah = (saved.get<Int>(SURAH) ?: route.surah).takeIf { it in 1..114 }
        val ayah = saved.get<Int>(AYAH) ?: route.ayah
        _place = MutableStateFlow(if (surah == null) Place(lastSurah.coerceIn(1, 114), lastAyah) else Place(surah, ayah))
        place = _place
        reached(_place.value.surah, _place.value.ayah)
    }

    /** Another place, which is the reading place at once, also when nobody scrolls. */
    fun open(surah: Int, ayah: Int = 1) {
        if (surah !in 1..114) return
        _place.value = Place(surah, ayah)
        reached(surah, ayah)
    }

    /** An ayah came to the top. */
    fun reached(surah: Int, ayah: Int) {
        saved[SURAH] = surah
        saved[AYAH] = maxOf(1, ayah)
        places.saveFlowing(surah, maxOf(1, ayah))
    }

    suspend fun search() = quran.search()
    suspend fun loadMadinah() { if (_madinah.value == null) _madinah.value = MadinahSet(quran.madinah(), quran.layout(MushafKind.Madinah), fonts) }

    fun writtenNow(surah: Int, translation: Translation): Written = texts.now(surah, translation.id)?.let(Written::Ready) ?: Written.Loading
    suspend fun written(surah: Int, translation: Translation): Written = try { Written.Ready(texts.surah(surah, translation.id)) } catch (_: IOException) { Written.Failed }

    private companion object { const val SURAH = "shown.surah"; const val AYAH = "shown.ayah" }
}

private enum class Shown { Index, Search, Options, Translations }

/** One surah, ayah by ayah, with its translation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlowingReader(nav: NavController, model: FlowingViewModel = hiltViewModel(), listen: ListenViewModel = hiltViewModel()) {
    val quran by model.text.collectAsStateWithLifecycle()
    val place by model.place.collectAsStateWithLifecycle()
    val text = quran
    if (text == null) { LoadingState("Opening the Qur'an…", Modifier.background(Daura.colors.canvas)); return }
    val chapter = text.chapter(place.surah)!!
    val font = LocalArabicFont.current
    if (font == ArabicFont.Madinah) LaunchedEffect(Unit) { model.loadMadinah() }

    val selected = rememberSaveable { mutableStateOf<Int?>(null) }
    val follows = rememberSaveable { mutableStateOf(true) }

    // A new list for each place that is opened; the same one through a rotation.
    key(place) {
        val list = rememberLazyListState(if (place.ayah > 1) place.ayah else 0)
        Surah(text, chapter, list, selected, follows, nav, model, listen, font)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Surah(
    text: QuranText, chapter: Chapter, list: LazyListState, selection: MutableState<Int?>, following: MutableState<Boolean>, nav: NavController, model: FlowingViewModel,
    listen: ListenViewModel, font: ArabicFont,
) {
    var selected by selection
    /** The list goes with the reciter, until the reader scrolls it. */
    var follows by following
    val scope = rememberCoroutineScope()
    val listening by listen.listening.collectAsStateWithLifecycle()
    val bookmarks by listen.ayahBookmarks.collectAsStateWithLifecycle()
    val madinah by model.madinah.collectAsStateWithLifecycle()
    var held by rememberSaveable { mutableStateOf<Int?>(null) }
    var shown by rememberSaveable { mutableStateOf<Shown?>(null) }
    var tries by rememberSaveable { mutableIntStateOf(0) }

    val recitation = listen.player.state.collectAsStateWithLifecycle()
    val heard by remember { derivedStateOf { recitation.value.forReaders.verse } }
    val isOn by remember { derivedStateOf { recitation.value.forReaders.isOn } }
    val top by remember { derivedStateOf { list.firstVisibleItemIndex.coerceAtMost(chapter.ayat) } }
    val written by produceState(model.writtenNow(chapter.id, listening.translation), listening.translation, listening.isShown, tries) {
        value = model.writtenNow(chapter.id, listening.translation)
        if (listening.isShown && value !is Written.Ready) value = model.written(chapter.id, listening.translation)
    }

    LaunchedEffect(list) { snapshotFlow { top }.collectLatest { delay(300); model.reached(chapter.id, it) } }
    // The list follows the reciter, also into the next surah, until the reader scrolls away.
    LaunchedEffect(list) { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) follows = false } }
    fun inSight(verse: Int) = list.layoutInfo.visibleItemsInfo.any { it.index == verse - chapter.firstVerse + 1 }
    LaunchedEffect(heard, isOn) { if (!isOn || heard?.let(::inSight) == true) follows = true }
    LaunchedEffect(heard, follows) {
        val verse = heard ?: return@LaunchedEffect
        if (!follows) return@LaunchedEffect
        if (text.surahOf(verse) != chapter.id) model.open(text.surahOf(verse), text.ayahOf(verse))
        // The first ayah is shown with the surah's card, if it fits.
        else if (!(text.ayahOf(verse) == 1 && top == 0 && inSight(verse))) list.animateScrollToItem(text.ayahOf(verse))
    }

    fun go(goal: Goal) {
        if (isOn) follows = false
        val ayah = text.ayahOf(goal.verse)
        if (text.surahOf(goal.verse) != chapter.id) { selected = null; model.open(text.surahOf(goal.verse), ayah) }
        else scope.launch { list.scrollToItem(if (ayah == 1 && !goal.marked) 0 else ayah) }
        if (goal.marked && !isOn) selected = goal.verse
    }

    val start = selected?.takeIf { text.surahOf(it) == chapter.id } ?: (chapter.firstVerse + maxOf(top, 1) - 1)
    var foot by remember { mutableIntStateOf(0) }
    Scaffold(
        topBar = {
            ReaderBar(chapter.name, if (top > 0) "Ayah $top" else chapter.meaning, { nav.popBackStack() }) {
                MoreMenu("Search the Qur'an", chapter.id, listen, nav) { shown = Shown.Search }
                IndexButton { shown = Shown.Index }
                IconButton({ shown = Shown.Options }) { Icon(Icons.Rounded.TextFields, "Reading options") }
            }
        },
        containerColor = Daura.colors.canvas,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = with(LocalDensity.current) { foot.toDp() } + 12.dp)) {
                item(contentType = "card") {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        SurahCard(chapter, Modifier.widthIn(max = WIDTH).padding(16.dp))
                        if (listening.isShown && written is Written.Failed) {
                            Text("The translation needs internet the first time.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
                            TextButton({ tries++ }) { Text("Try Again") }
                        }
                    }
                }
                items(chapter.ayat, { it + 1 }, { "ayah" }) { index ->
                    val verse = chapter.firstVerse + index
                    AyahRow(
                        verse, text, listening, written, font, madinah, verse in bookmarks, verse == selected && !isOn, recitation,
                        onTap = {
                            if (isOn) { follows = true; listen.player.play(verse) } else selected = verse.takeIf { it != selected }
                        },
                        onHold = { held = verse },
                    )
                }
                item(contentType = "foot") {
                    Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp)) {
                        text.chapter(chapter.id - 1)?.let { before ->
                            OutlinedButton({ if (isOn) follows = false; model.open(before.id) }, Modifier.weight(1f)) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Previous surah"); Text(before.name, Modifier.padding(start = 8.dp))
                            }
                        }
                        text.chapter(chapter.id + 1)?.let { next ->
                            Button({ if (isOn) follows = false; model.open(next.id) }, Modifier.weight(1f)) {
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
                PlayerBar(listen, text, start) { selected = null; follows = true }
            }
        }
    }

    held?.let { verse -> AyahSheet(verse, text, listen, canShare = true, onPlay = { selected = null; follows = true }) { held = null } }
    when (shown) {
        Shown.Index -> IndexSheet(text, null, chapter.firstVerse + maxOf(top, 1) - 1, 0, bookmarks, emptyList(), { listen.toggleAyah(it) }, {}, ::go) { shown = null }
        Shown.Search -> SearchSheet(text, null, model::search, ::go) { shown = null }
        Shown.Options -> OptionsSheet(listen, listening, font, { shown = Shown.Translations }, { kind -> shown = null; nav.navigate(Routes.Mushaf(kind.key, verse = chapter.firstVerse)) }) { shown = null }
        Shown.Translations -> TranslationSheet(listen) { shown = null }
        null -> {}
    }
}

/** The text's widest, for tablets. */
private val WIDTH = 720.dp

@Composable
private fun SurahCard(chapter: Chapter, modifier: Modifier) {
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
private fun AyahRow(
    verse: Int, text: QuranText, listening: Listening, written: Written, font: ArabicFont, madinah: MadinahSet?, marked: Boolean, selected: Boolean, recitation: State<Recitation>,
    onTap: () -> Unit, onHold: () -> Unit,
) {
    val colors = Daura.colors
    val ayah = text.ayahOf(verse)
    // Each row looks only for itself, so that a new word touches one row.
    val heard by remember(verse) { derivedStateOf { recitation.value.forReaders.verse == verse } }
    val translating by remember(verse) { derivedStateOf { recitation.value.forReaders.let { it.verse == verse && it.translating } } }
    val position = remember(verse) { derivedStateOf { recitation.value.forReaders.let { if (it.verse == verse) it.position else 0 } } }
    val tint = when { heard -> colors.gold.copy(alpha = 0.10f); selected -> colors.gold.copy(alpha = 0.14f); ayah % 2 == 0 -> colors.stripe; else -> Color.Transparent }
    Box(
        Modifier.fillMaxWidth().background(tint)
            .combinedClickable(onLongClickLabel = "More for this ayah", onLongClick = onHold, onClickLabel = "Choose", onClick = onTap)
            .semantics { if (selected) stateDescription = "Chosen" },
        Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = WIDTH).fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AyahNumber(ayah)
                if (marked) Icon(Icons.Rounded.Bookmark, "Bookmarked", tint = colors.gold)
            }
            val size = listening.arabicSize.sp
            val family = bundledFamily(font)
            val faces = rememberFaces(verse, text, madinah.takeIf { font == ArabicFont.Madinah })
            val set = remember(verse, font, size, madinah, faces) { setAyah(verse, text, font, size, family, madinah, faces) }
            AyahText(set, size, text, position, Modifier.semantics { contentDescription = text.plain(verse) })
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionsSheet(listen: ListenViewModel, listening: Listening, font: ArabicFont, onTranslations: () -> Unit, onMushaf: (MushafKind) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onClose, containerColor = Daura.colors.canvas) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            SheetTitle("Reading options")
            OptionRow(Modifier.toggleable(listening.isShown, role = Role.Switch) { listen.player.showTranslation(it) }) {
                Text("Show Translation", Modifier.weight(1f), color = Daura.colors.ink)
                Switch(listening.isShown, null)
            }
            OptionRow(Modifier.clickable(role = Role.Button, onClick = onTranslations)) {
                Text("${listening.translation.language} · ${listening.translation.translator}", Modifier.weight(1f), color = Daura.colors.ink)
                Icon(Icons.Rounded.UnfoldMore, "Change", tint = Daura.colors.muted)
            }
            OptionTitle("Arabic Size · ${listening.arabicSize}")
            Slider(
                listening.arabicSize.toFloat(), { listen.setArabicSize(it.toInt()) }, Modifier.padding(horizontal = 20.dp).semantics { contentDescription = "Arabic size" },
                valueRange = ListenViewModel.SIZES.first.toFloat()..ListenViewModel.SIZES.last.toFloat(),
            )
            OptionTitle("Arabic Font")
            for (choice in ArabicFont.entries) OptionRow(Modifier.selectable(choice == font, role = Role.RadioButton) { listen.setFont(choice.key) }) {
                Column(Modifier.weight(1f)) {
                    Text(choice.title, color = Daura.colors.ink)
                    Text(choice.detail, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                }
                if (choice == font) Icon(Icons.Rounded.Check, null, tint = Daura.colors.green)
            }
            OptionTitle("Open in Mushaf")
            for (kind in MushafKind.entries) OptionRow(Modifier.clickable(role = Role.Button) { onMushaf(kind) }) {
                Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = Daura.colors.green)
                Text(kind.title, color = Daura.colors.ink)
            }
        }
    }
}

@Composable
private fun OptionTitle(title: String) = Text(title, Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = Daura.colors.green)

@Composable
private fun OptionRow(modifier: Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) =
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically, content)

