package com.mujassir.daura.feature.settings

import android.app.UiModeManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.Help
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.data.BuildConfig
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Who
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.data.settings.SupportLanguage
import com.mujassir.daura.core.data.settings.SupportLanguages
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.FeatureRow
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.design.Tints
import com.mujassir.daura.core.design.rememberHaptics
import com.mujassir.daura.core.design.rememberSlots
import com.mujassir.daura.feature.prayer.LocationDialog
import com.mujassir.daura.feature.prayer.LocationNews
import com.mujassir.daura.feature.prayer.PrayerControls
import com.mujassir.daura.feature.prayer.ReminderSwitch
import com.mujassir.daura.feature.prayer.openLocationSettings
import com.mujassir.daura.feature.prayer.rememberLocate
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class Appearance(val key: String, val title: String, val mode: Int) {
    System("system", "System", UiModeManager.MODE_NIGHT_AUTO),
    Light("light", "Light", UiModeManager.MODE_NIGHT_NO),
    Dark("dark", "Dark", UiModeManager.MODE_NIGHT_YES);

    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } ?: System }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(@ApplicationContext private val context: Context, private val settings: AppSettings, people: People, private val support: SupportLanguages) : ViewModel() {
    val who = people.who
    val appearance = settings.flow(Settings.appearance).map(Appearance::of)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Appearance.of(settings[Settings.appearance]))
    val font = settings.flow(Settings.arabicFont).map(ArabicFont::of)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ArabicFont.of(settings[Settings.arabicFont]))

    val tajweed = settings.flow(Settings.tajweed).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), settings[Settings.tajweed])

    /** Told to Android too, which keeps it for the start screen. */
    fun show(appearance: Appearance) {
        settings[Settings.appearance] = appearance.key
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(UiModeManager::class.java).setApplicationNightMode(appearance.mode)
    }

    val language = support.language.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), support.now)
    fun use(language: SupportLanguage) = support.choose(language)
    fun use(font: ArabicFont) { settings[Settings.arabicFont] = font.key }
}

/** What to show whom. A connected device has no parent's part to lock: its parent keeps that on their own. The same while a parent visits, so that nothing moves behind them. */
internal data class SettingsRows(val forParents: Boolean, val locked: Boolean) {
    val accountSetup get() = !forParents
    val checking get() = !forParents

    companion object { fun of(who: Who) = SettingsRows(who.isOn && who.only != null, who.locked) }
}

@Composable
fun SettingsScreen(onOpen: (Any) -> Unit, model: SettingsViewModel = hiltViewModel(), prayer: PrayerControls = hiltViewModel()) {
    val who by model.who.collectAsStateWithLifecycle()
    val family = rememberSlots().family()
    val rows = SettingsRows.of(who)
    DauraScreen("Settings") { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(8.dp)) {
            family.ProfileSection(Modifier)
            if (rows.accountSetup) SettingsGroup {
                FeatureRow("Account Setup", Icons.Rounded.ManageAccounts, Daura.colors.green, subtitle = family.accountSubtitle(), onClick = { onOpen(Routes.AccountSetup) }) { Arrow() }
            }
            if (rows.forParents) SettingsGroup("For Parents") {
                ParentRow("Account Setup", Icons.Rounded.ManageAccounts, Daura.colors.green, rows.locked) { onOpen(Routes.ParentSetting("account")) }
                Line()
                ParentRow("Lesson Setup", Icons.Rounded.Tune, Daura.colors.goldDeep, rows.locked) { onOpen(Routes.ParentSetting("lessons")) }
                Line()
                ParentRow("Recitation Checking", Icons.AutoMirrored.Rounded.FactCheck, Tints.purple, rows.locked) { onOpen(Routes.ParentSetting("checking")) }
            }
            // Before Android 12 the app is always light.
            if (Build.VERSION.SDK_INT >= 31) AppearanceSection(model)
            LanguageSection(model)
            SettingsGroup("Qur'an") {
                if (rows.checking) {
                    FeatureRow("Recitation Checking", Icons.AutoMirrored.Rounded.FactCheck, Tints.purple, onClick = { onOpen(Routes.RecitationChecking) }) { Arrow() }
                    Line()
                }
                val tajweed by model.tajweed.collectAsStateWithLifecycle()
                FeatureRow("Tajweed Colours", Icons.Rounded.Palette, Tints.orange, subtitle = if (tajweed) "On" else "Off", onClick = { onOpen(Routes.TajweedColours) }) { Arrow() }
                Line()
                val font by model.font.collectAsStateWithLifecycle()
                FeatureRow("Arabic Font", Icons.Rounded.TextFields, Daura.colors.goldDeep, subtitle = font.title, onClick = { onOpen(ArabicFontRoute) }) { Arrow() }
                Line()
                FeatureRow("Offline Recitations", Icons.Rounded.DownloadForOffline, Daura.colors.green, onClick = { onOpen(Routes.OfflineRecitations) }) { Arrow() }
            }
            PrayerSection(prayer)
            SettingsGroup("About") {
                val context = LocalContext.current
                FeatureRow("What’s New", Icons.Rounded.AutoAwesome, Tints.orange, onClick = { onOpen(WhatsNewRoute) }) { Arrow() }
                Line()
                FeatureRow("Support", Icons.AutoMirrored.Rounded.Help, Tints.teal, onClick = { openSupport(context) }) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Opens in the browser", Modifier.size(20.dp), tint = Daura.colors.muted)
                }
                Line()
                FeatureRow("Privacy", Icons.Rounded.PrivacyTip, Tints.blue, onClick = { onOpen(PrivacyRoute) }) { Arrow() }
                Line()
                FeatureRow("Terms of Service", Icons.Rounded.Description, Tints.gray, onClick = { onOpen(TermsRoute) }) { Arrow() }
                Line()
                FeatureRow("Daura on Google Play", Icons.Rounded.SystemUpdate, Daura.colors.green, subtitle = "Updates and reviews", onClick = { openListing(context) }) {
                    Text("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", Modifier.semantics { contentDescription = "Version ${BuildConfig.VERSION_NAME}" },
                        style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
                }
            }
            Column(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                Text("Daura", style = MaterialTheme.typography.labelLarge, color = Daura.colors.muted)
                Text("Daura-e-Ilmiyah Shariyah", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
            }
        }
    }
}

