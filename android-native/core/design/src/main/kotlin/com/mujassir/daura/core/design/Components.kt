package com.mujassir.daura.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mujassir.daura.core.data.settings.Explained
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A screen with the standard top bar. The bar at the bottom of the app takes its own space, so [content] only gets the
 * padding of this screen. In a wide window that also keeps it to a column of [widest]; a list that sets its own padding
 * adds [side].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DauraScreen(
    title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, bottomBar: @Composable () -> Unit = {},
    snackbar: SnackbarHostState? = null, floating: @Composable () -> Unit = {}, widest: Dp = ReadableWidth, content: @Composable (PaddingValues) -> Unit,
) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold) },
                navigationIcon = { NavigationButtons(onBack) }, actions = actions, scrollBehavior = scroll,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Daura.colors.canvas, scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
        bottomBar = bottomBar, floatingActionButton = floating,
        snackbarHost = { snackbar?.let { SnackbarHost(it) } },
        containerColor = Daura.colors.canvas,
    ) { padding ->
        if (!isWide || widest == Dp.Infinity) content(padding)
        else BoxWithConstraints { content(if (maxWidth > widest + 48.dp) Margins(padding, (maxWidth - widest) / 2) else padding) }
    }
}

@Composable
fun BackButton(onBack: () -> Unit) = IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }

@Composable
fun DauraCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val colors = CardDefaults.cardColors(containerColor = Daura.colors.card, contentColor = Daura.colors.ink)
    val shape = MaterialTheme.shapes.large
    if (onClick == null) Card(modifier.fillMaxWidth(), shape, colors) { Column(Modifier.padding(padding), content = content) }
    else Card(onClick, modifier.fillMaxWidth(), shape = shape, colors = colors) { Column(Modifier.padding(padding), content = content) }
}

/** The green card with the star pattern, white text. [isCentered]: the star is large and in the middle, not at the edge. */
@Composable
fun HeroCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, isCentered: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val colors = Daura.colors
    CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) {
        Column(
            modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(listOf(colors.heroTop, colors.greenDeep)))
                .drawBehind {
                    val color = Color.White.copy(alpha = 0.07f)
                    if (isCentered) star(Offset(center.x, center.y + 24.dp.toPx()), 400.dp.toPx(), color)
                    else star(Offset(size.width - 20.dp.toPx(), 70.dp.toPx()), 220.dp.toPx(), color)
                }
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(20.dp),
            content = content,
        )
    }
}

/** An eight-pointed star, the khatam, drawn as overlapping squares. */
private fun DrawScope.star(center: Offset, across: Float, color: Color) {
    var ring = 0.35f
    while (ring <= 1f) {
        val side = across * ring / sqrt(2f)
        for (angle in listOf(0f, 45f)) rotate(angle, center) {
            drawRect(color, Offset(center.x - side / 2, center.y - side / 2), Size(side, side), style = Stroke(1.dp.toPx()))
        }
        ring += 0.22f
    }
}

@Composable
fun IconTile(icon: ImageVector, tint: Color, modifier: Modifier = Modifier, size: Dp = 34.dp) {
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.27f)).background(tint), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size * 0.58f), tint = Color.White)
    }
}

/** An icon tile, a title and an optional subtitle, for lists and menus. */
@Composable
fun FeatureRow(
    title: String, icon: ImageVector, tint: Color, modifier: Modifier = Modifier, section: LearnSection? = null, subtitle: String? = null,
    onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, tint)
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Daura.colors.ink)
                if (section != null) SupportTitle(section)
            }
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
        }
        trailing()
    }
}

/** A title above cards, marked as a heading for TalkBack. */
@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
        action()
    }
}

/** The small title and note around a group of settings. */
@Composable
fun SettingsGroup(title: String? = null, footer: String? = null, modifier: Modifier = Modifier, /** A footer that is an explanation. */ explained: Explained? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) Text(title, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.titleSmall, color = Daura.colors.green)
        DauraCard(padding = 0.dp, content = content)
        if (footer != null) Text(footer, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
        if (explained != null) ExplanationText(explained, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun Badge(text: String, tint: Color = Daura.colors.green, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.labelSmall) {
    Text(text, modifier.background(tint.copy(alpha = 0.14f), CircleShape).padding(horizontal = 8.dp, vertical = 3.dp),
        style = style, fontWeight = FontWeight.SemiBold, color = tint)
}

/** How strong a hadith is. [level]: 0 sahih, 1 hasan, 2 weak, 3 fabricated. */
@Composable
fun HadithGrade(name: String, level: Int) = Badge(name, when (level) {
    0 -> Daura.colors.green
    1 -> Daura.colors.goldDeep
    2 -> if (Daura.colors.isDark) Tints.orange else Color(0xFFA85400)
    else -> Daura.colors.red
})

@Composable
fun AyahNumber(number: Int, modifier: Modifier = Modifier) {
    Box(
        modifier.sizeIn(minWidth = 30.dp, minHeight = 30.dp).border(1.5.dp, Daura.colors.gold.copy(alpha = 0.6f), CircleShape).padding(5.dp)
            .clearAndSetSemantics { contentDescription = "Ayah $number" },
        contentAlignment = Alignment.Center,
    ) { Text("$number", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Daura.colors.goldDeep) }
}

@Composable
fun LoadingState(text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize(), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
    }
}

/** Nothing here yet, or something went wrong, with one thing to do about it. */
@Composable
fun MessageState(title: String, text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, action: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        if (icon != null) Icon(icon, null, Modifier.size(44.dp), tint = Daura.colors.gold)
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = Daura.colors.ink)
        Text(text, Modifier.widthIn(max = 420.dp), style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted, textAlign = TextAlign.Center)
        if (action != null) Button(onAction) { Text(action) }
    }
}

/** Asks before something that cannot be taken back. */
@Composable
fun ConfirmDialog(
    title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, destructive: Boolean = true, dismiss: String = "Cancel",
) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = {
            TextButton({ onDismiss(); onConfirm() }, colors = if (destructive) ButtonDefaults.textButtonColors(contentColor = Daura.colors.red) else ButtonDefaults.textButtonColors()) { Text(confirm) }
        },
        dismissButton = { TextButton(onDismiss) { Text(dismiss) } },
    )
}

/** A ring that fills with a score or progress, with something in the middle. */
@Composable
fun ProgressRing(value: Float, color: Color, modifier: Modifier = Modifier, width: Dp = 5.dp, content: @Composable () -> Unit = {}) {
    Box(
        modifier.drawBehind {
            val line = width.toPx()
            val side = min(size.width, size.height) - line
            val at = Offset((size.width - side) / 2, (size.height - side) / 2)
            drawArc(color.copy(alpha = 0.16f), 0f, 360f, false, at, Size(side, side), style = Stroke(line))
            drawArc(color, -90f, 360f * value.coerceIn(0f, 1f), false, at, Size(side, side), style = Stroke(line, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        },
        contentAlignment = Alignment.Center,
    ) { content() }
}
