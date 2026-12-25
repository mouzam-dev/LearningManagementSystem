package com.mujassir.daura.feature.prayer

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.place.PlaceStore
import com.mujassir.daura.core.data.prayer.PrayerDay
import com.mujassir.daura.core.data.prayer.PrayerHistory
import com.mujassir.daura.core.data.prayer.PrayerKind
import com.mujassir.daura.core.data.prayer.PrayerLog
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.design.rememberHaptics
import com.mujassir.daura.core.design.side
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The prayers of whoever is using the app. */
@HiltViewModel
class TrackerViewModel @Inject constructor(private val people: People, private val log: PrayerLog, places: PlaceStore) : ViewModel() {
    data class State(val person: String, val today: PrayerDay, val history: PrayerHistory, val now: Instant) {
        val streak = history.streak(today.day)
        fun isOpen(kind: PrayerKind, day: LocalDate) = today.isOpen(kind, now, day)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<State?> = combine(
        people.who.map { it.person }.distinctUntilChanged().flatMapLatest { person -> log.history(person).map { person to it } },
        places.place.filterNotNull(), minutes(),
    ) { (person, history), place, now -> State(person, PrayerDay.at(now, place), history, now) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun toggle(kind: PrayerKind, day: LocalDate) { state.value?.let { viewModelScope.launch { log.toggle(it.person, kind, day) } } }
    fun toggleExcused(day: LocalDate) { state.value?.let { viewModelScope.launch { log.toggleExcused(it.person, day) } } }
}

private fun days(count: Int) = "$count ${if (count == 1) "day" else "days"}"

/** Tick off the five daily prayers, with the streak. The top opens earlier days. */
@Composable
fun PrayerTrackerCard(onHistory: () -> Unit, modifier: Modifier = Modifier, model: TrackerViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val shown = state
    DauraCard(modifier, padding = 0.dp) {
        if (shown == null) { Box(Modifier.heightIn(min = 150.dp)); return@DauraCard }
        val day = shown.today.day
        val count = shown.history.count(day)
        CelebrateFive(shown.person, day, count)
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Open earlier days", onClick = onHistory).heightIn(min = 56.dp).padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 6.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (shown.history.isExcused(day)) "Excused today" else if (count == 5) "All five prayed" else "$count of 5 prayed",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                )
                if (shown.today.isLastNight) Text("Yesterday's prayers, until Fajr", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
            }
            StreakBadge(shown.streak)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)
        }
        // An excused day keeps its ticks, but there is nothing to do.
        val excused = shown.history.isExcused(day)
        val tick: @Composable (PrayerKind, Modifier) -> Unit = { kind, place ->
            PrayerTick(kind, shown.history.isPrayed(kind, day), shown.isOpen(kind, day) && !excused, 46.dp, place, named = true) { model.toggle(kind, day) }
        }
        if (largeText) Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) { PrayerKind.daily.forEach { tick(it, Modifier.fillMaxWidth()) } }
        else Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 14.dp)) { PrayerKind.daily.forEach { tick(it, Modifier.weight(1f)) } }
    }
}

/** A touch of success when the fifth prayer is ticked; not when a full day opens. */
@Composable
private fun CelebrateFive(person: String, day: LocalDate, count: Int) {
    val haptics = rememberHaptics()
    val before = remember(person, day) { intArrayOf(count) }
    LaunchedEffect(person, day, count) {
        if (count == 5 && before[0] < 5) haptics.success()
        before[0] = count
    }
}

@Composable
private fun StreakBadge(count: Int) {
    if (count == 0) return
    Row(
        Modifier.background(Daura.colors.gold.copy(alpha = 0.15f), CircleShape).padding(horizontal = 10.dp, vertical = 5.dp)
            .clearAndSetSemantics { contentDescription = "Streak: ${days(count)}" },
        Arrangement.spacedBy(3.dp), Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.LocalFireDepartment, null, Modifier.size(16.dp), tint = Daura.colors.goldDeep)
        Text(days(count), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
    }
}

