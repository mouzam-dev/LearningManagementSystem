package com.mujassir.daura.core.data.settings

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

/** The language shown beside the app's English in Learn. A new one needs its names in `LearnSection` and its text in Learn Salah, Duas and Hadith. */
enum class SupportLanguage(val key: String, val title: String) {
    English("en", "English"), Urdu("ur", "Urdu (اردو)");
    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } ?: English }
}

/** An explanation in each supporting language. Arabic inside the Urdu is marked as {letters}. */
data class Explained(val english: String, val urdu: String) {
    operator fun get(language: SupportLanguage) = when (language) { SupportLanguage.English -> english; SupportLanguage.Urdu -> urdu }
}

@Singleton
class SupportLanguages @Inject constructor(private val settings: AppSettings) {
    val now get() = SupportLanguage.of(settings[LANGUAGE])
    val language: Flow<SupportLanguage> = settings.flow(LANGUAGE).map(SupportLanguage::of)

    /** Also turns the translations of Learn Salah, Duas and Hadith to it. Each can be changed again in its own menu. */
    fun choose(language: SupportLanguage) {
        settings[LANGUAGE] = language.key
        settings[Settings.salahLanguage] = language.key
        settings[Settings.duaLanguage] = language.key
        settings[Settings.hadithLanguage] = language.key
    }

    private val _offer = MutableStateFlow<SupportLanguage?>(null)
    /** The language to ask about, once: whether the whole app should have it. The shell shows the question. */
    val offer: StateFlow<SupportLanguage?> = _offer
    /** Someone chose a language for the translations of Learn Salah, Duas or Hadith only. */
    fun chose(key: String) {
        val chosen = SupportLanguage.entries.firstOrNull { it.key == key } ?: return
        if (chosen == SupportLanguage.English || chosen == now || settings[ASKED]) return
        settings[ASKED] = true
        _offer.value = chosen
    }
    fun answered() { _offer.value = null }

    private companion object {
        val LANGUAGE = setting("support.language", "en")
        val ASKED = setting("support.asked", false)
    }
}
