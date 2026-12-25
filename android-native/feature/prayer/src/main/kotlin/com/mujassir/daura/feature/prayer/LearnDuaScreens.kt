package com.mujassir.daura.feature.prayer

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.audio.arabic.ArabicPlayer
import com.mujassir.daura.core.content.prayer.DuaVoice
import com.mujassir.daura.core.content.prayer.LearnBook
import com.mujassir.daura.core.content.prayer.LearnDua
import com.mujassir.daura.core.content.prayer.LearnDuas
import com.mujassir.daura.core.content.prayer.SalahLanguage
import com.mujassir.daura.core.content.prayer.SalahRead
import com.mujassir.daura.core.content.prayer.SalahText
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Badge
import com.mujassir.daura.core.design.ConfirmDialog
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.HeroCard
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.Routes
import kotlinx.coroutines.launch

// Duas, in the look of Learn Salah: sets of a few duas, and each dua on a page of its own with its sound, its meaning and where
// it is from. Hadith is a second book on the same screens. A child's view keeps the earlier list (DuasScreen) for now, and Ask AI opens a dua there.

/** The menu with the options that every screen has. [first] and [last]: the screen's own entries. */
@Composable
private fun DuaMenu(model: LearnBookModel, first: @Composable (close: () -> Unit) -> Unit = {}, last: @Composable (close: () -> Unit) -> Unit = {}) {
    var isOpen by remember { mutableStateOf(false) }
    var reciters by rememberSaveable { mutableStateOf(false) }
    val options by model.options.collectAsStateWithLifecycle()
    val close = { isOpen = false }
    Box {
        IconButton({ isOpen = true }) { Icon(Icons.Rounded.MoreVert, "More") }
        DropdownMenu(isOpen, close) {
            first(close)
            MenuTitle("Meanings")
            for (one in SalahLanguage.entries) DropdownMenuItem({ Text(one.title) }, { model.choose(one); close() }, leadingIcon = { RadioButton(options.language == one, null) })
            HorizontalDivider(color = Daura.colors.line)
            Toggle("Pronunciation", options.pronunciation, model::pronunciation)
            if (model.book == LearnBook.Duas) DropdownMenuItem({ Column { Text("Reciter"); Text(Reciter.find(options.reciter).name, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted) } }, { close(); reciters = true })
            HorizontalDivider(color = Daura.colors.line)
            MenuTitle(if (model.book == LearnBook.Duas) "Voice for hadith duas" else "Voice")
            for (one in DuaVoice.entries) DropdownMenuItem({ Text(one.detail) }, { model.choose(one); close() }, leadingIcon = { RadioButton(options.voice == one, null) })
            last(close)
        }
    }
    if (reciters) ReciterSheet(options.reciter, model::choose) { reciters = false }
}

