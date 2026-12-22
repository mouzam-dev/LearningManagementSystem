package com.mujassir.daura.feature.family

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.data.family.FamilyInfo
import com.mujassir.daura.core.data.family.FamilyTime
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.design.ConfirmDialog
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SettingsGroup
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

/** How one child is set up: who they are, where they are in each place of learning, their week, and their device. */
@Composable
internal fun ChildPageScreen(id: UUID, onBack: () -> Unit, model: FamilyViewModel = hiltViewModel(), onOpen: (Any) -> Unit) {
    val who by model.who.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    // As it was when the page opened, while the child leaves the list.
    val child = who.all.firstOrNull { it.id == id }
    LaunchedEffect(child == null) { if (child == null) onBack() }
    if (child == null) return
    LaunchedEffect(Unit) { if (state.isParent) model.family.refresh() }
    AlertPermission(model)

    val devices = state.devicesOf(id)
    var removing by rememberSaveable { mutableStateOf(false) }
    var disconnecting by rememberSaveable { mutableStateOf<String?>(null) }
    var bringingBack by rememberSaveable { mutableStateOf(false) }

    DauraScreen(child.name, onBack, actions = { TextButton({ onOpen(Routes.EditChild(id.key)) }) { Text("Edit") } }) { padding ->
        Form(padding) {
            DauraCard {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    ChildIcon(child, 48.dp)
                    Words(child.name, listOfNotNull(child.age?.let { "Age $it" } ?: "Age not set", child.relation?.title).joinToString(" · "))
                }
            }
            SettingsGroup("Learning Now") {
                for (stage in child.places) ValueLine(stage.title, model.places.firstOrNull { it.stage == stage }?.today(child.id) ?: "…")
            }
            val week by remember(id) { model.week(id) }.collectAsStateWithLifecycle(null)
            week?.let { ThisWeek(it) }

            SettingsGroup("Where ${child.firstName} Practises",
                if (devices.isEmpty()) "Their own device shows only ${child.firstName}’s lessons, and sends you the results. Nothing is lost when you change this."
                else "${child.firstName} uses their own device. Choose this phone to have them practise here instead.") {
                Line(Modifier.semantics { selected = devices.isEmpty() }, onClick = if (devices.isEmpty()) null else ({ bringingBack = true }), enabled = model.busy == null) {
                    RoundIcon(Icons.Rounded.PhoneAndroid, Daura.colors.green)
                    Words("This phone", modifier = Modifier.weight(1f))
                    if (model.busy == "back") CircularProgressIndicator(Modifier.size(24.dp))
                    else if (devices.isEmpty()) Icon(Icons.Rounded.Check, "Chosen", tint = Daura.colors.green)
                }
                for (device in devices) DeviceLine(device, model.busy == device.id) { disconnecting = device.id }
                // One device at a time: the one that is connected is removed before another takes its place.
                if (devices.isEmpty() && state.isSetUp) Line(onClick = { onOpen(if (state.managesChildren) ConnectDevice(id.key) else SignIn(id.key)) }) {
                    RoundIcon(Icons.Rounded.QrCode2, Daura.colors.goldDeep)
                    Words("Their Own Device", "Shows a code to connect it", Modifier.weight(1f))
                    Arrow()
                }
            }
            Problem(model.problem)
            SettingsGroup { ActionLine("Remove Child", { removing = true }, Daura.colors.red) }
        }
    }

    if (removing) RemoveChild(child, state, { model.remove(child) }) { removing = false }
    devices.firstOrNull { it.id == disconnecting }?.let { device ->
        ConfirmDialog("Disconnect ${device.name}?", "It stops receiving ${child.firstName}’s lessons and sending results, and goes back to being a device of its own. You can connect it again with a new code.",
            "Disconnect", { model.disconnect(listOf(device), device.id) }, { disconnecting = null })
    }
    if (bringingBack) ConfirmDialog("Have ${child.firstName} practise on this phone?",
        "${devices.joinToString { it.name }} is disconnected from ${child.firstName}. Lessons and results already sent are here; anything not sent yet stays on it.",
        "Use This Phone", { model.disconnect(devices, "back") }, { bringingBack = false }, destructive = false)
}

@Composable
private fun DeviceLine(device: FamilyInfo.ConnectedDevice, busy: Boolean, onDisconnect: () -> Unit) = Line {
    RoundIcon(deviceIcon(device.kind), Daura.colors.green)
    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
        Text(device.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Daura.colors.ink)
        val since = FamilyTime.read(device.connectedAt)?.atZone(ZoneId.systemDefault())?.format(DateTimeFormatter.ofPattern("d MMM"))
        Text(if (since != null) "Connected since $since" else "Connected", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.green)
        FamilyTime.read(device.lastSeenAt)?.toEpochMilli()?.let { seen ->
            val ago = ago(seen)
            Note(if (ago == JUST_NOW) "Online just now" else "Last online $ago")
        }
    }
    if (busy) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp))
    else IconButton(onDisconnect) { Icon(Icons.Rounded.LinkOff, "Disconnect ${device.name}", tint = Daura.colors.red) }
}

/** The last seven days, from the lessons on this phone, so it is there without the internet too. */
@Composable
private fun ThisWeek(week: ChildWeek) {
    SettingsGroup("Last 7 Days") {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            if (week.last == null) { Note("Nothing practised yet."); return@Column }
            val most = week.days.maxOf { it.second }
            Row(Modifier.fillMaxWidth().clearAndSetSemantics {
                contentDescription = week.days.joinToString { (day, seconds) -> "${day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())}: ${minutes(seconds)}" }
            }, Arrangement.SpaceBetween) {
                for ((day, seconds) in week.days) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.width(18.dp).height(56.dp).background(Daura.colors.stripe, RoundedCornerShape(6.dp)), Alignment.BottomCenter) {
                        if (seconds > 0 && most > 0) Box(Modifier.fillMaxWidth().fillMaxHeight((seconds / most).toFloat().coerceAtLeast(0.1f)).background(Daura.colors.green, RoundedCornerShape(6.dp)))
                    }
                    Text(day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelMedium, color = Daura.colors.muted)
                }
            }
            Text("Today: ${minutes(week.today)} · ${week.practised} of 7 days" + if (week.streak > 1) " · ${week.streak} days in a row" else "",
                style = MaterialTheme.typography.bodyMedium, color = Daura.colors.ink)
            Note("Last practised ${ago(week.last.toEpochMilli())}: " +
                "${percent(week.score)} · ${if (week.passed) "Passed" else "Not passed yet"}")
        }
    }
}

internal fun minutes(seconds: Double) = if (seconds <= 0) "none" else if (seconds < 60) "under a minute" else "${(seconds / 60).toInt()} min"

private const val JUST_NOW = "just now"
private fun ago(time: Long, now: Long = System.currentTimeMillis()) = if (now - time < 60_000) JUST_NOW else DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()
