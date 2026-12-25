package com.mujassir.daura.feature.practice

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.content.tajweed.basicRules
import com.mujassir.daura.core.content.tajweed.ruleGroups
import com.mujassir.daura.core.content.tajweed.text
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Explained
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.ExplainedLayout
import com.mujassir.daura.core.design.LocalArabicFont
import com.mujassir.daura.core.design.LocalSupportLanguage
import com.mujassir.daura.core.design.SectionTitle
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.design.rememberHaptics
import com.mujassir.daura.core.media.ShareAction
import com.mujassir.daura.core.media.ShareButtons
import com.mujassir.daura.reciteengine.Rule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.flow

/** An ayah whose words can be heard: [marks] and [voice] by the word's place in it. */
class OpenAyah(val surah: Int, val ayah: Int, val words: List<String>, val marks: Map<Int, Mark> = emptyMap(), val speed: Double = 1.0, val voice: ((word: Int) -> (suspend () -> ByteArray?))? = null)

/** What the pages of a practice share, kept by their view model. */
@Stable
class Desk(val tools: PracticeTools, val photos: ReciterPhotos, scope: CoroutineScope) {
    val player = WordPlayer(tools, scope)
    var open by mutableStateOf<OpenAyah?>(null)
        private set
    var word by mutableIntStateOf(0)

    fun show(ayah: OpenAyah, at: Int) { word = at; open = ayah }
    fun close() { player.stop(); open = null }
}

/** The panel of the word that was tapped. */
@Composable
internal fun Desk.WordPanel() {
    val ayah = open ?: return
    val spell = rememberSpelling(tools.quran, ayah.surah)
    WordSheet(spell(ayah.ayah, ayah.words), ayah.marks, word, player, ayah.voice != null, { word = it }, { at, clear, own ->
        player.play(ayah.surah, ayah.ayah, at, clear, ayah.speed, if (own) ayah.voice?.invoke(at) else null)
    }, ::close)
}

/** Basic or Tajweed for a free practice, with the way to its rules. */
@Composable
internal fun CheckModeRow(practice: QuranPractice, settings: AppSettings, opening: () -> Unit = {}) {
    val setting = PracticeSettings.mode(practice)
    val mode = CheckMode.of(settings.flow(setting).collectAsStateWithLifecycle(settings[setting]).value)
    var rules by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Mode", style = MaterialTheme.typography.titleSmall, color = Daura.colors.ink)
        Segments(CheckMode.entries.map { it to it.title }, mode) { settings[setting] = it.key }
        Note(mode.about)
        if (mode == CheckMode.Tajweed) RulesRow(settings) { opening(); rules = true }
    }
    if (rules) RulesDialog(settings) { rules = false }
}

@Composable
internal fun RulesRow(settings: AppSettings, onClick: () -> Unit) {
    val off = PracticeSettings.rules(settings.flow(PracticeSettings.off).collectAsStateWithLifecycle(settings[PracticeSettings.off]).value)
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(Icons.Rounded.Tune, null, tint = Daura.colors.green)
        Text("Tajweed Rules", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Daura.colors.green)
        Text("${Rule.tajweed.count { it.key !in off }} of ${Rule.tajweed.size}", color = Daura.colors.muted)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)
    }
}

@Composable
internal fun RulesDialog(settings: AppSettings, onClose: () -> Unit) =
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) { TajweedRulesScreen(settings, modes = false, onClose) }

