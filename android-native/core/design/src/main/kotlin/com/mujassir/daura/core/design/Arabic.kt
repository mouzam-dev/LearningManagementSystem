package com.mujassir.daura.core.design

import android.content.res.AssetManager
import android.graphics.Typeface
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The typeface of all Arabic in the app, except the 15- and 16-line mushafs, which are laid out for Indo-Pak. */
enum class ArabicFont(val key: String, val title: String, val detail: String, private val asset: String?, val lineSpace: Float) {
    IndoPak("indopak", "Indo-Pak", "As in mushafs from Pakistan and India", "IndoPakNastaleeq.ttf", 0.25f),
    Madinah("madinah", "Madinah Mushaf", "As in the Madinah Mushaf and Quran.com", "UthmanicHafs.ttf", 0.35f),
    System("system", "System", "This phone's own Arabic font", null, 0.35f);

    val bismillah get() = if (this == IndoPak) "بِسْمِ اللّٰهِ الرَّحْمٰنِ الرَّحِیْمِ" else "بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ"

    fun family(assets: AssetManager): FontFamily = asset?.let { name -> loaded.getOrPut(name) { FontFamily(Font(name, assets)) } } ?: FontFamily.Default

    /** For drawing without Compose. */
    fun typeface(assets: AssetManager): Typeface = asset?.let { name -> faces.getOrPut(name) { Typeface.createFromAsset(assets, name) } } ?: Typeface.DEFAULT

    /**
     * [text] in this face. The two Qur'an fonts have blank glyphs or black dots for much that is not in the Qur'an, and
     * Android would show those rather than fall back. So digits and punctuation, and any word with a letter they lack,
     * are set in the phone's plain Arabic font.
     */
    fun styled(text: String, size: TextUnit, assets: AssetManager): AnnotatedString {
        val own = SpanStyle(fontFamily = family(assets), fontSize = size)
        if (this == System) return AnnotatedString(text, own)
        val plain = SpanStyle(fontFamily = FontFamily.Default, fontSize = size * 0.8f)
        val lackingStyle = SpanStyle(fontFamily = FontFamily.Default, fontSize = size * 0.9f)
        return buildAnnotatedString {
            val run = StringBuilder()
            var lacking = false
            fun flush() {
                if (run.isEmpty()) return
                withStyle(if (lacking) lackingStyle else own) { append(run.toString()) }
                run.clear()
                lacking = false
            }
            text.codePoints().forEach { code ->
                when {
                    Character.isWhitespace(code) -> { flush(); withStyle(own) { append(String(Character.toChars(code))) } }
                    isPlain(code) -> { flush(); withStyle(plain) { append(String(Character.toChars(code))) } }
                    else -> {
                        if (if (this@ArabicFont == IndoPak) code in blankInIndoPak else dotInMadinah(code)) lacking = true
                        run.appendCodePoint(if (this@ArabicFont == Madinah) when (code) { 0x652 -> 0x6E1; 0x6DF -> 0x652; else -> code } else code)
                    }
                }
            }
            flush()
        }
    }

    companion object {
        private val faces = java.util.concurrent.ConcurrentHashMap<String, Typeface>()
        private val loaded = java.util.concurrent.ConcurrentHashMap<String, FontFamily>()
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: IndoPak

        /** Digits and everyday punctuation. */
        fun isPlain(code: Int) = code in 0x21..0x7E || code == 0xAB || code == 0xBB || code == 0x60C || code == 0x61B || code == 0x61F ||
            code in 0x660..0x66D || code == 0x6D4 || code in 0x6F0..0x6F9 || code in 0x2010..0x2026 || code == 0xFD3E || code == 0xFD3F || code == 0xFDFA

        private val blankInIndoPak = setOf(0x679, 0x67C, 0x67E, 0x685, 0x686, 0x688, 0x689, 0x691, 0x693, 0x696, 0x698, 0x69A, 0x6A4, 0x6AB, 0x6BC, 0x6CD, 0x6D0)
        private fun dotInMadinah(code: Int) = code in 0x600..0x60B || code in 0x60D..0x61A || code == 0x620 || code in 0x63B..0x63F ||
            code in 0x658..0x65D || code == 0x65F || code == 0x66F || code in 0x672..0x6D5 || code == 0x6E3 || code == 0x6EB || code == 0x6EE ||
            code == 0x6EF || code in 0x6FA..0x6FF
    }
}

/** The font chosen in Settings. The app provides it once. */
val LocalArabicFont = compositionLocalOf { ArabicFont.IndoPak }

private fun arabicStyle(size: TextUnit, font: ArabicFont, align: TextAlign) = TextStyle(
    fontSize = size,
    // The fonts are tall: the space is added to the height of the letters, and nothing is cut.
    lineHeight = size * (if (font == ArabicFont.IndoPak) 2.0f else 1.6f) * (1 + font.lineSpace / 2),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    platformStyle = PlatformTextStyle(includeFontPadding = true),
    textDirection = TextDirection.Rtl,
    textAlign = align,
    localeList = LocaleList("ar"),
)

