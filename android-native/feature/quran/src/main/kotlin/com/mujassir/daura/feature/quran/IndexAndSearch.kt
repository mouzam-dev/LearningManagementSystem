package com.mujassir.daura.feature.quran

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mujassir.daura.core.content.quran.MushafLayout
import com.mujassir.daura.core.content.quran.QuranSearch
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Somewhere to go in a reader: an ayah, and on a mushaf the page. [marked]: the ayah is highlighted there. */
data class Goal(val verse: Int, val page: Int = 0, val marked: Boolean = false)

private fun MushafLayout?.pageOf(verse: Int, text: QuranText) = this?.pageOfWord(text.firstWord(verse)) ?: 0

/** Surahs, juz and bookmarks. [layout]: null in the flowing reader, which has no pages. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IndexSheet(
    text: QuranText, layout: MushafLayout?, /** The verse at the top, or the page's first. */ at: Int, page: Int, ayat: List<Int>, pages: List<Int>,
    onToggleAyah: (Int) -> Unit, onTogglePage: (Int) -> Unit, onGo: (Goal) -> Unit, onClose: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val messages = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val go = { goal: Goal -> onGo(goal); onClose() }
    val removed = { again: () -> Unit ->
        scope.launch {
            messages.currentSnackbarData?.dismiss()
            if (messages.showSnackbar("Bookmark removed", "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) again()
        }
        Unit
    }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Daura.colors.canvas) {
        Box(Modifier.fillMaxHeight(0.9f)) {
            Column {
                PrimaryTabRow(tab, containerColor = Daura.colors.canvas) {
                    listOf("Surahs", "Juz", "Bookmarks").forEachIndexed { index, title -> Tab(tab == index, { tab = index }, text = { Text(title) }) }
                }
                when (tab) {
                    0 -> {
                        val here = text.surahOf(at) - 1
                        LazyColumn(state = rememberLazyListState((here - 2).coerceAtLeast(0))) {
                            items(text.chapters, { it.id }) { chapter ->
                                val first = layout?.pageOfSurah(chapter.id) ?: 0
                                IndexRow("${chapter.id}. ${chapter.name}", "${chapter.meaning} · ${chapter.ayat} ayat", first, first == page || layout == null && chapter.id == here + 1, chapter.arabic) { go(Goal(chapter.firstVerse, first)) }
                            }
                            item { Credit(layout) }
                        }
                    }
                    1 -> LazyColumn(state = rememberLazyListState((text.juzOf(at) - 3).coerceAtLeast(0))) {
                        items(text.juz, { it.number }) { juz ->
                            val first = layout.pageOf(juz.verse, text)
                            IndexRow("Juz ${juz.number}", text.reference(juz.verse), first, first == page || layout == null && juz.number == text.juzOf(at)) { go(Goal(juz.verse, first)) }
                        }
                    }
                    else -> if (ayat.isEmpty() && (pages.isEmpty() || layout == null)) {
                        MessageState(
                            "No bookmarks",
                            if (layout == null) "Touch and hold any ayah to bookmark it." else "Touch and hold any word to bookmark its ayah or page, or tap the bookmark button.", icon = Icons.Rounded.BookmarkBorder,
                        )
                    } else LazyColumn(contentPadding = PaddingValues(bottom = 72.dp)) {
                        if (ayat.isNotEmpty()) item { Heading("Ayat") }
                        items(ayat, { "a$it" }) { verse ->
                            Removable({ onToggleAyah(verse); removed { onToggleAyah(verse) } }) {
                                val on = layout.pageOf(verse, text)
                                IndexRow(text.reference(verse), text.chapterOf(verse).meaning, on, on == page && layout != null) { go(Goal(verse, on, marked = true)) }
                            }
                        }
                        if (layout != null && pages.isNotEmpty()) {
                            item { Heading("Pages") }
                            items(pages, { "p$it" }) { number ->
                                Removable({ onTogglePage(number); removed { onTogglePage(number) } }) {
                                    val verse = layout.verseAt(number, text)
                                    IndexRow("Page $number", text.reference(verse), number, number == page) { go(Goal(verse, number)) }
                                }
                            }
                        }
                    }
                }
            }
            SnackbarHost(messages, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun Credit(layout: MushafLayout?) = Note(
    if (layout?.kind?.isIndoPak != false) "Page layouts and Indo-Pak text from the Quranic Universal Library (qul.tarteel.ai)."
    else "The King Fahd Complex's Madinah Mushaf, with its page layout and lettering from Quran.com.",
)

@Composable
private fun Heading(title: String) = Text(title, Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = Daura.colors.green)

@Composable
private fun IndexRow(title: String, detail: String, page: Int, isHere: Boolean, arabic: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 6.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (isHere) FontWeight.Bold else FontWeight.Medium, color = if (isHere) Daura.colors.green else Daura.colors.ink)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
        }
        if (arabic != null) ArabicLabel(arabic, size = 18.sp, font = ArabicFont.System)
        if (page > 0) Text("$page", style = MaterialTheme.typography.bodyMedium, fontWeight = if (isHere) FontWeight.Bold else FontWeight.Normal, color = if (isHere) Daura.colors.green else Daura.colors.muted)
    }
}

/** A row that is swiped away. */
@Composable
internal fun Removable(onRemove: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state, enableDismissFromStartToEnd = false, gesturesEnabled = enabled,
        modifier = Modifier.semantics(mergeDescendants = true) { if (enabled) customActions = listOf(CustomAccessibilityAction("Remove") { onRemove(); true }) },
        onDismiss = { if (it == SwipeToDismissBoxValue.EndToStart) onRemove() },
        backgroundContent = {
            Box(Modifier.fillMaxSize().background(Daura.colors.red.copy(alpha = 0.16f)).padding(horizontal = 24.dp), contentAlignment = Alignment.CenterEnd) { Icon(Icons.Rounded.Delete, null, tint = Daura.colors.red) }
        },
    ) { Box(Modifier.fillMaxWidth().background(Daura.colors.canvas)) { content() } }
}

