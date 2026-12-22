package com.mujassir.daura.feature.family

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.mujassir.daura.core.data.json.uuidOrNull
import com.mujassir.daura.core.design.Routes
import java.util.UUID
import kotlinx.serialization.Serializable

@Serializable internal data class ChildPage(val id: String)
/** [child]: whose own device is to be connected, if that is why. */
@Serializable internal data class SignIn(val child: String? = null)
@Serializable internal data class ConnectDevice(val child: String)
@Serializable internal data object InviteParent
@Serializable internal data object JoinFamily
@Serializable internal data object AlertsAndRecordings
@Serializable internal data object AccountAndData

fun NavGraphBuilder.familyGraph(nav: NavController) {
    familyScreens(nav, onBack = { nav.popBackStack() })
    composable<Routes.ParentSetting> { ParentSettingScreen(it.toRoute<Routes.ParentSetting>().which) { nav.popBackStack() } }
    composable<Routes.FinishedLesson> { FinishedLessonScreen(it.toRoute(), nav) }
}

/** Everything behind Account Setup, also inside a visit from a child's profile. [onBack] leaves Account Setup itself. */
internal fun NavGraphBuilder.familyScreens(nav: NavController, onBack: () -> Unit) {
    val back: () -> Unit = { nav.popBackStack() }
    composable<Routes.AccountSetup> { AccountSetupScreen(onBack) { nav.navigate(it) } }
    composable<ChildPage> { entry ->
        WithId(entry.toRoute<ChildPage>().id, back) { ChildPageScreen(it, back) { route -> nav.navigate(route) } }
    }
    composable<Routes.EditChild> { entry ->
        ChildEditorScreen(uuidOrNull(entry.toRoute<Routes.EditChild>().id), back) { quiz ->
            nav.navigate(quiz) { popUpTo<Routes.EditChild> { inclusive = true } }
        }
    }
    composable<Routes.EarlierQuiz> { entry ->
        val route = entry.toRoute<Routes.EarlierQuiz>()
        WithId(route.child, back) { EarlierQuizScreen(it, route.stages, onDone = back) }
    }
    composable<SignIn> { entry ->
        val child = entry.toRoute<SignIn>().child
        SignInScreen(uuidOrNull(child), back, onJoin = { nav.navigate(JoinFamily) }) {
            // Signed in for a child's own device: straight on to its code.
            if (child != null) nav.navigate(ConnectDevice(child)) { popUpTo<SignIn> { inclusive = true } } else back()
        }
    }
    composable<ConnectDevice> { entry -> WithId(entry.toRoute<ConnectDevice>().child, back) { ConnectDeviceScreen(it, back) } }
    composable<Routes.Pair> { entry ->
        PairScreen(entry.toRoute<Routes.Pair>().code, back) {
            // To the page that says whose phone this is now.
            nav.navigate(Routes.AccountSetup) { popUpTo<Routes.Pair> { inclusive = true }; launchSingleTop = true }
        }
    }
    composable<InviteParent> { InviteScreen(back) }
    composable<JoinFamily> { JoinScreen(back) }
    composable<AlertsAndRecordings> { AlertsScreen(back) }
    composable<AccountAndData> { AccountDataScreen(back) }
}

@Composable
private fun WithId(text: String, back: () -> Unit, content: @Composable (UUID) -> Unit) {
    val id = uuidOrNull(text)
    if (id != null) content(id) else LaunchedEffect(Unit) { back() }
}
