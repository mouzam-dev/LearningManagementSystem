package com.mujassir.daura.feature.quran

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.audio.Recitation
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.audio.Repeat
import com.mujassir.daura.core.audio.Voice
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.content.quran.Translation
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Badge
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.UrduText
import com.mujassir.daura.core.design.rememberHaptics

/** The sheets of the player bar. */
private enum class Sheet { Player, Reciters, Translations }

/** Play, the reciter and the translation, at the foot of both readers. [start]: the ayah that Play begins with. */
@Composable
fun PlayerBar(listen: ListenViewModel, text: QuranText, start: Int, modifier: Modifier = Modifier, onPlay: () -> Unit) {
    val state by listen.player.state.collectAsStateWithLifecycle()
    val recitation = state.forReaders
    val listening by listen.listening.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    val toggle = {
        haptics.tick()
        if (recitation.isOn) listen.player.toggle() else { onPlay(); listen.player.play(start) }
    }
    Surface(modifier.fillMaxWidth(), shape = CircleShape, color = Daura.colors.card, shadowElevation = 6.dp, tonalElevation = 2.dp) {
        Row(Modifier.padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            PlayButton(recitation.status, 48.dp, toggle)
            Row(
                Modifier.weight(1f).clip(CircleShape).clickable(onClickLabel = "Open the player", role = Role.Button) { sheet = Sheet.Player }.heightIn(min = 48.dp).padding(horizontal = 4.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                ReciterAvatar(listening.reciter, listen.photos, 38.dp)
                Column(Modifier.weight(1f)) {
                    Text(listening.reciter.name, style = MaterialTheme.typography.titleSmall, color = Daura.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (recitation.isOn) Place(recitation, text)
                    else Text("From ${text.reference(start)}", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Rounded.ExpandLess, null, tint = Daura.colors.muted)
            }
            IconButton({ sheet = Sheet.Translations }, Modifier.semantics { stateDescription = listening.chosen?.let { "${it.language}, ${it.translator}" } ?: "Arabic only" }) {
                Icon(
                    if (listening.chosen != null) Icons.AutoMirrored.Rounded.Chat else Icons.AutoMirrored.Outlined.Chat, "Translation",
                    tint = if (listening.chosen != null) Daura.colors.green else Daura.colors.muted,
                )
            }
        }
    }
    when (sheet) {
        Sheet.Player -> PlayerSheet(listen, text, recitation, listening, start, toggle, { sheet = Sheet.Reciters }, { sheet = Sheet.Translations }) { sheet = null }
        Sheet.Reciters -> ReciterSheet(listening.reciter, listen.photos, listen.player::choose) { sheet = null }
        Sheet.Translations -> TranslationSheet(listen) { sheet = null }
        null -> {}
    }
}

@Composable
private fun PlayButton(status: Recitation.Status, size: Dp, onClick: () -> Unit) {
    FilledIconButton(onClick, Modifier.size(size)) {
        when (status) {
            Recitation.Status.Loading -> CircularProgressIndicator(Modifier.size(size / 2).semantics { contentDescription = "Loading. Stop" }, color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.5.dp)
            Recitation.Status.Playing -> Icon(Icons.Rounded.Pause, "Pause", Modifier.size(size * 0.58f))
            else -> Icon(Icons.Rounded.PlayArrow, "Play", Modifier.size(size * 0.58f))
        }
    }
}

/** The ayah being recited, and whether it comes from a download. */
@Composable
private fun Place(recitation: Recitation, text: QuranText) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (recitation.offline) Icon(Icons.Rounded.PhoneAndroid, "Saved on this phone", Modifier.size(14.dp), tint = Daura.colors.muted)
        else Icon(Icons.Rounded.Wifi, "Streaming", Modifier.size(14.dp), tint = Daura.colors.muted)
        Text(recitation.verse?.let(text::reference).orEmpty(), style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The bar opened up: the ayah's own buttons, speed and repeat. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PlayerSheet(
    listen: ListenViewModel, text: QuranText, recitation: Recitation, listening: Listening, start: Int, toggle: () -> Unit, reciters: () -> Unit, translations: () -> Unit, onClose: () -> Unit,
) {
    val player = listen.player
    val repeat by player.repeat.collectAsStateWithLifecycle()
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Daura.colors.canvas) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            ReciterAvatar(listening.reciter, listen.photos, 104.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (recitation.isOn) recitation.verse?.let(text::reference).orEmpty() else "From ${text.reference(start)}",
                    Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink, textAlign = TextAlign.Center,
                )
                Text(
                    when { recitation.translating -> "Translation"; !recitation.isOn -> "Not playing"; recitation.offline -> "Saved on this phone"; else -> "Streaming" },
                    style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton({ player.skip(-1) }, Modifier.size(52.dp), enabled = recitation.isOn) { Icon(Icons.Rounded.SkipPrevious, "Previous ayah") }
                PlayButton(recitation.status, 68.dp, toggle)
                FilledTonalIconButton({ player.skip(1) }, Modifier.size(52.dp), enabled = recitation.isOn) { Icon(Icons.Rounded.SkipNext, "Next ayah") }
                FilledTonalIconButton({ player.stop() }, Modifier.size(52.dp), enabled = recitation.isOn) { Icon(Icons.Rounded.Stop, "Stop") }
            }
            Choice("Reciter", "${listening.reciter.name} · ${listening.reciter.style}", reciters)
            Choice("Translation", listening.chosen?.let { "${it.language} · ${it.translator}" } ?: "Arabic Only", translations)
            Column(Modifier.fillMaxWidth()) {
                Text("Speed", style = MaterialTheme.typography.titleSmall, color = Daura.colors.green)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (speed in listOf(0.75f, 1f, 1.25f, 1.5f)) FilterChip(listening.speed == speed, { player.setSpeed(speed) }, { Text("${if (speed % 1 == 0f) "1" else "$speed"}×") })
                }
            }
            Column(Modifier.fillMaxWidth()) {
                Text("Repeat", style = MaterialTheme.typography.titleSmall, color = Daura.colors.green)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((value, title) in listOf(Repeat.Off to "Off", Repeat.Ayah to "Ayah", Repeat.Surah to "Surah"))
                        FilterChip(repeat == value, { player.setRepeat(value) }, { Text(title) }, enabled = recitation.isOn)
                }
            }
        }
    }
}

