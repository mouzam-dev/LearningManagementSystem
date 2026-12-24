package com.mujassir.daura.feature.arabic

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.audio.arabic.ArabicPlayer
import com.mujassir.daura.core.content.arabic.ArabicCourse
import com.mujassir.daura.core.content.arabic.ArabicPlace
import com.mujassir.daura.core.content.arabic.ArabicScore
import com.mujassir.daura.core.content.arabic.ArabicWords
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.ProgressRing

@Composable
internal fun Chevron() = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)

@Composable
internal fun OptionsButton(onClick: () -> Unit) = IconButton(onClick) { Icon(Icons.Rounded.Tune, "Options") }

@Composable
internal fun WideButton(title: String, icon: ImageVector? = null, modifier: Modifier = Modifier, first: Boolean = true, onClick: () -> Unit) {
    val whole = modifier.fillMaxWidth().heightIn(min = 52.dp)
    val label: @Composable () -> Unit = {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
    if (first) Button(onClick, whole) { label() } else OutlinedButton(onClick, whole) { label() }
}

/** The segments share one row, so their text grows only so far: a book must not lose its number. */
@Composable
internal fun SegmentLabel(text: String) {
    val style = MaterialTheme.typography.labelLarge
    Text(text, fontSize = style.fontSize * (minOf(LocalDensity.current.fontScale, 1.3f) / LocalDensity.current.fontScale), maxLines = 1, softWrap = false)
}

/** One to three stars, and the best score for TalkBack. */
@Composable
internal fun Stars(percent: Int?, size: Dp = 16.dp, modifier: Modifier = Modifier) {
    if (percent == null) return
    val won = ArabicScore.stars(percent)
    Row(modifier.clearAndSetSemantics { contentDescription = "$won of 3 stars, best score $percent percent" }) {
        for (star in 1..3) Icon(if (star <= won) Icons.Rounded.Star else Icons.Rounded.StarBorder, null, Modifier.size(size), tint = if (star <= won) Daura.colors.gold else Daura.colors.muted.copy(alpha = 0.5f))
    }
}

/** How much of a unit is done. It rounds down: 100% is all of it. */
@Composable
internal fun Ring(share: Float, size: Dp = 46.dp) {
    val percent = (share * 100).toInt()
    ProgressRing(share, Daura.colors.green, Modifier.size(size).clearAndSetSemantics { contentDescription = "$percent percent done" }, size * 0.11f) {
        if (share >= 1f) Icon(Icons.Rounded.Check, null, Modifier.size(size * 0.45f), tint = Daura.colors.green)
        // It stays inside the ring at any text size.
        else Text("$percent%", fontSize = with(LocalDensity.current) { (size * 0.25f).toSp() }, fontWeight = FontWeight.Bold, maxLines = 1, color = Daura.colors.ink)
    }
}

/** The sign that a line can be heard, loads or plays. */
@Composable
internal fun SoundSign(id: String, state: ArabicPlayer.State) = Box(Modifier.size(24.dp).clearAndSetSemantics {}, Alignment.Center) {
    val isCurrent = state.current == id
    if (isCurrent && state.isLoading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
    else Icon(if (isCurrent) Icons.Rounded.GraphicEq else Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(20.dp), tint = if (isCurrent) Daura.colors.green else Daura.colors.muted)
}

/** Stops the sound when the screen is left or the app goes away, and says why something could not play. */
@Composable
internal fun SoundOfScreen(player: ArabicPlayer) {
    LifecycleStartEffect(player) { onStopOrDispose { player.stop() } }
    CannotPlay(player)
}

@Composable
internal fun CannotPlay(player: ArabicPlayer) {
    val state by player.state.collectAsStateWithLifecycle()
    state.error?.let { AlertDialog(player::seen, title = { Text("Can’t Play") }, text = { Text(it) }, confirmButton = { TextButton(player::seen) { Text("OK") } }) }
}

internal fun position(place: ArabicPlace, course: ArabicCourse): String {
    val unit = course.unit(place.unit) ?: return ""
    return "Book ${unit.book} · Unit ${unit.unit}" + if (place.isTest) "" else " · Lesson ${place.lesson}"
}

internal val UNIT_TEST = ArabicWords("Unit test", "Unit ka imtihaan", urdu = "یونٹ کا امتحان")
internal fun title(place: ArabicPlace, course: ArabicCourse): ArabicWords =
    if (place.isTest) UNIT_TEST else course.lesson(place)?.title ?: "Lesson ${place.lesson}".let { ArabicWords(it, it) }

// Words

/** How many word cards fit beside each other: one with very large text. */
@Composable
internal fun wordColumns(width: Dp): Int {
    val least = if (LocalDensity.current.fontScale >= 1.5f) 260.dp else 156.dp
    return ((width + GAP) / (least + GAP)).toInt().coerceAtLeast(1)
}
private val GAP = 12.dp

/** Words as cards, in rows of the same height. [hidden]: their meanings are, but for those [shown]. */
internal fun LazyListScope.wordCards(
    items: List<ArabicPlayer.Item>, columns: Int, options: ArabicOptions, player: ArabicPlayer.State, hidden: Boolean = false, shown: Set<String> = emptySet(), onTap: (ArabicPlayer.Item) -> Unit,
) {
    val rows = items.chunked(columns)
    items(rows.size, { rows[it].first().id }, { "words" }) { index ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(GAP)) {
            for (item in rows[index]) WordCard(item, options, player, hidden && item.id !in shown, Modifier.weight(1f).fillMaxHeight()) { onTap(item) }
            repeat(columns - rows[index].size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun WordCard(item: ArabicPlayer.Item, options: ArabicOptions, player: ArabicPlayer.State, covered: Boolean, modifier: Modifier, onTap: () -> Unit) {
    val line = item.line
    val label = if (covered) "Play the word and show its meaning" else "Play the word"
    Surface(
        onTap, modifier.semantics { onClick(label) { onTap(); true } }, shape = MaterialTheme.shapes.medium, color = Daura.colors.card, contentColor = Daura.colors.ink,
        border = if (player.current == item.id) BorderStroke(2.dp, Daura.colors.green) else null,
    ) {
        Column(Modifier.padding(12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            ArabicText(line.ar, size = 25.sp, align = TextAlign.Center)
            if (options.pronunciation && line.tr != null) Text(line.tr!!, style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic, color = Daura.colors.goldDeep, textAlign = TextAlign.Center)
            Box(contentAlignment = Alignment.Center) {
                // Hidden, not gone, so that the card keeps its size.
                MeaningText(line.meaning, options.meaning, if (covered) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier, MaterialTheme.typography.bodyMedium, centered = true)
                if (covered) Icon(Icons.Rounded.VisibilityOff, "Meaning hidden", tint = Daura.colors.muted)
            }
            Spacer(Modifier.weight(1f))
            SoundSign(item.id, player)
        }
    }
}
