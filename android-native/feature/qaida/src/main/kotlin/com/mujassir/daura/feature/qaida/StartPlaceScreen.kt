package com.mujassir.daura.feature.qaida

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
internal class StartPlaceModel @Inject constructor(private val desk: QaidaDesk) : ViewModel() {
    val now = desk.now.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    /** What to do once it is set: the quiz to offer, or Unit to go back. */
    var done by mutableStateOf<Any?>(null)
        private set

    fun set(mark: QaidaMark) {
        val now = now.value ?: return
        if (done != null) return
        val child = now.who.child
        val before = now.lessons.track(child?.id).start
        desk.store.setStart(mark.id, mark.page, child?.id)
        // The Qaida opens there.
        desk.remember(mark.page)
        val quiz = child != null && mark.id != before && now.book.earlier(now.lessons.lessons, mark.id, child.id) != null
        done = if (quiz) Routes.EarlierQuiz(child!!.id.key, "qaida") else Unit
    }
}

/** Where somebody is in the book: the first letter or word not learnt yet. It is kept as soon as it is touched. */
@Composable
internal fun StartPlaceScreen(onBack: () -> Unit, model: StartPlaceModel = hiltViewModel(), onQuiz: (Routes.EarlierQuiz) -> Unit) {
    val state by model.now.collectAsStateWithLifecycle()
    val now = state
    val title = now?.who?.child?.let { "Where Is ${it.firstName}?" } ?: "Where Are You?"
    LaunchedEffect(model.done) { when (val next = model.done) { null -> {}; is Routes.EarlierQuiz -> onQuiz(next); else -> onBack() } }
    LaunchedEffect(now?.who?.canPlan) { if (now?.who?.canPlan == false) onBack() }
    if (now == null) DauraScreen(title, onBack) { LoadingState("Opening the Qaida…", Modifier.padding(it)) }
    else MarkPages(title, now.book, now.lessons.track(now.who.child?.id).start ?: now.book.all.first().id, false, onBack, model::set)
}
