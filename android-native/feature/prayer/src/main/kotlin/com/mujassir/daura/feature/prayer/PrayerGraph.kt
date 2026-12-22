package com.mujassir.daura.feature.prayer

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.mujassir.daura.core.design.Routes
import kotlinx.serialization.Serializable

@Serializable internal data class SalahChapterRoute(val id: Int)

fun NavGraphBuilder.prayerGraph(nav: NavController) {
    val back: () -> Unit = { nav.popBackStack() }
    composable<Routes.Prayer> { PrayerScreen({ nav.navigate(Routes.Qibla) }, { nav.navigate(Routes.Tracker) }) }
    composable<Routes.Tracker> { TrackerScreen(back) }
    composable<Routes.Qibla> { QiblaScreen(back) }
    composable<Routes.Learn> { LearnScreen({ nav.navigate(it) }) }
    composable<Routes.Duas> { DuasScreen(back) }
    composable<Routes.LearnSalah> { SalahScreen(back, { nav.navigate(SalahChapterRoute(it)) }) }
    composable<SalahChapterRoute> { SalahChapterScreen(it.toRoute<SalahChapterRoute>().id, back) }
}
