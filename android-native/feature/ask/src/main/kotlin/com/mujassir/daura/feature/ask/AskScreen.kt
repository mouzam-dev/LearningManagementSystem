package com.mujassir.daura.feature.ask

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.mujassir.daura.core.content.arabic.ArabicPlace
import com.mujassir.daura.core.content.hadith.HadithEntry
import com.mujassir.daura.core.content.hadith.HadithLibrary
import com.mujassir.daura.core.content.prayer.SalahLanguage
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.quran.Translation
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Badge
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.HadithGrade
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.Tints
import com.mujassir.daura.core.design.nastaliq
import com.mujassir.daura.core.media.rememberMicrophoneAccess
import com.mujassir.daura.feature.ask.AskModel.Note
import kotlinx.coroutines.delay

fun NavGraphBuilder.askGraph(nav: NavController) {
    composable<Routes.Ask> { AskScreen({ nav.navigate(it) { launchSingleTop = true } }) }
}

private val EXAMPLES = listOf("Where does the Qur'an speak about patience?", "safar ki dua", "نماز میں ہاتھ کہاں رکھیں", "Learn Arabic for shopping")
/** For a question that names nothing to look for. */
private val TOPICS = listOf("patience", "gratitude", "kindness to parents", "prayer", "charity", "forgiveness").map { "Ayat about $it" }

/** Where a result leads: the app's own screens, opened at the exact place. */
internal fun route(place: AskPlace, library: AskLibrary): Any = when (place) {
    is AskPlace.Ayah -> Routes.FlowingReader(place.surah, place.ayah)
    is AskPlace.OneDua -> Routes.Duas(library.duas[place.slug]?.title.orEmpty())
    is AskPlace.Salah -> library.topic(place)?.let { Routes.SalahLesson(it.id) } ?: Routes.SalahChapter(place.chapter)
    is AskPlace.Arabic -> place.lesson?.let { Routes.ArabicLesson(place.unit, it) } ?: Routes.ArabicUnit(place.unit)
    is AskPlace.Qaida -> Routes.QaidaPage(QaidaBook.lessons.first { it.number == place.lesson }.page)
}

@Composable
fun AskScreen(onOpen: (Any) -> Unit, model: AskModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val isChild by model.isChild.collectAsStateWithLifecycle()
    val permission by model.permission.collectAsStateWithLifecycle()
    val voice by model.voice.state.collectAsStateWithLifecycle()
    val books by model.hadith.state.collectAsStateWithLifecycle()
    var question by rememberSaveable { mutableStateOf("") }
    var asksPermission by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val hasAi = !isChild && model.hasService
    val list = rememberLazyListState()

    fun search(ai: Boolean) {
        val clean = question.trim().take(AskService.LONGEST)
        if (clean.isEmpty()) return
        model.search(clean, ai)
        // The field is left empty, ready for a follow-up.
        question = ""
    }
    fun submit() {
        model.voice.stop()
        focus.clearFocus()
        if (question.isBlank()) return
        if (hasAi && permission == AskPermission.NotAsked) asksPermission = true else search(permission == AskPermission.Allowed)
    }
    fun startOver() { question = ""; model.clear() }
    fun ask(example: String) { question = example; submit() }

    LaunchedEffect(voice.text) { if (voice.text.isNotEmpty()) question = voice.text }
    LaunchedEffect(state.asked) { list.scrollToItem(0) }
    LifecycleStartEffect(model) { onStopOrDispose { model.voice.stop() } }

    DauraScreen(if (isChild) "Search" else "Ask AI", actions = {
        if (hasAi) Options(permission == AskPermission.Allowed) { on -> if (on) asksPermission = true else { question = ""; model.allow(false) } }
    }, widest = Dp.Infinity) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            LazyColumn(Modifier.weight(1f).widthIn(max = 760.dp).fillMaxWidth(), list, PaddingValues(16.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.asked.isEmpty()) welcome(isChild, ::ask) else results(state, books, isChild, model, onOpen, { onOpen(route(it, state.library ?: return@results)) }, ::ask, ::startOver)
            }
            QuestionBar(question, { question = it }, ::submit, isChild, state.canFollowUp, model, voice)
        }
    }
    if (asksPermission) PermissionSheet { allowed ->
        asksPermission = false
        if (allowed != null) {
            if (allowed || permission != AskPermission.Allowed) model.allow(allowed)
            search(allowed)
        }
    }
    voice.problem?.let { AlertDialog(model.voice::seen, title = { Text("Ask by Voice") }, text = { Text(it) }, confirmButton = { TextButton(model.voice::seen) { Text("OK") } }) }
}

