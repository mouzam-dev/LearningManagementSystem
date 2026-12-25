package com.mujassir.daura.feature.quran

import android.Manifest
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import androidx.navigation.toRoute
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.audio.Speaker
import com.mujassir.daura.core.audio.Voice
import com.mujassir.daura.core.audio.offline.OfflineRecitations
import com.mujassir.daura.core.audio.offline.Shelf
import com.mujassir.daura.core.content.quran.Chapter
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.ConfirmDialog
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.LoadingState
import com.mujassir.daura.core.design.ProgressRing
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.design.side
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The downloads of one reciter or voice. */
@Serializable
internal data class Downloads(val id: Int)

@HiltViewModel
class OfflineViewModel @Inject constructor(private val offline: OfflineRecitations, val photos: ReciterPhotos) : ViewModel() {
    val shelves = offline.shelves
    init { viewModelScope.launch { offline.ready() } }
}

private val Speaker.detail get() = if (this is Reciter) style else (this as Voice).language

/** Everyone whose recordings can be kept, and how much of each is. */
@Composable
fun OfflineRecitationsScreen(nav: NavController, model: OfflineViewModel = hiltViewModel()) {
    val shelves by model.shelves.collectAsStateWithLifecycle()
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)

    @Composable
    fun Group(title: String, all: List<Speaker>, footer: String? = null) = SettingsGroup(title, footer) {
        all.forEachIndexed { index, speaker ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = 74.dp), color = Daura.colors.line)
            val shelf = shelves[speaker.id] ?: Shelf()
            Row(
                Modifier.fillMaxWidth().clickable { nav.navigate(Downloads(speaker.id)) }.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                Portrait(speaker, model.photos, 44.dp)
                Column(Modifier.weight(1f)) {
                    Text(speaker.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Daura.colors.ink)
                    val kept = when {
                        shelf.saved.isEmpty() -> "Not downloaded"
                        shelf.isWhole -> "All surahs · ${size(shelf.bytes)}"
                        else -> "${surahs(shelf.saved.size)} · ${size(shelf.bytes)}"
                    }
                    Text("${speaker.detail} · $kept", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                }
                if (shelf.isBusy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else if (shelf.isWhole) Icon(Icons.Rounded.CheckCircle, "All downloaded", tint = Daura.colors.green)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)
            }
        }
    }

    DauraScreen("Offline Recitations", { nav.popBackStack() }) { padding ->
        LazyColumn(contentPadding = PaddingValues(start = padding.side + 16.dp, end = padding.side + 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp)) {
            item { Group("Reciters", Reciter.all) }
            item {
                val using = shelves.values.sumOf { it.bytes }
                Group(
                    "Translations", Voice.all,
                    "Downloaded surahs play without a connection; everything else streams. Turn a translation on with the speech bubble beside the reciter." +
                        if (using > 0) " Using ${size(using)} on this phone." else "",
                )
            }
        }
    }
}

private fun surahs(count: Int) = if (count == 1) "1 surah" else "$count surahs"

@Composable
private fun Portrait(speaker: Speaker, photos: ReciterPhotos, size: Dp) =
    if (speaker is Reciter) ReciterAvatar(speaker, photos, size) else Initials(speaker.name, Modifier.size(size).clip(CircleShape), size)

@HiltViewModel
class DownloadsViewModel @Inject constructor(saved: SavedStateHandle, val offline: OfflineRecitations, val photos: ReciterPhotos, quran: QuranContent) : ViewModel() {
    val speaker: Speaker = Speaker.find(saved.toRoute<Downloads>().id) ?: Reciter.all.first()
    val chapters = flow { emit(quran.text().chapters) }.stateIn(viewModelScope, SharingStarted.Eagerly, quran.textNow?.chapters)
    val wifiOnly = offline.wifiOnly.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    init { viewModelScope.launch { offline.ready(); offline.loadSizes(speaker.id) } }
}

