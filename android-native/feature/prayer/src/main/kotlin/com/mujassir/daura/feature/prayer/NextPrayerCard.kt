package com.mujassir.daura.feature.prayer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.Brightness5
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mujassir.daura.core.data.place.Place
import com.mujassir.daura.core.data.prayer.Hijri
import com.mujassir.daura.core.data.prayer.PrayerKind
import com.mujassir.daura.core.data.prayer.PrayerMoment
import com.mujassir.daura.core.data.prayer.PrayerSpan
import com.mujassir.daura.core.data.prayer.PrayerTimes
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.HeroCard
import com.mujassir.daura.core.design.Tints
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** How much the next prayer card shows. */
enum class PrayerCardSize(val key: String, val title: String) {
    Small("small", "Small"), Medium("medium", "Medium"), Big("big", "Big");

    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } ?: Big }
}

val PrayerKind.icon: ImageVector get() = when (this) {
    PrayerKind.Fajr -> Icons.Rounded.WbTwilight
    PrayerKind.Sunrise -> Icons.Rounded.Brightness5
    PrayerKind.Dhuhr -> Icons.Rounded.WbSunny
    PrayerKind.Asr -> Icons.Rounded.Brightness6
    PrayerKind.Maghrib -> Icons.Rounded.Brightness4
    PrayerKind.Isha -> Icons.Rounded.NightsStay
}

val PrayerKind.tint: Color get() = when (this) {
    PrayerKind.Fajr -> Tints.indigo
    PrayerKind.Sunrise, PrayerKind.Asr -> Tints.orange
    PrayerKind.Dhuhr -> Tints.yellow
    PrayerKind.Maghrib -> Tints.pink
    PrayerKind.Isha -> Tints.purple
}

/** Text so large that rows of five no longer fit. */
internal val largeText @Composable get() = LocalDensity.current.fontScale > 1.3f

/** The gold on the green card. The lighter one, which can be read there in light and dark. */
private val gold = Color(0xFFD9AE55)
private val digits = TextStyle(fontFeatureSettings = "tnum")

/**
 * The prayer time now, the next one and a live countdown. Only the countdown and the bar follow each second, and only
 * while the card is on the screen. [showsDay]: today's five times under it, in the big size.
 */