/** Which rules of tajweed are checked. [modes]: with the mode of each practice and what is always checked, as in Settings. */
@Composable
internal fun TajweedRulesScreen(settings: AppSettings, modes: Boolean, onBack: () -> Unit) = DauraScreen(if (modes) "Recitation Checking" else "Tajweed Rules", onBack) { padding ->
    val off = PracticeSettings.rules(settings.flow(PracticeSettings.off).collectAsStateWithLifecycle(settings[PracticeSettings.off]).value)
    fun save(off: Set<String>) { settings[PracticeSettings.off] = PracticeSettings.rules(off) }
    Form(padding) {
        if (modes) {
            SettingsGroup("Mode", explained = Explained("Choose what is checked when you recite. Tajweed includes everything in Basic.", "منتخب کریں کہ تلاوت میں کیا جانچا جائے۔ تجوید میں بنیادی جانچ بھی شامل ہے۔")) {
                for (practice in QuranPractice.entries) {
                    val setting = PracticeSettings.mode(practice)
                    val mode = CheckMode.of(settings.flow(setting).collectAsStateWithLifecycle(settings[setting]).value)
                    Titled(practice.stage.title) { Segments(CheckMode.entries.map { it to it.title }, mode) { settings[setting] = it.key } }
                }
            }
            SettingsGroup("Basic Rules", explained = Explained("Always checked, in both modes. These make up the score.", "یہ دونوں طریقوں میں ہمیشہ جانچے جاتے ہیں، اور نمبر انہی سے بنتے ہیں۔")) {
                for ((rule, checked) in basicRules) ExplainedLayout {
                    Line(Modifier.semantics(mergeDescendants = true) {}) {
                        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) { RuleName(rule); Note(checked) }
                        Icon(Icons.Rounded.Check, null, tint = Daura.colors.green)
                    }
                }
            }
        }
        SettingsGroup(
            if (modes) "Tajweed Rules" else null, explained = Explained(
                "Checked in Tajweed mode only. They give tips and do not lower the score. Tips can be wrong, so ask your teacher when you are unsure.",
                "یہ صرف تجوید کے طریقے میں جانچے جاتے ہیں۔ ان سے مشورے ملتے ہیں، نمبر کم نہیں ہوتے۔ مشورے غلط بھی ہو سکتے ہیں، اس لیے شک ہو تو اپنے استاد سے پوچھیں۔",
            ),
        ) {
            Line(onClick = { save(if (off.isEmpty()) Rule.tajweed.map { it.key }.toSet() else emptySet()) }) {
                Text(if (off.isEmpty()) "Turn All Rules Off" else "Turn All Rules On", style = MaterialTheme.typography.bodyLarge, color = Daura.colors.green)
            }
        }
        for (group in ruleGroups) {
            SectionTitle(group.title) { ArabicLabel(group.arabic, size = 17.sp, color = Daura.colors.green) }
            SettingsGroup {
                for (rule in group.rules) ExplainedLayout {
                    Row(
                        Modifier.fillMaxWidth().toggleable(rule.key !in off, role = Role.Switch) { save(if (it) off - rule.key else off + rule.key) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) { RuleName(rule); Note(rule.text.meaning) }
                        Switch(rule.key !in off, null)
                    }
                }
            }
        }
    }
}

/** A setting's name with its choices below. */
@Composable
internal fun Option(title: String, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = Daura.colors.ink)
    content()
}

/** Who recites, with the way to choose another. [action]: such as Listen. */
@Composable
internal fun ReciterRow(title: String, reciter: Reciter, photos: ReciterPhotos, onChange: () -> Unit, action: @Composable () -> Unit = {}) = Row(verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).clickable(onClickLabel = "Choose a reciter", role = Role.Button, onClick = onChange).heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        ReciterAvatar(reciter, photos, 42.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
            Text(reciter.name, style = MaterialTheme.typography.titleSmall, color = Daura.colors.ink)
        }
        Icon(Icons.Rounded.UnfoldMore, null, tint = Daura.colors.muted)
    }
    action()
}

/** The surah, and the way to another. */
@Composable
internal fun SurahButton(name: String, arabic: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Row(
    modifier.fillMaxWidth().clickable(onClickLabel = "Choose a surah", role = Role.Button, onClick = onClick).heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
    ArabicLabel(arabic, size = 21.sp, color = Daura.colors.green)
    Icon(Icons.Rounded.UnfoldMore, null, tint = Daura.colors.muted)
}

@Composable
internal fun CouldNotLoad(reason: String, onRetry: () -> Unit) = Column(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    Text("The words could not be loaded", style = MaterialTheme.typography.titleMedium, color = Daura.colors.ink)
    Note(reason, align = TextAlign.Center)
    OutlinedButton(onRetry) { Text("Try Again") }
}

@Composable
internal fun Waiting() = Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

/** What a practice needs from its screen: the screen on while it runs, the microphone's question, a pause when the app is left, a tap of the phone at each step. */
@Composable
internal fun PracticeEffects(tools: PracticeTools, running: Boolean, step: Any, onLeave: () -> Unit) {
    KeepScreenOn(running)
    MicrophonePermission(tools.microphone)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onLeave() }
    val haptics = rememberHaptics()
    var last by remember { mutableStateOf(step) }
    LaunchedEffect(step) { if (step != last) haptics.tick(); last = step }
}

/** The report shared as a picture or a PDF, and the student's voice when [sounds] has any. */
@Composable
internal fun FreeShare(report: PracticeReport, sounds: (() -> List<() -> ShortArray>)?) {
    val context = LocalContext.current
    val font = LocalArabicFont.current
    val language = LocalSupportLanguage.current
    ShareButtons(buildList {
        add(ShareAction("Share Report", Icons.Rounded.Description) { ReportPages(context, report, font, language).write() })
        if (sounds != null) add(ShareAction("Share Recording", Icons.Rounded.GraphicEq) { writeVoice(context, report.fileName, 0.5, sounds()) })
    })
}
