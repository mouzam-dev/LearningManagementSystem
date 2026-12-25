package com.mujassir.daura.feature.prayer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.content.prayer.SalahBook
import com.mujassir.daura.core.content.prayer.SalahChapter
import com.mujassir.daura.core.content.prayer.SalahLanguage
import com.mujassir.daura.core.content.prayer.SalahPassage
import com.mujassir.daura.core.content.prayer.SalahPassage.Kind
import com.mujassir.daura.core.content.prayer.SalahRead
import com.mujassir.daura.core.content.prayer.SalahText
import com.mujassir.daura.core.content.prayer.SalahTopic
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Badge
import com.mujassir.daura.core.design.ConfirmDialog
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.HeroCard
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.Routes
import kotlinx.coroutines.launch

// Learn Salah: the book's chapters, a chapter, and a lesson. The menu of each holds the options.

/** The menu with the language of the explanations and what is shown of the book. [first]: the screen's own entries, above. */
@Composable
private fun SalahMenu(model: SalahModel, first: @Composable (close: () -> Unit) -> Unit = {}, last: @Composable (close: () -> Unit) -> Unit = {}) {
    var isOpen by remember { mutableStateOf(false) }
    val options by model.options.collectAsStateWithLifecycle()
    val close = { isOpen = false }
    Box {
        IconButton({ isOpen = true }) { Icon(Icons.Rounded.MoreVert, "More") }
        DropdownMenu(isOpen, close) {
            first(close)
            Text("Explanation language", Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { heading() }, style = MaterialTheme.typography.labelMedium, color = Daura.colors.muted)
            for (one in SalahLanguage.entries) DropdownMenuItem({ Text(one.title) }, { model.choose(options.copy(language = one)); close() }, leadingIcon = { RadioButton(options.language == one, null) })
            HorizontalDivider(color = Daura.colors.line)
            Toggle("Pronunciation", options.pronunciation) { model.choose(options.copy(pronunciation = it)) }
            Toggle("Pictures", options.pictures) { model.choose(options.copy(pictures = it)) }
            Toggle("Footnotes", options.notes) { model.choose(options.copy(notes = it)) }
            last(close)
        }
    }
}

@Composable
internal fun Toggle(title: String, on: Boolean, onChange: (Boolean) -> Unit) = DropdownMenuItem({ Text(title) }, { onChange(!on) }, leadingIcon = { Checkbox(on, null) })

internal fun count(number: Int, name: String) = "$number $name${if (number == 1) "" else "s"}"

