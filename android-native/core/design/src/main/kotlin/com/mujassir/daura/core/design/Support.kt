package com.mujassir.daura.core.design

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import com.mujassir.daura.core.data.settings.Explained
import com.mujassir.daura.core.data.settings.SupportLanguage

val LocalSupportLanguage = staticCompositionLocalOf { SupportLanguage.English }

/** The sections of Learn, with their names in the supporting languages. */
enum class LearnSection(private val urdu: String) {
    Qaida("نورانی قاعدہ"), Nazra("ناظرہ قرآن"), Hifz("حفظ قرآن"), Arabic("عربی سیکھیں"), Duas("دعائیں"), Hadith("احادیث"), Salah("نماز سیکھیں");
    /** null in English, which the app has already. */
    fun title(language: SupportLanguage) = when (language) { SupportLanguage.English -> null; SupportLanguage.Urdu -> urdu }
}

/** A section's name in the supporting language, in Nastaliq, to stand after the English one. Nothing when that is English. */
@Composable
fun SupportTitle(section: LearnSection, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    section.title(LocalSupportLanguage.current)?.let { UrduText(it, modifier, style.inNastaliq(), Daura.colors.green) }
}

/** Whether tajweed is explained in Urdu. The names of its rules are in Arabic then, without the English. */
val inUrdu: Boolean @Composable get() = LocalSupportLanguage.current == SupportLanguage.Urdu

/** An explanation in the supporting language. [align] is for the English: Urdu starts from the right. */
@Composable
fun ExplanationText(text: Explained, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Daura.colors.muted, align: TextAlign = TextAlign.Start) {
    if (inUrdu) Nastaliq(text.urdu, modifier.fillMaxWidth(), style, color, if (align == TextAlign.Center) align else TextAlign.Right)
    else Text(text.english, modifier, color, style = style, textAlign = align)
}

/** Lays out what explains something from the right when that is in Urdu. */
@Composable
fun ExplainedLayout(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides if (inUrdu) LayoutDirection.Rtl else LayoutDirection.Ltr, content = content)