@Composable
private fun Options(on: Boolean, onChange: (Boolean) -> Unit) = Box {
    var isOpen by remember { mutableStateOf(false) }
    IconButton({ isOpen = true }) { Icon(Icons.Rounded.MoreVert, "Options") }
    DropdownMenu(isOpen, { isOpen = false }) { DropdownMenuItem({ Text("Use AI") }, { isOpen = false; onChange(!on) }, trailingIcon = { Switch(on, null) }) }
}

// Before a question

private fun LazyListScope.welcome(isChild: Boolean, onAsk: (String) -> Unit) {
    item("welcome") {
        Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Search, null, Modifier.size(48.dp), tint = Daura.colors.green)
            Text(if (isChild) "What are you looking for?" else "Ask in your own words", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(if (isChild) "Type the name of a lesson or a surah." else "Daura takes you to the ayah, hadith, dua or lesson. It finds places in the app and does not write answers.",
                style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, textAlign = TextAlign.Center)
        }
    }
    if (!isChild) questions(EXAMPLES, onAsk)
}

private fun LazyListScope.questions(all: List<String>, onAsk: (String) -> Unit) = items(all, { "ask-$it" }) { example ->
    DauraCard(onClick = { onAsk(example) }, padding = 14.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(example, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(Icons.Rounded.NorthWest, null, Modifier.size(18.dp), tint = Daura.colors.muted)
        }
    }
}

// Results

private fun LazyListScope.results(state: AskModel.State, books: HadithLibrary.State, isChild: Boolean, model: AskModel, onRoute: (Any) -> Unit, onOpen: (AskPlace) -> Unit, onAsk: (String) -> Unit, onStartOver: () -> Unit) {
    item("asked") {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(state.asked, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            TextButton(onStartOver) { Text("Start Over") }
        }
    }
    if (state.isSearching) return item("searching-${state.asked}") { Searching(isChild) }
    message(state, isChild)?.let { item("message") { Remark(it) } }
    val library = state.library ?: return
    if (state.wantsHadith) hadith(state, books, model, onRoute)
    items(state.places, { it.id }) { place -> ResultCard(place, library, model) { onOpen(place) } }
    if (!state.wantsHadith) hadith(state, books, model, onRoute)
    if (!isChild) hadithBooks(books, model.hadith::prepare)
    if (state.isEmpty) return if (state.isFindingHadith) Unit else guidance(state.note, isChild, onAsk)
    if (isChild || state.note != null && state.note != Note.Count) return
    if (state.hasMore && !state.isFindingHadith) item("more") {
        DauraCard(onClick = model::addMore, padding = 14.dp) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                if (state.isAdding) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(if (state.isAdding) "Finding more places…" else "Show More", fontWeight = FontWeight.SemiBold, color = Daura.colors.green)
            }
        }
    }
    state.trouble?.let { item("trouble") { Remark(it) } }
    item("careful") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (state.hasMore || state.places.size > 5) Small("These are some of the places about this, not all of them.")
            Small("Check that the result fits your question. For a religious ruling, please ask a scholar.")
        }
    }
}

private fun LazyListScope.hadith(state: AskModel.State, books: HadithLibrary.State, model: AskModel, onOpen: (Any) -> Unit) {
    items(state.hadith, { it.place }) { entry -> HadithResult(entry, model) { books.text?.chapterOf(entry.id)?.let { onOpen(Routes.HadithChapter(it.id, entry.id)) } } }
    if (state.isFindingHadith) item("finding-hadith") { Waiting("Looking in the hadith books…") }
}

/** While the six books cannot be searched yet: a way to get them, or how far they are. */
private fun LazyListScope.hadithBooks(books: HadithLibrary.State, onGet: () -> Unit) {
    fun percent(share: Float?) = "${((share ?: 0f) * 100).toInt()}%"
    if (books.canSearch) return
    if (books.indexing != null) return item("hadith-books") { Waiting("Getting the hadith books ready to search, ${percent(books.indexing)}") }
    if (books.progress != null) return item("hadith-books") { Waiting("Downloading the hadith books, ${percent(books.progress)}") }
    item("hadith-books") {
        DauraCard(onClick = onGet, padding = 14.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Download, null, tint = Daura.colors.green)
                Text(books.error ?: "Search hadith too: download the six books (${HadithLibrary.MEGABYTES} MB)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.green)
            }
        }
    }
}

