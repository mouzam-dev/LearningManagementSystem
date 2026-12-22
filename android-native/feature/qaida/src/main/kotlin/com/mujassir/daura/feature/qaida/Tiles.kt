package com.mujassir.daura.feature.qaida

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.RemoveCircle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mujassir.daura.core.content.qaida.QaidaContent
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.data.lessons.QaidaItemResult
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.media.PaperColors
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface QaidaPictures { fun content(): QaidaContent }

@Composable
internal fun rememberContent(): QaidaContent {
    val context = LocalContext.current.applicationContext
    return remember(context) { EntryPointAccessors.fromApplication(context, QaidaPictures::class.java).content() }
}

// How something went: a colour, a picture and a word, never the colour alone

internal val QaidaItemResult?.color: Color
    @Composable get() = when (this) {
        QaidaItemResult.Right -> Daura.colors.green
        QaidaItemResult.Close -> Daura.colors.goldDeep
        QaidaItemResult.Missed -> Daura.colors.red
        QaidaItemResult.Skipped, null -> Daura.colors.muted
    }

/** On white paper, in either theme. */
private val QaidaItemResult?.ink: Color
    get() = when (this) {
        QaidaItemResult.Right -> PaperColors.green
        QaidaItemResult.Close -> PaperColors.goldDeep
        QaidaItemResult.Missed -> PaperColors.red
        QaidaItemResult.Skipped, null -> PaperColors.gray
    }

internal val QaidaItemResult.icon: ImageVector
    get() = when (this) {
        QaidaItemResult.Right -> Icons.Rounded.CheckCircle
        QaidaItemResult.Close -> Icons.Rounded.ThumbUp
        QaidaItemResult.Missed -> Icons.Rounded.Hearing
        QaidaItemResult.Skipped -> Icons.Rounded.RemoveCircle
    }

@Composable
internal fun scoreColor(score: Double) = if (score >= 0.9) Daura.colors.green else if (score >= 0.6) Daura.colors.goldDeep else Daura.colors.red

// Items

@Composable
internal fun rememberGlyph(mark: QaidaMark, box: Int = 0): Bitmap? {
    val content = rememberContent()
    val picture by produceState(content.glyphNow(mark, box), mark.id, box) { if (value == null || content.glyphNow(mark, box) !== value) value = content.glyph(mark, box) }
    return picture
}

/** A letter or line as a small tile on white, coloured by how it went. It grows with the text size of the phone, to a point. */
@Composable
internal fun ItemTile(mark: QaidaMark, modifier: Modifier = Modifier, result: QaidaItemResult? = null, size: Dp = 48.dp, onClick: (() -> Unit)? = null, clickLabel: String? = null) {
    val shape = RoundedCornerShape(size * 0.2f)
    val color = result.ink
    val said = mark.place + (result?.let { ", ${it.label}" } ?: "")
    Box(
        modifier.size(if (mark.isLetter) size else size * 1.6f, size).clip(shape).background(Color.White).background(color.copy(alpha = if (result == null) 0.04f else 0.12f))
            .border(if (result == null) 1.dp else 2.dp, color.copy(alpha = if (result == null) 0.3f else 0.9f), shape)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = clickLabel, role = Role.Button, onClick = onClick) else Modifier)
            .then(if (onClick != null) Modifier.semanticsLabel(said) else Modifier.clearAndSetSemantics { contentDescription = said }),
        contentAlignment = Alignment.Center,
    ) {
        if (mark.isLetter) Letter(mark.label, size * if (mark.label.length > 3) 0.3f else 0.48f)
        else rememberGlyph(mark)?.let { Glyph(it, Modifier.fillMaxSize().padding(size * 0.08f)) }
        // A sign beside the colour.
        if (result != null && result != QaidaItemResult.Right && size >= 40.dp) Icon(result.icon, null, Modifier.align(Alignment.TopEnd).padding(maxOf(3.dp, size * 0.06f)).size(minOf(size * 0.24f, 24.dp)), tint = color)
    }
}

private fun Modifier.semanticsLabel(text: String) = semantics(mergeDescendants = true) { contentDescription = text }

/** Black on white in both themes, as on the page. [height] is not changed by the phone's text size: it fills its card. */
@Composable
private fun Letter(text: String, height: Dp) = with(LocalDensity.current) { ArabicLabel(text, size = height.toSp(), color = Color.Black) }

@Composable
private fun Glyph(picture: Bitmap, modifier: Modifier) =
    Image(remember(picture) { picture.asImageBitmap() }, null, modifier, contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(Color.White, BlendMode.Multiply))

