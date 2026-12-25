package com.mujassir.daura.feature.prayer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mujassir.daura.core.data.place.Place
import com.mujassir.daura.core.data.prayer.Hijri
import com.mujassir.daura.core.data.prayer.PrayerMoment
import com.mujassir.daura.core.data.prayer.PrayerSpan
import com.mujassir.daura.core.data.prayer.PrayerTimes
import com.mujassir.daura.core.design.HeroCard
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The top of the Prayer screen: a ring that fills up to the next prayer, with the countdown in it and the day's other
 * prayers in the corners. Those that have passed are dimmed, and the one whose time it is now has a gold name.
 */
@Composable
internal fun PrayerRingCard(place: Place?, modifier: Modifier = Modifier) {
    // The ring keeps its size, so the text can only grow so far.
    TextUpTo(1.2f) {
        HeroCard(modifier, isCentered = true) {
            if (place == null) { Spacer(Modifier.height(276.dp)); return@HeroCard }
            val now = rememberSeconds()
            val format = rememberTimeFormat()
            val span by rememberWhile(now, place, { it: PrayerSpan, time -> time in it }) { PrayerTimes.span(it, place) }
            val day by remember(now) { derivedStateOf { now.value.atZone(ZoneId.systemDefault()).toLocalDate() } }
            val others = remember(day, place, span, ZoneId.systemDefault()) { cornersOf(PrayerTimes.on(day, place), span) }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // Narrower on a small phone, so that it stays clear of the corners.
                val ring = (maxWidth - 80.dp).coerceIn(160.dp, 224.dp)
                Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                    Column(Modifier.padding(horizontal = 60.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
                        Text(
                            remember(day) { Hijri.english(day) }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = gold, maxLines = 1,
                            // Some months have long names.
                            autoSize = TextAutoSize.StepBased(9.sp, MaterialTheme.typography.titleSmall.fontSize),
                        )
                        Where(place)
                    }
                    TextUpTo(1.2f * (ring / 224.dp)) { Ring(now, span, format, ring) }
                }
                Corner(others[0], span, format, Modifier.align(Alignment.TopStart), Alignment.Start)
                Corner(others[1], span, format, Modifier.align(Alignment.TopEnd), Alignment.End)
                Corner(others[2], span, format, Modifier.align(Alignment.BottomStart), Alignment.Start)
                Corner(others[3], span, format, Modifier.align(Alignment.BottomEnd), Alignment.End)
            }
        }
    }
}

/** The phone's text size, but no larger than [largest]. */
@Composable
private fun TextUpTo(largest: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(largest)), content)
}

/** Four of the [day]'s prayers, without the next one, which is in the ring. While that is sunrise, Fajr is left out too. */
internal fun cornersOf(day: List<PrayerMoment>, span: PrayerSpan) = day.filter { it.kind.isPrayer && it.kind != span.to.kind }.takeLast(4)

@Composable
private fun Where(place: Place) = Row(
    Modifier.clearAndSetSemantics { contentDescription = if (place.isEstimate) "Times for ${place.title}, from your time zone" else "Times for ${place.title}" },
    Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
) {
    Icon(if (place.isEstimate) Icons.Rounded.Schedule else Icons.Rounded.LocationOn, null, Modifier.size(14.dp), tint = Color.White.copy(alpha = 0.8f))
    Text(place.title, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Ring(now: State<Instant>, span: PrayerSpan, format: TimeFormat, across: Dp) {
    val spoken by remember(now, span) { derivedStateOf { spoken(left(now.value, span.to.at)) } }
    Box(
        Modifier.size(across)
            .clearAndSetSemantics { contentDescription = "Next is ${span.to.kind.title} at ${format.time(span.to.at)}, $spoken" }
            // Drawn anew each second, never composed anew.
            .drawBehind {
                val line = 15.dp.toPx()
                val dot = 11.5.dp.toPx()
                val radius = (size.width - line) / 2
                val turn = span.progress(now.value) * 360
                val angle = (turn - 90) * PI / 180
                drawCircle(Color.White.copy(alpha = 0.14f), radius, style = Stroke(line))
                drawArc(gold, -90f, turn, false, Offset(line / 2, line / 2), Size(radius * 2, radius * 2), style = Stroke(line, cap = StrokeCap.Round))
                drawCircle(Color.White, dot, Offset(center.x + radius * cos(angle).toFloat(), center.y + radius * sin(angle).toFloat()))
            }
            .padding(horizontal = 27.dp),
        Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Left(now, span.to.at)
            Text("left until", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
            Text(span.to.kind.title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(format.time(span.to.at), style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.85f), maxLines = 1)
        }
    }
}

@Composable
private fun Left(now: State<Instant>, to: Instant) =
    Text(countdown(left(now.value, to)), style = MaterialTheme.typography.headlineMedium.merge(digits), fontWeight = FontWeight.Bold, color = gold, maxLines = 1)

@Composable
private fun Corner(prayer: PrayerMoment, span: PrayerSpan, format: TimeFormat, modifier: Modifier, side: Alignment.Horizontal) {
    val isNow = prayer == span.from
    val passed = prayer.at < span.from.at
    Column(
        modifier.alpha(if (passed) 0.65f else 1f).clearAndSetSemantics {
            contentDescription = "${prayer.kind.title}, ${format.time(prayer.at)}" + if (isNow) ", now" else if (passed) ", passed" else ""
        },
        horizontalAlignment = side,
    ) {
        Text(prayer.kind.title, style = MaterialTheme.typography.labelMedium, color = if (isNow) gold else Color.White.copy(alpha = 0.8f), maxLines = 1)
        Text(format.bare(prayer.at), style = MaterialTheme.typography.titleMedium.merge(digits), fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
