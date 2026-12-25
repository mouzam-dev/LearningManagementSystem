package com.mujassir.daura.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FormatLineSpacing
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.IconTile
import com.mujassir.daura.core.design.R
import com.mujassir.daura.core.design.Tints
import kotlinx.coroutines.delay

/** What is new, shown once over the whole screen when the app opens after an update. */
object LatestNews {
    /** The version that [items] is about. Change both for every release: while they belong to another version nothing is shown, and a test fails. */
    const val VERSION = "1.1.4"

    class Item(val title: String, val text: String, val icon: ImageVector, val tint: Color)

    /** The most important of [WhatsNewScreen]. Five at most: they never scroll. */
    @Composable
    internal fun items() = listOf(
        Item("Reading Mode", "The Qur’an over the whole screen, moving up at your speed.", Icons.Rounded.FormatLineSpacing, Daura.colors.gold),
        Item("Highlight with mic", "Read aloud and the words light up.", Icons.Rounded.Mic, Tints.red),
        Item("Mark where you stopped", "Press and hold a word to keep its place.", Icons.Rounded.CheckCircle, Tints.teal),
        Item("Hadith", "Short sahih and hasan hadith in Learn.", Icons.Rounded.FormatQuote, Tints.blue),
        Item("Tajweed colours", "See the rules in colour while you read.", Icons.Rounded.Palette, Tints.orange),
    )
}

/** The logo comes up in the middle, moves up, and the news follow it line by line. */
@Composable
fun NewsSplash(onClose: () -> Unit) {
    // Turning the device does not start it again.
    var isDone by rememberSaveable { mutableStateOf(false) }
    var isIn by remember { mutableStateOf(isDone) }
    var isUp by remember { mutableStateOf(isDone) }
    LaunchedEffect(Unit) {
        isIn = true
        if (!isDone) delay(850)
        isUp = true
        isDone = true
    }
    BackHandler(onBack = onClose)
    val colors = Daura.colors
    Box(
        Modifier.fillMaxSize().semantics { paneTitle = "What’s New" }
            .background(Brush.verticalGradient(if (colors.isDark) listOf(colors.greenDeep, Color.Black) else listOf(Color.White, colors.canvas)))
            // Nothing below it is touched.
            .clickable(remember { MutableInteractionSource() }, null) {}
            .safeDrawingPadding(),
    ) {
        // A small screen or large text gets fewer items, and then only their titles.
        FirstThatFits(listOf(5 to true, 4 to true, 3 to true, 5 to false, 3 to false, 1 to false, 0 to false)) { (count, hasText) -> Page(count, hasText, isIn, isUp, onClose) }
    }
}

/** Shows the first of [options] that is no higher than the room there is, in the middle of it. The logo has not come up yet while it looks for it. */
@Composable
private fun <T> FirstThatFits(options: List<T>, content: @Composable (T) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    var at by remember(constraints, LocalDensity.current) { mutableIntStateOf(0) }
    Layout({ content(options[at]) }) { measurables, room ->
        val page = measurables.single().measure(Constraints(maxWidth = room.maxWidth))
        if (page.height > room.maxHeight && at < options.lastIndex) at++
        layout(room.maxWidth, room.maxHeight) { page.place((room.maxWidth - page.width) / 2, (room.maxHeight - page.height) / 2) }
    }
}

@Composable
private fun Page(count: Int, hasText: Boolean, isIn: Boolean, isUp: Boolean, onClose: () -> Unit) {
    val come by animateFloatAsState(if (isIn) 1f else 0f, tween(500, easing = EaseOut), label = "logo")
    val up by animateFloatAsState(if (isUp) 1f else 0f, tween(600, easing = EaseInOut), label = "up")
    /** How far below its place the logo is while it stands in the middle. */
    var toMiddle by remember { mutableFloatStateOf(0f) }
    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.onGloballyPositioned { toMiddle = it.findRootCoordinates().size.height / 2f - it.boundsInRoot().center.y }
                .graphicsLayer {
                    alpha = come
                    scaleX = 0.7f + 0.3f * come
                    scaleY = scaleX
                    translationY = toMiddle * (1 - up)
                }.size(92.dp).shadow(10.dp, RoundedCornerShape(21.dp)).background(Color.White),
            contentAlignment = Alignment.Center,
        ) { Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(138.dp)) }
        Column(Modifier.padding(top = 20.dp).rise(isUp, 450), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("What’s New in Daura", Modifier.semantics { heading() }, Daura.colors.ink, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text("Version ${LatestNews.VERSION}", color = Daura.colors.muted, style = MaterialTheme.typography.bodyMedium)
        }
        Column(Modifier.padding(top = 30.dp), Arrangement.spacedBy(20.dp)) {
            LatestNews.items().take(count).forEachIndexed { at, item ->
                Row(Modifier.fillMaxWidth().rise(isUp, 600 + at * 130).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                    IconTile(item.icon, item.tint, size = 44.dp)
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(item.title, color = Daura.colors.ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (hasText) Text(item.text, color = Daura.colors.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        Spacer(Modifier.height(34.dp))
        Button(onClose, Modifier.fillMaxWidth().rise(isUp, 700 + count * 130).heightIn(min = 52.dp)) {
            Text("Continue", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Comes in from a little lower. */
@Composable
private fun Modifier.rise(isUp: Boolean, after: Int): Modifier {
    val shown by animateFloatAsState(if (isUp) 1f else 0f, tween(450, after, EaseOut), label = "rise")
    return graphicsLayer { alpha = shown; translationY = (1 - shown) * 18.dp.toPx() }
}
