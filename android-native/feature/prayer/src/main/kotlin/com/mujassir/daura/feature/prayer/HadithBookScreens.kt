package com.mujassir.daura.feature.prayer

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.content.hadith.HadithBook
import com.mujassir.daura.core.content.hadith.HadithChapter
import com.mujassir.daura.core.content.hadith.HadithEntry
import com.mujassir.daura.core.content.hadith.HadithLibrary
import com.mujassir.daura.core.content.hadith.HadithText
import com.mujassir.daura.core.content.prayer.SalahLanguage
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.data.settings.SupportLanguages
import com.mujassir.daura.core.data.settings.setting
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.HadithGrade
import com.mujassir.daura.core.design.HeroCard
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.Nastaliq
import com.mujassir.daura.core.design.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.NumberFormat
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The six hadith books in Learn: the second tab of Hadith (LearnDuaScreens.kt), a book's chapters, and a chapter to read. The same
// as the iPhone app's `HadithBookViews.swift`.

/** The tabs of Hadith. */
internal enum class HadithTab(val title: String) { Day("Day to Day"), Sitta("Sihah Sitta") }

@Composable
internal fun RowScope.HadithTabs(tab: HadithTab, onChoose: (HadithTab) -> Unit) =
    Row(Modifier.weight(1f).background(Daura.colors.muted.copy(alpha = 0.14f), CircleShape).padding(4.dp).selectableGroup(), Arrangement.spacedBy(4.dp)) {
        for (one in HadithTab.entries) Box(
            Modifier.weight(1f).clip(CircleShape).background(if (tab == one) Daura.colors.greenDeep else Color.Transparent).selectable(tab == one, role = Role.Tab) { onChoose(one) }.heightIn(min = 48.dp).padding(horizontal = 8.dp),
            Alignment.Center,
        ) { Text(one.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = if (tab == one) Color.White else Daura.colors.ink) }
    }

@Composable
internal fun SearchButton(onOpen: () -> Unit) = IconButton(onOpen, Modifier.size(56.dp).background(Daura.colors.muted.copy(alpha = 0.14f), CircleShape)) { Icon(Icons.Rounded.Search, "Search") }

/** The search of Hadith and Duas. It opens with the keyboard; the cross clears it and closes it. */
@Composable
internal fun LearnSearchField(query: String, prompt: String, modifier: Modifier, onChange: (String) -> Unit, onClose: () -> Unit) {
    val keyboard = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { keyboard.requestFocus() }
    val back = Daura.colors.muted.copy(alpha = 0.14f)
    TextField(
        query, onChange, modifier.fillMaxWidth().focusRequester(keyboard), placeholder = { Text(prompt) }, singleLine = true, shape = CircleShape,
        leadingIcon = { Icon(Icons.Rounded.Search, null) }, trailingIcon = { IconButton(onClose) { Icon(Icons.Rounded.Close, "Close search") } },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), keyboardActions = KeyboardActions { focus.clearFocus() },
        colors = TextFieldDefaults.colors(focusedContainerColor = back, unfocusedContainerColor = back, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
    )
}

/** What a book and a chapter need. */
@HiltViewModel
class HadithBooksModel @Inject constructor(val library: HadithLibrary, private val settings: AppSettings, private val support: SupportLanguages) : ViewModel() {
    private fun language(key: String) = SalahLanguage.of(key.ifEmpty { support.now.key })
    val language: StateFlow<SalahLanguage> = settings.flow(Settings.hadithLanguage).map(::language).stateIn(viewModelScope, SharingStarted.Eagerly, language(settings[Settings.hadithLanguage]))
    /** The hadith last read in the books. 0: none. */
    val last: StateFlow<Int> = settings.flow(LAST).stateIn(viewModelScope, SharingStarted.Eagerly, settings[LAST])

    // The app can open again at a chapter.
    init { library.prepare() }

    fun choose(language: SalahLanguage) { settings[Settings.hadithLanguage] = language.key; support.chose(language.key) }
    fun read(hadith: Int) { settings[LAST] = hadith }
    private companion object { val LAST = setting("hadith.books.last", 0) }
}

private fun whole(number: Int) = NumberFormat.getIntegerInstance().format(number)
private fun percent(share: Float?) = "${((share ?: 0f) * 100).toInt()}%"