@Composable
private fun MenuTitle(text: String) = Text(text, Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { heading() }, style = MaterialTheme.typography.labelMedium, color = Daura.colors.muted)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReciterSheet(chosen: Int, onChoose: (Reciter) -> Unit, onClose: () -> Unit) = ModalBottomSheet(onClose, containerColor = Daura.colors.canvas) {
    Text("Reciter", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        items(Reciter.all, { it.id }) { one ->
            Row(Modifier.fillMaxWidth().selectable(one.id == chosen, role = Role.RadioButton) { onChoose(one); onClose() }.heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(one.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(one.style, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                }
                if (one.id == chosen) Icon(Icons.Rounded.Check, null, tint = Daura.colors.green)
            }
        }
    }
}

@Composable
private fun DuaCard(dua: LearnDua, duas: LearnDuas, language: SalahLanguage, read: SalahRead, current: String?, book: LearnBook, modifier: Modifier, onOpen: () -> Unit) =
    ListCard(duas.number(dua), dua.title, language, dua.source[0] + if (book == LearnBook.Hadith) " · ${dua.strength}" else "", dua.id in read.topics, dua.id == current, modifier, onOpen = onOpen)

private fun LearnBook.route(id: String, quranOnly: Boolean = false): Any = if (this == LearnBook.Duas) Routes.LearnDua(id, quranOnly) else Routes.OneHadith(id)

// The sets

@Composable
fun LearnDuasScreen(onBack: () -> Unit, onOpen: (Any) -> Unit, model: LearnBookModel = hiltViewModel<LearnDuaModel>()) {
    val duas by model.duas.collectAsStateWithLifecycle()
    val options by model.options.collectAsStateWithLifecycle()
    val read by model.read.collectAsStateWithLifecycle()
    val last by model.last.collectAsStateWithLifecycle()
    val showsCover by model.showsCover.collectAsStateWithLifecycle()
    val library = model.library
    val sitta = library?.state?.collectAsStateWithLifecycle()?.value
    var query by rememberSaveable { mutableStateOf("") }
    /** The search is behind a button, beside the tabs of Hadith and the heading of Duas. The field opens at the top. */
    var searches by rememberSaveable { mutableStateOf(false) }
    // Hadith opens at Day to Day every time.
    var tab by rememberSaveable { mutableStateOf(HadithTab.Day) }
    var asksReset by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val book = model.book
    val closeSearch = { query = ""; searches = false }
    BackHandler(searches) { closeSearch() }
    // The six books come in the background, so that they are there when the other tab is opened.
    LaunchedEffect(library) { library?.prepare(inBackground = true) }
    // Whoever comes to the tab wants the books: try again what did not work in the background.
    LaunchedEffect(tab) { if (tab == HadithTab.Sitta) library?.prepare() }
    DauraScreen(book.title, onBack, {
        DuaMenu(model, last = { close ->
            if (read.topics.isNotEmpty()) {
                HorizontalDivider(color = Daura.colors.line)
                DropdownMenuItem({ Text("Start Again", color = Daura.colors.red) }, { close(); asksReset = true })
            }
        })
    }, widest = Dp.Infinity) { padding ->
        val duas = duas ?: return@DauraScreen LoadingState("Opening the ${model.book.many}…")
        val current = remember(duas, last, read) { duas.current(last, read) }
        val isDaily = tab == HadithTab.Day || library == null || sitta == null
        val found = remember(duas, query, isDaily) { if (query.isBlank() || !isDaily) null else duas.find(query) }
        val foundInBooks = if (isDaily) null else foundHadith(library, sitta, query)
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            // Stays in place while the results scroll.
            if (searches) LearnSearchField(query, if (isDaily) "Search ${book.many}" else "Search the six books", Modifier.widthIn(max = 1180.dp).padding(horizontal = 16.dp, vertical = 4.dp), { query = it }, closeSearch)
            if (found?.isEmpty() == true) return@Column MessageState("No results for “${query.trim()}”", "Check the spelling, or try another word.", icon = Icons.Rounded.Search)
            BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
                val columns = (maxWidth / 320.dp).toInt().coerceIn(1, 3)
                LazyColumn(Modifier.widthIn(max = 1180.dp), list, PaddingValues(16.dp, 12.dp, 16.dp, padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (found != null) return@LazyColumn cards(found, columns) { dua, modifier -> DuaCard(dua, duas, options.language, read, null, book, modifier) { onOpen(book.route(dua.id)) } }
                    if (!searches) {
                        if (showsCover) item("cover") { Cover(duas, options, read, book, model::closeCover) }
                        if (library != null) item("tabs") {
                            Row(Modifier.widthIn(max = 580.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                                HadithTabs(tab) { chosen ->
                                    tab = chosen
                                    // The books, or how far their download is, come into view below the card.
                                    if (chosen == HadithTab.Sitta && showsCover) scope.launch { list.animateScrollToItem(1) }
                                }
                                SearchButton { searches = true }
                            }
                        }
                        else duas.next(last, read)?.let { dua -> item("next") { GoOn(dua.title, "${book.one} ${duas.number(dua)}", options.language, last.isEmpty()) { onOpen(book.route(dua.id)) } } }
                    }
                    if (!isDaily) return@LazyColumn sihahSitta(sitta, query, foundInBooks, options.language, columns, library::prepare, onOpen)
                    item("title") {
                        Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                // The tab says it already for Hadith.
                                if (library == null) Text(book.heading, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text("${duas.sets.size} sets · ${duas.duas.size} ${book.many} · ${duas.duas.count { it.id in read.topics }} read", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                            }
                            if (library == null && !searches) SearchButton { searches = true }
                        }
                    }
                    cards(duas.sets.map { it.id } + if (book == LearnBook.Duas) listOf(LearnDuas.QURAN) else emptyList(), columns) { set, modifier ->
                        val all = duas.of(set)
                        val done = all.count { it.id in read.topics }.takeIf { set != LearnDuas.QURAN } ?: 0
                        val isBegun = done in 1 until all.size
                        ListCard(
                            if (set == LearnDuas.QURAN) "" else "${duas.sets.indexOfFirst { it.id == set } + 1}", duas.name(set), options.language,
                            "${all.size} ${book.many}" + if (set == LearnDuas.QURAN) " from the sets above" else if (isBegun) " · $done read" else "",
                            done == all.size, current?.set == set, modifier, if (isBegun) done.toFloat() / all.size else null, if (set == LearnDuas.QURAN) Icons.AutoMirrored.Rounded.MenuBook else null,
                        ) { onOpen(if (book == LearnBook.Duas) Routes.LearnDuaSet(set) else Routes.HadithSet(set)) }
                    }
                    item("source") { Text(book.footer, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted) }
                }
            }
        }
    }
    if (asksReset) ConfirmDialog("Start the ${book.many} again?", "All ${book.many} are marked as not read.", "Start Again", { asksReset = false; model.startAgain() }, { asksReset = false })
}

@Composable
private fun Cover(duas: LearnDuas, options: DuaOptions, read: SalahRead, book: LearnBook, onClose: () -> Unit) = HeroCard {
    // Beside the source, where the cross covers none of the Arabic.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Qur’an, ${duas.cover.source}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.88f))
        IconButton(onClose, colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White)) {
            Box(Modifier.size(32.dp).background(Color.White.copy(alpha = 0.16f), CircleShape), Alignment.Center) { Icon(Icons.Rounded.Close, "Close Qur’an card", Modifier.size(18.dp)) }
        }
    }
    ArabicText(duas.cover.ar, size = 26.sp, color = Color.White)
    if (options.pronunciation) Text(duas.cover.tr, Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = Color.White.copy(alpha = 0.88f))
    SalahRichText(duas.cover.meaning, options.language, color = Color.White, ruling = null)
    ReadBar(duas.duas.count { it.id in read.topics }, duas.duas.size, book.many)
}

