package com.mujassir.daura.feature.today

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.remember
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.mujassir.daura.core.design.Links
import com.mujassir.daura.core.design.Routes

fun NavGraphBuilder.todayGraph(nav: NavController) {
    composable<Routes.Today> { entry ->
        val canSearch = remember(entry) { entry.destination.parent?.any { it.hasRoute(Routes.QuranSearch::class) } == true }
        TodayScreen(
            onOpen = { nav.navigate(it) },
            // The Prayer tab itself, through the app's own link: tabs are the shell's.
            onPrayer = { nav.context.let { it.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Links.to("prayer"))).setPackage(it.packageName).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)) } },
            canSearch = canSearch,
        )
    }
}
