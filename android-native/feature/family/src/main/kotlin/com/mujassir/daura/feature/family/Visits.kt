package com.mujassir.daura.feature.family

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.mujassir.daura.core.data.family.Family
import com.mujassir.daura.core.data.json.uuidOrNull
import com.mujassir.daura.core.data.lessons.QaidaLessonStore
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.rememberSlots
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

/** One visit of a parent to a setting of theirs, from a child's profile. It ends when the screen goes, not when the phone is turned. */
@HiltViewModel
class VisitViewModel @Inject constructor(private val people: People, private val check: ScreenLockCheck) : ViewModel() {
    val who = people.who
    var opened by mutableStateOf(false)
        private set
    private var asked = false
    private var asking = false
    val hasLock get() = check.available

    /** By itself once; after that it is the button's. */
    fun begin() { if (!asked) { asked = true; ask() } }

    fun ask() {
        if (asking) return
        asking = true
        viewModelScope.launch {
            try { if (check.ask()) { people.beginVisit(); opened = true } } finally { asking = false }
        }
    }

    override fun onCleared() = people.endVisit()
}

/** The parent's check, then the setting, for this visit only. Its screens have a place of their own, so Back ends the visit and cannot reach it again. */
@Composable
internal fun ParentSettingScreen(which: String, onDone: () -> Unit) {
    val model: VisitViewModel = hiltViewModel()
    val who by model.who.collectAsStateWithLifecycle()
    // On a child's own phone there is no parent's part to visit.
    LaunchedEffect(who.isPaired) { if (who.isPaired) onDone() else model.begin() }
    if (who.isPaired) return
    // Too long away: the visit is over.
    LaunchedEffect(model.opened, who.isLimited) { if (model.opened && who.isLimited) onDone() }

    if (!model.opened) DauraScreen("For Parents", onDone) { padding ->
        // With the lock off everyone is let through, showing nothing.
        if (who.locked) Column(Modifier.fillMaxSize().padding(padding).padding(24.dp), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Fingerprint, null, Modifier.size(56.dp), tint = Daura.colors.green)
            Text("Open the parent’s part of Daura.", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
            if (model.hasLock) Button(model::ask) { Text("Unlock") } else NeedsScreenLock()
        }
    } else if (!who.isLimited) {
        if (which == "account") {
            val nav = rememberNavController()
            NavHost(nav, Routes.AccountSetup) { familyScreens(nav, onDone) }
        } else {
            val content = rememberSlots().parentSettings().firstOrNull { it.which == which }
            if (content != null) content.Content(onDone) else LaunchedEffect(Unit) { onDone() }
        }
    }
}

@HiltViewModel
class FinishedLessonViewModel @Inject constructor(private val family: Family, private val qaida: QaidaLessonStore, private val quran: QuranLessonStore) : ViewModel() {
    /** null while it is fetched. */
    var isHere by mutableStateOf<Boolean?>(null)
        private set
    private var looking = false

    fun look(route: Routes.FinishedLesson) {
        if (looking) return
        looking = true
        viewModelScope.launch {
            isHere = null
            qaida.awaitLoaded(); quran.awaitLoaded()
            if (!found(route)) family.sync()
            isHere = found(route)
            looking = false
        }
    }

    private fun found(route: Routes.FinishedLesson): Boolean {
        val id = uuidOrNull(route.lesson) ?: return false
        val attempt = uuidOrNull(route.attempt)
        val attempts = if (route.kind == "qaida") qaida.now.lesson(id)?.attempts?.map { it.id } else quran.now.lesson(id)?.attempts?.map { it.id }
        return attempts != null && (attempt == null || attempt in attempts)
    }
}

/** The lesson behind "Sara finished a lesson". It may still be on its way from the other device. */
@Composable
internal fun FinishedLessonScreen(route: Routes.FinishedLesson, nav: NavController) {
    val model: FinishedLessonViewModel = hiltViewModel()
    LaunchedEffect(route) { if (model.isHere == null) model.look(route) }
    LaunchedEffect(model.isHere) {
        if (model.isHere == true) nav.navigate(Routes.Lesson(route.kind, route.lesson, route.attempt)) { popUpTo<Routes.FinishedLesson> { inclusive = true } }
    }
    DauraScreen("Finished Lesson", { nav.popBackStack() }) { padding ->
        if (model.isHere == false) MessageState("Not here yet", "The result has not reached this phone. Try again when you are online.", Modifier.padding(padding), Icons.Rounded.Sync, "Try Again") { model.look(route) }
        else LoadingState("Getting the result…", Modifier.padding(padding))
    }
}
