package com.mujassir.daura.feature.practice

import android.content.res.AssetManager
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.content.tajweed.text
import com.mujassir.daura.core.data.lessons.WordLevel
import com.mujassir.daura.core.data.settings.Explained
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.ExplainedLayout
import com.mujassir.daura.core.design.ExplanationText
import com.mujassir.daura.core.design.LocalArabicFont
import com.mujassir.daura.core.design.inUrdu
import com.mujassir.daura.reciteengine.Rule
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.flow.StateFlow

// The words of the Qur'an as a practice shows them.

internal val WordLevel.title get() = when (this) {
    WordLevel.Ok -> "Correct"
    WordLevel.Tip -> "Correct, with a tajweed tip"
    WordLevel.Maybe -> "Can be improved"
    WordLevel.Likely -> "Mistake or missed"
}
@Composable
internal fun WordLevel.color(): Color = when (this) {
    WordLevel.Ok -> Daura.colors.green
    WordLevel.Tip -> Daura.colors.tip
    WordLevel.Maybe -> Daura.colors.goldDeep
    WordLevel.Likely -> Daura.colors.red
}
@Composable
internal fun scoreColor(score: Double) = if (score >= 0.9) Daura.colors.green else if (score >= 0.6) Daura.colors.goldDeep else Daura.colors.red

typealias Spelling = (ayah: Int, words: List<String>) -> List<String>

/** The checked words as the chosen font writes them. */
internal fun spelling(text: QuranText?, surah: Int, font: ArabicFont): Spelling = { ayah, words ->
    val verse = if (font == ArabicFont.IndoPak) text?.verse(surah, ayah) else null
    if (verse == null) words else text!!.spelled(words, verse)
}
@Composable
internal fun rememberSpelling(quran: QuranContent, surah: Int): Spelling {
    val font = LocalArabicFont.current
    val text by produceState(quran.textNow) { value = quran.text() }
    return remember(text, surah, font) { spelling(text, surah, font) }
}

/** The number at an ayah's end. */
internal fun ayahEnd(number: Int, font: ArabicFont, size: TextUnit, assets: AssetManager): AnnotatedString {
    val digits = number.toString().map { '٠' + (it - '0') }.joinToString("")
    val own = SpanStyle(fontFamily = font.family(assets), fontSize = size)
    return when (font) {
        // This font draws its own ring around a number.
        ArabicFont.Madinah -> AnnotatedString(digits, own)
        // The ornate brackets are this font's, which has no digits. Android's own font has only thin ones.
        ArabicFont.IndoPak -> buildAnnotatedString {
            withStyle(own) { append("\uFD3F") }
            append(font.styled(digits, size, assets))
            withStyle(own) { append("\uFD3E") }
        }
        ArabicFont.System -> font.styled("\uFD3F$digits\uFD3E", size, assets)
    }
}

private fun wordsStyle(size: TextUnit, font: ArabicFont, align: TextAlign) = TextStyle(
    fontSize = size, lineHeight = size * (if (font == ArabicFont.IndoPak) 2.0f else 1.6f) * (1 + font.lineSpace / 2),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None), platformStyle = PlatformTextStyle(includeFontPadding = true),
    textDirection = TextDirection.Rtl, textAlign = align, localeList = LocaleList("ar"),
)

/**
 * An ayah as running text, its words in their colours. A missed word is also underlined, so that colour is not the only sign.
 * [levels]: by the word's place in the ayah. [current]: the word being recited or to go on from. [onWord]: a word was tapped.
 */