/** Offline search in a reader: a place by its name or number, or ayat by their Arabic words. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchSheet(text: QuranText, layout: MushafLayout?, search: suspend () -> QuranSearch, onGo: (Goal) -> Unit, onClose: () -> Unit) {
    class Found(val query: String, val jumps: List<QuranSearch.Jump>, val ayat: List<Int>)

    var query by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<Found?>(null) }
    LaunchedEffect(query) {
        if (query.isBlank()) { found = null; return@LaunchedEffect }
        delay(200)
        val typed = query
        val index = search()
        found = withContext(Dispatchers.Default) { Found(typed, index.jumps(typed, layout?.pages ?: 0), index.ayat(typed)) }
    }
    val go = { goal: Goal -> onGo(goal); onClose() }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Daura.colors.canvas) {
        Column(Modifier.fillMaxHeight(0.92f).imePadding()) {
            SheetTitle(if (layout == null) "Search the Qur'an" else "Search the Mushaf")
            SearchField(query, { query = it }, if (layout == null) "Arabic words, surah, 2:255" else "Arabic words, surah, 2:255, page", Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            val now = found
            when {
                query.isBlank() -> MessageState("Search", if (layout == null) "Type Arabic words, a surah name or 2:255." else "Type Arabic words, a surah name, 2:255 or a page number.", icon = Icons.Rounded.Search)
                now == null -> LoadingState("Searching…")
                now.jumps.isEmpty() && now.ayat.isEmpty() -> if (now.query == query) MessageState("No Results", "Check the spelling or try other words.", icon = Icons.Rounded.Search) else LoadingState("Searching…")
                else -> LazyColumn {
                    items(now.jumps) { jump ->
                        when (jump) {
                            is QuranSearch.Jump.Ayah -> JumpRow(text.reference(jump.verse), "Go to ayah") { go(Goal(jump.verse, layout.pageOf(jump.verse, text), marked = true)) }
                            is QuranSearch.Jump.Page -> JumpRow("Page ${jump.number}", "Go to page") { go(Goal(layout!!.verseAt(jump.number, text), jump.number)) }
                            is QuranSearch.Jump.Surah -> JumpRow("${jump.chapter.id}. ${jump.chapter.name}", if (jump.byName) "Surah · ${jump.chapter.meaning}" else "Surah") {
                                go(Goal(jump.chapter.firstVerse, layout?.pageOfSurah(jump.chapter.id) ?: 0))
                            }
                        }
                    }
                    if (now.ayat.isNotEmpty()) item { Heading(if (now.ayat.size == QuranSearch.LIMIT) "100+ ayat" else if (now.ayat.size == 1) "1 ayah" else "${now.ayat.size} ayat") }
                    items(now.ayat, { it }) { verse ->
                        Column(Modifier.fillMaxWidth().clickable { go(Goal(verse, layout.pageOf(verse, text), marked = true)) }.padding(horizontal = 20.dp, vertical = 10.dp)) {
                            Row {
                                Text(text.reference(verse), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Daura.colors.green)
                                if (layout != null) Text("Page ${layout.pageOf(verse, text)}", style = MaterialTheme.typography.labelMedium, color = Daura.colors.muted)
                            }
                            ArabicText(excerpt(text.words(verse), now.query), size = 21.sp, font = ArabicFont.IndoPak)
                        }
                    }
                }
            }
        }
    }
}

/** A long ayah is shown around the words that were found, not cut in a line. */
internal fun excerpt(words: List<String>, query: String, most: Int = 24): String {
    if (words.size <= most) return words.joinToString(" ")
    val wanted = QuranSearch.fold(query).substringBefore(' ')
    val at = words.indexOfFirst { wanted in QuranSearch.fold(it) }.coerceAtLeast(0)
    val from = (at - 6).coerceIn(0, words.size - most)
    return (if (from > 0) "… " else "") + words.subList(from, from + most).joinToString(" ") + if (from + most < words.size) " …" else ""
}

@Composable
private fun JumpRow(title: String, detail: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Daura.colors.ink)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
        }
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Daura.colors.green)
    }
}
