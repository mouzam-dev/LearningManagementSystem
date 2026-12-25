package com.mujassir.daura.feature.prayer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.data.place.Place
import com.mujassir.daura.core.data.prayer.Hijri
import com.mujassir.daura.core.data.prayer.PrayerKind
import com.mujassir.daura.core.data.prayer.PrayerMoment
import com.mujassir.daura.core.data.prayer.PrayerTimes
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.CardsWidth
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.FeatureRow
import com.mujassir.daura.core.design.SectionTitle
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.design.Tints
import com.mujassir.daura.core.design.isWide
import com.mujassir.daura.core.design.screenEdge
import com.mujassir.daura.core.design.side
import java.time.ZoneId

/** Times for any day, the reminders, and the way to the Qibla and the tracker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrayerScreen(onBack: () -> Unit, onQibla: () -> Unit, onTracker: () -> Unit, model: PrayerControls = hiltViewModel()) {
    val place by model.place.collectAsStateWithLifecycle()
    val search by model.locator.state.collectAsStateWithLifecycle()
    val locate = rememberLocate(model.locator)
    LocationDialog(model.locator, place, locate)
    DauraScreen("Prayer", onBack, widest = CardsWidth) { padding ->
        PullToRefreshBox(search.searching, locate, Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (isWide) return@PullToRefreshBox Beside(place, search, model, locate, onQibla, onTracker, padding)
            LazyColumn(
                Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, padding.calculateBottomPadding() + 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item("card") { PrayerRingCard(place) }
                val problem = search.problem
                val here = place
                // With a place found earlier the times still hold, and the dialog has said it.
                if (here?.isEstimate == true) if (problem != null) item("problem") { LocationProblem(problem, locate) } else item("estimate") { AskForPlace(here, search.searching, locate) }
                if (here != null && !here.isEstimate) {
                    item("day") { DayTimes(here) }
                    item("reminders") {
                        ReminderGroup(model)
                    }
                }
                item("more") {
                    SettingsGroup("Prayer") {
                        FeatureRow("Qibla", Icons.Rounded.Explore, Daura.colors.green, subtitle = "Face the Kaaba", onClick = onQibla) { Chevron() }
                        HorizontalDivider(Modifier.padding(start = 64.dp), color = Daura.colors.line)
                        FeatureRow("Prayer Tracker", Icons.Rounded.CheckCircle, Tints.teal, subtitle = "Tick off the five prayers and keep a streak", onClick = onTracker) { Chevron() }
                    }
                }
                if (here != null) item("update") {
                    Update(here, search, locate)
                }
            }
        }
    }
}

@Composable
private fun ReminderGroup(model: PrayerControls) = SettingsGroup(footer = "A notification at each prayer time, even when Daura is closed.") { ReminderSwitch("Prayer reminders", model.reminders) }

@Composable
private fun Update(here: Place, search: Locator.State, locate: () -> Unit) {
    val from = if (here.isEstimate) "${here.name}, the main city of your time zone" else here.name.ifEmpty { "your location" }
    SettingsGroup(footer = "Umm al-Qura method, worked out on this phone from $from. Your local mosque may differ by a few minutes.") {
        FeatureRow(if (search.searching) "Finding your location…" else "Update Location", Icons.Rounded.MyLocation, Tints.blue, onClick = locate) {
            if (search.searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        search.news?.let { LocationNews(it, Modifier.padding(start = 64.dp, end = 16.dp, bottom = 12.dp)) }
    }
}

/** In a wide window: the day's times beside the tracker, the reminders and the Qibla. */
@Composable
private fun Beside(place: Place?, search: Locator.State, model: PrayerControls, locate: () -> Unit, onQibla: () -> Unit, onTracker: () -> Unit, padding: PaddingValues) = BoxWithConstraints {
    val times: @Composable ColumnScope.() -> Unit = {
        PrayerRingCard(place)
        val problem = search.problem
        if (place?.isEstimate == true) if (problem != null) LocationProblem(problem, locate) else AskForPlace(place, search.searching, locate)
        if (place != null && !place.isEstimate) DayTimes(place)
    }
    val tools: @Composable ColumnScope.() -> Unit = {
        Column {
            SectionTitle("Prayer tracker")
            PrayerTrackerCard(onTracker)
        }
        if (place != null && !place.isEstimate) ReminderGroup(model)
        SettingsGroup { FeatureRow("Qibla", Icons.Rounded.Explore, Daura.colors.green, subtitle = "Face the Kaaba", onClick = onQibla) { Chevron() } }
        if (place != null) Update(place, search, locate)
    }
    val across = maxWidth - padding.side * 2
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = padding.side + screenEdge).padding(top = 4.dp, bottom = padding.calculateBottomPadding() + 28.dp), Arrangement.spacedBy(16.dp)) {
        if (across > 760.dp) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(16.dp), content = times)
            Column(Modifier.weight(1f), Arrangement.spacedBy(16.dp), content = tools)
        } else { times(); tools() }
    }
}