@Composable
internal fun AyahWords(
    words: List<String>, number: Int, levels: Map<Int, WordLevel>, modifier: Modifier = Modifier, current: Int? = null, size: TextUnit = 26.sp, align: TextAlign = TextAlign.Start,
    /** Keeps the current word of a long ayah on the screen. */ follow: Boolean = false, onWord: ((Int) -> Unit)? = null,
) {
    val font = LocalArabicFont.current
    val assets = LocalContext.current.assets
    val colors = Daura.colors
    val paint = WordLevel.entries.associateWith { it.color() }
    val tap by rememberUpdatedState(onWord)
    // Setting the words in the font is the slow part, and does not change with their colours.
    val styled = remember(words, font, size) { words.map { font.styled("$it ", size, assets) } }
    val tappable = onWord != null
    val line = remember(styled, levels, current, tappable, colors, number) {
        buildAnnotatedString {
            styled.forEachIndexed { index, word ->
                val level = levels[index]
                val style = SpanStyle(
                    color = level?.let(paint::get) ?: colors.ink, textDecoration = if (level == WordLevel.Likely) TextDecoration.Underline else null,
                    background = if (index == current) colors.gold.copy(alpha = 0.3f) else Color.Unspecified,
                )
                val draw: AnnotatedString.Builder.() -> Unit = { withStyle(style) { append(word) } }
                if (tappable) withLink(LinkAnnotation.Clickable("$index", TextLinkStyles(SpanStyle())) { tap?.invoke(index) }) { draw() } else draw()
            }
            withStyle(SpanStyle(color = colors.gold)) { append(ayahEnd(number, font, size, assets)) }
        }
    }
    val wrong = levels.values.count { !it.isRight }
    val view = remember { BringIntoViewRequester() }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    if (follow && words.size > 15) LaunchedEffect(current, layout) {
        val at = layout?.takeIf { current != null }?.let { it to styled.take(current!!).sumOf { word -> word.length } } ?: return@LaunchedEffect
        val (text, start) = at
        if (start >= text.layoutInput.text.length) return@LaunchedEffect
        val number = text.getLineForOffset(start)
        view.bringIntoView(Rect(0f, text.getLineTop(maxOf(0, number - 1)), 1f, text.getLineBottom(minOf(text.lineCount - 1, number + 1))))
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Text(
            line, modifier.fillMaxWidth().bringIntoViewRequester(view).semantics { if (levels.isNotEmpty()) stateDescription = if (wrong == 0) "All correct" else if (wrong == 1) "1 word to work on" else "$wrong words to work on" },
            style = wordsStyle(size, font, align), onTextLayout = { layout = it },
        )
    }
}

/** An ayah whose words can be covered. A covered word keeps its place, so that nothing moves when it appears. */
@Composable
internal fun CoveredAyah(
    words: List<String>, number: Int, levels: Map<Int, WordLevel>, shown: Set<Int>, hinted: Set<Int>, /** To recite now. */ next: Int?, highlighted: Int?, onWord: (Int) -> Unit, onNumber: () -> Unit,
) {
    val font = LocalArabicFont.current
    val assets = LocalContext.current.assets
    val colors = Daura.colors
    val size = 27.sp
    val style = wordsStyle(size, font, TextAlign.Center)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            words.forEachIndexed { index, word ->
                key(index) {
                    val visible = index in shown
                    val level = levels[index]
                    val color = level?.color() ?: if (index in hinted) colors.goldDeep else colors.ink
                    val styled = remember(word, font) { font.styled(word, size, assets) }
                    val seen by animateFloatAsState(if (visible) 1f else 0f, tween(250), label = "word")
                    val cover = if (next == index) colors.green.copy(alpha = 0.32f) else colors.muted.copy(alpha = 0.2f)
                    Box(
                        Modifier.widthIn(min = 24.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (highlighted == index) colors.gold.copy(alpha = 0.3f) else Color.Transparent)
                            .clickable(role = Role.Button) { onWord(index) }
                            .clearAndSetSemantics {
                                contentDescription = if (visible) word else "Covered word ${index + 1}"
                                if (visible && level != null) stateDescription = level.title else if (index in hinted) stateDescription = "Hint"
                                role = Role.Button
                                onClick { onWord(index); true }
                            }
                            .drawBehind {
                                val height = 17.sp.toPx()
                                if (seen < 1f) drawRoundRect(cover.copy(alpha = cover.alpha * (1 - seen)), Offset(0f, (this.size.height - height) / 2), Size(this.size.width, height), CornerRadius(height / 2))
                                // Asked for, or missed: a line under the word.
                                if (visible && (index in hinted || level == WordLevel.Likely)) drawRect(if (index in hinted) colors.gold else color, Offset(0f, this.size.height - 3.dp.toPx()), Size(this.size.width, 2.dp.toPx()))
                            },
                        contentAlignment = Alignment.Center,
                    ) { Text(styled, Modifier.graphicsLayer { alpha = seen }, color = color, style = style, softWrap = false) }
                }
            }
            Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clickable(role = Role.Button, onClick = onNumber).clearAndSetSemantics { contentDescription = "Hear ayah $number"; role = Role.Button; onClick { onNumber(); true } }, contentAlignment = Alignment.Center) {
                Text(remember(number, font) { ayahEnd(number, font, size, assets) }, color = colors.gold, style = style, softWrap = false)
            }
        }
    }
}

