package com.mujassir.daura.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.design.rememberHaptics

/** The three Arabic fonts (agreed rule A3), each shown with the Bismillah. */
@Composable
fun ArabicFontScreen(onBack: () -> Unit, model: SettingsViewModel = hiltViewModel()) {
    val chosen by model.font.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    DauraScreen("Arabic Font", onBack) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            SettingsGroup(footer = "Used for all Arabic text in the app. The 15- and 16-line mushafs always use Indo-Pak, as in print.") {
                Column(Modifier.selectableGroup()) {
                    ArabicFont.entries.forEachIndexed { index, font ->
                        if (index > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = Daura.colors.line)
                        Column(Modifier.fillMaxWidth().selectable(font == chosen, role = Role.RadioButton) { haptics.tick(); model.use(font) }.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(font.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(font.detail, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                                }
                                if (font == chosen) Icon(Icons.Rounded.Check, null, tint = Daura.colors.green)
                            }
                            ArabicText(font.bismillah, size = 28.sp, font = font)
                        }
                    }
                }
            }
        }
    }
}
