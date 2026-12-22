package com.mujassir.daura.feature.prayer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.design.UrduText

/** The chapters of the prayer book. */
@Composable
fun SalahScreen(onBack: () -> Unit, onChapter: (Int) -> Unit, model: BooksViewModel = hiltViewModel()) {
    val book by produceState<SalahBook?>(null) { value = model.books.salah() }
    DauraScreen("Learn Salah", onBack) { padding ->
        val chapters = book?.chapters
        if (chapters == null) LoadingState("Opening the book…")
        else LazyColumn(contentPadding = PaddingValues(16.dp, padding.calculateTopPadding(), 16.dp, padding.calculateBottomPadding() + 24.dp)) {
            item {
                SettingsGroup("Text Book", "Learn the prayer step by step, with pictures for each position.") {
                    chapters.forEachIndexed { index, chapter ->
                        if (index > 0) HorizontalDivider(Modifier.padding(start = 62.dp), color = Daura.colors.line)
                        Row(Modifier.fillMaxWidth().clickable { onChapter(chapter.id) }.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                            Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                            // Dark enough for white numbers in light and dark.
                            Box(Modifier.background(Color(0xFFB45F06), CircleShape).sizeIn(minWidth = 32.dp, minHeight = 32.dp).padding(4.dp).clearAndSetSemantics {}, Alignment.Center) {
                                Text("${index + 1}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(chapter.roman, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                UrduText(chapter.ur, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
                            }
                            Chevron()
                        }
                    }
                }
            }
        }
    }
}

private class OpenChapter(val title: String, val blocks: List<Shown>, val shapes: Map<String, Float>) {
    /** [about]: the heading a picture stands under, to describe it with. */
    class Shown(val block: SalahBook.Block, val about: String)
}

/** One chapter, as one page to scroll. */
@Composable
fun SalahChapterScreen(id: Int, onBack: () -> Unit, model: BooksViewModel = hiltViewModel()) {
    val open by produceState<OpenChapter?>(null, id) {
        val book = model.books.salah()
        val chapter = book.chapters.firstOrNull { it.id == id } ?: return@produceState
        var about = chapter.roman
        val blocks = book.blocks(chapter).map { block ->
            if (block.t == "heading" || block.t == "title") about = plain(block.ur.orEmpty()).trim().trimEnd(':')
            OpenChapter.Shown(block, about)
        }
        value = OpenChapter(chapter.roman, blocks, model.books.shapes(blocks.mapNotNull { it.block.file }.toSet()))
    }
    DauraScreen(open?.title.orEmpty(), onBack) { padding ->
        val chapter = open
        if (chapter == null) LoadingState("Opening the chapter…")
        else SelectionContainer {
            LazyColumn(contentPadding = PaddingValues(16.dp, padding.calculateTopPadding(), 16.dp, padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                itemsIndexed(chapter.blocks, { index, _ -> index }, { _, shown -> shown.block.t }) { _, shown -> Block(shown, chapter.shapes, model.books) }
            }
        }
    }
}

@Composable
private fun Block(shown: OpenChapter.Shown, shapes: Map<String, Float>, books: Books) {
    val block = shown.block
    when (block.t) {
        "title", "heading" -> Text(plain(block.ur.orEmpty()), Modifier.padding(top = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
        "arabic" -> DauraCard {
            ArabicText(plain(block.ar.orEmpty()), size = 24.sp)
            block.roman?.let { Text(plain(it), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = Daura.colors.muted) }
            block.ur?.let { Text(plain(it), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium) }
        }
        "image" -> {
            val file = block.file ?: return
            val picture by produceState(books.ready(file), file) { value = books.picture(file) }
            Box(Modifier.fillMaxWidth().aspectRatio(shapes[file] ?: 1.5f).clip(MaterialTheme.shapes.large).background(Daura.colors.stripe)) {
                picture?.let { Image(it, "Picture: ${shown.about}", Modifier.matchParentSize(), contentScale = ContentScale.Fit) }
            }
        }
        // Urdu in Latin letters, so that TalkBack does not read it as English.
        else -> Text(plain(block.ur.orEmpty()), style = MaterialTheme.typography.bodyLarge.copy(localeList = LocaleList("ur-Latn")), color = Daura.colors.ink)
    }
}