// A set

@Composable
fun LearnDuaSetScreen(set: String, onBack: () -> Unit, onOpen: (Any) -> Unit, model: LearnBookModel = hiltViewModel<LearnDuaModel>()) {
    val duas by model.duas.collectAsStateWithLifecycle()
    val options by model.options.collectAsStateWithLifecycle()
    val read by model.read.collectAsStateWithLifecycle()
    val last by model.last.collectAsStateWithLifecycle()
    val shown = remember(duas, set) { duas?.of(set).orEmpty() }
    val done = shown.count { it.id in read.topics }
    DauraScreen(if (set == LearnDuas.QURAN) "From the Qur’an" else duas?.name(set)?.en.orEmpty(), onBack, {
        DuaMenu(model, { close ->
            val isRead = done == shown.size
            DropdownMenuItem({ Text(if (isRead) "Mark All as Not Read" else "Mark All as Read") }, { model.mark(shown.map { it.id }, !isRead); close() })
        })
    }, widest = Dp.Infinity) { padding ->
        val duas = duas ?: return@DauraScreen LoadingState("Opening the ${model.book.many}…")
        val current = remember(duas, last, read) { duas.current(last, read)?.id }
        BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
            val columns = (maxWidth / 320.dp).toInt().coerceIn(1, 3)
            LazyColumn(
                Modifier.widthIn(max = 1180.dp), contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 4.dp, 16.dp, padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item("name") {
                    HeroCard {
                        SalahRichText(duas.name(set), options.language, Modifier.padding(vertical = 4.dp).semantics { heading() }, SalahSize.Title, Color.White, null)
                        Text((if (model.book == LearnBook.Duas) count(shown.size, "dua") else "${shown.size} hadith") + " · $done read", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.88f))
                    }
                }
                cards(shown, columns) { dua, modifier -> DuaCard(dua, duas, options.language, read, current, model.book, modifier) { onOpen(model.book.route(dua.id, set == LearnDuas.QURAN)) } }
            }
        }
    }
}

