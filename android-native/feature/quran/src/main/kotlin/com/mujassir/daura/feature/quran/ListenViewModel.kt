package com.mujassir.daura.feature.quran

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.audio.ListenSettings
import com.mujassir.daura.core.audio.Recitation
import com.mujassir.daura.core.audio.RecitationPlayer
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.content.quran.ReadingPlaces
import com.mujassir.daura.core.content.quran.Translation
import com.mujassir.daura.core.content.quran.TranslationTexts
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What was chosen to read and to hear. */
data class Listening(
    val reciter: Reciter, val speed: Float, /** The translation under the ayat; it stays known while hidden. */ val translation: Translation, val isShown: Boolean,
    /** Somebody chose to listen with it: it shows over the mushaf too. */ val isHeard: Boolean, val readAloud: Boolean, val arabicSize: Int,
    val look: FlowingLook,
) {
    /** The translation of the picker and the speech bubble. */
    val chosen get() = translation.takeIf { isHeard }
}

/** What both readers share: the reciter, the translation, the bookmarks and the ways to practice. */
@HiltViewModel
class ListenViewModel @Inject constructor(
    val player: RecitationPlayer, val photos: ReciterPhotos, private val settings: AppSettings, private val quran: QuranContent,
    private val texts: TranslationTexts, private val places: ReadingPlaces, private val people: People,
) : ViewModel() {
    val listening: StateFlow<Listening> = combine<Any, Listening>(
        listOf<Flow<Any>>(
            settings.flow(ListenSettings.reciter), settings.flow(ListenSettings.speed), settings.flow(ListenSettings.translation), settings.flow(ListenSettings.showTranslation),
            settings.flow(ListenSettings.listenTranslation), settings.flow(ListenSettings.readAloud), settings.flow(ListenSettings.arabicSize),
            settings.flow(ListenSettings.ayahNumbers), settings.flow(ListenSettings.lineHeight), settings.flow(ListenSettings.continuous),
        ),
    ) { listening() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), listening())

    private fun listening() = Listening(
        Reciter.find(settings[ListenSettings.reciter]), settings[ListenSettings.speed].toFloat(),
        Translation.find(settings[ListenSettings.translation]) ?: Translation.offered.first(), settings[ListenSettings.showTranslation],
        settings[ListenSettings.listenTranslation], settings[ListenSettings.readAloud], settings[ListenSettings.arabicSize].coerceIn(SIZES),
        FlowingLook(settings[ListenSettings.ayahNumbers], settings[ListenSettings.lineHeight].coerceIn(FlowingLook.steps), settings[ListenSettings.continuous]),
    )

    val ayahBookmarks: StateFlow<List<Int>> = places.ayahBookmarks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun toggleAyah(verse: Int) = places.toggleAyah(verse)

    val practice: Flow<List<Stage>> = people.who.map { who -> who.places.filter { it != Stage.Qaida } }
    /** Nazra and Hifz both start from the last surah practised. */
    fun practise(surah: Int) { settings[Settings.lastSurah.of(people.now.person)] = surah }

    /** One of [ReadingSpeed.steps]. */
    val readingSpeed: StateFlow<Int> = settings.flow(ListenSettings.readingSpeed).map { it.coerceIn(ReadingSpeed.steps) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), settings[ListenSettings.readingSpeed].coerceIn(ReadingSpeed.steps))
    fun setReadingSpeed(step: Int) { settings[ListenSettings.readingSpeed] = step.coerceIn(ReadingSpeed.steps) }

    fun setArabicSize(size: Int) { settings[ListenSettings.arabicSize] = size.coerceIn(SIZES) }
    fun setLook(look: FlowingLook) {
        settings[ListenSettings.ayahNumbers] = look.numbers
        settings[ListenSettings.lineHeight] = look.lineHeight.coerceIn(FlowingLook.steps)
        settings[ListenSettings.continuous] = look.continuous
    }
    /** Under each ayah. What is heard, and shown over the mushaf, stays. */
    fun showTranslation(on: Boolean) { settings[ListenSettings.showTranslation] = on }

    /** An ayah's translation: kept, or from Quran.com. null when neither is there. */
    suspend fun translated(verse: Int, translation: Translation): String? = try {
        val text = quran.text()
        texts.surah(text.surahOf(verse), translation.id).getOrNull(text.ayahOf(verse) - 1)
    } catch (_: IOException) { null }

    /** The Arabic, the translation even when it is hidden, and where it is from. */
    suspend fun shared(verse: Int): String {
        val text: QuranText = quran.text()
        return listOfNotNull(text.plain(verse), "", translated(verse, listening.value.translation), "— ${text.reference(verse)}").joinToString("\n")
    }

    companion object { val SIZES = 20..52 }
}

/** The recitation as the readers show it: a lesson's is not theirs. */
val Recitation.forReaders get() = if (lesson) Recitation() else this
