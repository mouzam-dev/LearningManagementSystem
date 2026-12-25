package com.mujassir.daura.feature.quran

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mujassir.daura.core.content.quran.Chapter
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.NavigationButtons
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.inNastaliq
import com.mujassir.daura.core.design.inUrdu
import kotlinx.coroutines.launch

/** A reader's top bar: the surah, and where in it. */
@Composable
fun ReaderBar(title: String, detail: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit) = ReaderBar({
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(detail, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
}, onBack, actions)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderBar(title: @Composable ColumnScope.() -> Unit, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit) = TopAppBar(
    title = { Column(Modifier.semantics(mergeDescendants = true) { heading() }, content = title) },
    navigationIcon = { NavigationButtons(onBack) }, actions = actions, colors = TopAppBarDefaults.topAppBarColors(containerColor = Daura.colors.canvas, scrolledContainerColor = Daura.colors.canvas),
)

/** The same with the surah's name in Arabic, in the chosen font, and below it in the supporting language with the [ayah] (0: the surah's top). */
@Composable
fun SurahBar(chapter: Chapter, ayah: Int, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit) = ReaderBar({
    // The Qur'an fonts are tall. The name takes the height of its letters, and the rest may reach over it.
    ArabicLabel(chapter.arabic, Modifier.height(30.dp).wrapContentHeight(unbounded = true), 22.sp)
    val small = MaterialTheme.typography.bodySmall
    if (inUrdu) Text(if (ayah > 0) chapter.inUrdu(ayah) else chapter.urdu, Modifier.height(24.dp).wrapContentHeight(unbounded = true), Daura.colors.muted, style = small.inNastaliq(), maxLines = 1)
    else Text(if (ayah > 0) "${chapter.name} · Ayah $ayah" else chapter.name, style = small, color = Daura.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
}, onBack, actions)

@Composable
fun IndexButton(onClick: () -> Unit) = IconButton(onClick) { Icon(Icons.AutoMirrored.Rounded.List, "Surahs, juz and bookmarks") }

/** The switch of the tajweed colours. [turn]: null where the Arabic font cannot show them. */
class Colours(val isOn: Boolean, val turn: ((Boolean) -> Unit)?)

/** Reading Mode, one action, the tajweed colours where the reader has them, and practice of the surah being read, for the places a parent chose for a child. */
@Composable
fun MoreMenu(title: String, icon: ImageVector, surah: Int, listen: ListenViewModel, nav: NavController, colours: Colours? = null, onAction: () -> Unit) {
    val practice by listen.practice.collectAsStateWithLifecycle(emptyList())
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.Rounded.MoreVert, "More") }
        DropdownMenu(open, { open = false }) {
            // Reading Mode has no player, so what plays stops.
            DropdownMenuItem({ Text(title) }, { open = false; onAction() }, leadingIcon = { Icon(icon, null) })
            if (colours != null) DropdownMenuItem(
                { Column { Text("Tajweed Colours"); if (colours.turn == null) Text("Not in this Arabic font", style = MaterialTheme.typography.bodySmall) } },
                { open = false; colours.turn?.invoke(!colours.isOn) }, Modifier.semantics { role = Role.Switch; toggleableState = ToggleableState(colours.isOn) },
                leadingIcon = { Icon(Icons.Rounded.Palette, null) }, trailingIcon = { if (colours.isOn) Icon(Icons.Rounded.Check, null, tint = Daura.colors.green) }, enabled = colours.turn != null,
            )
            if (practice.isNotEmpty()) {
                HorizontalDivider()
                Text("Practice", Modifier.padding(horizontal = 12.dp, vertical = 6.dp).semantics { heading() }, style = MaterialTheme.typography.labelMedium, color = Daura.colors.muted)
            }
            for (stage in practice) DropdownMenuItem(
                { Text(stage.title) },
                {
                    open = false
                    listen.practise(surah)
                    nav.navigate(if (stage == Stage.Nazra) Routes.Nazra() else Routes.Hifz())
                },
                leadingIcon = { Icon(if (stage == Stage.Nazra) Icons.Rounded.Mic else Icons.Rounded.Psychology, null) },
            )
        }
    }
}

/** What can be done with an ayah, after touching and holding it. [page]: the mushaf page it is on, and whether that has a bookmark. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AyahSheet(
    verse: Int, text: QuranText, listen: ListenViewModel, page: Pair<Int, Boolean>? = null, onPage: () -> Unit = {}, canShare: Boolean = false,
    /** Shows the ayah's tajweed rules, while they are coloured. */ onRules: (() -> Unit)? = null, onPlay: () -> Unit, onClose: () -> Unit,
) {
    val bookmarks by listen.ayahBookmarks.collectAsStateWithLifecycle()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onClose, containerColor = Daura.colors.canvas) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            SheetTitle(text.reference(verse))
            ArabicText(text.words(verse).joinToString(" "), Modifier.padding(horizontal = 20.dp), size = 24.sp, font = ArabicFont.IndoPak)
            val marked = verse in bookmarks
            Action(if (marked) "Remove Ayah Bookmark" else "Bookmark Ayah ${text.key(verse)}", if (marked) Icons.Rounded.BookmarkRemove else Icons.Rounded.BookmarkBorder) { listen.toggleAyah(verse); onClose() }
            page?.let { (number, isMarked) ->
                Action(if (isMarked) "Remove Page Bookmark" else "Bookmark Page $number", if (isMarked) Icons.Rounded.BookmarkRemove else Icons.Rounded.Bookmark) { onPage(); onClose() }
            }
            Action("Play from This Ayah", Icons.Rounded.PlayArrow) { onPlay(); listen.player.play(verse); onClose() }
            if (onRules != null) Action("Tajweed in This Ayah", Icons.Rounded.Palette) { onClose(); onRules() }
            Action("Copy Ayah", Icons.Rounded.ContentCopy) {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Ayah", if (canShare) listen.shared(verse) else text.copied(verse))))
                    onClose()
                }
            }
            if (canShare) Action("Share", Icons.Rounded.Share) {
                scope.launch {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, listen.shared(verse))
                    context.startActivity(Intent.createChooser(send, null))
                    onClose()
                }
            }
        }
    }
}

@Composable
private fun Action(title: String, icon: ImageVector, onClick: () -> Unit) = ListItem(
    { Text(title) }, Modifier.clickable(role = Role.Button, onClick = onClick), leadingContent = { Icon(icon, null, tint = Daura.colors.green) },
    colors = ListItemDefaults.colors(containerColor = Daura.colors.canvas),
)
