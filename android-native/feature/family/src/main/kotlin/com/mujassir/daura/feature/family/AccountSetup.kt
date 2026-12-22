package com.mujassir.daura.feature.family

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhoneIphone
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.TabletMac
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.data.family.FamilyInfo
import com.mujassir.daura.core.data.family.FamilyState
import com.mujassir.daura.core.data.family.SyncStatus
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.Who
import com.mujassir.daura.core.design.ConfirmDialog
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.FeatureRow
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SettingsGroup
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The one home for people: who uses Daura, where each child practises, the parents and the account. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountSetupScreen(onBack: () -> Unit, model: FamilyViewModel = hiltViewModel(), onOpen: (Any) -> Unit) {
    val who by model.who.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.role) { model.load() }
    AlertPermission(model)
    DauraScreen("Account Setup", onBack) { padding ->
        PullToRefreshBox(model.refreshing, model::pull, Modifier.padding(padding)) {
            Form(androidx.compose.foundation.layout.PaddingValues()) {
                if (who.isPaired) ThisChildsPhone(model, who, state)
                else {
                    // Not when opened from a child's profile, for one visit.
                    if (who.only == null && (who.sharing || who.here.isNotEmpty())) Sharing(model, who)
                    PeopleGroup(model, who, state, onOpen)
                    if (state.managesChildren) { Parents(model, state, onOpen); Account(model, state, onOpen) }
                    else if (state.isSetUp) SignedOut(who, state, onOpen)
                }
                Problem(model.problem)
            }
        }
    }
}

// Sharing this phone

@Composable
private fun Sharing(model: FamilyViewModel, who: Who) {
    var hasLock by remember { mutableStateOf(true) }
    LifecycleResumeEffect(who.sharing) { hasLock = model.hasScreenLock; onPauseOrDispose {} }
    var needsLock by rememberSaveable { mutableStateOf(false) }
    val footer = when {
        !who.sharing -> "You plan the lessons in Myself. Switch Profile opens a child’s."
        !who.locked -> "Anyone can open any profile, Myself too, and plan or delete lessons there. Turn on the screen lock to keep Myself to you."
        else -> "Planning stays with you, behind this phone’s screen lock. If a fingerprint or face does not work, the phone’s PIN, pattern or password opens it, so keep that from your children."
    }
    SettingsGroup(footer = footer) {
        SwitchLine("Share With My Children", who.sharing, { if (it) model.share() else if (who.locked && !hasLock) needsLock = true else model.stopSharing() }, "Each child opens their own lessons with a tap")
        if (who.sharing) SwitchLine("Use Screen Lock", who.locked, { if (hasLock) model.setLocked(it) else needsLock = true }, "Asks for a fingerprint, face or PIN before Myself opens")
    }
    if (needsLock) {
        val context = androidx.compose.ui.platform.LocalContext.current
        ConfirmDialog("Set a screen lock first", "The lock uses this phone’s fingerprint, face, PIN, pattern or password. Set one up in the phone’s Settings, then turn this on.",
            "Open Settings", { context.setScreenLock() }, { needsLock = false }, destructive = false)
    }
}

// People

@Composable
private fun PeopleGroup(model: FamilyViewModel, who: Who, state: FamilyState, onOpen: (Any) -> Unit) {
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    SettingsGroup("People", if (who.children.isEmpty()) "Each child has their own lessons and progress." else "Open a name to choose where they practise.") {
        Line {
            RoundIcon(Icons.Rounded.Person, Daura.colors.green)
            Words("Myself", if (who.sharing && who.locked) "This phone · Screen lock" else "This phone")
        }
        for (child in who.children) androidx.compose.runtime.key(child.id) {
            HorizontalDivider(color = Daura.colors.line)
            ChildLine(child, state.devicesOf(child.id), { onOpen(ChildPage(child.id.key)) }, { onOpen(Routes.EditChild(child.id.key)) }, { removing = child.id.key })
        }
        HorizontalDivider(color = Daura.colors.line)
        Line(onClick = { onOpen(Routes.EditChild()) }) {
            RoundIcon(Icons.Rounded.Add, Daura.colors.goldDeep)
            Text("Add Child", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Daura.colors.goldDeep)
        }
    }
    who.children.firstOrNull { it.id.key == removing }?.let { child -> RemoveChild(child, state, { model.remove(child) }) { removing = null } }
}

@Composable
private fun ChildLine(child: Child, devices: List<FamilyInfo.ConnectedDevice>, onOpen: () -> Unit, onEdit: () -> Unit, onRemove: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Line(Modifier.weight(1f), onOpen) {
            ChildIcon(child)
            val place = devices.firstOrNull()?.let { "Own ${it.kind}" } ?: "This phone"
            Words(child.name, (listOf(place) + child.places.map { it.short }).joinToString(" · "), Modifier.weight(1f))
            for (kind in devices.map { it.kind }.distinct()) Icon(deviceIcon(kind), "$kind connected", tint = Daura.colors.green)
        }
        Box {
            IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More for ${child.firstName}", tint = Daura.colors.muted) }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Edit") }, { menu = false; onEdit() })
                DropdownMenuItem({ Text("Remove", color = Daura.colors.red) }, { menu = false; onRemove() })
            }
        }
    }
}

