package com.mujassir.daura.feature.arabic

import android.content.res.AssetManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.mujassir.daura.core.content.arabic.ArabicWords
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.LocalArabicFont

/** A text cut where Arabic starts and ends, with marks that keep it in the right order. */
internal data class MixedRuns(val runs: List<Run>, /** All of it is Arabic, and reads from the right. */ val isArabic: Boolean) {
    data class Run(val text: String, val isArabic: Boolean)
    val text get() = runs.joinToString("") { it.text }

    companion object {
        private fun isArabic(code: Int) = code in 0x600..0x6FF || code in 0xFB50..0xFEFC

        /**
         * In a sentence in Latin letters «مِصْر → مِصْرِيّ» reads from the left, so what stands between two Arabic words
         * gets a mark (U+200E) on both sides. A sentence all in Arabic is left alone.
         */
        fun of(text: String): MixedRuns {
            val runs = ArrayList<Run>()
            val run = StringBuilder()
            var arabic = false
            var latin = false
            for (code in text.codePoints()) {
                val its = isArabic(code)
                if (!its && Character.isLetter(code)) latin = true
                // A space belongs to the run it is in.
                if (run.isNotEmpty() && code != ' '.code && its != arabic) { runs += Run(run.toString(), arabic); run.clear() }
                if (run.isEmpty()) arabic = its
                run.appendCodePoint(code)
            }
            if (run.isNotEmpty()) runs += Run(run.toString(), arabic)
            if (!latin) return MixedRuns(runs, runs.any { it.isArabic })
            return MixedRuns(runs.mapIndexed { index, one ->
                // Blanks to fill, dots and ← stand inside one Arabic sentence.
                if (one.isArabic || index == 0 || index == runs.lastIndex || one.text.any { it in "_.…←" } || one.text.isBlank() || one.text.trim() == "-") one
                else one.copy(text = "\u200E${one.text}\u200E")
            }, false)
        }
    }
}

/** English or Roman Urdu with Arabic words in it, or a short Arabic text. The Arabic is larger, in the chosen font. */
@Composable
internal fun MixedText(text: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified, align: TextAlign = TextAlign.Left, maxLines: Int = Int.MAX_VALUE) {
    val font = LocalArabicFont.current
    val assets = LocalContext.current.assets
    val mixed = remember(text) { MixedRuns.of(text) }
    if (mixed.runs.none { it.isArabic }) return Text(text, modifier, color, style = style, textAlign = align, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    val styled = remember(mixed, font, style.fontSize) {
        buildAnnotatedString {
            for (run in mixed.runs) if (run.isArabic) withStyle(SpanStyle(localeList = LocaleList("ar"))) { append(font.styled(run.text, style.fontSize * 1.3f, assets)) } else append(run.text)
        }
    }
    // Without the direction, a line that starts with an Arabic word would be laid out from the right. Lines grow with the tall letters.
    Text(styled, modifier, color, style = style.copy(lineHeight = TextUnit.Unspecified, textDirection = if (mixed.isArabic) TextDirection.Rtl else TextDirection.Ltr),
        textAlign = align, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** A meaning in the chosen language, or in both with the Urdu below. [short]: only one, where there is no room for two. [hugs]: see [UrduMeaning]. */
@Composable
internal fun MeaningText(
    words: ArabicWords, meaning: Meaning, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Daura.colors.ink, short: Boolean = false, centered: Boolean = false,
    hugs: Boolean = false, maxLines: Int = Int.MAX_VALUE,
) {
    val align = if (centered) TextAlign.Center else TextAlign.Left
    if (!meaning.hasEnglish) UrduMeaning(words, meaning, modifier, style, color, centered, hugs || short, maxLines)
    else if (meaning.hasUrdu && !short) Column(modifier, Arrangement.spacedBy(3.dp), if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        MixedText(words.en, style = style, color = color, align = align)
        UrduMeaning(words, meaning, style = style, color = Daura.colors.muted, centered = centered, hugs = hugs)
    } else MixedText(words.en, modifier, style, color, align, maxLines)
}

/**
 * A meaning in Urdu, in the letters chosen in Options; in Roman Urdu where the other is not written yet. [hugs]: next to
 * other text on the left, it takes only the width it needs instead of starting from the right.
 */
@Composable
internal fun UrduMeaning(words: ArabicWords, meaning: Meaning, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Daura.colors.ink, centered: Boolean = false, hugs: Boolean = false, maxLines: Int = Int.MAX_VALUE) {
    val urdu = words.urdu?.takeIf { meaning.isInUrduLetters } ?: return MixedText(words.ur, modifier, style, color, if (centered) TextAlign.Center else TextAlign.Left, maxLines)
    Nastaliq(urdu, if (hugs) modifier else modifier.fillMaxWidth(), style, color, if (centered) TextAlign.Center else TextAlign.Right, maxLines)
}

/** Urdu in Nastaliq. The Arabic words in it, marked as {words}, are in the chosen Arabic font. */
@Composable
internal fun Nastaliq(text: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified, align: TextAlign = TextAlign.Right, maxLines: Int = Int.MAX_VALUE) {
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

private var loaded: FontFamily? = null
/** Noto Nastaliq Urdu. It comes with the app, as many phones have no Nastaliq. */
private fun nastaliq(assets: AssetManager) = loaded ?: FontFamily(listOf(FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold).map { Font("NotoNastaliqUrdu.ttf", assets, it) }).also { loaded = it }
