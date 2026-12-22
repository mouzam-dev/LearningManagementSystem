package com.mujassir.daura.feature.practice

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.mujassir.daura.core.design.Routes

/** Nazra and Hifz. The page of one lesson is `Routes.Lesson`, through [QuranLessonScreens]. */
fun NavGraphBuilder.practiceGraph(nav: NavController) {
    composable<Routes.Nazra> { NazraScreen(nav) }
    composable<Routes.Hifz> { HifzScreen(nav) }
    composable<Routes.RecitationChecking> { TajweedRulesScreen(hiltViewModel<CheckingModel>().settings, modes = true) { nav.popBackStack() } }
    composable<PlanRoute> { PlanScreen(nav) }
    composable<PlaceRoute> { PlaceScreen(nav) }
    composable<EditRoute> { EditScreen(nav) }
    composable<RunRoute> { RunScreen(nav) }
    composable<NewQuizRoute> { NewQuizScreen(nav) }
    composable<QuizRoute> { QuizScreen(nav) }
    composable<QuizRunRoute> { QuizRunScreen(nav) }
    composable<ReviewRoute> { ReviewScreen(nav) }
}
