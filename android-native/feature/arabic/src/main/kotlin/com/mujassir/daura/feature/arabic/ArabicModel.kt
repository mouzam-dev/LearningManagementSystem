package com.mujassir.daura.feature.arabic

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.audio.arabic.ArabicClips
import com.mujassir.daura.core.audio.arabic.ArabicPlayer
import com.mujassir.daura.core.content.arabic.ArabicContent
import com.mujassir.daura.core.content.arabic.ArabicCourse
import com.mujassir.daura.core.content.arabic.ArabicLine
import com.mujassir.daura.core.content.arabic.ArabicPlace
import com.mujassir.daura.core.content.arabic.ArabicQuestion
import com.mujassir.daura.core.content.arabic.ArabicScore
import com.mujassir.daura.core.content.arabic.ArabicSearch
import com.mujassir.daura.core.content.arabic.ArabicStore
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.setting
import com.mujassir.daura.recitemodel.ReciteModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The language of the meanings. The keys are the iPhone app's. */
enum class Meaning(val key: String, val title: String) {
    Both("both", "English and Roman Urdu"), BothUrdu("bothUrdu", "English and Urdu (اردو)"), English("en", "English"), Roman("ur", "Roman Urdu"), Urdu("urdu", "Urdu (اردو)");
    val hasEnglish get() = this != Roman && this != Urdu
    val hasUrdu get() = this != English
    val isInUrduLetters get() = this == Urdu || this == BothUrdu
    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } ?: Both }
}

/** What the person chose in Options. */
data class ArabicOptions(val meaning: Meaning = Meaning.Both, val pronunciation: Boolean = true, val reciter: Int = ArabicPlayer.RECITER.default)

internal val MEANING = setting("arabic.meaning", Meaning.Both.key)
internal val PRONUNCIATION = setting("arabic.pronunciation", true)

/** What every screen of the course needs. */
@HiltViewModel
class ArabicModel @Inject constructor(
    val content: ArabicContent, private val store: ArabicStore, val clips: ArabicClips, val player: ArabicPlayer, val speech: ReciteModel,
    private val settings: AppSettings,
) : ViewModel() {
    private val _course = MutableStateFlow(content.courseNow)
    val course: StateFlow<ArabicCourse?> = _course
    val progress = store.progress

    private fun options(meaning: String, pronunciation: Boolean, reciter: Int) = ArabicOptions(Meaning.of(meaning), pronunciation, reciter)
    val options: StateFlow<ArabicOptions> = combine(settings.flow(MEANING), settings.flow(PRONUNCIATION), settings.flow(ArabicPlayer.RECITER), ::options)
        .stateIn(viewModelScope, SharingStarted.Eagerly, options(settings[MEANING], settings[PRONUNCIATION], settings[ArabicPlayer.RECITER]))
    val playsFirst = settings.flow(PLAY_FIRST).stateIn(viewModelScope, SharingStarted.Eagerly, settings[PLAY_FIRST])
    val checksWords = settings.flow(CHECK_WORDS).stateIn(viewModelScope, SharingStarted.Eagerly, settings[CHECK_WORDS])
    val book: StateFlow<Int> = settings.flow(ArabicStore.BOOK).stateIn(viewModelScope, SharingStarted.Eagerly, settings[ArabicStore.BOOK])

    init { viewModelScope.launch { _course.value = content.course() } }

    fun choose(book: Int) { settings[ArabicStore.BOOK] = book }
    fun choose(meaning: Meaning) { settings[MEANING] = meaning.key }
    fun pronunciation(on: Boolean) { settings[PRONUNCIATION] = on }
    fun playsFirst(on: Boolean) { settings[PLAY_FIRST] = on }
    fun checksWords(on: Boolean) { settings[CHECK_WORDS] = on }
    fun reciter(id: Int) { player.stop(); settings[ArabicPlayer.RECITER] = id }

    fun opened() = store.opened()
    fun opened(place: ArabicPlace, course: ArabicCourse) = store.opened(place, course.unit(place.unit)?.book)

    suspend fun lesson(place: ArabicPlace) = content.lesson(place)
    suspend fun words(units: List<String>, shuffled: Boolean): List<ArabicLine> =
        units.flatMap { unit -> content.lessons(unit).flatMap { it.words } }.let { if (shuffled) it.shuffled() else it }

    private var index: Deferred<ArabicSearch>? = null
    /** The texts are read at the first search, and forgotten when the course is left. */
    suspend fun search(query: String): List<ArabicSearch.Hit> {
        val index = (index ?: viewModelScope.async { content.search() }.also { index = it }).await()
        return withContext(Dispatchers.Default) { index.find(query) }
    }
}

/** One question at a time, from a lesson or a whole unit. It stays when the phone is turned. */
@HiltViewModel
class QuizModel @Inject constructor(saved: SavedStateHandle, private val content: ArabicContent, private val store: ArabicStore) : ViewModel() {
    data class State(
        val place: ArabicPlace,
        /** null while they are read. */
        val questions: List<ArabicQuestion>? = null,
        /** The order of each question's answers. */
        val orders: List<List<Int>> = emptyList(),
        val number: Int = 0,
        val right: Int = 0,
        val picked: Int? = null,
        /** The score in percent, once finished. */
        val result: Int? = null,
    ) {
        val question get() = questions?.getOrNull(number)
        val isLast get() = number + 1 >= questions.orEmpty().size
    }

    private val _state = MutableStateFlow(State(ArabicPlace(saved["unit"] ?: "", saved["lesson"] ?: 0)))
    val state: StateFlow<State> = _state

    init { start() }

    fun start(place: ArabicPlace = _state.value.place) {
        _state.value = State(place)
        viewModelScope.launch {
            val questions = ArabicCourse.questions(content.lessons(place.unit), place)
            _state.value = State(place, questions, questions.map { it.options.indices.shuffled() })
        }
    }

    /** The first answer counts. true: it was right; null: there was one already. */
    fun pick(option: Int): Boolean? {
        val now = _state.value
        val question = now.question ?: return null
        if (now.picked != null) return null
        val isRight = option == question.answer
        _state.value = now.copy(picked = option, right = now.right + if (isRight) 1 else 0)
        return isRight
    }

    fun goOn() {
        val now = _state.value
        if (now.picked == null || now.result != null) return
        if (!now.isLast) { _state.value = now.copy(number = now.number + 1, picked = null); return }
        val percent = ArabicScore.percent(now.right, now.questions!!.size)
        store.finished(now.place, percent)
        _state.update { it.copy(result = percent) }
    }
}