// The six books

/** What the search of the books found for [query]. null while it looks. */
@Composable
internal fun foundHadith(library: HadithLibrary, state: HadithLibrary.State, query: String): List<HadithEntry>? {
    val wanted = query.trim()
    val found by produceState<Pair<String, List<HadithEntry>>?>(null, wanted, state.canSearch, state.text) {
        if (wanted.isEmpty()) return@produceState
        kotlinx.coroutines.delay(250)
        value = wanted to library.find(wanted)
    }
    return found?.takeIf { it.first == wanted }?.second
}

/** What is under the tab "Sihah Sitta": a loader until the books are here, then the books, or what the search found. */
internal fun LazyListScope.sihahSitta(state: HadithLibrary.State, query: String, found: List<HadithEntry>?, language: SalahLanguage, columns: Int, onRetry: () -> Unit, onOpen: (Any) -> Unit) {
    val text = state.text ?: return item("loader") { Loader(state, onRetry) }
    if (query.isNotBlank()) return results(text, state, query.trim(), found, language, onOpen)
    cards(text.books, columns) { book, modifier -> BookCard(book, text.chapters(book).size, modifier) { onOpen(Routes.HadithBook(book.id)) } }
    state.indexing?.let { share ->
        item("indexing") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Small("Getting the search ready, ${percent(share)}. You can read already.")
            }
        }
    }
    item("grades") { Small("Each hadith shows its number and its grade. The books of Nasa’i, Abu Dawud, Tirmidhi and Ibn Majah also have weak hadith, which are marked.") }
}

private fun LazyListScope.results(text: HadithText, state: HadithLibrary.State, wanted: String, found: List<HadithEntry>?, language: SalahLanguage, onOpen: (Any) -> Unit) {
    if (!state.canSearch && found.isNullOrEmpty()) return item("not-yet") {
        DauraCard(padding = 20.dp) {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                Bar(state.indexing ?: 0f)
                Text("Getting the search ready, ${percent(state.indexing)}", style = MaterialTheme.typography.bodyMedium)
                Small("This is done once. Until then, find a hadith by its number, such as “Bukhari 52”.", TextAlign.Center)
            }
        }
    }
    if (found == null) return item("searching") { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator() } }
    if (found.isEmpty()) return item("none") { MessageState("No results for “$wanted”", "Check the spelling, or try another word.", Modifier.fillParentMaxHeight(0.6f), Icons.Rounded.Search) }
    item("count") { Small(if (found.size == 100) "The best 100 hadith" else "${found.size} hadith") }
    itemsIndexed(found, { _, entry -> "hadith-${entry.id}" }) { _, entry ->
        DauraCard(Modifier.semantics(mergeDescendants = true) {}, { text.chapterOf(entry.id)?.let { onOpen(Routes.HadithChapter(it.id, entry.id)) } }, 14.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Named(entry)
                val urdu = entry.hadith.ur
                if (language == SalahLanguage.Urdu && urdu != null) Nastaliq(urdu, Modifier.fillMaxWidth(), MaterialTheme.typography.bodyMedium, maxLines = 3)
                else Text(entry.hadith.en.ifEmpty { entry.hadith.ar }, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Small(text: String, align: TextAlign = TextAlign.Start) = Text(text, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted, textAlign = align)

@Composable
private fun Bar(share: Float) = LinearProgressIndicator({ share }, Modifier.fillMaxWidth(), Daura.colors.gold, Daura.colors.line, drawStopIndicator = {})

@Composable
private fun Loader(state: HadithLibrary.State, onRetry: () -> Unit) = DauraCard(padding = 20.dp) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        val error = state.error
        Icon(if (error != null) Icons.Rounded.WifiOff else Icons.AutoMirrored.Rounded.LibraryBooks, null, Modifier.size(40.dp), Daura.colors.goldDeep)
        if (error != null) {
            Text(error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Button(onRetry) { Text("Try Again") }
        } else {
            val share = state.progress ?: 0f
            val isLoading = share > 0 && share < 1
            Text(if (share < 1) "Downloading the six books" else "Opening the books", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (isLoading) Bar(share) else CircularProgressIndicator()
            Small(if (isLoading) "${percent(share)} of ${HadithLibrary.MEGABYTES} MB" else "${HadithLibrary.MEGABYTES} MB, only once")
            Small("After this they open without internet. You can go on reading Day to Day meanwhile.", TextAlign.Center)
        }
    }
}

@Composable
private fun BookCard(book: HadithBook, chapters: Int, modifier: Modifier, onOpen: () -> Unit) = DauraCard(modifier.semantics(mergeDescendants = true) {}, onOpen, 14.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Number("${book.id}", modifier = Modifier.clearAndSetSemantics {})
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(book.en, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Nastaliq(book.ur, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.green, maxLines = 1)
            }
            Small("$chapters chapters · ${whole(book.count)} hadith")
        }
        Chevron()
    }
}

/** Its name and its grade. */
@Composable
private fun Named(entry: HadithEntry, more: @Composable () -> Unit = {}) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(entry.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
    entry.hadith.strength?.let { HadithGrade(it.title, it.ordinal) }
    more()
}

/** Until the books are open: the app was started again at a book, or its file is gone. */
@Composable
private fun Opening(state: HadithLibrary.State, padding: PaddingValues, onRetry: () -> Unit) =
    if (state.error == null && state.progress == null) LoadingState("Opening the books…") else Box(Modifier.padding(padding).padding(16.dp).widthIn(max = 520.dp)) { Loader(state, onRetry) }

// A book

@Composable
fun HadithBookScreen(id: Int, onBack: () -> Unit, onOpen: (Any) -> Unit, model: HadithBooksModel = hiltViewModel()) {
    val state by model.library.state.collectAsStateWithLifecycle()
    val last by model.last.collectAsStateWithLifecycle()
    val text = state.text
    val book = text?.book(id)
    DauraScreen(book?.short.orEmpty(), onBack, widest = Dp.Infinity) { padding ->
        if (text == null || book == null) return@DauraScreen Opening(state, padding, model.library::prepare)
        val chapters = remember(text, book) { text.chapters(book) }
        val current = if (last > 0) text.chapterOf(last)?.id else null
        BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
            val columns = (maxWidth / 320.dp).toInt().coerceIn(1, 3)
            LazyColumn(Modifier.widthIn(max = 1180.dp), contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 4.dp, 16.dp, padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item("name") {
                    HeroCard(Modifier.semantics(mergeDescendants = true) {}) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(book.en, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Nastaliq(book.ur, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1)
                        }
                        Text("${chapters.size} chapters · ${whole(book.count)} hadith", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.88f))
                    }
                }
                cards(chapters, columns) { chapter, modifier -> ChapterCard(chapter, chapter.id == current, modifier) { onOpen(Routes.HadithChapter(chapter.id)) } }
            }
        }
    }
}

