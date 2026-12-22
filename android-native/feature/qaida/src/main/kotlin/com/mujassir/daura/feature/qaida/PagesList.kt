package com.mujassir.daura.feature.qaida

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaLesson
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Daura

/** The pages from where a book lesson begins to the next. */
internal class PageGroup(val pages: List<Int>, val lessons: List<QaidaLesson>) {
    val english get() = lessons.joinToString(" · ") { it.english }
    val arabic get() = lessons.joinToString(" · ") { it.arabic }
    val title get() = when (lessons.size) { 0 -> "Start"; 1 -> "Lesson ${lessons.first().number}"; else -> "Lessons ${lessons.first().number}–${lessons.last().number}" }
}

/** [only]: the pages to choose from. A number finds its page; words find a lesson's name in either language. */
internal fun pageGroups(query: String = "", only: Set<Int>? = null): List<PageGroup> {
    val starts = QaidaBook.lessons.map { it.page }.distinct().sorted()
    val all = listOf(PageGroup(listOf(0), emptyList())) + starts.mapIndexed { index, start ->
        PageGroup((start..maxOf(start, (starts.getOrNull(index + 1) ?: (QaidaBook.LAST_PAGE + 1)) - 1)).toList(), QaidaBook.lessons.filter { it.page == start })
    }
    val text = query.trim()
    val number = text.toIntOrNull()
    return all.mapNotNull { group ->
        val pages = group.pages.filter { (only == null || it in only) && (number == null || it == number) }
        val named = text.isEmpty() || number != null || group.english.contains(text, true) || text in group.arabic || (group.lessons.isEmpty() && "cover".contains(text, true))
        if (pages.isEmpty() || !named) null else PageGroup(pages, group.lessons)
    }
}

@Composable
internal fun PagesList(page: Int, modifier: Modifier = Modifier, only: Set<Int>? = null, padding: PaddingValues = PaddingValues(), onChoose: (Int) -> Unit) = Column(modifier.fillMaxSize().padding(padding)) {
    var query by rememberSaveable { mutableStateOf("") }
    val groups = remember(query, only) { pageGroups(query, only) }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) {
        // Each group has a line above it.
        var row = 0
        for (group in pageGroups(only = only)) {
            row++
            val at = group.pages.indexOf(page)
            if (at >= 0) { list.scrollToItem(maxOf(0, row + at - 2)); break }
            row += group.pages.size
        }
    }
    OutlinedTextField(
        query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), placeholder = { Text("Page number or lesson") }, singleLine = true, shape = CircleShape,
        leadingIcon = { Icon(Icons.Rounded.Search, null) }, trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "Clear") } },
    )
    if (groups.isEmpty()) Text("No results for “${query.trim()}”", Modifier.fillMaxWidth().padding(32.dp).liveText(), style = MaterialTheme.typography.bodyLarge, color = Daura.colors.muted)
    LazyColumn(Modifier.weight(1f), list, PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (group in groups) {
            item("title ${group.pages.first()}") {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp).semantics(mergeDescendants = true) { heading() }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Text(group.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Daura.colors.muted)
                    if (group.lessons.isNotEmpty()) ArabicLabel(group.arabic, Modifier.weight(2f, fill = false), size = 17.sp, color = Daura.colors.goldDeep)
                }
            }
            items(group.pages, { it }) { number ->
                val here = number == page
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Daura.colors.card).background(Daura.colors.gold.copy(alpha = if (here) 0.12f else 0f))
                        .clickable(role = Role.Button) { onChoose(number) }.semantics { selected = here }.heightIn(min = 72.dp).padding(10.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    Thumbnail(number)
                    Words(if (number == 0) "Cover" else "Page $number", group.english.ifEmpty { null }, Modifier.weight(1f))
                    if (here) Icon(Icons.Rounded.CheckCircle, "Current page", tint = Daura.colors.gold)
                }
            }
        }
    }
}
