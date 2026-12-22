package com.mujassir.daura.feature.family

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard

/** Who is using Daura? In place of the whole app until somebody is chosen. */
@Composable
fun ProfilesScreen() = ProfilesScreen(hiltViewModel())

@Composable
internal fun ProfilesScreen(model: FamilyViewModel) {
    val who by model.who.collectAsStateWithLifecycle()
    // Read again when the parent comes back from the phone's Settings.
    var hasLock by remember { mutableStateOf(true) }
    LifecycleResumeEffect(who.locked) { hasLock = !who.locked || model.hasScreenLock; onPauseOrDispose {} }

    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        item(key = "title") {
            Column(Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                Text("Daura", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
                Text("Who is using Daura?", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                    color = Daura.colors.ink, textAlign = TextAlign.Center)
            }
        }
        who.notice?.let { notice ->
            item(key = "notice") {
                DauraCard(Modifier.widthIn(max = 480.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Icon(Icons.Rounded.Info, null, tint = Daura.colors.muted); Note(notice) }
                }
            }
        }
        item(key = "myself") {
            Person(who.parentName ?: "Myself - Parent", if (who.parentName == null) null else "Myself - Parent", if (who.locked) Icons.Rounded.Lock else null,
                if (who.locked) "Open with the screen lock" else "Open", model::openMyself) { RoundIcon(Icons.Rounded.Person, Daura.colors.green, 52.dp) }
        }
        if (!hasLock) item(key = "lock") { NeedsScreenLock(Modifier.widthIn(max = 480.dp)) }
        items(who.here, key = { it.id.toString() }) { child ->
            Person(child.name, child.places.joinToString { it.short }, null, "Open", { model.people.open(child) }) { ChildIcon(child, 52.dp) }
        }
        item(key = "end") { Column(Modifier.padding(bottom = 18.dp)) {} }
    }
}

@Composable
private fun Person(title: String, subtitle: String?, trailing: ImageVector?, action: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    DauraCard(Modifier.widthIn(max = 480.dp).semantics(mergeDescendants = true) { onClick(action, null) }, onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            icon()
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
                if (subtitle != null) Note(subtitle)
            }
            Icon(trailing ?: Icons.AutoMirrored.Rounded.KeyboardArrowRight, if (trailing != null) "Locked" else null, tint = Daura.colors.muted)
        }
    }
}

/** The lock is on, but the phone has nothing to unlock with any more. Myself stays closed until it has. */
@Composable
internal fun NeedsScreenLock(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    DauraCard(modifier) {
        Note(ScreenLockCheck.NO_LOCK)
        TextButton({ context.setScreenLock() }, Modifier.align(Alignment.End)) { Text("Open Settings") }
    }
}

internal fun Context.setScreenLock() {
    val intent = Intent(Settings.ACTION_BIOMETRIC_ENROLL).putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
        androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
    try { startActivity(intent) } catch (_: ActivityNotFoundException) { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
}