// A dua

/** The duas side by side: a swipe or the buttons turn to the next and the previous one, also into another set. */
@Composable
fun LearnDuaScreen(id: String, quranOnly: Boolean, onBack: () -> Unit, model: LearnBookModel = hiltViewModel<LearnDuaModel>()) {
    val duas by model.duas.collectAsStateWithLifecycle()
    val shown = duas ?: return DauraScreen("", onBack) { LoadingState("Opening the ${model.book.one.lowercase()}…") }
    Pages(shown, remember(shown, quranOnly) { if (quranOnly) shown.of(LearnDuas.QURAN) else shown.duas }, id, onBack, model)
}

@Composable
private fun Pages(library: LearnDuas, duas: List<LearnDua>, id: String, onBack: () -> Unit, model: LearnBookModel) {
    val options by model.options.collectAsStateWithLifecycle()
    val read by model.read.collectAsStateWithLifecycle()
    val sound by model.player.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val pager = rememberPagerState(remember(duas, id) { duas.indexOfFirst { it.id == id }.coerceAtLeast(0) }) { duas.size }
    val dua = duas[pager.currentPage]
    /** The dua that a swipe came to rest on before. */
    var settled by rememberSaveable { mutableIntStateOf(pager.settledPage) }
    LaunchedEffect(pager.settledPage) {
        if (pager.settledPage != settled) model.player.stop()
        // Going on from a dua marks it as read, by swipe as by button.
        if (pager.settledPage > settled) model.mark(listOf(duas[settled].id), true)
        settled = pager.settledPage
        model.open(duas[settled].id)
    }
    LifecycleStartEffect(model.player) { onStopOrDispose { model.player.stop() } }
    sound.error?.let { AlertDialog(model.player::seen, title = { Text("Can’t Play") }, text = { Text(it) }, confirmButton = { TextButton(model.player::seen) { Text("OK") } }) }

    val isEnd = pager.currentPage == duas.lastIndex
    DauraScreen(library.name(dua.set).en, onBack, {
        DuaMenu(model, { close ->
            val isRead = dua.id in read.topics
            DropdownMenuItem({ Text(if (isRead) "Mark as Not Read" else "Mark as Read") }, { model.mark(listOf(dua.id), !isRead); close() })
            DropdownMenuItem({ Text("Copy") }, { close(); scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(dua.title.en, dua.shared(options.language)))) } })
            DropdownMenuItem({ Text("Share") }, { close(); shareText(context, dua.shared(options.language)) })
            HorizontalDivider(color = Daura.colors.line)
        })
    }, {
        Box(Modifier.fillMaxWidth().background(Daura.colors.canvas).navigationBarsPadding(), Alignment.Center) {
            Row(Modifier.widthIn(max = 720.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
                OutlinedButton({ scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = pager.currentPage > 0) { Text("Previous", textAlign = TextAlign.Center) }
                Button({ if (isEnd) { model.mark(listOf(dua.id), true); onBack() } else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text(if (isEnd) "Finish" else "Next ${model.book.one}", textAlign = TextAlign.Center)
                }
            }
        }
    }, widest = Dp.Infinity) { padding ->
        HorizontalPager(pager, Modifier.fillMaxSize().padding(padding), key = { duas[it].id }) { index ->
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
                SelectionContainer(Modifier.widthIn(max = 720.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
                    duas[index].let { DuaPage(it, library.number(it), options, it.id in read.topics, sound, model.player, model.book) }
                }
            }
        }
    }
}

@Composable
private fun DuaPage(dua: LearnDua, number: String, options: DuaOptions, isRead: Boolean, sound: ArabicPlayer.State, player: ArabicPlayer, book: LearnBook) {
    val language = options.language
    val items = remember(dua, options.voice) { dua.lines.indices.map { ArabicPlayer.Item(dua.itemId(it), dua.sound(it, options.voice, book)) } }
    val isPlaying = items.any { it.id == sound.current }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DauraCard(padding = 12.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Number(number, modifier = Modifier.clearAndSetSemantics {})
                SalahRichText(dua.title, language, Modifier.weight(1f).semantics { heading() }, SalahSize.Title)
                if (isRead) Badge("Read")
                IconButton({ if (isPlaying) player.stop() else player.playAll(items) }, Modifier.size(48.dp), colors = IconButtonDefaults.filledIconButtonColors()) {
                    if (isPlaying && sound.isLoading) CircularProgressIndicator(Modifier.size(22.dp), MaterialTheme.colorScheme.onPrimary, 2.dp)
                    else Icon(if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, if (isPlaying) "Stop" else "Play ${dua.title.en}")
                }
            }
            if (dua.`when`.en != dua.title.en) {
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Daura.colors.line)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (book == LearnBook.Duas) Icons.Rounded.Schedule else Icons.Rounded.Person, null, Modifier.size(20.dp), tint = Daura.colors.goldDeep)
                    SalahRichText(dua.`when`, language, Modifier.weight(1f), SalahSize.Small, Daura.colors.muted)
                }
            }
        }
        dua.lines.forEachIndexed { index, line -> Words(line, dua.lines.size > 1, options, sound.current == items[index].id) { player.toggle(items[index]) } }
        Reference(dua, language)
        Text(if (dua.quran == null) "Read by ${options.voice.title}, a computer voice from the UAE." else "Recited by ${Reciter.find(options.reciter).name}.",
            Modifier.padding(horizontal = 14.dp), style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
    }
}