/** Cards beside each other where there is room. */
internal fun <T> LazyListScope.cards(all: List<T>, columns: Int, card: @Composable (T, Modifier) -> Unit) {
    val rows = all.chunked(columns)
    items(rows.size, { "row-$it" }) { index ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(12.dp)) {
            for (one in rows[index]) card(one, Modifier.weight(1f).fillMaxHeight())
            repeat(columns - rows[index].size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

// The book

@Composable
fun SalahScreen(onBack: () -> Unit, onOpen: (Any) -> Unit, model: SalahModel = hiltViewModel()) {
    val book by model.book.collectAsStateWithLifecycle()
    val options by model.options.collectAsStateWithLifecycle()
    val read by model.read.collectAsStateWithLifecycle()
    val last by model.last.collectAsStateWithLifecycle()
    var asksReset by rememberSaveable { mutableStateOf(false) }
    DauraScreen("Learn Salah", onBack, {
        SalahMenu(model, last = { close ->
            if (read.topics.isNotEmpty()) {
                HorizontalDivider(color = Daura.colors.line)
                DropdownMenuItem({ Text("Start Again", color = Daura.colors.red) }, { close(); asksReset = true })
            }
        })
    }, widest = Dp.Infinity) { padding ->
        val book = book ?: return@DauraScreen LoadingState("Opening the book…")
        val current = remember(book, last, read) { book.current(last, read) }
        BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
            val columns = (maxWidth / 320.dp).toInt().coerceIn(1, 3)
            LazyColumn(
                Modifier.widthIn(max = 1180.dp), contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 4.dp, 16.dp, padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item("cover") { Cover(book, options, read) }
                book.next(last, read)?.let { topic -> item("next") { GoOn(topic.name, "Chapter ${topic.chapter} · Lesson ${topic.number}", options.language, last.isEmpty()) { onOpen(Routes.SalahLesson(topic.id)) } } }
                item("title") {
                    Column(Modifier.padding(top = 4.dp)) {
                        Text("The prayer, step by step", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("${book.chapters.size} chapters · ${book.topics.size} lessons · ${read.topics.size} read", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                    }
                }
                cards(book.chapters, columns) { chapter, modifier ->
                    val done = read.count(chapter)
                    val all = chapter.topics.size
                    ListCard("${chapter.id}", chapter.name, options.language, count(all, "lesson") + if (done in 1 until all) " · $done read" else "", done == all, current?.chapter == chapter.id, modifier, if (done in 1 until all) done.toFloat() / all else null) {
                        // A chapter of one lesson opens it at once.
                        onOpen(if (all == 1) Routes.SalahLesson(chapter.topics[0].id) else Routes.SalahChapter(chapter.id))
                    }
                }
                item("source") { Text("From the summary of “The Prophet’s Prayer” by Shaykh al-Albani, with pictures prepared by Mahmood ad-Dulaimi.", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted) }
            }
        }
    }
    if (asksReset) ConfirmDialog("Start the book again?", "All lessons are marked as not read.", "Start Again", { asksReset = false; model.startAgain() }, { asksReset = false })
}

@Composable
private fun Cover(book: SalahBook, options: SalahOptions, read: SalahRead) = HeroCard {
    ArabicText(book.cover.arabic.orEmpty(), size = 26.sp, color = Color.White)
    if (options.pronunciation) book.cover.pronunciation?.let { Text(it, Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = Color.White.copy(alpha = 0.88f)) }
    SalahRichText(remember(book) { SalahText("Pray as you have seen me pray. (Bukhari)", book.cover.text.ur, book.cover.text.ro) }, options.language, color = Color.White, ruling = null)
    ReadBar(read.topics.size, book.topics.size, "lessons")
}

/** How much was read, on the green card. */
@Composable
internal fun ReadBar(done: Int, all: Int, what: String) = LinearProgressIndicator(
    { done.toFloat() / all }, Modifier.fillMaxWidth().padding(top = 14.dp).clearAndSetSemantics { contentDescription = "$done of $all $what read" }, Color(0xFFE3B95B), Color.White.copy(alpha = 0.22f), drawStopIndicator = {},
)

/** The lesson or dua to go on with. */
@Composable
internal fun GoOn(name: SalahText, place: String, language: SalahLanguage, isStart: Boolean, onOpen: () -> Unit) = DauraCard(onClick = onOpen) {
    Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).background(Color(0xFFA2761C), CircleShape), Alignment.Center) { Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = Color.White) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(if (isStart) "Start here" else "Continue", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
            SalahRichText(name, language, size = SalahSize.Title)
            Text(place, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
        }
        Chevron()
    }
}

/** A number in the book's gold, wide enough for "10.12". */
@Composable
internal fun Number(text: String, isCurrent: Boolean = false, modifier: Modifier = Modifier) = Box(
    modifier.background(if (isCurrent) Color(0xFF835D18) else Daura.colors.gold.copy(alpha = 0.14f), MaterialTheme.shapes.medium).sizeIn(minWidth = 40.dp, minHeight = 40.dp).padding(horizontal = 8.dp, vertical = 4.dp), Alignment.Center,
) { Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = if (isCurrent) Color.White else Daura.colors.goldDeep) }

/** A chapter or a lesson in a list. [share]: how much of a chapter is read, once it is begun. */
@Composable
internal fun ListCard(number: String, name: SalahText, language: SalahLanguage, facts: String, isRead: Boolean, isCurrent: Boolean, modifier: Modifier, share: Float? = null, /** In place of a number. */ icon: ImageVector? = null, onOpen: () -> Unit) = Surface(
    onOpen, modifier.semantics(mergeDescendants = true) {}, shape = MaterialTheme.shapes.large, color = Daura.colors.card, contentColor = Daura.colors.ink, border = if (isCurrent) BorderStroke(1.5.dp, Daura.colors.gold) else null,
) {
    Row(Modifier.padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        if (icon == null) Number(number, isCurrent) else Box(Modifier.size(40.dp).background(Daura.colors.gold.copy(alpha = 0.14f), MaterialTheme.shapes.medium), Alignment.Center) { Icon(icon, null, Modifier.size(20.dp), tint = Daura.colors.goldDeep) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            SalahRichText(name, language, weight = FontWeight.Medium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                if (isCurrent) Badge("In progress", Daura.colors.goldDeep)
                if (facts.isNotEmpty()) Text(facts, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
            }
            if (share != null) LinearProgressIndicator({ share }, Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics {}, color = Daura.colors.gold, trackColor = Daura.colors.line, drawStopIndicator = {})
        }
        if (isRead) Icon(Icons.Rounded.CheckCircle, "Read", tint = Daura.colors.green) else Chevron()
    }
}

// A chapter

@Composable
fun SalahChapterScreen(id: Int, onBack: () -> Unit, onOpen: (Any) -> Unit, model: SalahModel = hiltViewModel()) {
    val book by model.book.collectAsStateWithLifecycle()
    val options by model.options.collectAsStateWithLifecycle()
    val read by model.read.collectAsStateWithLifecycle()
    val last by model.last.collectAsStateWithLifecycle()
    val chapter = book?.chapter(id)
    DauraScreen("Chapter $id", onBack, { SalahMenu(model, { close -> if (chapter != null) MarkChapter(chapter, read) { model.mark(chapter.topics.map { it.id }, it); close() } }) }, widest = Dp.Infinity) { padding ->
        val book = book
        if (chapter == null || book == null) return@DauraScreen LoadingState("Opening the chapter…")
        val current = remember(book, last, read) { book.current(last, read) }
        BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
            val columns = (maxWidth / 320.dp).toInt().coerceIn(1, 3)
            LazyColumn(
                Modifier.widthIn(max = 1180.dp), contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 4.dp, 16.dp, padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item("name") {
                    HeroCard {
                        Text("Chapter $id", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.88f))
                        SalahRichText(chapter.name, options.language, Modifier.padding(vertical = 4.dp).semantics { heading() }, SalahSize.Title, Color.White, null)
                        Text("${count(chapter.topics.size, "lesson")} · ${read.count(chapter)} read", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.88f))
                    }
                }
                cards(chapter.topics, columns) { topic, modifier ->
                    ListCard("${topic.number}", topic.name, options.language, topic.facts, topic.id in read.topics, topic.id == current?.id, modifier) { onOpen(Routes.SalahLesson(topic.id)) }
                }
            }
        }
    }
}

