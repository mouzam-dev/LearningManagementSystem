package com.mujassir.daura.shell

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.feature.arabic.arabicGraph
import com.mujassir.daura.feature.ask.askGraph
import com.mujassir.daura.feature.family.ProfilesScreen
import com.mujassir.daura.feature.family.familyGraph
import com.mujassir.daura.feature.practice.practiceGraph
import com.mujassir.daura.feature.prayer.prayerGraph
import com.mujassir.daura.feature.qaida.qaidaGraph
import com.mujassir.daura.feature.quran.quranGraph
import com.mujassir.daura.feature.settings.settingsGraph
import com.mujassir.daura.feature.today.todayGraph
import kotlin.reflect.KClass
import kotlinx.serialization.Serializable

@Serializable data object TodayTab
@Serializable data object QuranTab
@Serializable data object LearnTab
@Serializable data object AskTab
@Serializable data object SettingsTab

enum class Tab(val key: String, val title: String, val icon: ImageVector, val chosen: ImageVector, val graph: Any, val first: Any) {
    Today("today", "Today", Icons.Outlined.WbTwilight, Icons.Rounded.WbTwilight, TodayTab, Routes.Today),
    Quran("quran", "Qur’an", Icons.AutoMirrored.Outlined.MenuBook, Icons.AutoMirrored.Rounded.MenuBook, QuranTab, Routes.Quran),
    Learn("learn", "Learn", Icons.Outlined.School, Icons.Rounded.School, LearnTab, Routes.Learn),
    Ask("ask", "Ask AI", Icons.Outlined.TravelExplore, Icons.Rounded.TravelExplore, AskTab, Routes.Ask),
    Settings("settings", "Settings", Icons.Outlined.Settings, Icons.Rounded.Settings, SettingsTab, Routes.Settings);

    val graphClass: KClass<out Any> get() = graph::class
    val firstClass: KClass<out Any> get() = first::class
    /** A child has search without the AI. */
    fun title(isChild: Boolean) = if (this == Ask && isChild) "Search" else title
}

/** The profile screen, or the five tabs. */
@Composable
fun DauraShell(model: ShellViewModel) {
    val ready by model.ready.collectAsStateWithLifecycle()
    val who by model.who.collectAsStateWithLifecycle()
    val message by model.messages.message.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = Daura.colors.canvas) {
        when {
            !ready -> {}
            who.isChoosing -> {
                LaunchedEffect(Unit) { model.choosing() }
                ProfilesScreen()
            }
            // A new person gets new screens: nothing of the last one stays open.
            else -> key(who.turn) {
                // Kept as it was: another start would build the tabs again and lose what is open in them.
                val start = rememberSaveable { if (who.turn == 0) model.tab else if (who.only != null) Tab.Learn else Tab.Today }
                Tabs(model, start)
            }
        }
        val offer by model.support.offer.collectAsStateWithLifecycle()
        offer?.let { language ->
            AlertDialog(model.support::answered, title = { Text("Use ${language.title} across the app?") },
                text = { Text("You changed the translation here only. Supporting Language in Settings also shows the names in Learn in this language.") },
                confirmButton = { TextButton(model::openSettings) { Text("Change in Settings") } }, dismissButton = { TextButton(model.support::answered) { Text("Not Now") } })
        }
        message?.let {
            AlertDialog({ model.messages.seen() }, title = { Text(it.title) }, text = { Text(it.text) },
                confirmButton = { TextButton({ model.messages.seen() }) { Text("OK") } })
        }
    }
}

@Composable
private fun Tabs(model: ShellViewModel, start: Tab) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val asked by model.asked.collectAsStateWithLifecycle()
    val who by model.who.collectAsStateWithLifecycle()
    val current = Tab.entries.firstOrNull { tab -> entry?.destination?.hierarchy?.any { it.hasRoute(tab.graphClass) } == true }
    // Reading and practising take the whole screen; the bar shows on each tab's first screen and those that are lists.
    val bar = entry == null || Tab.entries.any { entry?.destination?.hasRoute(it.firstClass) == true }

    LaunchedEffect(current) { current?.let { model.tab = it } }
    LaunchedEffect(asked, entry != null) {
        val place = asked ?: return@LaunchedEffect
        if (entry == null) return@LaunchedEffect
        model.opened()
        nav.switchTo(place.tab)
        // The tab's first screen stays behind what is opened.
        nav.popBackStack(place.tab.first, inclusive = false)
        place.route?.let { nav.navigate(it) { launchSingleTop = true } }
    }

    Scaffold(
        containerColor = Daura.colors.canvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (bar) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                for (tab in Tab.entries) NavigationBarItem(
                    selected = tab == current,
                    // The chosen tab again returns to its first screen.
                    onClick = { if (tab == current) nav.popBackStack(tab.first, inclusive = false) else nav.switchTo(tab) },
                    icon = { Icon(if (tab == current) tab.chosen else tab.icon, null) },
                    label = {
                        // Five tabs share the width: a large text size shrinks to fit rather than being cut off.
                        val size = MaterialTheme.typography.labelMedium.fontSize
                        Text(tab.title(who.isChildView), maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(8.sp, size, 0.5.sp))
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedTextColor = Daura.colors.green,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                )
            }
        },
    ) { padding ->
        NavHost(
            nav, startDestination = start.graph, Modifier.padding(padding).consumeWindowInsets(padding),
            enterTransition = { fadeIn() }, exitTransition = { fadeOut() },
        ) {
            for (tab in Tab.entries) tab(tab, nav)
        }
    }
}

/** Each tab keeps its own place. Every screen is in every tab, so that Back returns to where it was opened. */
private fun NavGraphBuilder.tab(tab: Tab, nav: NavHostController) {
    val content: NavGraphBuilder.() -> Unit = {
        todayGraph(nav)
        quranGraph(nav)
        qaidaGraph(nav)
        practiceGraph(nav)
        prayerGraph(nav)
        arabicGraph(nav)
        askGraph(nav)
        familyGraph(nav)
        settingsGraph(nav)
    }
    when (tab) {
        Tab.Today -> navigation<TodayTab>(startDestination = tab.first, builder = content)
        Tab.Quran -> navigation<QuranTab>(startDestination = tab.first, builder = content)
        Tab.Learn -> navigation<LearnTab>(startDestination = tab.first, builder = content)
        Tab.Ask -> navigation<AskTab>(startDestination = tab.first, builder = content)
        Tab.Settings -> navigation<SettingsTab>(startDestination = tab.first, builder = content)
    }
}

private fun NavHostController.switchTo(tab: Tab) = navigate(tab.graph) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
