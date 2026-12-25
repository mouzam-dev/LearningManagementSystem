package com.mujassir.daura.feature.practice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.content.quran.Chapter
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.data.settings.Explained
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Badge
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraColors
import com.mujassir.daura.core.design.ExplanationText
import com.mujassir.daura.recitemodel.ReciteModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Pieces that several practice screens are made of.

/** The groups of a settings screen, one under another. */
@Composable
internal fun Form(padding: PaddingValues, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp), Arrangement.spacedBy(8.dp), content = content)
    }
}

/** A line of a settings card. The whole line is the target. */
@Composable
internal fun Line(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(enabled, role = Role.Button, onClick = onClick) else Modifier).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically, content = content,
)

@Composable
internal fun Words(title: String, subtitle: String? = null, modifier: Modifier = Modifier, color: Color = Daura.colors.ink) = Column(modifier) {
    Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = color)
    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
}

/** Opens a choice, and shows what is chosen. */
@Composable
internal fun ChoiceLine(title: String, value: String, enabled: Boolean = true, onClick: () -> Unit) = Line(onClick = onClick, enabled = enabled) {
    Text(title, style = MaterialTheme.typography.bodyLarge, color = Daura.colors.ink)
    Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, textAlign = TextAlign.End, color = if (enabled) Daura.colors.goldDeep else Daura.colors.muted)
    if (enabled) Icon(Icons.Rounded.UnfoldMore, null, tint = Daura.colors.muted)
}

@Composable
internal fun SwitchLine(title: String, on: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null, enabled: Boolean = true) = Row(
    Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Words(title, subtitle, Modifier.weight(1f))
    Switch(on, null, enabled = enabled)
}

/** A number with minus and plus. */
@Composable
internal fun StepLine(title: String, value: Int, range: IntRange, onChange: (Int) -> Unit, step: Int = 1, text: String = "$value") = Line {
    Row(Modifier.weight(1f).semantics(mergeDescendants = true) { stateDescription = text }, Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Daura.colors.ink)
        Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
    }
    IconButton({ onChange((value - step).coerceIn(range)) }, enabled = value > range.first) { Icon(Icons.Rounded.Remove, "$title: less") }
    IconButton({ onChange((value + step).coerceIn(range)) }, enabled = value < range.last) { Icon(Icons.Rounded.Add, "$title: more") }
}

/** One of a few, side by side. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> Segments(options: List<Pair<T, String>>, chosen: T, modifier: Modifier = Modifier, enabled: Boolean = true, onChoose: (T) -> Unit) =
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, title) ->
            SegmentedButton(value == chosen, { onChoose(value) }, SegmentedButtonDefaults.itemShape(index, options.size), Modifier.heightIn(min = 48.dp), enabled = enabled, icon = {}) {
                Text(title, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
            }
        }
    }

@Composable
internal fun Titled(title: String, content: @Composable () -> Unit) = Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
    Text(title, style = MaterialTheme.typography.bodyLarge, color = Daura.colors.ink)
    content()
}

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, textAlign = align)

/** The same for what is explained in the supporting language. */
@Composable
internal fun Note(text: Explained, modifier: Modifier = Modifier) = ExplanationText(text, modifier, MaterialTheme.typography.bodyMedium)

/** What went wrong, read out as it appears. */
@Composable
internal fun Problem(text: String?, modifier: Modifier = Modifier) {
    if (text != null) Text(text, modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.red, textAlign = TextAlign.Center)
}

@Composable
internal fun Hairline() = HorizontalDivider(color = Daura.colors.line)

