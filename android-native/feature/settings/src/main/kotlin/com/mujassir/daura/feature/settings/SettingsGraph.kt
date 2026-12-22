package com.mujassir.daura.feature.settings

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.mujassir.daura.core.design.Routes
import kotlinx.serialization.Serializable

@Serializable internal data object ArabicFontRoute
@Serializable internal data object WhatsNewRoute
@Serializable internal data object PrivacyRoute
@Serializable internal data object TermsRoute

fun NavGraphBuilder.settingsGraph(nav: NavController) {
    val back: () -> Unit = { nav.popBackStack() }
    composable<Routes.Settings> { SettingsScreen({ nav.navigate(it) }) }
    composable<ArabicFontRoute> { ArabicFontScreen(back) }
    composable<WhatsNewRoute> { WhatsNewScreen(back) }
    composable<PrivacyRoute> { PrivacyScreen(back) }
    composable<TermsRoute> { TermsScreen(back) }
}