@Composable
private fun AppearanceSection(model: SettingsViewModel) {
    val appearance by model.appearance.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    Text("Appearance", Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = Daura.colors.green)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Appearance.entries.forEachIndexed { index, one ->
            SegmentedButton(one == appearance, { haptics.tick(); model.show(one) }, SegmentedButtonDefaults.itemShape(index, Appearance.entries.size), Modifier.heightIn(min = 48.dp)) { Text(one.title) }
        }
    }
}

@Composable
private fun LanguageSection(model: SettingsViewModel) = SettingsGroup(footer = "Shown beside the English names in Learn, and used to explain tajweed. It also sets the translations in Learn Salah, Duas and Hadith, which you can change there.") {
    val language by model.language.collectAsStateWithLifecycle()
    var isOpen by remember { mutableStateOf(false) }
    Box {
        FeatureRow("Supporting Language", Icons.Rounded.Language, Tints.blue, subtitle = language.title, onClick = { isOpen = true }) { Icon(Icons.Rounded.UnfoldMore, null, tint = Daura.colors.muted) }
        // The language that is chosen can be tapped again: that sets Learn Salah, Duas and Hadith back to it.
        DropdownMenu(isOpen, { isOpen = false }) {
            for (one in SupportLanguage.entries) DropdownMenuItem({ Text(one.title) }, { model.use(one); isOpen = false }, leadingIcon = { RadioButton(one == language, null) })
        }
    }
}

@Composable
private fun PrayerSection(prayer: PrayerControls) {
    val place by prayer.place.collectAsStateWithLifecycle()
    val search by prayer.locator.state.collectAsStateWithLifecycle()
    val locate = rememberLocate(prayer.locator)
    LocationDialog(prayer.locator, place, locate)
    val here = place
    val problem = search.problem
    val footer = when {
        problem != null || search.news != null -> null
        here?.isEstimate == true -> "Prayer times are for ${here.name}, from your time zone. Tap Location to use where you are, also for the Qibla."
        else -> "Tap Location to update it for prayer times and the Qibla."
    }
    SettingsGroup("Prayer", footer) {
        ReminderSwitch("Prayer Reminders", prayer.reminders)
        Line()
        FeatureRow("Location", Icons.Rounded.LocationOn, Tints.blue, onClick = locate) {
            if (search.searching) CircularProgressIndicator(Modifier.size(20.dp).semantics { contentDescription = "Finding your location" }, strokeWidth = 2.dp)
            else Text(if (here == null || here.isEstimate) "Not set" else here.title, Modifier.widthIn(max = 180.dp),
                style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    search.news?.let { LocationNews(it, Modifier.padding(horizontal = 16.dp)) }
    if (problem != null) Column(Modifier.padding(horizontal = 16.dp)) {
        Text(problem.text, style = MaterialTheme.typography.bodySmall, color = Daura.colors.red)
        openLocationSettings(LocalContext.current, problem)?.let { TextButton(it) { Text("Open Settings") } }
    }
}

@Composable
private fun ParentRow(title: String, icon: ImageVector, tint: Color, locked: Boolean, onOpen: () -> Unit) = FeatureRow(title, icon, tint, onClick = onOpen) {
    if (locked) Icon(Icons.Rounded.Lock, "Asks for a parent", Modifier.size(20.dp), tint = Daura.colors.muted) else Arrow()
}

@Composable
private fun Arrow() = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)

@Composable
private fun Line() = HorizontalDivider(Modifier.padding(start = 64.dp), color = Daura.colors.line)

/** Questions, answers and a message form. Nothing on a phone without a browser. */
private fun openSupport(context: Context) {
    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://mujassir.com/daura-ilmiyah/support/"))) } catch (_: ActivityNotFoundException) { }
}

/** The Play app, or the web page on a phone without it. */
private fun openListing(context: Context) {
    val id = context.packageName.removeSuffix(".debug")
    for (address in listOf("market://details?id=$id", "https://play.google.com/store/apps/details?id=$id")) {
        try { return context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) } catch (_: ActivityNotFoundException) { }
    }
}
