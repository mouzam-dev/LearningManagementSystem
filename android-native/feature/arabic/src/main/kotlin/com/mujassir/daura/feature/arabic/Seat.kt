package com.mujassir.daura.feature.arabic

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Man
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Woman
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.content.arabic.ArabicPart
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.feature.arabic.Practice.Phase
import kotlin.math.PI
import kotlin.math.sin

/**
 * Someone in the dialogue; [part] null is the app. Rings follow their voice while the microphone is open; waves go out
 * while the app speaks. Hidden from TalkBack, as the words under it say the same.
 */
@Composable
internal fun Seat(practice: Practice, state: Practice.State, part: ArabicPart?, isAlone: Boolean, size: Dp = 64.dp, named: Boolean = true) {
    val speaker = practice.speaker(state)
    val isTheirs = part != null && (speaker == part || speaker == ArabicPart.Everyone)
    val isListening = state.phase == Phase.Listening && isTheirs && (state.isHearing || !state.hasMicrophone)
    // The app says this one's line, for them to hear first, or its own.
    val isSpeaking = state.phase == Phase.Speaking && speaker == part
    val isHeard = state.phase == Phase.Heard && isTheirs
    val isActive = isListening || isSpeaking || isHeard
    val tint = Daura.colors.of(part)
    val levels = practice.levels.collectAsStateWithLifecycle()
    val still = isStill()
    val seconds = if ((isListening || isSpeaking) && !still) rememberInfiniteTransition(label = "seat").animateFloat(0f, LOOP, infiniteRepeatable(tween((LOOP * 1000).toInt(), easing = LinearEasing)), label = "time")
    else remember { mutableFloatStateOf(0f) }
    val character = practice.line(part, state.index)
    Column(Modifier.scale(if (isActive || isAlone) 1f else 0.88f).clearAndSetSemantics {}, Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
        // Drawn from the levels, so that nothing is laid out again 25 times a second.
        Box(Modifier.size(if (named) size + BARS * 2 else size, size * 1.3f).drawBehind {
            val radius = size.toPx() / 2
            val at = seconds.value
            if (isListening) {
                val level = levels.value.lastOrNull() ?: 0f
                // Breathes in silence, to show that it is listening, and grows with the voice.
                val breath = if (still) 0f else (sin(at * 3) + 1) / 2 * 0.1f
                drawCircle(tint.copy(alpha = 0.14f), radius * (1.12f + breath + level * 0.45f))
                drawCircle(tint.copy(alpha = 0.24f), radius * (1.05f + breath / 2 + level * 0.22f))
            } else if (isSpeaking && !still) for (ring in 0..1) {
                val step = (at / (LOOP / 42) + ring / 2f) % 1f
                drawCircle(tint.copy(alpha = 0.5f * (1 - step)), radius * (1 + step * 0.55f), style = Stroke(3.dp.toPx()))
            }
            if (named && (isListening || isSpeaking)) bars(tint, radius) { bar ->
                if (isListening) levels.value.let { it.getOrNull(it.size - 1 - bar * 3) ?: 0f }
                else if (still) 0.4f else (sin(at * 9 - bar * 1.1f) + 1) / 2 * (0.9f - bar * 0.13f)
            }
        }, Alignment.Center) {
            Box(Modifier.size(size).background(if (isActive) tint else Daura.colors.muted.copy(alpha = 0.55f), CircleShape), Alignment.Center) {
                val icon = if (isHeard) Icons.Rounded.Check else if (isListening) Icons.Rounded.Mic else if (isSpeaking) Icons.AutoMirrored.Rounded.VolumeUp
                    else when (part ?: character?.part) { ArabicPart.Male -> Icons.Rounded.Man; ArabicPart.Female -> Icons.Rounded.Woman; else -> Icons.Rounded.Person }
                Icon(icon, null, Modifier.size(size * 0.55f), tint = Daura.colors.onTint)
            }
        }
        if (named) {
            val color = if (isActive) tint else Daura.colors.muted
            if (practice.way != PracticeWay.Myself) character?.who?.let { ArabicLabel(it, size = 18.sp, color = color) }
            val role = if (practice.way.isShared) part?.title else if (part == null) null else "Me"
            if (role != null) Text(role, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = color, textAlign = TextAlign.Center)
        }
    }
}

/** On both sides of the circle: the last moments of the voice, or the app's voice as moving bars. */
private fun DrawScope.bars(tint: Color, radius: Float, value: (Int) -> Float) {
    val width = 4.dp.toPx()
    for (bar in 0 until 5) {
        val height = 5.dp.toPx() + radius * 1.1f * value(bar)
        val far = radius + 12.dp.toPx() + bar * 7.dp.toPx()
        for (x in listOf(center.x + far, center.x - far - width)) drawRoundRect(tint.copy(alpha = 0.85f - bar * 0.13f), Offset(x, center.y - height / 2), Size(width, height), CornerRadius(width / 2))
    }
}

private val BARS = 45.dp
/** Seconds after which every movement is back at its start. */
private const val LOOP = (20 * PI).toFloat()

/** Whether the phone's "Remove animations" is on. */
@Composable
private fun isStill(): Boolean {
    val context = LocalContext.current
    return remember(context) { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}
