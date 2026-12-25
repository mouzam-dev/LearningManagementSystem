package com.mujassir.daura.feature.prayer

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.data.place.Place
import com.mujassir.daura.core.data.place.PlaceStore
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.IconTile
import com.mujassir.daura.core.design.Tints
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** The place and the reminders, for the screens that show or change them: Prayer, Qibla and Settings. */
@HiltViewModel
class PrayerControls @Inject constructor(places: PlaceStore, val locator: Locator, val reminders: Reminders) : ViewModel() {
    /** Found by location, or an estimate from the time zone. null for a moment on a new phone. */
    val place = places.place
}

private fun Context.open(intent: Intent) {
    try { startActivity(intent) } catch (_: ActivityNotFoundException) { startActivity(Intent(SystemSettings.ACTION_SETTINGS)) }
}
private fun Context.app() = Uri.fromParts("package", packageName, null)

/** What to press after "Try Again" did not help. null when no setting of the phone would. */
fun openLocationSettings(context: Context, problem: Locator.Problem): (() -> Unit)? = when (problem) {
    Locator.Problem.Refused -> ({ context.open(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, context.app())) })
    Locator.Problem.PhoneOff -> ({ context.open(Intent(SystemSettings.ACTION_LOCATION_SOURCE_SETTINGS)) })
    Locator.Problem.NotFound -> null
}

/** Finds the place again. Android asks for the permission first, the first time. */
@Composable
fun rememberLocate(locator: Locator): () -> Unit {
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) locator.locate() else locator.refused() }
    LifecycleResumeEffect(locator) { locator.resumed(); onPauseOrDispose {} }
    return remember(locator, ask) { { if (locator.allowed) locator.locate() else ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION) } }
}

/** Says why the location that was asked for could not be found, and how to turn it on if it is off. [here]: what the times are for meanwhile. */
@Composable
fun LocationDialog(locator: Locator, here: Place?, onRetry: () -> Unit) {
    val state by locator.state.collectAsStateWithLifecycle()
    val problem = state.problem?.takeIf { state.alert } ?: return
    val settings = openLocationSettings(LocalContext.current, problem)
    val kept = if (here == null || here.name.isEmpty()) "" else "\n\nPrayer times are still for ${here.name}."
    AlertDialog(
        locator::alerted, title = { Text(if (settings == null) "Location not found" else "Location is off") },
        text = { Text(problem.text + kept) },
        confirmButton = { TextButton({ locator.alerted(); (settings ?: onRetry)() }) { Text(if (settings == null) "Try Again" else "Open Settings") } },
        dismissButton = { TextButton(locator::alerted) { Text(if (settings == null) "Cancel" else "Not Now") } },
    )
}

/** What a search for the location found. TalkBack says it by itself. */
@Composable
fun LocationNews(text: String, modifier: Modifier = Modifier) = Row(
    modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
    Icon(Icons.Rounded.CheckCircle, null, Modifier.size(16.dp), tint = Daura.colors.green)
    Text(text, style = MaterialTheme.typography.bodySmall, color = Daura.colors.green)
}

/** One switch for the whole phone. It asks for what Android wants, and is off when Android does not let reminders show. */
@Composable
fun ReminderSwitch(title: String, reminders: Reminders, modifier: Modifier = Modifier) {
    val state by reminders.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var blocked by rememberSaveable { mutableStateOf(false) }
    var late by rememberSaveable { mutableStateOf(false) }
    val granted by rememberUpdatedState { yes: Boolean ->
        if (yes && reminders.allowed) {
            reminders.turn(true)
            late = !reminders.exact
        } else {
            reminders.turn(false)
            blocked = true
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted(it) }
    LifecycleResumeEffect(reminders) { reminders.refresh(); onPauseOrDispose {} }

    Row(
        modifier.fillMaxWidth()
            .toggleable(state.on, role = Role.Switch) { on -> if (on) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else reminders.turn(false) }
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        IconTile(Icons.Rounded.NotificationsActive, Tints.red)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Daura.colors.ink)
        Switch(state.on, null)
    }
    if (state.blocked) ReminderNote("Notifications are turned off for Daura, so no reminder can show.", "Open Settings") { context.open(notificationSettings(context)) }
    else if (state.on && !state.exact) ReminderNote("Reminders may come a few minutes late.", "Allow exact times") { context.open(alarmSettings(context)) }

    if (blocked) AlertDialog(
        { blocked = false }, title = { Text("Notifications are off") },
        text = { Text("Prayer reminders need notifications. Allow notifications for Daura in Settings, then turn reminders on.") },
        confirmButton = { TextButton({ blocked = false; context.open(notificationSettings(context)) }) { Text("Open Settings") } },
        dismissButton = { TextButton({ blocked = false }) { Text("Not Now") } },
    )
    if (late) AlertDialog(
        { late = false }, title = { Text("On the minute") },
        text = { Text("Reminders are on. For them to come exactly on time, allow Daura to set alarms. Without it, they may come a few minutes late.") },
        confirmButton = { TextButton({ late = false; context.open(alarmSettings(context)) }) { Text("Open Settings") } },
        dismissButton = { TextButton({ late = false }) { Text("Not Now") } },
    )
}

private fun notificationSettings(context: Context) =
    Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName)
/** Never needed before Android 12: exact times are always allowed there. */
@SuppressLint("InlinedApi")
private fun alarmSettings(context: Context) = Intent(SystemSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, context.app())

@Composable
private fun ReminderNote(text: String, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 64.dp, end = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
        TextButton(onAction) { Text(action) }
    }
}

/** The small title above a list of cards. */
@Composable
internal fun SettingsTitle(text: String) = Text(
    text, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = Daura.colors.green,
)
