package com.mujassir.daura.feature.quran

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.content.tajweed.TajweedColour
import com.mujassir.daura.core.content.tajweed.TajweedRule
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Explained
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.ExplainedLayout
import com.mujassir.daura.core.design.ExplanationText
import com.mujassir.daura.core.design.LocalArabicFont
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.design.inUrdu
import com.mujassir.daura.core.design.rememberHaptics
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class TajweedViewModel @Inject constructor(private val settings: AppSettings, private val quran: QuranContent, private val files: ContentFiles) : ViewModel() {
    val isOn = settings.flow(Settings.tajweed).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), settings[Settings.tajweed])
    val profile = settings.flow(Settings.tajweedProfile).map(TajweedProfile::of)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TajweedProfile.of(settings[Settings.tajweedProfile]))

    fun turn(on: Boolean) { settings[Settings.tajweed] = on }
    fun use(profile: TajweedProfile) { settings[Settings.tajweedProfile] = profile.key }
    fun useIndoPak() { settings[Settings.arabicFont] = ArabicFont.IndoPak.key }

    private var letters: TajweedLetters? = null
    val lettersNow get() = letters
    suspend fun letters(): TajweedLetters = letters ?: TajweedLetters(quran.text(), quran.madinah(), quran.tajweed(), files).also { letters = it }
}

/** null until everything is read. [needed]: false while the colours are off. */
@Composable
internal fun TajweedViewModel.rememberLetters(needed: Boolean = true) = produceState(lettersNow, needed) { if (needed) value = letters() }.value

/** The switch, whose colours, and what each colour means. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TajweedColoursScreen(onBack: () -> Unit, model: TajweedViewModel = hiltViewModel()) = DauraScreen("Tajweed Colours", onBack) { padding ->
    val isOn by model.isOn.collectAsStateWithLifecycle()
    val profile by model.profile.collectAsStateWithLifecycle()
    val chosen = LocalArabicFont.current
    val isCovered = TajweedLetters.covers(chosen)
    val font = if (isCovered) chosen else ArabicFont.IndoPak
    val letters = model.rememberLetters()
    val haptics = rememberHaptics()
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 720.dp).padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(8.dp)) {
            SettingsGroup(
                explained = if (isCovered) Explained(
                    "Colours the letters where a rule of tajweed applies, when you read ayah by ayah.",
                    "آیت بہ آیت پڑھتے ہوئے ان حروف کو رنگ دیتا ہے جن پر تجوید کا کوئی قاعدہ لاگو ہوتا ہے۔",
                ) else Explained(
                    "The colours need the Indo-Pak or Madinah Mushaf font. Your Arabic font is ${chosen.title}, which stays plain.",
                    "رنگوں کے لیے انڈو پاک یا مدینہ مصحف کا فونٹ چاہیے۔ آپ کے موجودہ فونٹ میں رنگ نہیں آتے۔",
                ),
            ) {
                Row(
                    Modifier.fillMaxWidth().toggleable(isOn, role = Role.Switch) { haptics.tick(); model.turn(it) }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    Text("Tajweed Colours", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Daura.colors.ink)
                    Switch(isOn, null)
                }
                if (!isCovered) TextButton(model::useIndoPak, Modifier.padding(horizontal = 4.dp), enabled = isOn) { Text("Use the Indo-Pak Font") }
            }
            GroupTitle("Colour Profile")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                TajweedProfile.entries.forEachIndexed { index, one ->
                    SegmentedButton(one == profile, { haptics.tick(); model.use(one) }, SegmentedButtonDefaults.itemShape(index, TajweedProfile.entries.size), Modifier.heightIn(min = 48.dp), enabled = isOn) { Text(one.name) }
                }
            }
            SettingsGroup(
                "Colours", explained = Explained(
                    "The colours take each ayah as read in one breath, stopping only at its end. If you stop earlier, the last word changes. Printed mushafs may use other colours. Learn the rules with a teacher.",
                    "رنگ یہ مان کر دیے گئے ہیں کہ ہر آیت ایک سانس میں پڑھی جائے اور صرف آخر میں وقف ہو۔ پہلے وقف کریں تو آخری لفظ کا قاعدہ بدل جاتا ہے۔ چھپے ہوئے مصاحف کے رنگ مختلف ہو سکتے ہیں۔ قواعد استاد سے سیکھیں۔",
                ),
            ) {
                TajweedColour.entries.forEachIndexed { index, colour ->
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = Daura.colors.line)
                    Box(Modifier.alpha(if (isOn) 1f else 0.4f)) { ColourRow(colour, profile, letters, font) }
                }
            }
        }
    }
}

@Composable
private fun GroupTitle(title: String) = Text(title, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), style = MaterialTheme.typography.titleSmall, color = Daura.colors.green)

@Composable
private fun ColourRow(colour: TajweedColour, profile: TajweedProfile, letters: TajweedLetters?, font: ArabicFont) = ExplainedLayout {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            RuleTitle(colour, colour.arabic, profile)
            if (!inUrdu) Text(colour.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Daura.colors.ink)
            ExplanationText(colour.about, style = MaterialTheme.typography.bodySmall)
        }
        val words = remember(letters, font) { listOfNotNull(letters?.word(colour.example, font)) }
        if (letters != null) InkText(words, letters, TajweedLook(profile, colour), 26.sp, Modifier.clearAndSetSemantics {}, isWide = false)
    }
}

/** A rule's name in Arabic, whichever language it is explained in, after its colour. */
@Composable
private fun RuleTitle(colour: TajweedColour, arabic: String, profile: TajweedProfile, english: String? = null) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(12.dp).background(profile.color(colour, Daura.colors.isDark), CircleShape))
    if (english != null) Text(english, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)
    Text(arabic, style = MaterialTheme.typography.titleMedium.copy(localeList = LocaleList("ar")), fontWeight = FontWeight.SemiBold, color = if (english == null) Daura.colors.ink else Daura.colors.green)
}