@Composable
private fun Waiting(text: String) = Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
}

/** A hadith among the results, with its number and grade. */
@Composable
private fun HadithResult(entry: HadithEntry, model: AskModel, onOpen: () -> Unit) = DauraCard(Modifier.semantics(mergeDescendants = true) {}, onOpen) {
    val language by model.hadithLanguage.collectAsStateWithLifecycle()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.FormatQuote, null, Modifier.size(18.dp), tint = Daura.colors.goldDeep)
        Text("Hadith", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
        entry.hadith.strength?.let { HadithGrade(it.title, it.ordinal) }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)
    }
    Column(Modifier.padding(top = 10.dp), Arrangement.spacedBy(6.dp)) {
        Title(entry.name)
        if (entry.hadith.ar.isNotEmpty()) ArabicText(remember(entry) { entry.hadith.ar.split(' ').let { if (it.size > LONG) it.take(LONG).joinToString(" ") + " …" else entry.hadith.ar } }, size = 20.sp)
        val urdu = entry.hadith.ur
        if (language == SalahLanguage.Urdu && urdu != null) Urdu(urdu, MaterialTheme.typography.bodyMedium, Daura.colors.ink, 4)
        else Text(entry.hadith.en, style = MaterialTheme.typography.bodyMedium, maxLines = 5, overflow = TextOverflow.Ellipsis)
    }
}

internal fun message(state: AskModel.State, isChild: Boolean): String? {
    val found = !state.isEmpty
    return when (state.note) {
        Note.Limit -> "You have reached today's limit for Ask AI. " + if (found) "These match your words." else "Please try again tomorrow."
        Note.Unreachable -> "Ask AI could not be reached. " + if (found) "These match your words." else "Please try again in a little while."
        Note.Count -> if (found) "Sorry, Ask AI can't count or give statistics. These are places about your subject." else null
        Note.ByWords -> if (isChild) null else "These match your words."
        else -> null
    }
}

@Composable
private fun Small(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)

@Composable
private fun Remark(text: String) = Row(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp)) {
    Icon(Icons.Rounded.Info, null, Modifier.size(20.dp), tint = Daura.colors.muted)
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
}

/** While a question is looked up. The words change when it takes longer, so the app does not look stuck. */
@Composable
private fun Searching(isChild: Boolean) {
    var isSlow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(2000); isSlow = true }
    Row(Modifier.fillMaxWidth().padding(vertical = 40.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
        Text(if (isChild) "Finding your lesson…" else if (isSlow) "Finding the right place…" else "Searching the Qur'an, hadith, duas and lessons…", color = Daura.colors.muted)
    }
}