@Composable
private fun Choice(title: String, value: String, onClick: () -> Unit) {
    Surface(onClick, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = Daura.colors.card) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = Daura.colors.green)
                Text(value, style = MaterialTheme.typography.bodyLarge, color = Daura.colors.ink)
            }
            Icon(Icons.Rounded.UnfoldMore, null, tint = Daura.colors.muted)
        }
    }
}

/** The reciter's photo, or initials until it is there. */
@Composable
fun ReciterAvatar(reciter: Reciter, photos: ReciterPhotos, size: Dp, modifier: Modifier = Modifier) {
    val photo by key(reciter.photo) { produceState(photos.now(reciter)) { if (value == null) value = photos.load(reciter) } }
    val shape = modifier.size(size).clip(CircleShape)
    photo?.let { Image(it.asImageBitmap(), null, shape, contentScale = ContentScale.Crop) } ?: Initials(reciter.name, shape, size)
}

@Composable
internal fun Initials(name: String, modifier: Modifier, size: Dp) {
    Box(modifier.background(Daura.colors.gold.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        val letters = name.split(' ').filter { it.isNotEmpty() && it[0].isLetter() }.take(2).joinToString("") { it.take(1) }
        Text(letters, color = Daura.colors.goldDeep, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.34f).sp, modifier = Modifier.semantics { contentDescription = "" })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReciterSheet(chosen: Reciter, photos: ReciterPhotos, onChoose: (Reciter) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onClose, containerColor = Daura.colors.canvas) {
        SheetTitle("Reciter")
        LazyColumn {
            items(Reciter.all, { it.id }) { reciter ->
                Row(
                    Modifier.fillMaxWidth().selectable(reciter == chosen, role = Role.RadioButton) { onChoose(reciter); onClose() }.heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 8.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    ReciterAvatar(reciter, photos, 46.dp)
                    ReciterNames(reciter, Modifier.weight(1f))
                    if (reciter == chosen) Icon(Icons.Rounded.Check, null, tint = Daura.colors.green)
                }
            }
            item { Note(Reciter.SOURCES) }
        }
    }
}

@Composable
internal fun ReciterNames(reciter: Reciter, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(reciter.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Daura.colors.ink)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ArabicLabel(reciter.arabic, size = 14.sp, color = Daura.colors.muted, font = ArabicFont.System)
            Badge(reciter.style, if (reciter.isMurattal) Daura.colors.muted else Daura.colors.goldDeep)
        }
    }
}

