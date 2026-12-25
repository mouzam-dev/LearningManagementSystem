package com.mujassir.daura.feature.arabic

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.audio.arabic.ArabicPlayer
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState

/** The word cards of a unit, or of a whole book where one of its units can be chosen. */
@Composable
internal fun WordsScreen(book: Int, unit: String?, onBack: () -> Unit, model: ArabicModel = hiltViewModel()) {
    val course by model.course.collectAsStateWithLifecycle()
    val options by model.options.collectAsStateWithLifecycle()
    val player by model.player.state.collectAsStateWithLifecycle()
    var only by rememberSaveable { mutableStateOf(unit) }
    var hidden by rememberSaveable { mutableStateOf(false) }
    var shuffled by rememberSaveable { mutableStateOf(false) }
    /** Cards whose hidden meaning was tapped open. Any new order hides them again. */
    var shown by remember(only, hidden, shuffled) { mutableStateOf(emptySet<String>()) }
    var items by remember { mutableStateOf<List<ArabicPlayer.Item>?>(null) }
    SoundOfScreen(model.player)
    LaunchedEffect(course, only, shuffled) {
        val units = only?.let(::listOf) ?: course?.units(book)?.map { it.id } ?: return@LaunchedEffect
        val words = model.words(units, shuffled)
        model.player.stop()
        items = words.mapIndexed { index, word -> ArabicPlayer.Item("cards-${only ?: "b$book"}-$shuffled-$index", word) }
    }

    DauraScreen(if (unit == null) "Book $book Words" else "Unit ${course?.unit(unit)?.unit ?: ""} Words", onBack, widest = 1000.dp) { padding ->
        val items = items ?: return@DauraScreen LoadingState("Opening the words…")
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val columns = wordColumns(maxWidth - 32.dp)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item("choices") {
                    DauraCard(padding = 0.dp) {
                        if (unit == null) {
                            UnitChoice(course?.units(book).orEmpty().map { it.id to "Unit ${it.unit}" }, only) { only = it }
                            HorizontalDivider(color = Daura.colors.line)
                        }
                        Choice("Hide meanings", hidden) { hidden = it }
                        HorizontalDivider(color = Daura.colors.line)
                        Choice("Shuffle", shuffled) { shuffled = it }
                    }
                }
                item("note") {
                    Text("${items.size} words. " + if (hidden) "Say the meaning, then tap the card to check." else "Tap a card to hear it.", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                }
                wordCards(items, columns, options, player, hidden, shown) { shown = shown + it.id; model.player.toggle(it) }
            }
        }
    }
}

@Composable
internal fun Choice(title: String, on: Boolean, detail: String? = null, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
    }
    Switch(on, null)
}

@Composable
private fun UnitChoice(units: List<Pair<String, String>>, chosen: String?, onChoose: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { open = true }.heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Unit", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(units.firstOrNull { it.first == chosen }?.second ?: "All units", color = Daura.colors.green)
                Icon(Icons.Rounded.ArrowDropDown, null, tint = Daura.colors.green)
            }
            DropdownMenu(open, { open = false }) {
                for ((id, title) in listOf<Pair<String?, String>>(null to "All units") + units) DropdownMenuItem({ Text(title) }, { open = false; onChoose(id) })
            }
        }
    }
}
