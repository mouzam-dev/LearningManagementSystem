package com.mujassir.daura.feature.family

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.design.ConfirmDialog
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.SettingsGroup

/** A code for another parent to join with. */
@Composable
internal fun InviteScreen(onBack: () -> Unit, model: FamilyViewModel = hiltViewModel()) {
    var code by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    fun make() = model.run("invite") { code = model.family.invite().code }
    LaunchedEffect(Unit) { if (code == null) make() }
    DauraScreen("Add Another Parent", onBack) { padding ->
        Form(padding) {
            DauraCard {
                Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                    val made = code
                    if (made != null) {
                        SelectionContainer {
                            Text(made, Modifier.padding(vertical = 10.dp).semantics { contentDescription = "Code: ${made.toList().joinToString(" ")}" },
                                style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
                        }
                        Button({
                            val text = "Join our family in Daura: sign in under Settings, Account Setup, then choose \"Join a Family With a Code\" and enter $made."
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                        }) { Text("Send the Code") }
                    } else if (model.problem != null) {
                        Problem(model.problem)
                        TextButton({ make() }) { Text("Try Again") }
                    } else CircularProgressIndicator()
                }
            }
            Note("The other parent signs in on their own device under Settings, Account Setup, then chooses “Join a Family With a Code”. The code works once, for two days. They will see the children and their results, and can plan lessons.",
                Modifier.padding(horizontal = 16.dp))
        }
    }
}

@Composable
internal fun JoinScreen(onBack: () -> Unit, model: FamilyViewModel = hiltViewModel()) {
    var code by rememberSaveable { mutableStateOf("") }
    val working = model.busy != null
    LaunchedEffect(model.done) { if (model.done == "join") onBack() }
    DauraScreen("Join a Family", onBack) { padding ->
        Form(padding) {
            DauraCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(code, { code = it.uppercase(java.util.Locale.ROOT) }, Modifier.fillMaxWidth(), enabled = !working, singleLine = true, label = { Text("Code from the other parent") },
                        textStyle = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace),
                        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii))
                    Button({ model.run("join") { model.family.join(code) } }, Modifier.fillMaxWidth().heightIn(min = 48.dp), !working && code.trim().length >= 6) { Text(if (working) "Joining…" else "Join") }
                }
            }
            Note("You will see that family’s children and their results. Children you added only on this phone are added to that family too.", Modifier.padding(horizontal = 16.dp))
            Problem(model.problem)
        }
    }
}

@Composable
internal fun AlertsScreen(onBack: () -> Unit, model: FamilyViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf(false) }
    val idle = model.busy == null
    // Shown as chosen while the service is told; back as it was when that fails.
    var chosen by rememberSaveable { mutableStateOf<Pair<String, Boolean>?>(null) }
    LaunchedEffect(model.busy) { if (model.busy == null) chosen = null }
    fun shown(what: String, kept: Boolean) = chosen?.takeIf { it.first == what }?.second ?: kept
    fun set(what: String, on: Boolean, work: suspend () -> Unit) { chosen = what to on; model.run(what, work) }
    AlertPermission(model)

    DauraScreen("Alerts and Recordings", onBack) { padding ->
        Form(padding) {
            val account = state.info?.account
            SettingsGroup("Alerts", if (model.pushIsSetUp) "The weekly summary comes on Sunday evening." else "The weekly summary comes on Sunday evening. This version of Daura cannot show alerts on this phone yet; your other devices follow these switches.") {
                SwitchLine("A Lesson Is Finished", shown("lessons", account?.notifyLessons ?: true), { on -> if (on) model.askForAlerts(); set("lessons", on) { model.family.setAlerts(lessons = on) } }, enabled = idle)
                SwitchLine("Weekly Summary", shown("weekly", account?.notifyWeekly ?: true), { on -> if (on) model.askForAlerts(); set("weekly", on) { model.family.setAlerts(weekly = on) } }, enabled = idle)
            }
            SettingsGroup("Recordings", "Off: only scores and what was missed leave a child’s device.\n\nVoice: you can listen to their practice and leave a comment. Recordings stay until you delete the attempt or your family’s data.\n\n" +
                "Video: small copies of the camera clips of Noorani Qaida lessons and quizzes, sent over Wi-Fi and kept on the server for 30 days. Turning either off stops sending; turning voice off also turns video off.") {
                SwitchLine("Sync Voice Recording", shown("voice", state.recordingsOn), { on -> set("voice", on) { model.family.setRecordings(on) } }, enabled = idle)
                SwitchLine("Sync Video Recording", shown("video", state.videosOn), { on -> if (on) confirm = true else set("video", false) { model.family.setVideos(false) } }, enabled = idle)
            }
            Problem(model.problem)
        }
    }
    if (confirm) ConfirmDialog("Sync your child’s videos?", "Camera clips of your child will be kept on Daura’s server for 30 days, where only your family’s parents and that child’s device can get them. Voice recordings are synced with them.",
        "Sync Videos", { set("video", true) { model.family.setVideos(true) } }, { confirm = false }, destructive = false)
}

@Composable
internal fun AccountDataScreen(onBack: () -> Unit, model: FamilyViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    val idle = model.busy == null
    val owner = state.info?.isOwner == true
    // Signed out, or the account is gone.
    LaunchedEffect(state.isParent) { if (!state.isParent) onBack() }

    DauraScreen("Account and Data", onBack) { padding ->
        Form(padding) {
            SettingsGroup(footer = "Lessons and results stay on this phone and with your family.") { ActionLine("Sign Out", model::signOut, enabled = idle) }
            if (owner && !state.needsConsent) SettingsGroup(footer = "Removes everything kept for your family from our servers. You stay signed in, and can start again.") {
                ActionLine("Delete My Family’s Data", { asking = "erase" }, Daura.colors.red, idle)
            }
            SettingsGroup { ActionLine("Delete My Account", { asking = "account" }, Daura.colors.red, idle) }
            if (model.done == "erase") Text("Your family’s data was deleted from our servers.", Modifier.padding(horizontal = 16.dp), color = Daura.colors.green)
            Problem(model.problem)
        }
    }
    when (asking) {
        "erase" -> ConfirmDialog("Delete your family’s data?", "Every child, lesson, result and recording kept on our servers is deleted, and the children’s devices are disconnected. What is on each device stays on it. This cannot be undone.",
            "Delete Data", { model.run("erase") { model.family.deleteFamilyData() } }, { asking = null })
        "account" -> ConfirmDialog("Delete your account?",
            if (owner) "Your account and everything kept for your family on our servers are deleted, and the children’s devices are disconnected. What is on each device stays on it. This cannot be undone."
            else "Your account is deleted and you leave the family. The family’s data stays with the parent who made it.",
            "Delete Account", model::deleteAccount, { asking = null })
    }
}