@Composable
private fun MarkChapter(chapter: SalahChapter, read: SalahRead, onMark: (Boolean) -> Unit) = read.has(chapter).let { isRead ->
    DropdownMenuItem({ Text(if (isRead) "Mark Chapter as Not Read" else "Mark Chapter as Read") }, { onMark(!isRead) })
}

// A lesson

/** The lessons side by side: a swipe or the buttons turn to the next and the previous one, also into another chapter. */
@Composable
fun SalahLessonScreen(id: String, onBack: () -> Unit, model: SalahModel = hiltViewModel()) {
    val book by model.book.collectAsStateWithLifecycle()
    val shown = book ?: return DauraScreen("", onBack) { LoadingState("Opening the lesson…") }
    Lessons(shown, id, onBack, model)
}

@Composable
private fun Lessons(book: SalahBook, id: String, onBack: () -> Unit, model: SalahModel) {
    val options by model.options.collectAsStateWithLifecycle()
    val read by model.read.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(remember(book, id) { book.topics.indexOfFirst { it.id == id }.coerceAtLeast(0) }) { book.topics.size }
    val topic = book.topics[pager.currentPage]
    /** The lesson that a swipe came to rest on before. */
    var settled by rememberSaveable { mutableIntStateOf(pager.settledPage) }
    LaunchedEffect(pager.settledPage) {
        // Going on from a lesson marks it as read, by swipe as by button.
        if (pager.settledPage > settled) model.mark(listOf(book.topics[settled].id), true)
        settled = pager.settledPage
        model.opened(book.topics[settled].id)
    }
    val isEnd = pager.currentPage == book.topics.lastIndex
    DauraScreen("Chapter ${topic.chapter} · Lesson ${topic.number}", onBack, {
        SalahMenu(model, { close ->
            val isRead = topic.id in read.topics
            DropdownMenuItem({ Text(if (isRead) "Mark as Not Read" else "Mark as Read") }, { model.mark(listOf(topic.id), !isRead); close() })
        })
    }, {
        Box(Modifier.fillMaxWidth().background(Daura.colors.canvas).navigationBarsPadding(), Alignment.Center) {
            Row(Modifier.widthIn(max = 720.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
                OutlinedButton({ scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = pager.currentPage > 0) { Text("Previous", textAlign = TextAlign.Center) }
                Button({ if (isEnd) { model.mark(listOf(topic.id), true); onBack() } else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text(if (isEnd) "Finish" else "Next Lesson", textAlign = TextAlign.Center)
                }
            }
        }
    }, widest = Dp.Infinity) { padding ->
        HorizontalPager(pager, Modifier.fillMaxSize().padding(padding), key = { book.topics[it].id }) { index ->
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
                SelectionContainer(Modifier.widthIn(max = 720.dp).padding(horizontal = 16.dp, vertical = 8.dp)) { LessonPage(book.topics[index], options, book.topics[index].id in read.topics, model.books) }
            }
        }
    }
}

/** What is shown together: paragraphs in one card, the rest on its own. */
internal fun parts(passages: List<SalahPassage>): List<List<SalahPassage>> = buildList<MutableList<SalahPassage>> {
    for (one in passages) if ((one.kind == Kind.Para || one.kind == Kind.Note) && lastOrNull()?.last()?.kind == one.kind) last() += one else add(mutableListOf(one))
}

@Composable
private fun LessonPage(topic: SalahTopic, options: SalahOptions, isRead: Boolean, books: Books) {
    val language = options.language
    val shapes by produceState(emptyMap<String, Float>(), topic) { value = books.shapes(topic.passages.mapNotNullTo(HashSet()) { it.picture }) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DauraCard(padding = 12.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Number("${topic.chapter}.${topic.number}", modifier = Modifier.clearAndSetSemantics {})
                SalahRichText(topic.name, language, Modifier.weight(1f).semantics { heading() }, SalahSize.Title)
                if (isRead) Badge("Read")
            }
        }
        if (topic.isGallery) Gallery(topic, language, shapes, books)
        else for (part in parts(topic.passages.filter { options.pictures || it.kind != Kind.Image })) Part(part, topic, options, shapes, books)
        if (options.notes && topic.notes.isNotEmpty()) InDirection(language) {
            Column(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(6.dp)) {
                HorizontalDivider(Modifier.width(80.dp).padding(bottom = 2.dp), color = Daura.colors.line)
                for (note in topic.notes) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${note.number}", Modifier.alignByBaseline().clearAndSetSemantics { contentDescription = "Footnote ${note.number}" }, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Daura.colors.green)
                    SalahRichText(note.text, language, Modifier.weight(1f).alignByBaseline(), SalahSize.Small, Daura.colors.muted)
                }
            }
        }
    }
}