/** What the colours mean. */
@Composable
internal fun MarkLegend(mode: CheckMode, modifier: Modifier = Modifier, mistake: String = "Mistake or missed") =
    FlowRow(modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(4.dp)) {
        for (level in WordLevel.entries) if (level != WordLevel.Tip || mode == CheckMode.Tajweed) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(level.color(), CircleShape))
            Spacer(Modifier.width(5.dp))
            Text(
                when (level) { WordLevel.Tip -> "Tajweed tip"; WordLevel.Likely -> mistake; else -> level.title }, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted,
                textDecoration = if (level == WordLevel.Likely) TextDecoration.Underline else null,
            )
        }
    }

/** An open microphone, with bars at both sides that move with the student's voice. */
@Composable
internal fun LiveMicrophone(levels: StateFlow<List<Float>>, on: Boolean) {
    val heard = levels.collectAsStateWithLifecycle()
    val still = rememberStill()
    val colors = Daura.colors
    val breath = if (on && !still) rememberInfiniteTransition(label = "listening").animateFloat(0f, 0.08f, infiniteRepeatable(tween(1050), RepeatMode.Reverse), label = "breath") else null
    Box(Modifier.fillMaxWidth().height(84.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().drawBehind {
            val all = if (on) heard.value else emptyList()
            val now = all.lastOrNull() ?: 0f
            val middle = Offset(size.width / 2, size.height / 2)
            val radius = 34.dp.toPx()
            if (on) {
                val extra = breath?.value ?: 0f
                drawCircle(colors.gold.copy(alpha = 0.12f), radius * (1 + extra + if (still) 0f else now * 0.24f), middle)
                drawCircle(colors.gold.copy(alpha = 0.2f), radius * (1 + extra / 2 + if (still) 0f else now * 0.14f), middle)
            }
            // The last second of the voice, the newest next to the microphone.
            for (index in 0 until 12) {
                val level = all.getOrNull(all.size - 1 - index) ?: 0f
                val height = 5.dp.toPx() + 45.dp.toPx() * level
                val away = radius + 16.dp.toPx() + index * 8.dp.toPx()
                val color = colors.gold.copy(alpha = (0.85f - 0.05f * index) * if (on) 1f else 0.3f)
                for (x in listOf(middle.x - away - 4.dp.toPx(), middle.x + away)) drawRoundRect(color, Offset(x, middle.y - height / 2), Size(4.dp.toPx(), height), CornerRadius(2.dp.toPx()))
            }
        })
        StageCircle(Icons.Rounded.Mic, if (on) colors.gold else colors.quiet)
    }
}

/** The round sign over the buttons: the microphone, a tick, a pause. */
@Composable
internal fun StageCircle(icon: ImageVector, color: Color) =
    Box(Modifier.size(68.dp).background(color, CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(32.dp), tint = Color.White) }

/** The words and buttons at the bottom of a practice. */
@Composable
internal fun PracticeBar(content: @Composable ColumnScope.() -> Unit) = Surface(color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 6.dp) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 640.dp).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally, content)
    }
}

@Composable
internal fun StageText(text: String, color: Color) =
    Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = color)

