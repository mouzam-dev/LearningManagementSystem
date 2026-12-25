package com.mujassir.daura.feature.practice

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import androidx.navigation.toRoute
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.people.Who
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Setting
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LearnSection
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SupportTitle
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Myself and the children who learn here. Nothing on a child's device, or without children. */
@Composable
internal fun PersonRow(who: Who, stage: Stage, onChoose: (UUID?) -> Unit) {
    val children = who.childrenIn(stage)
    if (who.isChildView || children.isEmpty()) return
    val chosen = who.childIn(stage)?.id
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
        for ((id, name) in listOf<Pair<UUID?, String>>(null to "Myself") + children.map { it.id to it.firstName }) {
            FilterChip(chosen == id, { onChoose(id) }, { Text(name) }, Modifier.heightIn(min = 48.dp), leadingIcon = if (chosen == id) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null)
        }
    }
}

/** What both homes keep: who practises, the tab, and the surah practised last. */
abstract class HomeModel(val practice: QuranPractice, val people: People, val settings: AppSettings, private val tabSetting: Setting<String>) : ViewModel() {
    private val _tab = MutableStateFlow(settings[tabSetting])
    val tab: StateFlow<String> = _tab
    open fun leave() {}
    fun show(tab: String) { leave(); _tab.value = tab; settings[tabSetting] = tab }
    fun choose(child: UUID?) { leave(); people.select(child) }
    protected fun lastSurah() = settings[Settings.lastSurah.of(people.now.person)].takeIf { it in 1..114 } ?: 1
    protected fun keepSurah(surah: Int) { settings[Settings.lastSurah.of(people.now.person)] = surah }

    /** From the Qur'an reader, with a surah, it is for free practice, which only Myself has. */
    protected fun arrive(surah: Int, ayah: Int, lessons: Boolean, free: String) {
        if (lessons) _tab.value = "lessons"
        if (surah !in 1..114 || !people.now.canPlan) return
        people.select(null)
        keepSurah(surah)
        if (ayah > 0 && practice == QuranPractice.Nazra) settings[PracticeSettings.ayah(surah).of(people.now.person)] = ayah
        if (_tab.value == "lessons") _tab.value = free
    }
}

@HiltViewModel
class NazraViewModel @Inject constructor(private val ayahTools: PracticeTools, surahTools: PracticeTools, photos: ReciterPhotos, saved: SavedStateHandle) :
    HomeModel(QuranPractice.Nazra, ayahTools.people, ayahTools.settings, PracticeSettings.nazraTab) {
    val ayah = AyahPractice(ayahTools, viewModelScope)
    val full = SurahPractice(surahTools, viewModelScope)
    val desk = Desk(ayahTools, photos, viewModelScope)
    val fullDesk = Desk(surahTools, photos, viewModelScope)

    init {
        val route = saved.toRoute<Routes.Nazra>()
        // Once only: after the app was killed the student is where they were.
        if (saved.get<Boolean>("arrived") != true) { arrive(route.surah, route.ayah, route.lessons, "ayah"); saved["arrived"] = true }
        open(lastSurah(), keep = false)
        viewModelScope.launch { ayahTools.warm() }
    }

    fun open(surah: Int, keep: Boolean = true) {
        if (keep) keepSurah(surah)
        ayah.open(surah)
        full.open(surah)
    }
    override fun leave() { ayah.pause(); full.pause(); full.stopListening(); desk.close(); fullDesk.close() }
    override fun onCleared() { desk.close(); fullDesk.close(); ayah.close(); full.close() }
}

@HiltViewModel
class HifzViewModel @Inject constructor(tools: PracticeTools, photos: ReciterPhotos, saved: SavedStateHandle) : HomeModel(QuranPractice.Hifz, tools.people, tools.settings, PracticeSettings.hifzTab) {
    val hifz = HifzPractice(tools, viewModelScope)
    val desk = Desk(tools, photos, viewModelScope)

