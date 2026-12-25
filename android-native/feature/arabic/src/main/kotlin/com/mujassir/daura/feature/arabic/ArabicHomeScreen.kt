package com.mujassir.daura.feature.arabic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.content.arabic.ArabicCourse
import com.mujassir.daura.core.content.arabic.ArabicPlace
import com.mujassir.daura.core.content.arabic.ArabicProgress
import com.mujassir.daura.core.content.arabic.ArabicSearch
import com.mujassir.daura.core.content.arabic.ArabicUnit
import com.mujassir.daura.core.design.CardGrid
import com.mujassir.daura.core.design.CardsWidth
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.HeroCard
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.isWide
import com.mujassir.daura.core.design.screenEdge
import java.time.LocalDate
import kotlinx.coroutines.delay

/** The course: where to go on, the four books with their units, and the search. */
@Composable
fun ArabicHomeScreen(onBack: () -> Unit, onOpen: (Any) -> Unit, model: ArabicModel = hiltViewModel()) {
    val course by model.course.collectAsStateWithLifecycle()
    val progress by model.progress.collectAsStateWithLifecycle()
    val options by model.options.collectAsStateWithLifecycle()
    val book by model.book.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var showOptions by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { model.opened() }

    DauraScreen("Learn Arabic", onBack, { OptionsButton { showOptions = true } }, widest = CardsWidth) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = screenEdge, vertical = 8.dp), singleLine = true, shape = CircleShape,
                placeholder = { Text("Arabic, English or Urdu", maxLines = 1) }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "Clear search") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            val course = course ?: return@Column LoadingState("Opening the course…")
            if (query.isNotBlank()) return@Column Results(query, course, options, model, onOpen)
            val wide = isWide
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(screenEdge, 4.dp, screenEdge, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item("facts") { Facts(progress, course) }
                progress.resume(course)?.let { place -> item("resume") { Resume(place, progress.last == null, course, options) { onOpen(route(place)) } } }
                item("books") {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        course.books.forEachIndexed { index, one ->
                            SegmentedButton(one == book, { model.choose(one) }, SegmentedButtonDefaults.itemShape(index, course.books.size), icon = {}) { SegmentLabel("Book $one") }
                        }
                    }
                }
                val units = course.units(book)
                item("book") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            ArabicLabel(ArabicCourse.bookName(book), size = 23.sp, color = Daura.colors.goldDeep)
                            Text("${units.size} units · ${units.sumOf { it.lessons.size }} lessons", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                        }
                        TextButton({ onOpen(WordsRoute(book)) }) {
                            Icon(Icons.Rounded.Style, null, Modifier.size(18.dp))
                            Text("Word cards", Modifier.padding(start = 6.dp))
                        }
                    }
                }
                if (wide) item("units") { CardGrid(units, 300.dp) { unit -> UnitCard(unit, progress, options) { onOpen(Routes.ArabicUnit(unit.id)) } } }
                else items(units, { it.id }) { unit -> UnitCard(unit, progress, options) { onOpen(Routes.ArabicUnit(unit.id)) } }
            }
        }
    }
    if (showOptions) OptionsSheet(model) { showOptions = false }
}

@Composable
private fun Facts(progress: ArabicProgress, course: ArabicCourse) = HeroCard {
    ArabicLabel("السَّلامُ عَلَيْكُم", Modifier.semantics { contentDescription = "As-salāmu ʿalaykum" }, 27.sp, Color.White)
    val words = remember(progress, course) { progress.words(course.units) }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
        Fact(progress.streak(LocalDate.now()), "day streak", Icons.Rounded.LocalFireDepartment, Modifier.weight(1f))
        Fact(progress.stars, "stars", Icons.Rounded.Star, Modifier.weight(1f))
        Fact(words, "words learned", Icons.Rounded.Translate, Modifier.weight(1f))
    }
}

@Composable
private fun Fact(value: Int, label: String, icon: ImageVector, modifier: Modifier) = Column(modifier.clearAndSetSemantics { contentDescription = "$value $label" }) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp))
        // Large text shrinks to fit: a number is never broken over two lines.
        val size = MaterialTheme.typography.titleLarge.fontSize
        Text("$value", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(10.sp, size, 1.sp))
    }
    Text(label, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
}

@Composable
private fun Resume(place: ArabicPlace, isNew: Boolean, course: ArabicCourse, options: ArabicOptions, onOpen: () -> Unit) = DauraCard(onClick = onOpen) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).background(Daura.colors.gold, CircleShape), Alignment.Center) { Icon(if (place.isTest) Icons.Rounded.EmojiEvents else Icons.Rounded.PlayArrow, null, tint = Color.White) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(if (isNew) "Start here" else "Continue", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
            MeaningText(title(place, course), options.meaning, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), short = true)
            Text(position(place, course), style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
        }
        Chevron()
    }
}

@Composable
private fun UnitCard(unit: ArabicUnit, progress: ArabicProgress, options: ArabicOptions, onOpen: () -> Unit) = DauraCard(onClick = onOpen, padding = 14.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.sizeIn(minWidth = 40.dp, minHeight = 40.dp).background(Daura.colors.gold.copy(alpha = 0.14f), MaterialTheme.shapes.small).clearAndSetSemantics { contentDescription = "Unit ${unit.unit}" }, Alignment.Center) {
            Text("${unit.unit}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
        }
        Column(Modifier.weight(1f)) {
            ArabicLabel(unit.title.ar.orEmpty(), size = 20.sp)
            MeaningText(unit.title, options.meaning, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, short = true, maxLines = 2)
        }
        Ring(progress.share(unit))
    }
}

@Composable
private fun Results(query: String, course: ArabicCourse, options: ArabicOptions, model: ArabicModel, onOpen: (Any) -> Unit) {
    /** What was found, and for what. */
    var found by remember { mutableStateOf<List<ArabicSearch.Hit>?>(null) }
    LaunchedEffect(query) { delay(150); found = model.search(query) }
    val hits = found ?: return LoadingState("Searching…")
    if (hits.isEmpty()) return MessageState("Nothing found", "Check the spelling, or search in another language.", icon = Icons.Rounded.Search)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(screenEdge, 4.dp, screenEdge, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(hits, { it.id }) { hit ->
            DauraCard(onClick = {
                val part = when (hit.kind) { ArabicSearch.Kind.Word -> LessonPart.Words; ArabicSearch.Kind.Line -> LessonPart.Dialogue; else -> null }
                onOpen(if (hit.kind == ArabicSearch.Kind.Unit) Routes.ArabicUnit(hit.place.unit) else Routes.ArabicLesson(hit.place.unit, hit.place.lesson, part?.name.orEmpty()))
            }, padding = 14.dp) {
                ArabicText(hit.ar, size = 21.sp)
                MeaningText(hit.words, options.meaning, style = MaterialTheme.typography.bodyMedium)
                val where = if (hit.kind == ArabicSearch.Kind.Unit) course.unit(hit.place.unit)?.let { "Book ${it.book} · Unit ${it.unit}" } else position(hit.place, course)
                Text("${hit.kind.title} · $where", Modifier.padding(top = 5.dp), style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
            }
        }
    }
}