/** A word to hear, by its place in what [WordSheet] was given. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WordSheet(
    words: List<String>, marks: Map<Int, Mark>, chosen: Int, player: WordPlayer, hasVoice: Boolean, onChoose: (Int) -> Unit, onPlay: (word: Int, clear: Boolean, own: Boolean) -> Unit, onClose: () -> Unit,
) {
    val state by player.state.collectAsStateWithLifecycle()
    val word = chosen.coerceIn(0, words.size - 1)
    val mark = marks[word]
    val own = hasVoice && mark?.from != null
    LaunchedEffect(word) { onPlay(word, true, own) }
    ModalBottomSheet({ player.stop(); onClose() }, containerColor = Daura.colors.canvas) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // Arabic goes on to the left.
                IconButton({ onChoose(word + 1) }, enabled = word + 1 < words.size) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Next word", tint = if (word + 1 < words.size) Daura.colors.green else Daura.colors.line) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    ArabicLabel(words[word], size = 42.sp, color = mark?.level?.color() ?: Daura.colors.ink)
                    Text(mark?.level?.title ?: "Word ${word + 1} of ${words.size}", style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, color = mark?.level?.color() ?: Daura.colors.muted)
                }
                IconButton({ onChoose(word - 1) }, enabled = word > 0) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Previous word", tint = if (word > 0) Daura.colors.green else Daura.colors.line) }
            }
            Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                VoiceButton("Clear Reading", Icons.Rounded.RecordVoiceOver, state.playing == WordPlayer.Playing.Clear, Modifier.weight(1f), loading = state.playing == WordPlayer.Playing.Loading) { onPlay(word, true, false) }
                VoiceButton("Your Voice", Icons.Rounded.Mic, state.playing == WordPlayer.Playing.Own, Modifier.weight(1f), enabled = own) { onPlay(word, false, true) }
            }
            if (own) TextButton({ onPlay(word, true, true) }) { Icon(Icons.Rounded.Compare, null); Spacer(Modifier.width(8.dp)); Text("Compare Both") }
            else if (marks.isEmpty()) Note("After you recite the ayah, tap a word in your attempt to compare it with your own voice.", align = TextAlign.Center)
            else if (hasVoice) Note("This word was not heard in this attempt.", align = TextAlign.Center)
            Problem(state.problem)
            if (mark != null && mark.rules.isNotEmpty()) WordHelp(mark)
        }
    }
}

@Composable
private fun VoiceButton(title: String, icon: ImageVector, on: Boolean, modifier: Modifier, loading: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = FilledTonalButton(
    onClick, modifier.fillMaxHeight().heightIn(min = 52.dp), enabled, contentPadding = PaddingValues(10.dp),
    colors = if (on) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer),
) {
    if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(if (on) Icons.Rounded.GraphicEq else icon, null, Modifier.size(20.dp))
    Spacer(Modifier.width(8.dp))
    Text(title, textAlign = TextAlign.Center)
}

/** Why a word was marked, and what to do about it. Each rule once. */
@Composable
private fun WordHelp(mark: Mark) = DauraCard(padding = 14.dp) { ExplainedLayout {
    val rules = remember(mark) { mark.rules.zip(mark.notes + List(mark.rules.size) { "" }).mapNotNull { (key, note) -> Rule.of(key)?.let { it to note } }.distinctBy { it.first } }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        for ((rule, note) in rules) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            RuleName(rule)
            heardInstead(rule, note)?.let { ExplanationText(it, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = mark.level.color()) }
            Note(rule.text.meaning)
            Tip(rule.text.tip)
        }
        if (mark.level == WordLevel.Tip) ExplanationText(Explained("Tips can be wrong. Ask your teacher when you are unsure.", "مشورے غلط بھی ہو سکتے ہیں۔ شک ہو تو اپنے استاد سے پوچھیں۔"), style = MaterialTheme.typography.bodySmall)
    }
} }

@Composable
internal fun Tip(text: Explained) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Icon(Icons.Rounded.Lightbulb, null, Modifier.size(20.dp), tint = Daura.colors.goldDeep)
    ExplanationText(text, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.ink)
}

/** A rule's name in Arabic, with the English before it unless rules are explained in Urdu. */
@Composable
internal fun RuleName(rule: Rule) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
    if (!inUrdu) Text(rule.text.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
    val style = if (inUrdu) MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold) else MaterialTheme.typography.titleSmall
    Text(rule.text.arabic, style = style.copy(localeList = LocaleList("ar")), color = if (inUrdu) Daura.colors.ink else Daura.colors.green)
}

/** The Bismillah above the words being practised. It is not one of them, so it is not marked. At-Tawbah has none. */
@Composable
internal fun BismillahLine(surah: Int, modifier: Modifier = Modifier) {
    // Green and gold are the marks of recited words.
    if (surah != 9) ArabicText(LocalArabicFont.current.bismillah, modifier, 24.sp, Daura.colors.muted, TextAlign.Center)
}