    init {
        val route = saved.toRoute<Routes.Hifz>()
        if (saved.get<Boolean>("arrived") != true) { arrive(route.surah, route.ayah, route.lessons, "practice"); saved["arrived"] = true }
        hifz.open(lastSurah())
        viewModelScope.launch { tools.warm() }
    }

    fun open(surah: Int) { keepSurah(surah); hifz.open(surah) }
    override fun leave() { hifz.pause(); hifz.stopListening(); desk.close() }
    override fun onCleared() { desk.close(); hifz.close() }
}

/** The frame of both homes. [practising]: the tabs and the people are out of the way. [page] of a tab, and its [bar]. */
@Composable
private fun Home(model: HomeModel, section: LearnSection, tabs: List<Pair<String, String>>, practising: Boolean, nav: NavController, lessons: LessonsViewModel, bar: @Composable (String) -> Unit, page: @Composable (String, Modifier) -> Unit) {
    val who by model.people.who.collectAsStateWithLifecycle()
    val chosen by model.tab.collectAsStateWithLifecycle()
    val child = who.childIn(model.practice.stage)
    // Free practice is for Myself. A child has lessons only.
    val free = child == null && !who.isChildView
    val tab = if (!free) "lessons" else chosen.takeIf { key -> tabs.any { it.first == key } } ?: tabs.first().first
    LaunchedEffect(free) { if (!free) model.leave() }
    DauraScreen(model.practice.stage.title, { nav.popBackStack() }, actions = {
        if (tab == "lessons") { if (who.canPlan) LessonsMenu(model.practice, child, nav) }
        else SupportTitle(section, Modifier.padding(end = 16.dp).clearAndSetSemantics {}, LocalTextStyle.current)
    }, bottomBar = { if (tab != "lessons") bar(tab) }, widest = Dp.Infinity) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!practising || tab == "lessons") {
                PersonRow(who, model.practice.stage, model::choose)
                if (free) Segments(tabs, tab, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), onChoose = model::show)
            }
            if (tab == "lessons") key(child?.id) { LessonsPage(model.practice, nav, Modifier.weight(1f), lessons) } else page(tab, Modifier.weight(1f))
        }
    }
}

@Composable
internal fun NazraScreen(nav: NavController, model: NazraViewModel = hiltViewModel(), lessons: LessonsViewModel = hiltViewModel()) {
    val ayah by model.ayah.state.collectAsStateWithLifecycle()
    val full by model.full.state.collectAsStateWithLifecycle()
    val busy = ayah.running || ayah.phase == AyahPhase.Paused || full.phase == SurahPhase.Opening || full.phase == SurahPhase.Reciting || full.phase == SurahPhase.Paused
    Home(model, LearnSection.Nazra, listOf("ayah" to "Ayah by Ayah", "full" to "Full Surah", "lessons" to "Lessons"), busy, nav, lessons, bar = { tab ->
        if (tab == "full") SurahBar(model.full, model.fullDesk) else AyahBar(model.ayah, model.desk)
    }) { tab, modifier ->
        if (tab == "full") SurahPage(model.full, model.fullDesk, modifier) { model.open(it) } else AyahPage(model.ayah, model.desk, modifier) { model.open(it) }
    }
}

@Composable
internal fun HifzScreen(nav: NavController, model: HifzViewModel = hiltViewModel(), lessons: LessonsViewModel = hiltViewModel()) {
    val state by model.hifz.state.collectAsStateWithLifecycle()
    Home(model, LearnSection.Hifz, listOf("practice" to "Practice", "lessons" to "Lessons"), state.phase == HifzPhase.Reciting || state.phase == HifzPhase.Paused, nav, lessons, bar = { HifzBar(model.hifz, model.desk) }) { _, modifier ->
        HifzPage(model.hifz, model.desk, modifier) { model.open(it) }
    }
}