@Composable
fun NextPrayerCard(
    place: Place?, modifier: Modifier = Modifier, size: PrayerCardSize = PrayerCardSize.Big, showsDay: Boolean = true, onOpen: (() -> Unit)? = null,
) {
    HeroCard(modifier, onOpen) {
        if (place == null) { Spacer(Modifier.height(if (size == PrayerCardSize.Small) 50.dp else 180.dp)); return@HeroCard }
        val now = rememberSeconds()
        val format = rememberTimeFormat()
        val span by rememberWhile(now, place, { it: PrayerSpan, time -> time in it }) { PrayerTimes.span(it, place) }
        if (size == PrayerCardSize.Small) {
            FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Label("NEXT")
                Text(span.to.kind.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(format.time(span.to.at), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
                Countdown(now, span.to.at, MaterialTheme.typography.titleSmall)
            }
            TimelineBar(now, span, Modifier.padding(top = 8.dp))
            return@HeroCard
        }
        val big = size == PrayerCardSize.Big
        if (big) {
            val day by remember(now) { derivedStateOf { now.value.atZone(ZoneId.systemDefault()).toLocalDate() } }
            Header(day, place)
        }
        Row(Modifier.fillMaxWidth().padding(top = if (big) 14.dp else 0.dp), Arrangement.SpaceBetween) {
            End("NOW", span.from, format, Alignment.Start)
            End("NEXT", span.to, format, Alignment.End)
        }
        TimelineBar(now, span, Modifier.padding(top = 10.dp))
        FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween) {
            Text("since ${format.time(span.from.at)}", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
            Countdown(now, span.to.at, MaterialTheme.typography.bodySmall)
        }
        if (big && showsDay) FiveTimes(now, span, place, format)
    }
}

@Composable
private fun Header(day: LocalDate, place: Place) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(remember(day) { Hijri.english(day) }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            ArabicLabel(remember(day) { Hijri.arabic(day) }, size = 16.sp, color = Color.White.copy(alpha = 0.8f))
        }
        Row(
            Modifier.weight(0.8f, fill = false).padding(top = 3.dp).clearAndSetSemantics {
                contentDescription = if (place.isEstimate) "Times for ${place.title}, from your time zone" else "Times for ${place.title}"
            },
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
        ) {
            Icon(if (place.isEstimate) Icons.Rounded.Schedule else Icons.Rounded.LocationOn, null, Modifier.size(14.dp), tint = Color.White.copy(alpha = 0.8f))
            Text(place.title, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = gold)

@Composable
private fun End(label: String, moment: PrayerMoment, format: TimeFormat, side: Alignment.Horizontal) {
    Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = side) {
        Label(label)
        Text(moment.kind.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(format.time(moment.at), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
    }
}

/** "in 1:23:45". TalkBack says it in words, to the minute, and only when it is asked. */
@Composable
private fun Countdown(now: State<Instant>, to: Instant, style: TextStyle) {
    val spoken by remember(now, to) { derivedStateOf { spoken(left(now.value, to)) } }
    Ticking(now, to, style, Modifier.clearAndSetSemantics { contentDescription = spoken })
}

@Composable
private fun Ticking(now: State<Instant>, to: Instant, style: TextStyle, modifier: Modifier) =
    Text("in ${countdown(left(now.value, to))}", modifier, style = style.merge(digits), fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)

private fun left(now: Instant, to: Instant) = maxOf(0, Duration.between(now, to).seconds)
internal fun countdown(seconds: Long) = "%d:%02d:%02d".format(java.util.Locale.ROOT, seconds / 3600, seconds % 3600 / 60, seconds % 60)
internal fun spoken(seconds: Long): String {
    fun count(n: Long, unit: String) = "$n $unit${if (n == 1L) "" else "s"}"
    return "in ${count(seconds / 3600, "hour")} ${count(seconds % 3600 / 60, "minute")}"
}

/** The way from this prayer to the next, filled up to now. Drawn anew each second, never composed anew. */
@Composable
private fun TimelineBar(now: State<Instant>, span: PrayerSpan, modifier: Modifier = Modifier) {
    val percent by remember(now, span) { derivedStateOf { (span.progress(now.value) * 100).toInt() } }
    Spacer(
        modifier.fillMaxWidth().height(20.dp)
            .semantics { contentDescription = "Time between prayers"; stateDescription = "$percent percent passed" }
            .drawBehind {
                val bar = 16.dp.toPx()
                val top = (size.height - bar) / 2
                val round = CornerRadius(bar / 2)
                val x = (size.width * span.progress(now.value)).coerceIn(bar / 2, size.width - bar / 2)
                drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(0f, top), Size(size.width, bar), round)
                drawRoundRect(Brush.horizontalGradient(listOf(gold.copy(alpha = 0.65f), gold), endX = x + bar / 2), Offset(0f, top), Size(x + bar / 2, bar), round)
                drawCircle(Color.White, bar / 2, Offset(x, size.height / 2))
            },
    )
}

@Composable
private fun FiveTimes(now: State<Instant>, span: PrayerSpan, place: Place, format: TimeFormat) {
    val today = remember(span, place) { now.value.atZone(ZoneId.systemDefault()).toLocalDate() }
    val times = remember(today, place, ZoneId.systemDefault()) { PrayerTimes.on(today, place).filter { it.kind.isPrayer } }
    val one: @Composable (PrayerMoment, Modifier) -> Unit = { prayer, modifier ->
        val isNext = prayer == span.to
        val base = modifier.clip(RoundedCornerShape(10.dp)).background(if (isNext) Color.White.copy(alpha = 0.2f) else Color.Transparent)
            .alpha(if (prayer.at < span.to.at && !isNext) 0.65f else 1f)
            .semantics(mergeDescendants = true) { if (isNext) stateDescription = "Next" }
        if (largeText) Row(base.padding(horizontal = 10.dp, vertical = 4.dp), Arrangement.SpaceBetween) {
            Text(prayer.kind.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Text(format.bare(prayer.at), style = MaterialTheme.typography.labelMedium.merge(digits))
        } else Column(base.padding(vertical = 7.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
            Text(prayer.kind.title, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1)
            Text(format.bare(prayer.at), style = MaterialTheme.typography.labelMedium.merge(digits), maxLines = 1)
        }
    }
    if (largeText) Column(Modifier.padding(top = 10.dp).heightIn(min = 48.dp)) { for (prayer in times) one(prayer, Modifier.fillMaxWidth()) }
    else Row(Modifier.fillMaxWidth().padding(top = 10.dp)) { for (prayer in times) one(prayer, Modifier.weight(1f)) }
}
