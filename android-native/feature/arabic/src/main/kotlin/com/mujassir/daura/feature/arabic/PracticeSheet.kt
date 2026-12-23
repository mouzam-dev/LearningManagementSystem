package com.mujassir.daura.feature.arabic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Man
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Woman
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.content.arabic.ArabicLine
import com.mujassir.daura.core.content.arabic.ArabicPart
import com.mujassir.daura.core.content.arabic.ArabicRoles
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.DauraColors
import com.mujassir.daura.core.design.IconTile
import com.mujassir.daura.core.design.Tints
import com.mujassir.daura.recitemodel.ReciteModel

/** A colour for each part; null is the app. */
internal fun DauraColors.of(part: ArabicPart?) = when (part) { null -> if (isDark) Color(0xFF9A98F0) else Tints.indigo; ArabicPart.Female -> goldDeep; else -> green }

/** How to practise a dialogue: alone, or with a partner where it has a male and a female part. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PracticeSheet(lines: List<ArabicLine>, model: ArabicModel, onClose: () -> Unit, onChoose: (PracticeWay) -> Unit) =
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Daura.colors.canvas) {
        PracticeChoice(lines, model) { onClose(); onChoose(it) }
    }

@Composable
internal fun PracticeChoice(lines: List<ArabicLine>, model: ArabicModel, onChoose: (PracticeWay) -> Unit) {
    val playsFirst by model.playsFirst.collectAsStateWithLifecycle()
    val checks by model.checksWords.collectAsStateWithLifecycle()
    val speech by model.speech.state.collectAsStateWithLifecycle()
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(10.dp)) {
        Text("Practice", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
        DauraCard(padding = 0.dp) {
            Choice("Play My Line First", playsFirst, "The app says each of your lines once, then listens to you.", model::playsFirst)
            Choice("Check My Words", checks, "Shows your words in green, brown or red, and goes on without stopping.", model::checksWords)
            if (checks && !speech.ready) SpeechDownload(speech, model.speech.size, model.speech::download)
        }
        Heading("On My Own")
        if (ArabicRoles.canShare(lines)) {
            Way("Male", names(lines, ArabicPart.Male), "The app says the female part.", Icons.Rounded.Man, Daura.colors.of(ArabicPart.Male)) { onChoose(PracticeWay.Male) }
            Way("Female", names(lines, ArabicPart.Female), "The app says the male part.", Icons.Rounded.Woman, Daura.colors.of(ArabicPart.Female)) { onChoose(PracticeWay.Female) }
            Heading("With a Partner")
            Way("Side by Side", null, "Sit together. One microphone hears you both.", Icons.Rounded.Groups, Tints.indigo) { onChoose(PracticeWay.SideBySide) }
            val isTablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
            Way("Face to Face", null, "Lay the ${if (isTablet) "tablet" else "phone"} between you. Each of you gets half of the screen${if (isTablet) "" else " and the nearest microphone"}.",
                Icons.Rounded.SwapVert, Tints.teal) { onChoose(PracticeWay.FaceToFace) }
        } else Way("Myself", null, "Say every line. The app follows and moves on.", Icons.Rounded.RecordVoiceOver, Daura.colors.green) { onChoose(PracticeWay.Myself) }
    }
}

private fun names(lines: List<ArabicLine>, part: ArabicPart) = lines.filter { it.part == part }.mapNotNull { it.who }.distinct().joinToString("، ")

@Composable
private fun Heading(text: String) = Text(text, Modifier.padding(top = 10.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.ink)

@Composable
private fun Way(title: String, names: String?, detail: String, icon: ImageVector, tint: Color, onChoose: () -> Unit) = DauraCard(onClick = onChoose, padding = 14.dp) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        IconTile(icon, tint, size = 48.dp)
        Column(Modifier.weight(1f)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (!names.isNullOrEmpty()) ArabicLabel(names, size = 16.sp, color = tint)
            }
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
        }
        Chevron()
    }
}

/** Offers the speech checker, which colours the words. Practice works without it. */
@Composable
private fun SpeechDownload(state: ReciteModel.State, size: String, onDownload: () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp), Arrangement.spacedBy(8.dp)) {
    val progress = state.progress
    if (progress != null) {
        Text("Downloading the speech checker… ${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
        LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
    } else {
        state.error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.red) }
            ?: Text("For this, Daura needs its speech checker. It is downloaded once. Your voice never leaves your phone.", style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
        OutlinedButton(onDownload) {
            Icon(Icons.Rounded.Download, null)
            Text(if (state.error == null) "Download ($size)" else "Try Again", Modifier.padding(start = 6.dp))
        }
    }
}