@Composable
private fun ChapterCard(chapter: HadithChapter, isCurrent: Boolean, modifier: Modifier, onOpen: () -> Unit) = DauraCard(modifier.semantics(mergeDescendants = true) {}, onOpen, 14.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (chapter.number.toIntOrNull() != null) Number(chapter.number, isCurrent)
        else Box(Modifier.size(40.dp).background(if (isCurrent) Color(0xFF835D18) else Daura.colors.gold.copy(alpha = 0.14f), MaterialTheme.shapes.medium), Alignment.Center) {
            Icon(Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(20.dp), if (isCurrent) Color.White else Daura.colors.goldDeep)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(chapter.en, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Small("${chapter.count} hadith · ${chapter.span}") }
                if (chapter.ar.isNotEmpty()) ArabicLabel(chapter.ar, Modifier.weight(1.2f, fill = false), 17.sp, Daura.colors.green)
            }
        }
        Chevron()
    }
}

// A chapter

/** [hadith]: the one to begin at. 0: the first. */
@Composable
fun HadithChapterScreen(id: Int, hadith: Int, onBack: () -> Unit, model: HadithBooksModel = hiltViewModel()) {
    val state by model.library.state.collectAsStateWithLifecycle()
    val language by model.language.collectAsStateWithLifecycle()
    val text = state.text
    val chapter = text?.chapter(id)
    val entries by produceState<List<HadithEntry>?>(null, text, id) {
        if (text != null && chapter != null) value = withContext(Dispatchers.IO) { runCatching { text.entries(chapter) }.getOrDefault(emptyList()) }
    }
    DauraScreen(chapter?.en.orEmpty(), onBack, { Languages(language, model::choose) }, widest = Dp.Infinity) { padding ->
        if (text == null) return@DauraScreen Opening(state, padding, model.library::prepare)
        val all = entries ?: return@DauraScreen LoadingState("Opening the chapter…")
        if (all.isEmpty()) return@DauraScreen MessageState("This chapter could not be opened", "Please try another one.", icon = Icons.AutoMirrored.Rounded.MenuBook)
        val list = rememberLazyListState((hadith - all[0].id).coerceIn(0, all.lastIndex))
        LaunchedEffect(list, all) {
            model.read(all[list.firstVisibleItemIndex].id)
            snapshotFlow { list.firstVisibleItemIndex }.drop(1).collect { model.read(all[it].id) }
        }
        Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 760.dp), list, PaddingValues(16.dp, padding.calculateTopPadding() + 8.dp, 16.dp, padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(all, { _, entry -> entry.id }) { index, entry ->
                    // The heading once, over the first hadith under it.
                    HadithCard(entry, language, index == 0 || all[index - 1].hadith.ce != entry.hadith.ce)
                }
            }
        }
    }
}

