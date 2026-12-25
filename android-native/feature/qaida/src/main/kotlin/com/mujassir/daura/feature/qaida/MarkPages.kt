package com.mujassir.daura.feature.qaida

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState

/** The pages by lesson, then the page to touch a letter or word on. [atEnd] offers the end of a page rather than its start. */
@Composable
internal fun MarkPages(title: String, book: QaidaBook, selected: String?, atEnd: Boolean, onBack: () -> Unit, onChoose: (QaidaMark) -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(-1) }
    if (page < 0) {
        DauraScreen(title, onBack) { padding -> PagesList(book.mark(selected.orEmpty())?.page ?: 1, only = remember(book) { book.pages.toSet() }, padding = padding) { page = it } }
        return
    }
    BackHandler { page = -1 }
    val marks = remember(book, page) { book.onPage(page).filter { it.practisable } }
    DauraScreen("Page $page", { page = -1 }, bottomBar = {
        // The usual choices: a page from its start, or up to its end.
        (if (atEnd) marks.lastOrNull() else marks.firstOrNull())?.let { edge -> MainButton(if (atEnd) "End of This Page" else "Start of This Page") { onChoose(edge) } }
    }, widest = Dp.Infinity) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()), Alignment.TopCenter) {
            androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Note("Tap a letter or word", Modifier.fillMaxWidth().padding(8.dp), TextAlign.Center)
                PageCanvas(page, marks, marks.firstOrNull { it.id == selected }, Modifier.widthIn(max = 760.dp).padding(8.dp).background(Color.White), "Choose", onChoose)
            }
        }
    }
}

/** The one thing to do on a page, always in reach at its foot. */
@Composable
internal fun MainButton(title: String, enabled: Boolean = true, onClick: () -> Unit) = Surface(color = Daura.colors.card, shadowElevation = 6.dp) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), Alignment.Center) {
        Button(onClick, Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(min = 52.dp), enabled) { Text(title) }
    }
}

/** A letter or line and its page, which opens [MarkPages] over the whole screen. */
@Composable
internal fun MarkLine(title: String, book: QaidaBook, selected: String, atEnd: Boolean = false, enabled: Boolean = true, onChoose: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val mark = book.mark(selected)
    Line(onClick = { open = true }, enabled = enabled) {
        Words(title, mark?.let { "Page ${it.page} · ${book.lessonOf(it)?.english.orEmpty()}" }, Modifier.weight(1f))
        if (mark != null) ItemTile(mark, size = 40.dp) else Text("Choose", color = Daura.colors.muted)
        if (enabled) Forward()
    }
    if (open) Dialog({ open = false }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        MarkPages(title, book, selected, atEnd, { open = false }) { onChoose(it.id); open = false }
    }
}

/** For a screen that has only the content: the book, once it is read. */
@Composable
internal fun rememberBook(): QaidaBook? {
    val content = rememberContent()
    val book by produceState(content.loaded) { if (value == null) value = content.book() }
    return book
}