/** Arabic that reads from the right and grows with the phone's text size. It is never cut to fewer lines. */
@Composable
fun ArabicText(
    text: String, modifier: Modifier = Modifier, size: TextUnit = 26.sp, color: Color = Daura.colors.ink, align: TextAlign = TextAlign.Start,
    font: ArabicFont = LocalArabicFont.current,
) {
    val assets = LocalContext.current.assets
    ArabicBlock(remember(text, size, font) { font.styled(text, size, assets) }, modifier, size, color, align, font)
}

/** The same for words that each have a colour of their own; [color] where that is null. [boxed]: a word to point at, with a box behind it. */
@Composable
fun ArabicText(words: List<Pair<String, Color?>>, modifier: Modifier = Modifier, size: TextUnit = 26.sp, color: Color = Daura.colors.ink, boxed: Int? = null) {
    val assets = LocalContext.current.assets
    val font = LocalArabicFont.current
    val styled = remember(words, size, font) {
        buildAnnotatedString {
            words.forEachIndexed { index, (word, its) ->
                if (index > 0) append(font.styled(" ", size, assets))
                withStyle(SpanStyle(color = its ?: Color.Unspecified)) { append(font.styled(word, size, assets)) }
            }
        }
    }
    val laidOut = remember { mutableStateOf<TextLayoutResult?>(null) }
    val tint = Daura.colors.goldDeep.copy(alpha = 0.2f)
    // A background of the text itself would give each piece of the word a box of its own height.
    ArabicBlock(styled, modifier, size, color, TextAlign.Start, font, { laidOut.value = it }, Modifier.drawBehind {
        val layout = laidOut.value ?: return@drawBehind
        val word = words.getOrNull(boxed ?: return@drawBehind) ?: return@drawBehind
        val from = words.take(boxed).sumOf { it.first.length + 1 }
        if (from + word.first.length > layout.layoutInput.text.length) return@drawBehind
        val area = layout.getPathForRange(from, from + word.first.length).getBounds()
        val aside = 4.dp.toPx()
        val within = area.height * 0.08f
        drawRoundRect(tint, Offset(area.left - aside, area.top + within), Size(area.width + 2 * aside, area.height - 2 * within), CornerRadius(9.dp.toPx()))
    })
}

@Composable
private fun ArabicBlock(styled: AnnotatedString, modifier: Modifier, size: TextUnit, color: Color, align: TextAlign, font: ArabicFont, onLayout: (TextLayoutResult) -> Unit = {}, behind: Modifier = Modifier) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Text(styled, modifier.fillMaxWidth().then(behind), color = color, onTextLayout = onLayout, style = arabicStyle(size, font, align))
    }

/** A short piece of Arabic beside other text: a name, a title, a single letter. As wide as it needs. */
@Composable
fun ArabicLabel(
    text: String, modifier: Modifier = Modifier, size: TextUnit = 20.sp, color: Color = Daura.colors.ink, font: ArabicFont = LocalArabicFont.current,
) {
    val assets = LocalContext.current.assets
    val styled = remember(text, size, font) { font.styled(text, size, assets) }
    Text(styled, modifier, color = color, style = arabicStyle(size, font, TextAlign.Center))
}

/** Urdu. The language is named, so that the phone uses its Nastaliq letters where it has them. */
@Composable
fun UrduText(text: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified) {
    Text(text, modifier, color = color, style = style.copy(textDirection = TextDirection.Rtl, localeList = LocaleList("ur"), lineHeight = style.fontSize * 2))
}

/** This style for a line of Urdu in Nastaliq, which looks much smaller than Latin letters of the same size. */
@Composable
fun TextStyle.inNastaliq() = copy(
    fontSize = fontSize * 1.12f, fontFamily = nastaliq(LocalContext.current.assets), lineHeight = TextUnit.Unspecified, letterSpacing = TextUnit.Unspecified,
    textDirection = TextDirection.Rtl, localeList = LocaleList("ur"),
)

/** Urdu in Nastaliq. The Arabic words in it, marked as {words}, are in the chosen Arabic font. */
@Composable
fun Nastaliq(text: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified, align: TextAlign = TextAlign.Right, maxLines: Int = Int.MAX_VALUE) {
    val font = LocalArabicFont.current
    val assets = LocalContext.current.assets
    // Nastaliq looks much smaller than Latin letters of the same size.
    val size = style.fontSize * 1.12f
    val styled = remember(text, font, size) {
        buildAnnotatedString {
            // The mark keeps a line that starts with a digit or a quotation mark running from the right.
            append('\u200F')
            text.split('{', '}').forEachIndexed { index, part ->
                if (index % 2 == 0) append(part) else withStyle(SpanStyle(localeList = LocaleList("ar"))) { append(font.styled(part, size * 1.2f, assets)) }
            }
        }
    }
    Text(styled, modifier, color, maxLines = maxLines, overflow = TextOverflow.Ellipsis, textAlign = align, style = style.copy(
        fontSize = size, fontFamily = nastaliq(assets), lineHeight = TextUnit.Unspecified, letterSpacing = TextUnit.Unspecified, textDirection = TextDirection.Rtl, localeList = LocaleList("ur"),
    ))
}

private var urduFace: FontFamily? = null
/** Noto Nastaliq Urdu. It comes with the app, as many phones have no Nastaliq. */
fun nastaliq(assets: AssetManager): FontFamily = urduFace ?: FontFamily(listOf(FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold).map { Font("NotoNastaliqUrdu.ttf", assets, it) }).also { urduFace = it }