internal fun deviceIcon(kind: String) = when (kind) { "iPad" -> Icons.Rounded.TabletMac; "iPhone" -> Icons.Rounded.PhoneIphone; else -> Icons.Rounded.PhoneAndroid }

@Composable
internal fun RemoveChild(child: Child, state: FamilyState, onRemove: () -> Unit, onDismiss: () -> Unit) = ConfirmDialog(
    "Remove ${child.name}?",
    if (state.managesChildren) "Their track and progress are deleted for the whole family, and their device is disconnected. Lessons planned for them stay under Myself."
    else "Their track and progress are deleted. Lessons planned for them stay under Myself.",
    "Remove", onRemove, onDismiss,
)

// Without an account

@Composable
private fun SignedOut(who: Who, state: FamilyState, onOpen: (Any) -> Unit) {
    SettingsGroup("Account", "Daura works fully without an account. Nothing leaves this phone unless you sign in.") {
        FeatureRow(if (state.needsConsent) "One More Step" else "Sign In", Icons.Rounded.ManageAccounts, Daura.colors.green,
            subtitle = if (state.needsConsent) "Before your children’s results are shared" else "For a child’s own device, or another parent", onClick = { onOpen(SignIn()) }) { Arrow() }
    }
    // A phone already shared is not one child's.
    if (state.role == FamilyRole.None && !who.sharing) SettingsGroup(footer = "No email and no password. The phone opens as theirs.") {
        FeatureRow("This Is My Child’s Phone", Icons.Rounded.QrCodeScanner, Daura.colors.gold, subtitle = "Connect it with the code on a parent’s device", onClick = { onOpen(Routes.Pair()) }) { Arrow() }
    }
}

@Composable
internal fun Arrow() = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)

// Signed in

@Composable
private fun Parents(model: FamilyViewModel, state: FamilyState, onOpen: (Any) -> Unit) {
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    val members = state.info?.members.orEmpty()
    SettingsGroup("Parents", "Another parent sees the same children and can plan lessons too.") {
        for (member in members) Line {
            Words(member.name ?: member.email ?: "Parent", member.email.takeIf { member.name != null }, Modifier.weight(1f))
            if (member.me) Text("You", color = Daura.colors.muted)
            else if (model.busy == member.id) CircularProgressIndicator(Modifier.size(24.dp))
            else if (state.info?.isOwner == true) IconButton({ removing = member.id }) { Icon(Icons.Rounded.PersonRemove, "Remove ${member.name ?: member.email ?: "this parent"}", tint = Daura.colors.muted) }
        }
        FeatureRow("Add Another Parent", Icons.Rounded.GroupAdd, Daura.colors.green, onClick = { onOpen(InviteParent) }) { Arrow() }
        if (members.size <= 1) FeatureRow("Join a Family With a Code", Icons.Rounded.Groups, Daura.colors.green, onClick = { onOpen(JoinFamily) }) { Arrow() }
    }
    members.firstOrNull { it.id == removing }?.let { member ->
        ConfirmDialog("Remove ${member.name ?: member.email ?: "this parent"}?", "They no longer see the children or their results, and cannot plan lessons. What is on their device stays on it.",
            "Remove", { model.run(member.id) { model.family.remove(member) } }, { removing = null })
    }
}

@Composable
private fun Account(model: FamilyViewModel, state: FamilyState, onOpen: (Any) -> Unit) {
    val status by model.status.collectAsStateWithLifecycle()
    SettingsGroup("Account") {
        FeatureRow("Alerts and Recordings", Icons.Rounded.NotificationsActive, Daura.colors.green, onClick = { onOpen(AlertsAndRecordings) }) { Arrow() }
        FeatureRow("Account and Data", Icons.Rounded.ManageAccounts, Daura.colors.green, onClick = { onOpen(AccountAndData) }) { Arrow() }
        state.info?.account?.email?.let { ValueLine("Signed in as", it) }
        ValueLine("Synced", status.words())
    }
}

internal fun SyncStatus.words(): String = when {
    syncing -> "Syncing…"
    problem != null -> problem!!
    waiting > 0 -> "$waiting waiting to send"
    transferring -> "Syncing recordings…"
    else -> last?.atZone(ZoneId.systemDefault())?.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)) ?: "Not yet"
}

// A child's own phone

@Composable
private fun ThisChildsPhone(model: FamilyViewModel, who: Who, state: FamilyState) {
    val status by model.status.collectAsStateWithLifecycle()
    val name = who.child?.name ?: "your child"
    DauraCard(Modifier.padding(top = 8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Verified, null, tint = Daura.colors.green)
                Text("This is $name’s phone", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.green)
            }
            Note("Lessons a parent plans appear under Today. Results are sent to the parent when this phone is online; practice works without the internet too.")
            if (state.recordingsOn) Note(
                if (state.videosOn) "A parent has turned on recordings: the voice recordings of practice, and the camera clips of Noorani Qaida lessons, are sent to them as well."
                else "A parent has turned on recordings: the voice recordings of practice are sent to them as well.")
        }
    }
    SettingsGroup(footer = "Only a parent can disconnect this phone, from their own device: Account Setup, then ${who.child?.firstName ?: "the child"}. What was practised here stays on it.") {
        if (status.last == null && status.syncing) Line { CircularProgressIndicator(Modifier.size(24.dp)); Note("Getting $name’s lessons…") }
        else ValueLine("Synced", status.words())
    }
}