/** The wide button at the bottom of a practice. */
@Composable
internal fun LessonButton(title: String, icon: ImageVector, color: Color, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick, modifier.heightIn(min = 54.dp), enabled = enabled, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = if (Daura.colors.isDark) Color.Black else Color.White),
) {
    Icon(icon, null, Modifier.size(20.dp))
    Spacer(Modifier.width(8.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
}

/** Grey, for what is not the first choice. */
internal val DauraColors.quiet get() = if (isDark) Color(0xFF9A9891) else Color(0xFF6E6E73)

/** Whether the phone's "Remove animations" is on. */
@Composable
internal fun rememberStill(): Boolean {
    val context = LocalContext.current
    return remember(context) { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

@Composable
internal fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}

/** Shows the system's question when a practice asks for the microphone. */
@Composable
internal fun MicrophonePermission(ask: MicrophoneAsk) {
    val asked by ask.asked.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ask.answer(it) }
    var showing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(asked) {
        if (asked && !showing) launcher.launch(Manifest.permission.RECORD_AUDIO)
        showing = asked
    }
}

/** To the app's page in the phone's settings, when a permission was refused for good. */
internal fun openAppSettings(context: Context) =
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

@Composable
internal fun SettingsButton() {
    val context = LocalContext.current
    OutlinedButton({ openAppSettings(context) }) { Text("Open Settings") }
}

/** In place of Start until the speech model is on the phone. */
@Composable
internal fun SpeechDownload(model: ReciteModel) {
    val state by model.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        val progress = state.progress
        if (progress != null) {
            Note("Downloading the speech checker… ${(progress * 100).toInt()}%")
            LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
        } else {
            val error = state.error
            if (error != null) Problem(error)
            else Note("To check your recitation, Daura needs its speech checker. It is downloaded once and then works without internet. Your voice never leaves your phone.", align = TextAlign.Center)
            LessonButton(if (error == null) "Download (${model.size})" else "Try Again", Icons.Rounded.Download, Daura.colors.green, Modifier.fillMaxWidth()) { model.download() }
        }
    }
}

@Composable
internal fun ReciterAvatar(reciter: Reciter, photos: ReciterPhotos, size: Dp, modifier: Modifier = Modifier) {
    val photo by key(reciter.photo) { produceState(photos.now(reciter)) { if (value == null) value = photos.load(reciter) } }
    val shape = modifier.size(size).clip(CircleShape)
    photo?.let { Image(it.asImageBitmap(), null, shape, contentScale = ContentScale.Crop) } ?: Box(shape.background(Daura.colors.gold.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Person, null, Modifier.size(size * 0.6f), tint = Daura.colors.goldDeep)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReciterSheet(chosen: Int, photos: ReciterPhotos, onChoose: (Int) -> Unit, onClose: () -> Unit) = ModalBottomSheet(onClose, containerColor = Daura.colors.canvas) {
    SheetTitle("Reciter")
    LazyColumn {
        items(Reciter.all, { it.id }) { reciter ->
            Row(
                Modifier.fillMaxWidth().selectable(reciter.id == chosen, role = Role.RadioButton) { onChoose(reciter.id); onClose() }.heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 8.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                ReciterAvatar(reciter, photos, 46.dp)
                Column(Modifier.weight(1f)) {
                    Text(reciter.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Daura.colors.ink)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        ArabicLabel(reciter.arabic, size = 15.sp, color = Daura.colors.green)
                        Badge(reciter.style, if (reciter.style == "Murattal") Daura.colors.muted else Daura.colors.goldDeep)
                    }
                }
                if (reciter.id == chosen) Icon(Icons.Rounded.Check, null, tint = Daura.colors.green)
            }
        }
        item { Note("Recitations, timings and photos from Quran.com.", Modifier.padding(20.dp)) }
    }
}

@Composable
internal fun SheetTitle(title: String) =
    Text(title, Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)

/** A searchable list of the 114 surahs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SurahSheet(quran: QuranContent, chosen: Int, onChoose: (Int) -> Unit, onClose: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val found by produceState<List<Chapter>?>(null, query) { value = withContext(Dispatchers.Default) { quran.search().surahs(query) } }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Daura.colors.canvas) {
        SheetTitle("Choose a Surah")
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), placeholder = { Text("Surah name or number") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true,
            shape = CircleShape,
        )
        val list = rememberLazyListState()
        // Opens at the chosen one.
        LaunchedEffect(found != null) { if (query.isEmpty() && found != null && chosen > 4) list.scrollToItem(chosen - 3) }
        LazyColumn(Modifier.fillMaxWidth().padding(top = 8.dp), list) {
            items(found.orEmpty(), { it.id }) { chapter ->
                Row(
                    Modifier.fillMaxWidth().selectable(chapter.id == chosen, role = Role.RadioButton) { onChoose(chapter.id); onClose() }.heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 6.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Text("${chapter.id}", Modifier.widthIn(min = 32.dp), color = Daura.colors.muted)
                    Text(chapter.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Daura.colors.ink)
                    ArabicLabel(chapter.arabic, size = 19.sp, color = Daura.colors.green)
                    if (chapter.id == chosen) Icon(Icons.Rounded.Check, null, tint = Daura.colors.green)
                }
            }
            if (found?.isEmpty() == true) item { Note("No surah found.", Modifier.padding(20.dp)) }
        }
    }
}

/** A day from today on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayDialog(day: LocalDate, onPick: (LocalDate) -> Unit, onClose: () -> Unit, first: LocalDate = LocalDate.now()) {
    // The picker counts its days in UTC.
    fun millis(day: LocalDate) = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state = rememberDatePickerState(millis(day), selectableDates = object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= millis(first)
        override fun isSelectableYear(year: Int) = year >= first.year
    })
    DatePickerDialog(onClose, confirmButton = {
        TextButton({ state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }; onClose() }) { Text("OK") }
    }, dismissButton = { TextButton(onClose) { Text("Cancel") } }) { DatePicker(state) }
}