@Composable
internal fun Chevron() = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)

@Composable
private fun LocationProblem(problem: Locator.Problem, onRetry: () -> Unit) {
    val settings = openLocationSettings(LocalContext.current, problem)
    DauraCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.LocationOff, null, tint = Daura.colors.red)
            Text(problem.text, style = MaterialTheme.typography.bodyMedium)
        }
        Row(Modifier.align(Alignment.End)) {
            if (settings != null) TextButton(settings) { Text("Open Settings") }
            TextButton(onRetry) { Text("Try Again") }
        }
    }
}

/** Android asks for location only after somebody pressed a button that says why. */
@Composable
private fun AskForPlace(place: Place, searching: Boolean, onLocate: () -> Unit) {
    DauraCard {
        Text("These times are for ${place.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "They come from your time zone. Daura uses your location for prayer times and the Qibla. It stays on this phone.",
            Modifier.padding(top = 4.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted,
        )
        Button(onLocate, enabled = !searching) { Text(if (searching) "Finding your location…" else "Use My Location") }
    }
}

@Composable
private fun DayTimes(place: Place) {
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val now = rememberSeconds()
    val format = rememberTimeFormat()
    val today by remember(now) { derivedStateOf { now.value.atZone(ZoneId.systemDefault()).toLocalDate() } }
    val next by rememberWhile(now, place, { it: PrayerMoment, time -> time < it.at }) { PrayerTimes.next(it, place) }
    val day = today.plusDays(offset.toLong())
    val zone = ZoneId.systemDefault()
    val times = remember(day, place, zone) { PrayerTimes.on(day, place, zone) }
    Column {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ offset-- }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous day", tint = Daura.colors.green) }
            Column(
                Modifier.weight(1f).clip(MaterialTheme.shapes.medium).clickable(enabled = offset != 0, onClickLabel = "Go to today") { offset = 0 }
                    .heightIn(min = 48.dp).semantics(mergeDescendants = true) { heading() },
                Arrangement.Center, Alignment.CenterHorizontally,
            ) {
                Text(if (offset == 0) "Today" else format.day(day), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(remember(day) { Hijri.english(day) }, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
            }
            IconButton({ offset++ }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next day", tint = Daura.colors.green) }
        }
        DauraCard(padding = 0.dp) {
            times.forEachIndexed { index, moment ->
                if (index > 0) HorizontalDivider(Modifier.padding(start = 58.dp), color = Daura.colors.line)
                // After Isha the next prayer is tomorrow's, so nothing is marked.
                TimeRow(moment, offset == 0 && moment == next, format)
            }
        }
    }
}

@Composable
private fun TimeRow(moment: PrayerMoment, isNext: Boolean, format: TimeFormat) {
    Row(
        Modifier.fillMaxWidth().then(if (isNext) Modifier.background(Daura.colors.green.copy(alpha = 0.14f)) else Modifier)
            .semantics(mergeDescendants = true) {}.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 6.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Icon(moment.kind.icon, null, Modifier.size(28.dp), tint = moment.kind.tint)
        Column(Modifier.weight(1f)) {
            Text(
                moment.kind.title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (isNext) FontWeight.Bold else FontWeight.Medium,
                color = if (moment.kind == PrayerKind.Sunrise) Daura.colors.muted else Daura.colors.ink,
            )
            if (isNext) Text("Next", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.green)
        }
        if (!largeText) ArabicLabel(moment.kind.arabic, size = 16.sp, color = Daura.colors.muted)
        Text(format.time(moment.at), style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"), fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal)
    }
}