/** A number stands where its line starts: on the right in Urdu. */
@Composable
internal fun InDirection(language: SalahLanguage, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides if (language == SalahLanguage.Urdu) LayoutDirection.Rtl else LayoutDirection.Ltr, content)

@Composable
private fun ColumnScope.Part(part: List<SalahPassage>, topic: SalahTopic, options: SalahOptions, shapes: Map<String, Float>, books: Books) {
    val first = part[0]
    val language = options.language
    when (first.kind) {
        Kind.Title, Kind.Heading -> SalahRichText(first.text.heading, language, Modifier.padding(top = 4.dp).semantics { heading() }, SalahSize.Title, Daura.colors.goldDeep)
        Kind.Arabic -> DauraCard(Modifier.border(1.dp, Daura.colors.gold.copy(alpha = 0.35f), MaterialTheme.shapes.large), padding = 14.dp) {
            ArabicText(first.arabic.orEmpty(), size = 25.sp)
            if (options.pronunciation) first.pronunciation?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = Daura.colors.goldDeep) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Daura.colors.line)
            SalahRichText(first.text, language)
        }
        Kind.Image -> first.picture?.let { file ->
            // As large as fits: pages of the first chapter are tall.
            val shape = shapes[file] ?: 1.5f
            Picture(file, shape, books, Modifier.align(Alignment.CenterHorizontally).widthIn(max = minOf(420.dp, (if (topic.chapter == 1) 700.dp else 260.dp) * shape)))
        }
        Kind.Footnote, Kind.Note -> Column(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(4.dp)) { for (one in part) SalahRichText(one.text, language, size = SalahSize.Small, color = Daura.colors.muted) }
        Kind.Para -> DauraCard(padding = 14.dp) {
            InDirection(language) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (one in part) {
                        if (one.number != null && one !== first) HorizontalDivider(color = Daura.colors.line)
                        Point(one, language)
                    }
                }
            }
        }
    }
}

