package com.mujassir.daura.feature.qaida

import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.mujassir.daura.core.data.json.uuidOrNull
import com.mujassir.daura.core.design.MessageState
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.rememberSlots
import kotlinx.serialization.Serializable

/** A page of the book. [page] -1: the one last read. */
@Serializable internal data class ReadPage(val page: Int = -1, val play: Boolean = false)
@Serializable internal data object Track
/** Lessons for the next days, for whoever is chosen. */
@Serializable internal data object PlanLessons
/** Where somebody is in the book today. */
@Serializable internal data object StartPlace
/** Makes a lesson or a quiz, or changes one ([id]). */
@Serializable internal data class EditLesson(val id: String? = null, val quiz: Boolean = false)
/** [fresh]: not going on with an unfinished one. */
@Serializable internal data class Practice(val lesson: String, val missed: Boolean = false, val fresh: Boolean = false)
@Serializable internal data class Review(val lesson: String, val attempt: String)

/** The Noorani Qaida, and the one page for a lesson of any kind (`Routes.Lesson`), which each feature draws for its own. */
fun NavGraphBuilder.qaidaGraph(nav: NavController) {
    val back: () -> Unit = { nav.popBackStack() }
    composable<Routes.Qaida> { HomeScreen(it.toRoute<Routes.Qaida>().quick, back) { route -> nav.navigate(route) } }
    composable<Routes.LessonSetup> { LessonSetupScreen(back) }
    composable<Routes.Lesson> { entry ->
        val route = entry.toRoute<Routes.Lesson>()
        val screen = rememberSlots().lessons().firstOrNull { route.kind in it.kinds }
        if (screen != null) screen.Content(route.kind, route.id, route.attempt, nav)
        else DauraScreen("Lesson", back) { MessageState("Lesson not found", "This version of Daura does not know this kind of lesson.") }
    }
    composable<ReadPage> { PageScreen(back) }
    composable<Track> { TrackScreen(back) { route -> nav.navigate(route) } }
    composable<PlanLessons> { PlanScreen(back) }
    composable<StartPlace> {
        StartPlaceScreen(back) { quiz -> nav.navigate(quiz) { popUpTo<StartPlace> { inclusive = true } } }
    }
    composable<EditLesson> { entry ->
        val editing = entry.toRoute<EditLesson>().id != null
        LessonEditorScreen(back, onAddChild = { nav.navigate(Routes.EditChild()) }) { made ->
            if (editing) back() else nav.navigate(Routes.Lesson("qaida", made.toString())) { popUpTo<EditLesson> { inclusive = true } }
        }
    }
    composable<Practice> { PracticeScreen(back) }
    composable<Review> { entry ->
        val route = entry.toRoute<Review>()
        if (uuidOrNull(route.lesson) == null) LaunchedEffect(Unit) { back() } else ReviewScreen(back)
    }
}
