package com.mujassir.daura.feature.prayer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.content.arabic.hasArabicCourse
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.FeatureRow
import com.mujassir.daura.core.design.LearnSection
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.design.SupportTitle
import com.mujassir.daura.core.design.Tints
import com.mujassir.daura.core.design.rememberSlots
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class LearnViewModel @Inject constructor(people: People) : ViewModel() { val who = people.who }

/** Everything there is to learn. A child sees only the places a parent chose. */
@Composable
fun LearnScreen(onOpen: (Any) -> Unit, model: LearnViewModel = hiltViewModel()) {
    val who by model.who.collectAsStateWithLifecycle()
    val family = rememberSlots().family()
    DauraScreen("Learn", actions = { if (who.isOn) family.SwitchProfileButton() }) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(8.dp)) {
            val places = who.places
            if (Stage.Qaida in places) SettingsGroup("Start here", "Learn to read Arabic letter by letter, with a recitation for every line.") {
                Row(Modifier.fillMaxWidth().clickable { onOpen(Routes.Qaida()) }.padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Box(Modifier.sizeIn(minWidth = 76.dp, minHeight = 64.dp).background(Daura.colors.gold.copy(alpha = 0.14f), MaterialTheme.shapes.medium).padding(horizontal = 8.dp).clearAndSetSemantics {}, Alignment.Center) {
                        ArabicLabel("أ ب ت", size = 23.sp, color = Daura.colors.goldDeep)
                    }
                    FlowRow(Modifier.weight(1f), Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(Stage.Qaida.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        SupportTitle(LearnSection.Qaida, style = MaterialTheme.typography.bodyLarge)
                    }
                    Chevron()
                }
            }
            if (Stage.Nazra in places || Stage.Hifz in places) SettingsGroup("Qur'an") {
                if (Stage.Nazra in places) FeatureRow(Stage.Nazra.title, Icons.Rounded.Mic, Tints.red, section = LearnSection.Nazra,
                    subtitle = "Practice Tilawat: listen, repeat and improve", onClick = { onOpen(Routes.Nazra()) }) { Chevron() }
                if (Stage.Nazra in places && Stage.Hifz in places) HorizontalDivider(Modifier.padding(start = 64.dp), color = Daura.colors.line)
                if (Stage.Hifz in places) FeatureRow(Stage.Hifz.title, Icons.Rounded.Psychology, Tints.purple, section = LearnSection.Hifz,
                    subtitle = "Recite from memory and check each word", onClick = { onOpen(Routes.Hifz()) }) { Chevron() }
            }
            if (who.hasArabicCourse) SettingsGroup("Arabic language") {
                FeatureRow("Learn Arabic", Icons.Rounded.Translate, Tints.indigo, section = LearnSection.Arabic, subtitle = "Four books of dialogues, words and quizzes", onClick = { onOpen(Routes.LearnArabic) }) { Chevron() }
            }
            if (!who.isChildView) SettingsGroup("Prayer and Sunnah") {
                FeatureRow("Duas", Icons.Rounded.VolunteerActivism, Tints.teal, section = LearnSection.Duas, subtitle = "Daily duas with sound, meaning and source", onClick = { onOpen(Routes.LearnDuas) }) { Chevron() }
                HorizontalDivider(Modifier.padding(start = 64.dp), color = Daura.colors.line)
                FeatureRow("Hadith", Icons.Rounded.FormatQuote, Tints.sea, section = LearnSection.Hadith, subtitle = "Sahih and hasan, with sound and source", onClick = { onOpen(Routes.LearnHadith) }) { Chevron() }
                HorizontalDivider(Modifier.padding(start = 64.dp), color = Daura.colors.line)
                FeatureRow("Learn Salah", Icons.Rounded.Mosque, Tints.orange, section = LearnSection.Salah, subtitle = "The prayer step by step", onClick = { onOpen(Routes.LearnSalah) }) { Chevron() }
            }
        }
    }
}
