package com.mujassir.daura.feature.prayer

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.mujassir.daura.core.design.Routes

fun NavGraphBuilder.prayerGraph(nav: NavController) {
    val back: () -> Unit = { nav.popBackStack() }
    composable<Routes.Prayer> { PrayerScreen(back, { nav.navigate(Routes.Qibla) }, { nav.navigate(Routes.Tracker) }) }
    composable<Routes.Tracker> { TrackerScreen(back) }
    composable<Routes.Qibla> { QiblaScreen(back) }
    composable<Routes.Learn> { LearnScreen({ nav.navigate(it) }) }
    composable<Routes.Duas> { DuasScreen(back, it.toRoute<Routes.Duas>().query) }
    val open: (Any) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    composable<Routes.LearnDuas> { LearnDuasScreen(back, open) }
    composable<Routes.LearnDuaSet> { LearnDuaSetScreen(it.toRoute<Routes.LearnDuaSet>().set, back, open) }
    composable<Routes.LearnDua> { it.toRoute<Routes.LearnDua>().let { dua -> LearnDuaScreen(dua.id, dua.quranOnly, back) } }
    composable<Routes.LearnHadith> { LearnDuasScreen(back, open, hiltViewModel<LearnHadithModel>()) }
    composable<Routes.HadithSet> { LearnDuaSetScreen(it.toRoute<Routes.HadithSet>().set, back, open, hiltViewModel<LearnHadithModel>()) }
    composable<Routes.OneHadith> { LearnDuaScreen(it.toRoute<Routes.OneHadith>().id, false, back, hiltViewModel<LearnHadithModel>()) }
    composable<Routes.HadithBook> { HadithBookScreen(it.toRoute<Routes.HadithBook>().book, back, open) }
    composable<Routes.HadithChapter> { it.toRoute<Routes.HadithChapter>().let { spot -> HadithChapterScreen(spot.chapter, spot.hadith, back) } }
    composable<Routes.LearnSalah> { SalahScreen(back, open) }
    composable<Routes.SalahChapter> { SalahChapterScreen(it.toRoute<Routes.SalahChapter>().id, back, open) }
    composable<Routes.SalahLesson> { SalahLessonScreen(it.toRoute<Routes.SalahLesson>().id, back) }
}