@Composable
internal fun SheetTitle(title: String) = Text(
    title, Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink,
)

@Composable
internal fun Note(text: String) = Text(text, Modifier.padding(horizontal = 20.dp, vertical = 16.dp), style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)

/** One translation for both readers, and whether it is read aloud. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslationSheet(listen: ListenViewModel, onClose: () -> Unit) {
    val listening by listen.listening.collectAsStateWithLifecycle()
    val shown = listening.translation.takeIf { listening.isShown || listening.isHeard }
    ModalBottomSheet(onClose, containerColor = Daura.colors.canvas) {
        SheetTitle("Translation")
        LazyColumn {
            item { TranslationRow("Arabic Only", "No translation", null, shown == null) { listen.player.choose(null as Translation?); onClose() } }
            if (shown != null) item {
                TranslationRow(shown.translator, shown.language, shown, true) { listen.player.choose(shown); onClose() }
                if (Voice.of(shown.id) != null) {
                    val on = listening.isHeard && listening.readAloud
                    Row(
                        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch) { listen.player.readAloud(it, shown) }.heightIn(min = 56.dp).padding(horizontal = 20.dp),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = Daura.colors.green)
                        Text("Read Aloud After Each Ayah", Modifier.weight(1f), color = Daura.colors.ink)
                        Switch(on, null)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = Daura.colors.line)
            }
            for ((language, all) in Translation.offered.groupBy { it.language }) {
                item {
                    val native = all.first().nativeLanguage
                    Text(
                        if (native == language) language else "$language · $native", Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall, color = Daura.colors.green,
                    )
                }
                items(all, { it.id }) { translation ->
                    TranslationRow(translation.translator, Voice.of(translation.id)?.credit, translation, translation == shown) { listen.player.choose(translation); onClose() }
                }
            }
            item { Note("Translations from Quran.com and QuranEnc.com. Recordings from EveryAyah.com and QuranEnc.com.") }
        }
    }
}

@Composable
private fun TranslationRow(title: String, detail: String?, translation: Translation?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 6.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Initials(if (translation == null) "ع" else title, Modifier.size(40.dp).clip(CircleShape), 40.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Daura.colors.ink)
            translation?.nativeTranslator?.let {
                if (translation.rightToLeft) UrduText(it, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
                else Text(it, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
            }
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
        }
        if (translation != null && Voice.of(translation.id) != null) Badge("Audio")
        if (selected) Icon(Icons.Rounded.Check, null, tint = Daura.colors.green)
    }
}

/** The translation of the ayah being heard, over the mushaf. Always as high, so that the page never moves. */
@Composable
fun TranslationCard(listen: ListenViewModel, text: QuranText, modifier: Modifier = Modifier) {
    val state by listen.player.state.collectAsStateWithLifecycle()
    val listening by listen.listening.collectAsStateWithLifecycle()
    val verse = state.forReaders.verse ?: return
    val translation = listening.chosen ?: return
    // The last ayah's text stays until the next one's is there.
    val shown by produceState<Pair<Int, String>?>(null, verse, translation) { value = listen.translated(verse, translation)?.let { verse to it } }
    val (at, words) = shown ?: return
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = Daura.colors.card, shadowElevation = 3.dp) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${translation.language} · ${text.reference(at)}", style = MaterialTheme.typography.labelMedium, color = Daura.colors.green)
                if (state.translating) Icon(Icons.AutoMirrored.Rounded.VolumeUp, "Being read aloud", Modifier.size(16.dp), tint = Daura.colors.green)
            }
            val scroll = key(at) { rememberScrollState() }
            Box(Modifier.fillMaxWidth().height(76.dp).verticalScroll(scroll)) { TranslationText(words, translation, Daura.colors.ink) }
        }
    }
}

@Composable
fun TranslationText(text: String, translation: Translation, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    if (translation.rightToLeft) UrduText(text, modifier.fillMaxWidth(), MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp), color)
    else Text(text, modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, color = color)
}