/** Nothing was found: what Daura can help with, and questions to start from. */
private fun LazyListScope.guidance(note: Note?, isChild: Boolean, onAsk: (String) -> Unit) {
    val (title, text) = when {
        isChild -> "Nothing found" to "Try the name of a lesson or a surah."
        note == Note.Broad -> "That's a big topic" to "Ask AI finds places about one subject at a time. Try one of these, or name your own."
        note == Note.Count -> "Sorry, I can't count or give statistics" to "Ask AI can only find places in Daura. Name a subject, and it will show you places about it."
        note == Note.NotFound -> "Sorry, I can't help with that yet" to
            "For now, Ask AI can only find places in Daura: ayat of the Qur'an, hadith, duas, and lessons in Learn Salah, Learn Arabic and the Noorani Qaida. For a religious ruling, please ask a scholar."
        else -> return
    }
    item("guidance") {
        Column(Modifier.fillMaxWidth().padding(vertical = 24.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Icon(if (isChild) Icons.Rounded.Search else if (note == Note.Count) Icons.Rounded.Numbers else Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(44.dp), tint = Daura.colors.muted)
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, textAlign = TextAlign.Center)
        }
    }
    if (isChild) return
    if (note == Note.NotFound) item("could") { Text("You could ask", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
    questions(if (note == Note.Broad) TOPICS else EXAMPLES, onAsk)
}

private class Look(val title: String, val icon: ImageVector, val tint: Color)

@Composable
private fun look(place: AskPlace) = when (place) {
    is AskPlace.Ayah -> Look("Qur'an", Icons.AutoMirrored.Rounded.MenuBook, Daura.colors.green)
    is AskPlace.OneDua -> Look("Dua", Icons.Rounded.VolunteerActivism, if (Daura.colors.isDark) Tints.teal else Color(0xFF1D7484))
    is AskPlace.Salah -> Look("Learn Salah", Icons.Rounded.Mosque, if (Daura.colors.isDark) Tints.orange else Color(0xFFA85400))
    is AskPlace.Arabic -> Look("Learn Arabic", Icons.Rounded.Translate, if (Daura.colors.isDark) Color(0xFF9A98F0) else Tints.indigo)
    is AskPlace.Qaida -> Look("Noorani Qaida", Icons.Rounded.Translate, Daura.colors.goldDeep)
}

@Composable
private fun ResultCard(place: AskPlace, library: AskLibrary, model: AskModel, onOpen: () -> Unit) = DauraCard(Modifier.semantics(mergeDescendants = true) {}, onOpen) {
    val look = look(place)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(look.icon, null, Modifier.size(18.dp), tint = look.tint)
        Text(look.title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = look.tint)
        if (place is AskPlace.Ayah) Badge("${place.surah}:${place.ayah}", Daura.colors.goldDeep)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)
    }
    Column(Modifier.padding(top = 10.dp), Arrangement.spacedBy(6.dp)) {
        when (place) {
            is AskPlace.Ayah -> Ayah(place, library, model)
            is AskPlace.OneDua -> library.duas[place.slug]?.let { dua ->
                Title(dua.title)
                ArabicText(dua.arabic, size = 22.sp)
                Text(dua.meaning, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                Small(dua.source)
            }
            is AskPlace.Salah -> {
                val language = SalahLanguage.of(model.salahLanguage.collectAsStateWithLifecycle().value)
                val topic = library.topic(place)
                (topic?.name ?: library.salah.chapter(place.chapter)?.name)?.let { name ->
                    if (language == SalahLanguage.Urdu) Urdu(name.ur, MaterialTheme.typography.titleMedium, Daura.colors.ink) else Title(name[language])
                }
                Text(if (topic == null) "Chapter ${place.chapter}" else "Chapter ${topic.chapter}, Lesson ${topic.number}", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
            }
            is AskPlace.Arabic -> library.course.unit(place.unit)?.let { unit ->
                val title = place.lesson?.let { library.course.lesson(ArabicPlace(place.unit, it)) }?.title ?: unit.title
                title.ar?.let { ArabicLabel(it, size = 20.sp, color = Daura.colors.goldDeep) }
                Title(title.en)
                title.urdu?.let { Urdu(it, MaterialTheme.typography.bodyMedium, Daura.colors.muted) }
                Text("Book ${unit.book}, Unit ${unit.unit}" + if (place.lesson == null) "" else ", Lesson ${place.lesson}", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
            }
            is AskPlace.Qaida -> QaidaBook.lessons.first { it.number == place.lesson }.let { lesson ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Title("Lesson ${lesson.number}: ${lesson.english}", Modifier.weight(1f))
                    ArabicLabel(lesson.arabic, size = 20.sp, color = Daura.colors.goldDeep)
                }
            }
        }
    }
}

@Composable
private fun Title(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

/** Urdu in Nastaliq, without the marks around its Arabic words. */
@Composable
private fun Urdu(text: String, style: TextStyle, color: Color, lines: Int = Int.MAX_VALUE) = Text(
    remember(text) { text.filter { it != '{' && it != '}' } }, Modifier.fillMaxWidth(), color, textAlign = TextAlign.Right, maxLines = lines, overflow = TextOverflow.Ellipsis,
    style = style.copy(fontSize = style.fontSize * 1.12f, fontFamily = nastaliq(LocalContext.current.assets), lineHeight = TextUnit.Unspecified, letterSpacing = TextUnit.Unspecified, textDirection = TextDirection.Rtl, localeList = LocaleList("ur")),
)

@Composable
private fun Ayah(place: AskPlace.Ayah, library: AskLibrary, model: AskModel) {
    val verse = library.text.verse(place.surah, place.ayah) ?: return
    val translation by model.translation.collectAsStateWithLifecycle()
    val meaning by produceState<Pair<Translation, String?>?>(null, place, translation) { value = translation to model.meaning(place, translation) }
    Title(library.text.chapterOf(verse).name)
    // The words are in the Indo-Pak spelling, which its own font draws.
    val words = library.text.words(verse)
    ArabicText(remember(verse) { if (words.size > LONG) words.take(LONG).joinToString(" ") + " …" else words.joinToString(" ") }, size = 22.sp, font = ArabicFont.IndoPak)
    val (chosen, text) = meaning ?: return
    if (text == null) return
    if (chosen.rightToLeft) Urdu(text, MaterialTheme.typography.bodyMedium, Daura.colors.ink, 5) else Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 5, overflow = TextOverflow.Ellipsis)
    Small(chosen.translator)
}
private const val LONG = 40

// The question

@Composable
private fun QuestionBar(question: String, onChange: (String) -> Unit, onSubmit: () -> Unit, isChild: Boolean, canFollowUp: Boolean, model: AskModel, voice: AskVoice.State) {
    val language by model.language.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val microphone = rememberMicrophoneAccess { allowed -> if (allowed) { focus.clearFocus(); onChange(""); model.speak() } else model.voice.refused() }
    Column(Modifier.fillMaxWidth().background(Daura.colors.canvas).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        if (voice.isListening) Row(Modifier.widthIn(max = 728.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Icon(Icons.Rounded.GraphicEq, null, tint = Daura.colors.red)
            Text(language.hint, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
            Languages(language, model::speak)
        }
        Surface(Modifier.widthIn(max = 728.dp), RoundedCornerShape(28.dp), Daura.colors.card, border = BorderStroke(1.dp, Daura.colors.line)) {
            Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    question, { onChange(it.take(AskService.LONGEST)) }, Modifier.weight(1f), placeholder = { Text(if (isChild) "Lesson or surah" else if (canFollowUp) "Ask a follow-up, or something new" else "Find an ayah, hadith, dua or lesson", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { onSubmit() },
                    trailingIcon = if (question.isNotEmpty() && !voice.isListening) { { IconButton({ onChange("") }) { Icon(Icons.Rounded.Close, "Clear", tint = Daura.colors.muted) } } } else null,
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                )
                if (!isChild) IconButton({ if (voice.isListening) model.voice.stop() else microphone.ask() }) {
                    if (voice.isListening) Icon(Icons.Rounded.Stop, "Stop listening", tint = Daura.colors.red) else Icon(Icons.Rounded.Mic, "Ask by voice", tint = Daura.colors.green)
                }
                IconButton(onSubmit, enabled = question.isNotBlank(), shape = CircleShape, colors = IconButtonDefaults.filledIconButtonColors()) { Icon(Icons.Rounded.ArrowUpward, "Search") }
            }
        }
    }
}

@Composable
private fun Languages(chosen: AskVoice.Language, onChoose: (AskVoice.Language) -> Unit) = Box {
    var isOpen by remember { mutableStateOf(false) }
    TextButton({ isOpen = true }) { Text(chosen.title) }
    DropdownMenu(isOpen, { isOpen = false }) { for (one in AskVoice.Language.entries) DropdownMenuItem({ Text(one.title) }, { isOpen = false; onChoose(one) }, leadingIcon = { RadioButton(one == chosen, null) }) }
}

/** Asks, before the first question is sent, whether it may be. null: closed without an answer, so it is asked again next time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PermissionSheet(onDecide: (Boolean?) -> Unit) = ModalBottomSheet({ onDecide(null) }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Daura.colors.canvas) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp), Arrangement.spacedBy(14.dp)) {
        Text("Use AI to search?", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        for (text in listOf(
            "Your question is sent through Daura's service on Cloudflare to Claude, an AI made by Anthropic, which finds the matching places in Daura. Your last two questions and the places found for them go with it, so you can ask a follow-up. So do short pieces of the hadith Daura found on this phone, for Claude to choose from.",
            "Sent with it: a random number for this phone, used only to limit how much is asked in a day. Not sent: your name, your account, your voice, or anything about your children.",
            "Daura does not keep your questions. Anthropic normally deletes them within 30 days. Please leave out personal details.",
        )) Text(text, style = MaterialTheme.typography.bodyLarge)
        Text("You can change this at any time in the menu at the top.", style = MaterialTheme.typography.bodyLarge, color = Daura.colors.muted)
        Button({ onDecide(true) }, Modifier.fillMaxWidth()) { Text("Allow", Modifier.padding(vertical = 6.dp)) }
        TextButton({ onDecide(false) }, Modifier.fillMaxWidth()) { Text("Search Without AI", Modifier.padding(vertical = 6.dp)) }
    }
}