/** One prayer's round tick. It opens with its prayer; one that is there can always be taken back. */
@Composable
private fun PrayerTick(kind: PrayerKind, prayed: Boolean, open: Boolean, size: Dp, modifier: Modifier = Modifier, named: Boolean = false, onToggle: () -> Unit) {
    val haptics = rememberHaptics()
    val colors = Daura.colors
    val fill by animateColorAsState(if (prayed) colors.green else colors.green.copy(alpha = 0.1f), label = "tick")
    val touch = modifier.clip(MaterialTheme.shapes.medium)
        .toggleable(prayed, enabled = open || prayed, role = Role.Checkbox) { haptics.tick(); onToggle() }
        .semantics(mergeDescendants = true) {
            if (!named) contentDescription = kind.title
            stateDescription = if (prayed) "Prayed" else if (open) "Not ticked" else "Not time yet"
        }
        .sizeIn(minWidth = 48.dp, minHeight = 48.dp).alpha(if (open || prayed) 1f else 0.4f).padding(vertical = 4.dp)
    val circle = @Composable {
        Box(Modifier.size(size).background(fill, CircleShape), Alignment.Center) {
            Icon(if (prayed) Icons.Rounded.Check else kind.icon, null, Modifier.size(size * 0.46f), tint = if (prayed) colors.card else colors.green)
        }
    }
    if (named && largeText) Row(touch, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        circle()
        Text(kind.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    } else Column(touch, Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        circle()
        if (named) Text(kind.title, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
    }
}

/** The last two weeks, where missed ticks can be filled in and days marked as excused. */
@Composable
fun TrackerScreen(onBack: () -> Unit, model: TrackerViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val format = rememberTimeFormat()
    DauraScreen("Prayer Tracker", onBack) { padding ->
        val shown = state ?: return@DauraScreen
        CelebrateFive(shown.person, shown.today.day, shown.history.count(shown.today.day))
        val rows = remember(shown.today.day) { List(PrayerLog.SHOWN_DAYS) { shown.today.day.minusDays(it.toLong()) } }
        LazyColumn(contentPadding = PaddingValues(padding.side + 16.dp, padding.calculateTopPadding(), padding.side + 16.dp, padding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("streak") {
                SettingsGroup(footer = "Days in a row with all five prayers ticked.") {
                    Row(Modifier.fillMaxWidth().padding(16.dp).semantics(mergeDescendants = true) {}, Arrangement.SpaceBetween) {
                        Text("Current streak", style = MaterialTheme.typography.bodyLarge)
                        Text(days(shown.streak), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
                    }
                }
            }
            item("title") { SettingsTitle("Last two weeks") }
            items(rows, { it.toEpochDay() }) { day -> DayRow(day, shown, format, model) }
            item("note") {
                Text(
                    "Left to right: Fajr, Dhuhr, Asr, Maghrib, Isha. Use the menu to mark a day as excused, such as for a period or illness. It keeps your streak. Your prayers are kept on this phone and are not sent to Daura.",
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted,
                )
            }
        }
    }
}

@Composable
private fun DayRow(day: LocalDate, state: TrackerViewModel.State, format: TimeFormat, model: TrackerViewModel) {
    val excused = state.history.isExcused(day)
    var menu by remember { mutableStateOf(false) }
    DauraCard(padding = 0.dp) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(format.shortDay(day), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (excused) Text("Excused", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Options for ${format.day(day)}", tint = Daura.colors.muted) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(
                        { Text(if (excused) "Remove Excused" else "Mark as Excused") }, { menu = false; model.toggleExcused(day) },
                        leadingIcon = { Icon(if (excused) Icons.AutoMirrored.Rounded.Undo else Icons.Rounded.PauseCircle, null) },
                    )
                }
            }
        }
        if (!excused) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 8.dp)) {
            for (kind in PrayerKind.daily) PrayerTick(kind, state.history.isPrayed(kind, day), state.isOpen(kind, day), 34.dp, Modifier.weight(1f)) { model.toggle(kind, day) }
        }
    }
}
