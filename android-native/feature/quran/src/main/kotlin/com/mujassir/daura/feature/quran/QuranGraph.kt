package com.mujassir.daura.feature.quran

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.mujassir.daura.core.design.Routes

fun NavGraphBuilder.quranGraph(nav: NavController) {
    composable<Routes.Quran> { QuranScreen(nav) }
    composable<Routes.FlowingReader> { FlowingReader(nav) }
    composable<Routes.Mushaf> { MushafReader(nav) }
    composable<Routes.OfflineRecitations> { OfflineRecitationsScreen(nav) }
    composable<Routes.TajweedColours> { TajweedColoursScreen({ nav.popBackStack() }) }
    composable<Downloads> { DownloadsScreen(nav) }
}
