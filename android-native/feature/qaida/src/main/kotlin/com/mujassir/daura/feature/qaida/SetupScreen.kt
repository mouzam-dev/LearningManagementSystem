package com.mujassir.daura.feature.qaida

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.data.lessons.LessonSpeed
import com.mujassir.daura.core.data.lessons.QaidaLessonSetup
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.media.openAppSettings
import com.mujassir.daura.core.media.rememberCameraAccess
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
internal class SetupModel @Inject constructor(private val desk: QaidaDesk) : ViewModel() {
    val now = desk.now.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun set(setup: QaidaLessonSetup) = desk.setDefaults(setup)
}

/** The setup of every lesson without its own. From the Qaida, and from a child's profile after the parent's check. */
@Composable
internal fun LessonSetupScreen(onBack: () -> Unit, model: SetupModel = hiltViewModel()) = DauraScreen("Lesson Setup", onBack) { padding ->
    val state by model.now.collectAsStateWithLifecycle()
    val now = state
    if (now == null) { LoadingState("Loading…", Modifier.padding(padding)); return@DauraScreen }
    LaunchedEffect(now.who.canPlan) { if (!now.who.canPlan) onBack() }
    Page(padding, 16) {
        SettingsGroup(footer = "Used by every lesson, unless you give one its own setup. Lessons already practised keep the setup they had. Checking was tested on adult voices, so with a child start with 60–70% to pass.") {
            SetupFields(now.defaults, model::set)
        }
        TextButton({ model.set(QaidaLessonSetup()) }, enabled = now.defaults != QaidaLessonSetup()) { Text("Reset to Daura’s Defaults") }
    }
}

internal fun hasFrontCamera(context: Context) = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)

@Composable
private fun SetupFields(setup: QaidaLessonSetup, onChange: (QaidaLessonSetup) -> Unit) {
    val context = LocalContext.current
    var refused by rememberSaveable { mutableStateOf(false) }
    // Asked for now, with the parent present, and not when the child starts.
    val camera = rememberCameraAccess { given -> if (given) onChange(setup.copy(camera = true)) else refused = true }
    ChoiceLine("Repeat", listOf(1, 2, 3), setup.repeats, "How many times each item plays before your child recites", name = { if (it == 1) "1 time" else "$it times" }) { onChange(setup.copy(repeats = it)) }
    Divide()
    ChoiceLine("Tries", listOf(1, 2, 3), setup.tries, "After a try that is not right, it plays once more. The best try counts", name = { if (it == 1) "1 try" else "$it tries" }) { onChange(setup.copy(tries = it)) }
    Divide()
    ScoreLine("Score to pass", setup.minimum) { onChange(setup.copy(minimum = it)) }
    Divide()
    ChoiceLine("Speed", LessonSpeed.entries, setup.speed, name = { it.title }) { onChange(setup.copy(speed = it)) }
    Divide()
    SwitchLine("Record video", setup.camera == true, "Films your child on the front camera while they recite, to show in a corner of the shared video. The clips stay on this phone.") { on ->
        if (!on) onChange(setup.copy(camera = null)) else if (hasFrontCamera(context)) camera.ask() else refused = true
    }
    if (refused) CameraRefused { refused = false }
}

/** In whole percents, as steps of 0.05 drift, and 70% might not pass 70%. */
@Composable
internal fun ScoreLine(title: String, minimum: Double, onChange: (Double) -> Unit) =
    StepLine(title, (minimum * 100).roundToInt(), 40..100, 5, percent(minimum)) { onChange(it / 100.0) }

@Composable
internal fun CameraRefused(onDone: () -> Unit) {
    val context = LocalContext.current
    val there = hasFrontCamera(context)
    AlertDialog(
        onDone, confirmButton = { TextButton(onDone) { Text("OK") } },
        dismissButton = if (there) ({ TextButton({ onDone(); context.openAppSettings() }) { Text("Open Settings") } }) else null,
        title = { Text("Daura cannot use the camera") },
        text = { Text(if (there) "Allow the camera for Daura in Settings, then turn this on again." else "This phone has no front camera.") },
    )
}

/** The setup inside a lesson: closed, it says what applies; open, it can be changed. [own]: null while the defaults apply. */
@Composable
internal fun SetupPanel(own: QaidaLessonSetup?, defaults: QaidaLessonSetup, onChange: (QaidaLessonSetup?) -> Unit) = SettingsGroup {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { open = !open }.semantics { stateDescription = if (open) "Expanded" else "Collapsed" }.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Tune, null, tint = Daura.colors.goldDeep)
        Words("Lesson setup", (own ?: defaults).summary, Modifier.weight(1f))
        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = Daura.colors.muted)
    }
    if (open) Column { Divide(); SetupFields(own ?: defaults) { onChange(if (it == defaults) null else it) } }
}
