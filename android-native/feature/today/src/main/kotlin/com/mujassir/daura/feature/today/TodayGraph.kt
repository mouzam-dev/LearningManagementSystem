package com.mujassir.daura.feature.today

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.mujassir.daura.core.design.Routes

fun NavGraphBuilder.todayGraph(nav: NavController) {
    composable<Routes.Today> { TodayScreen(onOpen = { nav.navigate(it) }) }
}
