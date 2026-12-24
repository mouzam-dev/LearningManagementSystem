package com.mujassir.daura.feature.arabic

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.design.ConfirmDialog
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.SettingsGroup

/** Meanings, pronunciation, the reciter of the Qur'an lines, and the course's audio on the phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OptionsSheet(model: ArabicModel, onClose: () -> Unit) = ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Daura.colors.canvas) {
    OptionsContent(model)
}

@Composable
internal fun OptionsContent(model: ArabicModel) {
    val options by model.options.collectAsStateWithLifecycle()
    val clips by model.clips.state.collectAsStateWithLifecycle()
    var reciters by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Text("Options", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
        SettingsGroup("Meanings", "Pronunciation writes the Arabic in Latin letters: as-salāmu ʿalaykum.") {
            for (one in Meaning.entries) OneOf(one.title, null, one == options.meaning) { model.choose(one) }
            Choice("Pronunciation", options.pronunciation, onChange = model::pronunciation)
        }
        val reciter = Reciter.find(options.reciter)
        SettingsGroup("Qur’an in the lessons", "Words of the Qur’an are always played from a reciter’s recording. Al-Husary’s Muallim recitation is slow and clear for learning.") {
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Choose a reciter") { reciters = !reciters }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Reciter", style = MaterialTheme.typography.bodyLarge)
                    Text("${reciter.name}, ${reciter.style}", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                }
                Text(if (reciters) "Close" else "Change", style = MaterialTheme.typography.labelLarge, color = Daura.colors.green)
            }
            if (reciters) for (one in Reciter.all) OneOf(one.name, one.style, one.id == reciter.id) { model.reciter(one.id); reciters = false }
        }
        SettingsGroup("Audio", "A clip is kept once you have played it. Download a whole unit from its page. Recitations of the Qur’an need the internet unless the surah is saved in Offline Recitations.") {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("On this phone", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(Formatter.formatShortFileSize(LocalContext.current, clips.bytes), color = Daura.colors.muted)
            }
            if (clips.bytes > 0) TextButton({ asking = true }, Modifier.padding(horizontal = 4.dp), colors = ButtonDefaults.textButtonColors(contentColor = Daura.colors.red)) { Text("Delete Course Audio") }
        }
    }
    if (asking) ConfirmDialog("Delete the course’s audio from this phone?", "Your progress is kept. The audio downloads again when you play it.", "Delete",
        { model.player.stop(); model.clips.deleteAll() }, { asking = false })
}

@Composable
private fun OneOf(title: String, detail: String?, chosen: Boolean, onChoose: () -> Unit) = Row(
    Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton, onClick = onChoose).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    RadioButton(chosen, null)
    Column { Text(title, style = MaterialTheme.typography.bodyLarge); if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted) }
}