/** A part of the dua. Where there are several, each can be heard by itself. */
@Composable
private fun Words(line: LearnDua.Line, isPart: Boolean, options: DuaOptions, isCurrent: Boolean, onPlay: () -> Unit) =
    DauraCard(Modifier.border(if (isCurrent) 2.dp else 1.dp, if (isCurrent) Daura.colors.green else Daura.colors.gold.copy(alpha = 0.35f), MaterialTheme.shapes.large), padding = 14.dp) {
        if (isPart || line.times != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { line.who?.let { SalahRichText(it, options.language, size = SalahSize.Small, color = Daura.colors.goldDeep, weight = FontWeight.SemiBold) } }
            line.times?.let { Badge("$it times", Daura.colors.goldDeep) }
            if (isPart) IconButton(onPlay) {
                if (isCurrent) Icon(Icons.Rounded.GraphicEq, "Stop", tint = Daura.colors.green) else Icon(Icons.AutoMirrored.Rounded.VolumeUp, "Play ${line.tr}", tint = Daura.colors.muted)
            }
        }
        ArabicText(line.ar, size = 25.sp)
        if (options.pronunciation) Text(line.tr, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = Daura.colors.goldDeep)
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Daura.colors.line)
        SalahRichText(line.meaning, options.language)
    }

@Composable
private fun Reference(dua: LearnDua, language: SalahLanguage) = DauraCard(padding = 14.dp) {
    InDirection(language) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val places = dua.sources(language)
            val hadith = if (dua.quran == null) places else places.drop(1)
            val grades = dua.judged(language)
            SalahRichText(SalahText("Reference", "سند", "Reference"), language, Modifier.semantics { heading() }, SalahSize.Small, Daura.colors.green, weight = FontWeight.SemiBold)
            if (dua.quran != null) Fact(SalahText("Qur’an", "قرآن", "Quran"), places[0], language)
            if (hadith.isNotEmpty()) Fact(SalahText("Hadith", "حدیث", "Hadees"), hadith.joinToString("\n"), language)
            val grade = SalahText("Grade", "درجہ", "Darja")
            if (grades.isNotEmpty()) Fact(grade, grades.joinToString("\n") { (who, how) -> "$who: $how" }, language)
            else if (dua.isInSahihCollection) Fact(grade, SalahText("In a collection of sahih hadith", "صحیح احادیث کے مجموعے میں ہے", "Sahih ahadees ke majmue mein hai")[language], language)
            dua.note?.let { Fact(SalahText("Note", "وضاحت", "Wazahat"), it[language], language) }
        }
    }
}

@Composable
private fun ColumnScope.Fact(title: SalahText, text: String, language: SalahLanguage) = Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp)) {
    SalahRichText(title, language, Modifier.sizeIn(minWidth = 64.dp).weight(0.24f).alignByBaseline(), SalahSize.Small, Daura.colors.muted)
    SalahRichText(SalahText(text, text, text), language, Modifier.weight(0.76f).alignByBaseline(), SalahSize.Small)
}