@Composable
private fun Languages(language: SalahLanguage, onChoose: (SalahLanguage) -> Unit) = Box {
    var isOpen by remember { mutableStateOf(false) }
    IconButton({ isOpen = true }) { Icon(Icons.Rounded.MoreVert, "More") }
    DropdownMenu(isOpen, { isOpen = false }) {
        Text("Meanings", Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { heading() }, style = MaterialTheme.typography.labelMedium, color = Daura.colors.muted)
        // The books have no Roman Urdu: whoever chose it reads them in English.
        for (one in listOf(SalahLanguage.English, SalahLanguage.Urdu)) DropdownMenuItem({ Text(one.title) }, { isOpen = false; onChoose(one) }, leadingIcon = { RadioButton((language == SalahLanguage.Urdu) == (one == SalahLanguage.Urdu), null) })
    }
}

@Composable
private fun HadithCard(entry: HadithEntry, language: SalahLanguage, showsHeading: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val hadith = entry.hadith
    var showsGrades by rememberSaveable(entry.id) { mutableStateOf(false) }
    if (showsHeading) (hadith.ce ?: hadith.ca)?.let {
        Text(it, Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(top = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
    }
    DauraCard {
        Named(entry) { Share(entry, language) }
        if (hadith.ar.isNotEmpty()) ArabicText(hadith.ar, Modifier.padding(top = 4.dp), 23.sp)
        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Daura.colors.line)
        val urdu = hadith.ur
        if (language == SalahLanguage.Urdu && urdu != null) Nastaliq(urdu, Modifier.fillMaxWidth(), MaterialTheme.typography.bodyLarge)
        else {
            if (language == SalahLanguage.Urdu) Small("No Urdu for this hadith yet.")
            Text(hadith.en.ifEmpty { "No English for this hadith." }, style = MaterialTheme.typography.bodyLarge, color = if (hadith.en.isEmpty()) Daura.colors.muted else Daura.colors.ink)
        }
        val grades = hadith.g.orEmpty()
        if (grades.isEmpty()) return@DauraCard
        val first = "${grades[0][1]}, by ${grades[0][0]}"
        if (grades.size == 1) Box(Modifier.padding(top = 10.dp)) { Small(first) }
        else {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp).clip(MaterialTheme.shapes.small).clickable(onClickLabel = if (showsGrades) "Show fewer grades" else "Show all grades") { showsGrades = !showsGrades }.heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Small(first) }
                Icon(if (showsGrades) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = Daura.colors.muted)
            }
            if (showsGrades) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { for ((who, how) in grades) Small("$how: $who") }
        }
    }
}

@Composable
private fun Share(entry: HadithEntry, language: SalahLanguage) = Box {
    var isOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    IconButton({ isOpen = true }) { Icon(Icons.Rounded.MoreVert, "Copy or share ${entry.name}", tint = Daura.colors.muted) }
    DropdownMenu(isOpen, { isOpen = false }) {
        DropdownMenuItem({ Text("Copy") }, { isOpen = false; scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(entry.name, entry.shared(language)))) } })
        DropdownMenuItem({ Text("Share") }, { isOpen = false; shareText(context, entry.shared(language)) })
    }
}
