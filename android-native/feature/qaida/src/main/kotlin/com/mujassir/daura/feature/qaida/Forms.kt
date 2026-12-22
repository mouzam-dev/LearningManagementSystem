package com.mujassir.daura.feature.qaida

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mujassir.daura.core.design.Daura
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Read out when it changes. */
internal fun Modifier.liveText() = semantics { liveRegion = LiveRegionMode.Polite }

/** A scrolling column of cards, not wider than is good to read. */
@Composable
internal fun Page(padding: PaddingValues, space: Int = 8, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().padding(padding), Alignment.TopCenter) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), Arrangement.spacedBy(space.dp), content = content)
    }
}

@Composable
internal fun Line(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(enabled, role = Role.Button, onClick = onClick) else Modifier).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically, content = content,
)

@Composable
internal fun Divide() = HorizontalDivider(Modifier.padding(start = 16.dp), color = Daura.colors.line)

@Composable
internal fun Words(title: String, detail: String? = null, modifier: Modifier = Modifier, color: Color = Daura.colors.ink) = Column(modifier) {
    Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = color)
    if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
}

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) = Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted, textAlign = align)

@Composable
internal fun Forward() = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)

@Composable
internal fun SwitchLine(title: String, on: Boolean, detail: String? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Words(title, detail, Modifier.weight(1f))
    Switch(on, null, enabled = enabled)
}

/** A number with minus and plus. */
@Composable
internal fun StepLine(title: String, value: Int, range: IntRange, step: Int = 1, text: String = "$value", enabled: Boolean = true, onChange: (Int) -> Unit) = Line {
    Row(Modifier.weight(1f).semantics(mergeDescendants = true) { stateDescription = text }, Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Daura.colors.ink)
        Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
    }
    IconButton({ onChange((value - step).coerceIn(range)) }, enabled = enabled && value > range.first) { Icon(Icons.Rounded.Remove, "$title: less") }
    IconButton({ onChange((value + step).coerceIn(range)) }, enabled = enabled && value < range.last) { Icon(Icons.Rounded.Add, "$title: more") }
}

/** A few choices beside each other. */
@Composable
internal fun <T> Choices(options: List<T>, chosen: T, modifier: Modifier = Modifier, enabled: Boolean = true, name: (T) -> String, onChoose: (T) -> Unit) =
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(option == chosen, { onChoose(option) }, SegmentedButtonDefaults.itemShape(index, options.size), enabled = enabled, icon = {}) { Text(name(option), maxLines = 1) }
        }
    }

@Composable
internal fun <T> ChoiceLine(title: String, options: List<T>, chosen: T, detail: String? = null, enabled: Boolean = true, name: (T) -> String, onChoose: (T) -> Unit) =
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Daura.colors.ink)
        Choices(options, chosen, enabled = enabled, name = name, onChoose = onChoose)
        if (detail != null) Note(detail)
    }

/** A day, chosen from the calendar. [from]: the first that may be chosen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayLine(title: String, day: LocalDate, from: LocalDate? = null, onChange: (LocalDate) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Line(onClick = { open = true }) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Daura.colors.ink)
        Text(day.format(LONG_DAY), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
    }
    if (!open) return
    // The calendar counts in days of UTC.
    val state = rememberDatePickerState(day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), selectableDates = object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = from == null || date(utcTimeMillis) >= from
        override fun isSelectableYear(year: Int) = from == null || year >= from.year
    })
    DatePickerDialog({ open = false }, { TextButton({ state.selectedDateMillis?.let { onChange(date(it)) }; open = false }) { Text("OK") } }, dismissButton = { TextButton({ open = false }) { Text("Cancel") } }) { DatePicker(state) }
}

private fun date(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