/** One reciter's surahs, to download and to remove. */
@Composable
internal fun DownloadsScreen(nav: NavController, model: DownloadsViewModel = hiltViewModel()) {
    val speaker = model.speaker
    val offline = model.offline
    val shelves by offline.shelves.collectAsStateWithLifecycle()
    val allSizes by offline.sizes.collectAsStateWithLifecycle()
    val chapters by model.chapters.collectAsStateWithLifecycle()
    val wifiOnly by model.wifiOnly.collectAsStateWithLifecycle()
    val shelf = shelves[speaker.id] ?: Shelf()
    val sizes = allSizes[speaker.id].orEmpty()
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
    var removing by rememberSaveable { mutableStateOf(false) }
    // Asked with the first download, for its progress in a notification. Downloads work without it.
    var asked by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun download(surahs: List<Int>, wifi: Boolean) {
        if (!asked) { asked = true; ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
        offline.download(speaker.id, surahs, wifi)
    }

    DauraScreen(speaker.name, { nav.popBackStack() }) { padding ->
        val all = chapters
        if (all == null) { LoadingState("Opening the Qur'an…"); return@DauraScreen }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = padding.side + 16.dp, end = padding.side + 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 16.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                    Portrait(speaker, model.photos, 88.dp)
                    if (speaker is Reciter) ArabicLabel(speaker.arabic, size = 18.sp, color = Daura.colors.muted, font = ArabicFont.System)
                    Text(if (speaker is Voice) "${speaker.language} · ${speaker.translator}" else speaker.detail, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
                    Text("${shelf.saved.size} of 114 surahs" + if (shelf.bytes > 0) " · ${size(shelf.bytes)}" else "", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
                }
            }
            item {
                val missing = (1..114).filter { it !in shelf.saved }
                SettingsGroup(footer = "Downloads go on with the screen off, and continue where they left off.") {
                    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                        if (shelf.isBusy) OutlinedButton({ offline.cancel(speaker.id) }, Modifier.fillMaxWidth()) { Text("Stop Downloading") }
                        else if (missing.isNotEmpty()) Button({ download(missing, wifiOnly) }, Modifier.fillMaxWidth()) {
                            // What is still to come, when all of it is known.
                            val left = missing.mapNotNull { sizes[it] }.takeIf { it.size == missing.size }?.sum()
                            Text((if (shelf.saved.isEmpty()) "Download All Surahs" else "Download the Rest") + left?.let { " · ${size(it)}" }.orEmpty())
                        }
                        Row(Modifier.fillMaxWidth().toggleable(wifiOnly, role = Role.Switch) { offline.setWifiOnly(it) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Wi-Fi only", color = Daura.colors.ink)
                                Text("For downloading all surahs", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                            }
                            Switch(wifiOnly, null)
                        }
                        if (shelf.saved.isNotEmpty()) TextButton({ removing = true }, Modifier.fillMaxWidth()) { Text("Remove All Downloads", color = Daura.colors.red) }
                    }
                }
            }
            items(all, { it.id }) { chapter ->
                val saved = chapter.id in shelf.saved
                Removable({ offline.remove(speaker.id, chapter.id) }, enabled = saved) {
                    SurahDownload(chapter, saved, chapter.id in shelf.waiting, shelf.progress[chapter.id], sizes[chapter.id]?.let(::size), { download(listOf(chapter.id), false) }) { offline.cancel(speaker.id, chapter.id) }
                }
            }
        }
    }
    if (removing) ConfirmDialog("Remove all of ${speaker.name}'s downloads?", "They will stream again when you play them.", "Remove", { offline.remove(speaker.id) }, { removing = false })
}

@Composable
private fun SurahDownload(chapter: Chapter, saved: Boolean, waiting: Boolean, progress: Float?, size: String?, onDownload: () -> Unit, onCancel: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 8.dp, vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${chapter.id}. ${chapter.name}", style = MaterialTheme.typography.bodyLarge, color = Daura.colors.ink)
            val state = when { saved -> "Saved"; progress != null -> "${(progress * 100).toInt()}%"; waiting -> "Waiting"; else -> null }
            Text(listOfNotNull(size, state).joinToString(" · ").ifEmpty { "${chapter.ayat} ayat" }, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
        }
        ArabicLabel(chapter.arabic, size = 18.sp, font = ArabicFont.System)
        when {
            saved -> Icon(Icons.Rounded.Check, "Saved", Modifier.padding(12.dp).size(24.dp), tint = Daura.colors.green)
            progress != null -> IconButton(onCancel) { ProgressRing(progress, Daura.colors.green, Modifier.size(30.dp), 3.dp) { Icon(Icons.Rounded.Close, "Stop downloading ${chapter.name}", Modifier.size(14.dp)) } }
            waiting -> IconButton(onCancel) { Icon(Icons.Rounded.Schedule, "Waiting. Cancel ${chapter.name}", tint = Daura.colors.muted) }
            else -> IconButton(onDownload) { Icon(Icons.Rounded.Download, "Download ${chapter.name}", tint = Daura.colors.green) }
        }
    }
}
