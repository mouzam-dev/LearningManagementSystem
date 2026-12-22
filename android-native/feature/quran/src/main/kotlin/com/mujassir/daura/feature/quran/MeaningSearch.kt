package com.mujassir.daura.feature.quran

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SectionTitle
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@HiltViewModel
class MeaningViewModel @Inject constructor(private val saved: SavedStateHandle, private val http: OkHttpClient) : ViewModel() {
    @Serializable data class Ayah(val surah: Int, val ayah: Int, val surahName: String = "", val textAr: String = "", val textEn: String = "")
    @Serializable data class Answer(val quranTotal: Int = 0, val quran: List<Ayah> = emptyList())
    sealed interface State { data object Start : State; data object Searching : State; data object Failed : State; data class Found(val answer: Answer) : State }

    val query = saved.getStateFlow("query", "")
    private val _state = MutableStateFlow<State>(State.Start)
    val state: StateFlow<State> = _state
    private var job: Job? = null

    // Back after the app was closed for memory: the words are still there, so the search runs again.
    init { if (saved.get<Boolean>("searched") == true) search() }

    fun type(text: String) {
        saved["query"] = text
        if (text.isEmpty()) { job?.cancel(); saved["searched"] = false; _state.value = State.Start }
    }

    fun search() {
        val words = query.value.trim()
        if (words.length < 2) return
        saved["searched"] = true
        job?.cancel()
        _state.value = State.Searching
        job = viewModelScope.launch {
            // The server sleeps when nobody asks, and its first answer can fail.
            _state.value = try { State.Found(ask(words)) } catch (_: IOException) {
                try { State.Found(ask(words)) } catch (_: IOException) { State.Failed }
            }
        }
    }

    private suspend fun ask(words: String): Answer = runInterruptible(Dispatchers.IO) {
        val url = "https://duare-shariye.fly.dev/api/library/search".toHttpUrl().newBuilder().addQueryParameter("q", words).addQueryParameter("scope", "quran").build()
        http.newCall(Request.Builder().url(url).build()).execute().use {
            if (!it.isSuccessful) throw IOException("The server answered ${it.code}")
            try { json.decodeFromString<Answer>(it.body.string()) } catch (wrong: SerializationException) { throw IOException(wrong) }
        }
    }

    private companion object { val json = Json { ignoreUnknownKeys = true; coerceInputValues = true } }
}

/** Finds ayat by what they mean, on the project's own server. */
@Composable
fun MeaningSearchScreen(nav: NavController, model: MeaningViewModel = hiltViewModel()) {
    val query by model.query.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    DauraScreen("Search the Qur'an", { nav.popBackStack() }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            SearchField(query, model::type, "Words from the Qur'an", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), model::search)
            when (val now = state) {
                MeaningViewModel.State.Start -> MessageState("Search the Qur'an", "Find an ayah by its words, in English or Arabic.", icon = Icons.Rounded.Search)
                MeaningViewModel.State.Searching -> LoadingState("Searching…")
                MeaningViewModel.State.Failed -> MessageState("Search", "Search could not be reached. Check your connection and try again.", icon = Icons.Rounded.CloudOff, action = "Try Again", onAction = model::search)
                is MeaningViewModel.State.Found -> if (now.answer.quran.isEmpty()) MessageState("No Results", "Check the spelling or try other words.", icon = Icons.Rounded.Search)
                else LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { SectionTitle("Qur'an · ${now.answer.quranTotal}") }
                    itemsIndexed(now.answer.quran) { _, ayah ->
                        DauraCard(onClick = { nav.navigate(Routes.FlowingReader(ayah.surah, ayah.ayah)) }) {
                            Text("${ayah.surahName} ${ayah.surah}:${ayah.ayah}", style = MaterialTheme.typography.labelLarge, color = Daura.colors.green)
                            ArabicText(ayah.textAr, size = 22.sp)
                            Text(ayah.textEn, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
                        }
                    }
                }
            }
        }
    }
}
