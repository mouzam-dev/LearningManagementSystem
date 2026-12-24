package com.mujassir.daura.feature.arabic

import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.mujassir.daura.core.content.arabic.ArabicPlace
import com.mujassir.daura.core.design.Routes
import kotlinx.serialization.Serializable

/** [lesson] 0: the unit's test. */
@Serializable internal data class QuizRoute(val unit: String, val lesson: Int)
/** [unit] empty: the whole book. */
@Serializable internal data class WordsRoute(val book: Int, val unit: String = "")
/** [way]: a [PracticeWay] by name. */
@Serializable internal data class PracticeRoute(val unit: String, val lesson: Int, val way: String)

/** Learn Arabic: the course, a unit, a lesson, its quiz, practice and word cards. Nothing is locked. */
fun NavGraphBuilder.arabicGraph(nav: NavController) {
    val back: () -> Unit = { nav.popBackStack() }
    val open: (Any) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    composable<Routes.LearnArabic> { ArabicHomeScreen(back, open) }
    composable<Routes.ArabicUnit> { UnitScreen(it.toRoute<Routes.ArabicUnit>().unit, back, open) }
    composable<Routes.ArabicLesson> { entry ->
        val route = entry.toRoute<Routes.ArabicLesson>()
        LessonScreen(ArabicPlace(route.unit, route.lesson), LessonPart.entries.firstOrNull { it.name == route.part }, back, open)
    }
    composable<WordsRoute> { entry -> entry.toRoute<WordsRoute>().let { WordsScreen(it.book, it.unit.ifEmpty { null }, back) } }
    composable<PracticeRoute> { PracticeScreen(back) }
    composable<QuizRoute> {
        QuizScreen(back, onLesson = { next ->
            // The next lesson takes the place of the quiz and of the lesson it was for.
            nav.popBackStack()
            if (nav.currentDestination?.hasRoute(Routes.ArabicLesson::class) == true) nav.popBackStack()
            nav.navigate(Routes.ArabicLesson(next.unit, next.lesson))
        })
    }
}

internal fun route(place: ArabicPlace): Any = if (place.isTest) QuizRoute(place.unit, 0) else Routes.ArabicLesson(place.unit, place.lesson)
