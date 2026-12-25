package com.mujassir.daura.feature.prayer

import android.content.ClipData
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.mujassir.daura.core.content.prayer.Dua
import com.mujassir.daura.core.content.prayer.search
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Badge
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.rememberHaptics
import com.mujassir.daura.core.design.side
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class BooksViewModel @Inject constructor(val books: Books) : ViewModel()

/** [asked]: opens with a search already made, to show one dua. */
@Composable
fun DuasScreen(onBack: () -> Unit, asked: String = "", model: BooksViewModel = hiltViewModel()) {
    val duas by produceState<List<Dua>?>(null) { value = model.books.texts.duas() }
    var query by rememberSaveable { mutableStateOf(asked) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val haptics = rememberHaptics()
    DauraScreen("Duas", onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).imePadding()) {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), placeholder = { Text("Search duas") }, singleLine = true, shape = CircleShape,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "Clear") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { focus.clearFocus() },
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                for (one in listOf(null) + Dua.categories) FilterChip(category == one, { category = one; haptics.tick() }, { Text(one ?: "All") })
            }
            val all = duas
            val shown = remember(all, query, category) { all?.search(query, category) }
            when {
                shown == null -> LoadingState("Opening the duas…")
                shown.isEmpty() -> MessageState("No results for “${query.trim()}”", "Check the spelling, or search in All.", icon = Icons.Rounded.Search)
                else -> LazyColumn(
                    Modifier.fillMaxSize(), contentPadding = PaddingValues(padding.side + 16.dp, 8.dp, padding.side + 16.dp, padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                ) { items(shown, { it.title }) { DuaCard(it, Modifier.animateItem()) } }
            }
        }
    }
}

@Composable
private fun DuaCard(dua: Dua, modifier: Modifier) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    DauraCard(modifier) {
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(dua.title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    dua.times?.let { Badge(it, Daura.colors.goldDeep) }
                }
                ArabicText(dua.arabic, size = 24.sp)
                Text(dua.translit, style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = Daura.colors.muted)
                Text(dua.meaning, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(dua.source, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
            // Android itself says that it was copied.
            IconButton({ scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(dua.title, dua.copied))) } }) { Icon(Icons.Rounded.ContentCopy, "Copy ${dua.title}", tint = Daura.colors.muted) }
            IconButton({ shareText(context, dua.shared) }) { Icon(Icons.Rounded.Share, "Share ${dua.title}", tint = Daura.colors.muted) }
        }
    }
}