/** Each rule in [words] with the words it is in, in the order they come. */
internal fun rulesIn(words: List<ColouredWord>): List<Pair<TajweedRule, List<ColouredWord>>> {
    val found = LinkedHashMap<TajweedRule, MutableList<ColouredWord>>()
    for (word in words) for ((rule) in word.rules.runs) found.getOrPut(rule) { mutableListOf() }.let { if (it.lastOrNull() !== word) it += word }
    // Heavy letters are in most words, so they come later. Silent letters last: they are not something to do.
    return found.toList().sortedBy { (rule) -> when (rule) { TajweedRule.Silent -> 2; TajweedRule.Heavy, TajweedRule.HeavyRa, TajweedRule.HeavyLam -> 1; else -> 0 } }
}

/** The rules in one ayah, each with the words it is in. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TajweedAyahSheet(verse: Int, text: QuranText, letters: TajweedLetters, font: ArabicFont, profile: TajweedProfile, onClose: () -> Unit) = ModalBottomSheet(onClose, containerColor = Daura.colors.canvas) {
    val rules = remember(verse, letters, font) { rulesIn((text.firstWord(verse)..text.lastWord(verse)).mapNotNull { letters.word(it, font) }) }
    LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
        item { SheetTitle(text.reference(verse)) }
        if (rules.isEmpty()) item { Text("No rule with a colour is in this ayah.", Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center, color = Daura.colors.muted) }
        items(rules, { it.first.name }) { (rule, words) ->
            ExplainedLayout {
                Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.spacedBy(6.dp)) {
                    RuleTitle(rule.colour, rule.text.arabic, profile, if (inUrdu) null else rule.text.title)
                    InkText(words, letters, TajweedLook(profile, rule.colour), 26.sp, Modifier.semantics { contentDescription = words.joinToString(" ") { it.text } }, gap = "   ")
                    ExplanationText(rule.text.meaning, style = MaterialTheme.typography.bodyMedium)
                    ExplanationText(rule.text.tip, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.ink)
                }
            }
            HorizontalDivider(color = Daura.colors.line)
        }
    }
}
