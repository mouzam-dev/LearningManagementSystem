package com.mujassir.daura.feature.prayer

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.mujassir.daura.core.content.prayer.SalahLanguage
import com.mujassir.daura.core.content.prayer.SalahText
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.LocalArabicFont
import com.mujassir.daura.core.design.nastaliq

/**
 * A piece of the book's text. In the file `<red>` marks a ruling, `<b>`, `<i>` and `<ar>` are bold, italic and Arabic, and a
 * number like (3) after a word points to a footnote: then [note] is true.
 */
internal data class SalahRun(val text: String, val isArabic: Boolean = false, val isRuling: Boolean = false, val isBold: Boolean = false, val isItalic: Boolean = false, val note: Boolean = false) {
    companion object {
        private val tag = Regex("<(/?)([a-z]+)>")
        // Longer numbers in brackets are pages of other books.
        private val mark = Regex("(?<![\\s(])\\(([0-9۰-۹]{1,2})\\)")

        fun of(text: String): List<SalahRun> = buildList {
            val open = HashMap<String, Int>()
            fun has(name: String) = (open[name] ?: 0) > 0
            fun add(part: String) {
                if (part.isEmpty()) return
                if (has("ar")) { add(SalahRun(part, isArabic = true)); return }
                fun plain(words: String) { if (words.isNotEmpty()) add(SalahRun(words, isRuling = has("red"), isBold = has("b") || has("red"), isItalic = has("i"))) }
                var at = 0
                for (match in mark.findAll(part)) {
                    // The word before it can be in a tag that has just closed.
                    if (match.range.first == 0 && lastOrNull()?.text?.last()?.let { it.isWhitespace() || it == '(' } != false) continue
                    plain(part.substring(at, match.range.first))
                    add(SalahRun(match.groupValues[1].map { it.digitToInt() }.joinToString(""), note = true))
                    at = match.range.last + 1
                }
                plain(part.substring(at))
            }
            var at = 0
            for (match in tag.findAll(text)) {
                add(text.substring(at, match.range.first))
                open.merge(match.groupValues[2], if (match.groupValues[1].isEmpty()) 1 else -1, Int::plus)
                at = match.range.last + 1
            }
            add(text.substring(at))
        }
    }
}

internal enum class SalahSize(val latin: TextUnit, val urdu: TextUnit) { Small(14.sp, 16.sp), Body(17.sp, 19.sp), Title(20.sp, 22.sp) }

/** The book's text in the chosen language. [ruling] null leaves the colour to [color], as on the green card. */
@Composable
internal fun SalahRichText(
    text: SalahText, language: SalahLanguage, modifier: Modifier = Modifier, size: SalahSize = SalahSize.Body, color: Color = Daura.colors.ink, ruling: Color? = Daura.colors.goldDeep, weight: FontWeight = FontWeight.Normal,
) {
    val font = LocalArabicFont.current
    val assets = LocalContext.current.assets
    val green = Daura.colors.green
    val isUrdu = language == SalahLanguage.Urdu
    // Nastaliq looks much smaller than Latin letters of the same size.
    val points = if (isUrdu) size.urdu else size.latin
    val usual = if (size == SalahSize.Title) FontWeight.SemiBold else weight
    val styled = remember(text, language, points, font, ruling, green) {
        buildAnnotatedString {
            // The mark keeps a line that starts with a digit or a quotation mark running the right way.
            append(if (isUrdu) '\u200F' else '\u200E')
            for (run in SalahRun.of(text[language])) when {
                run.isArabic -> withStyle(SpanStyle(localeList = LocaleList("ar"))) { append(font.styled(run.text, points * 1.2f, assets)) }
                run.note -> withStyle(SpanStyle(green, points * 0.65f, FontWeight.Bold, baselineShift = BaselineShift(0.45f))) { append('\u2009'); append(run.text) }
                else -> withStyle(SpanStyle(if (run.isRuling && ruling != null) ruling else Color.Unspecified, fontWeight = if (run.isBold) FontWeight.SemiBold else null, fontStyle = if (run.isItalic && !isUrdu) FontStyle.Italic else null)) {
                    // At full size it reaches into the line below.
                    run.text.split('ﷺ').forEachIndexed { index, words -> if (index > 0) withStyle(SpanStyle(fontSize = points * 0.7f)) { append('ﷺ') }; append(words) }
                }
            }
        }
    }
    Text(
        styled, modifier.fillMaxWidth(), color, textAlign = if (isUrdu) TextAlign.Right else TextAlign.Left,
        style = MaterialTheme.typography.bodyLarge.merge(TextStyle(fontSize = points, fontWeight = usual, lineHeight = if (isUrdu) TextUnit.Unspecified else points * 1.4f, textDirection = if (isUrdu) TextDirection.Rtl else TextDirection.Ltr,
            // Urdu in Latin letters, so that TalkBack does not read it as English.
            localeList = LocaleList(when (language) { SalahLanguage.English -> "en"; SalahLanguage.Urdu -> "ur"; SalahLanguage.Roman -> "ur-Latn" })))
            .let { if (isUrdu) it.copy(fontFamily = nastaliq(assets), lineHeight = TextUnit.Unspecified, letterSpacing = TextUnit.Unspecified) else it },
    )
}
