package com.mujassir.daura.feature.practice

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LocalSidebar
import com.mujassir.daura.core.design.rememberHaptics
import kotlin.math.max
import kotlinx.coroutines.launch

private fun run(ayat: Set<Int>): IntRange? = if (ayat.isEmpty()) null else (ayat.min()..ayat.max()).takeIf { it.count() == ayat.size }
/** The ayah typed, or null if the surah has none with that number. Arabic digits count too; an empty field stands for the first or last. */
internal fun typedAyah(text: String, empty: Int, count: Int): Int? {
    if (text.isEmpty()) return empty
    val digits = text.map { Character.digit(it, 10) }
    return if (digits.any { it < 0 } || digits.size > 4) null else digits.fold(0) { all, digit -> all * 10 + digit }.takeIf { it in 1..count }
}

/** The surah's ayat with checkboxes, to choose which ones to practise. In a long surah their first and last number can be typed. [ticked]: empty for all. */
@Composable
internal fun AyahSheet(ayat: List<String>, ayah: Int, ticked: Set<Int>, onChoose: (Set<Int>) -> Unit, onClose: () -> Unit) {
    val count = ayat.size
    var chosen by rememberSaveable(stateSaver = listSaver({ it.toList() }, { it.toSet() })) { mutableStateOf(ticked.ifEmpty { (1..count).toSet() }) }
    // Both are empty while the chosen ayat are not one run.
    var from by rememberSaveable { mutableStateOf(run(chosen)?.first?.toString().orEmpty()) }
    var to by rememberSaveable { mutableStateOf(run(chosen)?.last?.toString().orEmpty()) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { if (ayah > 4) list.scrollToItem(ayah - 2) }

    fun typed(): IntRange? {
        val first = typedAyah(from, 1, count) ?: return null
        val last = typedAyah(to, count, count) ?: return null
        return if (first <= last) first..last else null
    }
    fun tick(new: Set<Int>) {
        focus.clearFocus()
        chosen = new
        from = run(new)?.first?.toString().orEmpty()
        to = run(new)?.last?.toString().orEmpty()
    }
    fun type(isFrom: Boolean, text: String) {
        if (isFrom) from = text else to = text
        typed()?.let {
            chosen = it.toSet()
            // The chosen ayat stay in sight.
            scope.launch { list.scrollToItem(if (isFrom) it.first - 1 else maxOf(0, it.last - 3)) }
        }
    }

    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) { CompositionLocalProvider(LocalSidebar provides null) {
        DauraScreen(
            if (chosen.size == count) "All $count Ayat" else if (chosen.size == 1) "1 Ayah Selected" else "${chosen.size} Ayat Selected", onClose,
            actions = { TextButton({ onChoose(chosen); onClose() }, enabled = chosen.isNotEmpty() && typed() != null) { Text("Done") } },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
                DauraCard(Modifier.padding(16.dp), padding = 12.dp) {
                    val all = if (chosen.size == count) ToggleableState.On else if (chosen.isEmpty()) ToggleableState.Off else ToggleableState.Indeterminate
                    Row(
                        Modifier.fillMaxWidth().triStateToggleable(all, role = Role.Checkbox) { tick(if (all == ToggleableState.On && typed() != null) emptySet() else (1..count).toSet()) }.heightIn(min = 48.dp),
                        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                    ) {
                        TriStateCheckbox(all, null)
                        Text("All ayat", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
                    }
                    Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
                        NumberField("From", from, "1", Modifier.weight(1f)) { type(true, it) }
                        NumberField("To", to, "$count", Modifier.weight(1f)) { type(false, it) }
                    }
                    if (typed() == null) Problem(
                        if (typedAyah(from, 1, count) != null && typedAyah(to, count, count) != null) "“To” must not be before “From”." else "This surah has ayat 1 to $count.", Modifier.padding(top = 8.dp),
                    )
                }
                Note("Touch and hold an ayah to select only that one, or from it to the end.", Modifier.padding(horizontal = 20.dp))
                LazyColumn(Modifier.weight(1f), list) {
                    items(count, { it }) { index -> AyahLine(index + 1, ayat[index], index + 1 in chosen, { tick(if (index + 1 in chosen) chosen - (index + 1) else chosen + (index + 1)) }, { tick(setOf(index + 1)) }, { tick((index + 1..count).toSet()) }) }
                }
            }
        } }
    }
}

@Composable
private fun NumberField(title: String, value: String, empty: String, modifier: Modifier, onChange: (String) -> Unit) {
    var field by remember { mutableStateOf(TextFieldValue(value)) }
    if (field.text != value) field = TextFieldValue(value)
    OutlinedTextField(
        field, { new -> val changed = new.text != field.text; field = new; if (changed) onChange(new.text) },
        // Typing replaces the number that is there.
        modifier.onFocusChanged { if (it.isFocused) field = field.copy(selection = TextRange(0, field.text.length)) },
        label = { Text(title) }, placeholder = { Text(empty) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AyahLine(number: Int, words: String, on: Boolean, onToggle: () -> Unit, onOnly: () -> Unit, onFrom: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    Box {
        Row(
            Modifier.fillMaxWidth().combinedClickable(role = Role.Checkbox, onLongClickLabel = "Select from here", onLongClick = { haptics.grab(); menu = true }, onClick = onToggle)
                .semantics { toggleableState = if (on) ToggleableState.On else ToggleableState.Off }.heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 4.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Checkbox(on, null)
            Text("$number", Modifier.widthIn(min = 28.dp), color = Daura.colors.muted)
            // Enough to know the ayah by; the whole of a long one is on the practice page.
            val short = remember(words) { words.split(' ').let { if (it.size > 14) it.take(14).joinToString(" ") + " …" else words } }
            ArabicText(short, Modifier.weight(1f), size = 20.sp)
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Only This Ayah") }, { menu = false; onOnly() })
            DropdownMenuItem({ Text("From Here to the End") }, { menu = false; onFrom() })
        }
    }
}