/** An item large, on a white card: the letter, or the part of the page it is. */
@Composable
internal fun LargeItem(mark: QaidaMark, modifier: Modifier = Modifier) {
    Box(modifier.clearAndSetSemantics { contentDescription = mark.place }, contentAlignment = Alignment.Center) {
        if (mark.hasArabic && !mark.label.startsWith("joined")) {
            val length = mark.label.length
            Letter(mark.label, if (length > 12) 40.dp else if (length > 4) 64.dp else 130.dp)
        } else Column(Modifier.fillMaxSize(), Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            for (box in mark.boxes.indices) rememberGlyph(mark, box)?.let { Glyph(it, Modifier.weight(1f, fill = false).fillMaxWidth()) }
        }
    }
}

/** Items from the right, as the Qaida reads. */
@Composable
internal fun ItemRow(marks: List<QaidaMark>, modifier: Modifier = Modifier, size: Dp = 46.dp) = RightToLeft {
    androidx.compose.foundation.lazy.LazyRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(marks.size, key = { "${marks[it].id}/$it" }) { ItemTile(marks[it], size = size) }
    }
}

@Composable
internal fun RightToLeft(content: @Composable () -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, content = content)

/** The first and last item of a lesson. */
@Composable
internal fun Ends(marks: List<QaidaMark>) = RightToLeft {
    Row(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        marks.firstOrNull()?.let { ItemTile(it, size = 27.dp) }
        if (marks.size > 1) {
            Text("…", color = Daura.colors.muted)
            ItemTile(marks.last(), size = 27.dp)
        }
    }
}

@Composable
internal fun Thumbnail(page: Int, modifier: Modifier = Modifier, width: Dp = 44.dp) {
    val content = rememberContent()
    val picture by produceState(content.thumbnailNow(page), page) { value = content.thumbnail(page) }
    val shape = RoundedCornerShape(6.dp)
    Box(modifier.size(width, width * 1.41f).clip(shape).background(Daura.colors.line).border(1.dp, Daura.colors.line, shape)) {
        picture?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** Three stars filled to the score: 90% fills two and most of the third. */
@Composable
internal fun Stars(score: Double, size: Dp = 18.dp) {
    val said = String.format(Locale.getDefault(), "%.1f of 3 stars", score * 3)
    Row(Modifier.clearAndSetSemantics { contentDescription = said }) {
        for (star in 0 until 3) Box {
            Icon(Icons.Outlined.StarOutline, null, Modifier.size(size), tint = Daura.colors.muted)
            val part = (score * 3 - star).coerceIn(0.0, 1.0).toFloat()
            Icon(Icons.Rounded.Star, null, Modifier.size(size).drawWithContent { clipRect(right = this.size.width * part) { this@drawWithContent.drawContent() } }, tint = Daura.colors.gold)
        }
    }
}

/** A day as in a calendar: "Tue" over "22". */
@Composable
internal fun DateBlock(date: LocalDate, faded: Boolean = false) {
    val today = date == LocalDate.now()
    Column(
        Modifier.width(48.dp).heightIn(min = 46.dp).background((if (today) Daura.colors.gold else Daura.colors.ink).copy(alpha = if (faded) 0.03f else 0.07f), RoundedCornerShape(12.dp))
            .padding(vertical = 4.dp).clearAndSetSemantics { contentDescription = date.format(SPOKEN) },
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Text(if (today) "Today" else date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), maxLines = 1, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = if (today) Daura.colors.goldDeep else Daura.colors.muted)
        Text("${date.dayOfMonth}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = if (faded) Daura.colors.muted else Daura.colors.ink)
    }
}

private val SPOKEN = DateTimeFormatter.ofPattern("EEEE d MMMM")

/** Shown while a lesson's recitation is downloaded, the first time it is played. */
@Composable
internal fun AudioLoader(progress: Float, modifier: Modifier = Modifier) = Row(modifier, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    androidx.compose.material3.CircularProgressIndicator({ maxOf(0.03f, progress) }, Modifier.size(44.dp), color = Daura.colors.gold, trackColor = Daura.colors.line)
    Column {
        Text("Loading audio… ${(progress * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, color = Daura.colors.ink)
        Text("Only the first time for each lesson", style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
    }
}

@Composable
internal fun Problem(text: String, modifier: Modifier = Modifier) = Text(text, modifier.fillMaxWidth().liveText(), style = MaterialTheme.typography.bodyMedium, color = Daura.colors.red, textAlign = TextAlign.Center)