@Composable
private fun Point(passage: SalahPassage, language: SalahLanguage) =
    // The cases of a point stand under its words.
    Row(Modifier.padding(start = if (passage.number == null && passage.text.ur.startsWith("•")) 42.dp else 0.dp), Arrangement.spacedBy(12.dp)) {
        passage.number?.let { number ->
            Box(Modifier.background(Daura.colors.gold.copy(alpha = 0.14f), CircleShape).sizeIn(minWidth = 30.dp, minHeight = 24.dp).padding(horizontal = 5.dp).clearAndSetSemantics { contentDescription = "Point $number" }, Alignment.Center) {
                Text("$number", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Daura.colors.goldDeep)
            }
        }
        SalahRichText(passage.text, language, Modifier.weight(1f))
    }

@Composable
private fun Picture(file: String, shape: Float, books: Books, modifier: Modifier = Modifier, about: String? = null) {
    val picture by produceState(books.ready(file), file) { value = books.picture(file) }
    Box(modifier.fillMaxWidth().aspectRatio(shape).clip(MaterialTheme.shapes.medium).background(Daura.colors.stripe)) { picture?.let { Image(it, about, Modifier.matchParentSize(), contentScale = ContentScale.Fit) } }
}

/** The last chapter: each position's picture with its name. */
@Composable
private fun Gallery(topic: SalahTopic, language: SalahLanguage, shapes: Map<String, Float>, books: Books) = BoxWithConstraints {
    val columns = if (maxWidth >= 600.dp) 3 else 2
    val pictures = remember(topic) { topic.passages.zipWithNext().filter { it.first.kind == Kind.Image } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (row in pictures.chunked(columns)) Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(12.dp)) {
            for ((picture, line) in row) DauraCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
                Picture(picture.picture.orEmpty(), shapes[picture.picture] ?: 1.5f, books, Modifier.padding(bottom = 6.dp))
                SalahRichText(line.text.caption, language, size = SalahSize.Small)
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
