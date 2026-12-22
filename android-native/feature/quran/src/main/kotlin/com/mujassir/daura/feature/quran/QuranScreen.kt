package com.mujassir.daura.feature.quran

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mujassir.daura.core.content.quran.Chapter
import com.mujassir.daura.core.content.quran.MushafKind
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.ReadingPlaces
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.FeatureRow
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SectionTitle
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.design.Tints
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class QuranViewModel @Inject constructor(private val saved: SavedStateHandle, private val quran: QuranContent, places: ReadingPlaces) : ViewModel() {
    val query = saved.getStateFlow("query", "")
    fun search(text: String) { saved["query"] = text }

    /** null while the text files open. */
    val surahs = query.mapLatest { if (it.isBlank()) quran.text().chapters else quran.search().surahs(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), quran.textNow?.chapters)
    val pages = places.pages.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
}

/** The Qur'an tab: the three mushafs, and every surah. All of it is in the app, so it opens at once and offline. */
@Composable
fun QuranScreen(nav: NavController, model: QuranViewModel = hiltViewModel()) {
    val query by model.query.collectAsStateWithLifecycle()
    val surahs by model.surahs.collectAsStateWithLifecycle()
    val pages by model.pages.collectAsStateWithLifecycle()
    DauraScreen("Qur'an") { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            SearchField(query, model::search, "Surah name or number", Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            val found = surahs
            when {
                found == null -> LoadingState("Opening the Qur'an…")
                found.isEmpty() -> MessageState("No Results", "Check the spelling, or type a surah's number.", icon = Icons.Rounded.Search)
                else -> LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    if (query.isBlank()) item(contentType = "read") {
                        SectionTitle("Read")
                        SettingsGroup {
                            MushafKind.entries.forEachIndexed { index, kind ->
                                if (index > 0) HorizontalDivider(Modifier.padding(start = 64.dp), color = Daura.colors.line)
                                val page = pages[kind] ?: 0
                                FeatureRow(
                                    kind.title, Icons.AutoMirrored.Rounded.MenuBook, listOf(Daura.colors.green, Tints.teal, Tints.orange)[index],
                                    subtitle = if (page > 1) "Continue from page $page" else kind.detail, onClick = { nav.navigate(Routes.Mushaf(kind.key)) },
                                ) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted) }
                            }
                        }
                    }
                    item(contentType = "title") { SectionTitle(if (query.isBlank()) "Surahs" else "Results", Modifier.padding(top = 8.dp)) }
                    items(found, { it.id }, { "surah" }) { SurahRow(it) { nav.navigate(Routes.FlowingReader(it.id, 1)) } }
                }
            }
        }
    }
}

@Composable
internal fun SearchField(query: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, onSearch: (() -> Unit)? = null) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        query, onChange, modifier.fillMaxWidth(), placeholder = { Text(hint) }, singleLine = true, shape = CircleShape,
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = { if (query.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Rounded.Close, "Clear") } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { focus.clearFocus(); onSearch?.invoke() },
    )
}

@Composable
private fun SurahRow(surah: Chapter, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 4.dp, vertical = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        NumberStar(surah.id)
        Column(Modifier.weight(1f)) {
            Text(surah.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
            Text("${surah.place} · ${surah.ayat} ayat", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
        }
        Column(horizontalAlignment = Alignment.End) {
            ArabicLabel(surah.arabic, size = 20.sp, color = Daura.colors.green, font = ArabicFont.System)
            Text(surah.meaning, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
        }
    }
}

/** A surah's number in an eight-pointed star. */
@Composable
private fun NumberStar(number: Int) {
    val gold = Daura.colors.gold
    Box(Modifier.size(42.dp).semantics(mergeDescendants = true) { contentDescription = "Surah $number" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val side = size.minDimension * 0.68f
            for (angle in listOf(0f, 45f)) rotate(angle) {
                drawRect(gold.copy(alpha = 0.7f), Offset((size.width - side) / 2, (size.height - side) / 2), Size(side, side), style = Stroke(1.2.dp.toPx()))
            }
        }
        Text("$number", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Daura.colors.goldDeep)
    }
}
