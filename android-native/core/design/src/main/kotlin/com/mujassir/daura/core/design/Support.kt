package com.mujassir.daura.core.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import com.mujassir.daura.core.data.settings.SupportLanguage

val LocalSupportLanguage = staticCompositionLocalOf { SupportLanguage.English }

/** The sections of Learn, with their names in the supporting languages. */
enum class LearnSection(private val urdu: String) {
    Qaida("نورانی قاعدہ"), Nazra("ناظرہ قرآن"), Hifz("حفظ قرآن"), Arabic("عربی سیکھیں"), Duas("دعائیں"), Salah("نماز سیکھیں");
    /** null in English, which the app has already. */
    fun title(language: SupportLanguage) = when (language) { SupportLanguage.English -> null; SupportLanguage.Urdu -> urdu }
}

/** A section's name in the supporting language, to stand after the English one. Nothing when that is English. */
@Composable
fun SupportTitle(section: LearnSection, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    section.title(LocalSupportLanguage.current)?.let { UrduText(it, modifier, style, Daura.colors.green) }
}
