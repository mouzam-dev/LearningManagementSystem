package com.mujassir.daura.feature.quran

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Where the word being read is, and in which line. */
internal data class ReadPlace(val box: Rect, val line: Int = 0)

/** The box behind the word being read. It glides whole within a line; on another one it fades out and in. */
internal class ReadGloss {
    private val box = Animatable(Rect.Zero, Rect.VectorConverter)
    private val shown = Animatable(0f)
    private var left by mutableStateOf(Rect.Zero)
    private val leaving = Animatable(0f)
    private var line: Int? = null

    suspend fun follow(place: () -> ReadPlace?) = coroutineScope {
        snapshotFlow(place).collect { now ->
            // Started at once, so that a glide takes over the speed of the one before it.
            launch(start = CoroutineStart.UNDISPATCHED) {
                if (now != null && now.line == line) {
                    launch(start = CoroutineStart.UNDISPATCHED) { shown.animateTo(1f, tween(FADE)) }
                    box.animateTo(now.box, spring(dampingRatio = 0.9f, stiffness = 220f))
                } else {
                    if (line != null) {
                        left = box.value
                        leaving.snapTo(shown.value)
                        launch { leaving.animateTo(0f, tween(FADE)) }
                    }
                    line = now?.line
                    shown.snapTo(0f)
                    if (now != null) {
                        box.snapTo(now.box)
                        shown.animateTo(1f, tween(FADE))
                    }
                }
            }
        }
    }

    /** [glow]: how clearly, for it to blink. */
    fun DrawScope.draw(isDark: Boolean, glow: Float) {
        if (leaving.value * glow > 0f) gloss(left, isDark, leaving.value * glow)
        if (shown.value * glow > 0f) gloss(box.value, isDark, shown.value * glow)
    }

    private companion object { const val FADE = 220 }
}

/** [place] may read what changes: the box follows it. */
@Composable
internal fun rememberReadGloss(place: () -> ReadPlace?): ReadGloss {
    val gloss = remember { ReadGloss() }
    val now by rememberUpdatedState(place)
    LaunchedEffect(gloss) { gloss.follow { now() } }
    return gloss
}

private val DEEP = Color(0.05f, 0.27f, 0.16f)
private val WATER = Color(0.28f, 0.69f, 0.53f)
private val MINT = Color(0.80f, 0.98f, 0.88f)

/** A piece of clear glass with a bright rim, as on iOS. */
private fun DrawScope.gloss(box: Rect, isDark: Boolean, alpha: Float) {
    if (box.width <= 1 || box.height <= 1) return
    val unit = box.height / 94
    fun shape(inset: Float) = Path().apply { box.deflate(inset).let { addRoundRect(RoundRect(it, CornerRadius(minOf(it.width / 2, 28 * unit - inset).coerceAtLeast(0f)))) } }
    fun down(vararg stops: Pair<Float, Color>) = Brush.verticalGradient(*stops, startY = box.top, endY = box.bottom)
    fun white(alpha: Float) = Color.White.copy(alpha = alpha)

    // A soft shadow round it, in rings: a blur is not there on older phones.
    for (ring in 1..4) drawPath(shape(-ring * 1.6f * unit), DEEP, (if (isDark) 0.06f else 0.022f) * alpha, Stroke(ring * 2.2f * unit))
    // Almost no colour, so that the letters stay clear.
    val whole = shape(0f)
    drawPath(whole, down(0f to WATER.copy(alpha = if (isDark) 0.067f else 0.058f), 1f to Color(0.15f, 0.47f, 0.30f, if (isDark) 0.08f else 0.058f)), alpha)
    // Light in the glass, which stays where it is while the box glides through it.
    clipPath(shape(2 * unit)) {
        val band = 115 * unit
        val light = white(if (isDark) 0.042f else 0.096f)
        for (step in floor(box.left / band).toInt() - 1..ceil(box.right / band).toInt()) {
            val x = step * band
            val stripe = Path().apply { moveTo(x + band * 0.75f, box.top); lineTo(x + band * 1.75f, box.top); lineTo(x + band, box.bottom); lineTo(x, box.bottom); close() }
            // Across the stripe, so that its sides are soft.
            drawPath(stripe, Brush.linearGradient(listOf(light.copy(alpha = 0f), light, light.copy(alpha = 0f)), Offset(x + band * 0.24f, box.center.y - band * 0.17f), Offset(x + band * 1.18f, box.center.y + band * 0.53f)), alpha)
        }
    }
    // Light gathered at the foot, and the gloss on top.
    drawPath(shape(3 * unit), down(0.60f to MINT.copy(alpha = 0f), 0.97f to MINT.copy(alpha = if (isDark) 0.056f else 0.16f)), alpha)
    drawPath(shape(4 * unit), down(0.04f to white(if (isDark) 0.16f else 0.48f), 0.16f to white(if (isDark) 0.128f else 0.416f), 0.38f to white(0f)), alpha)
    // Its edge: dark within, a bright line round it.
    drawPath(shape(3 * unit), DEEP, 0.025f * alpha, Stroke(4 * unit))
    drawPath(shape(0.5f * unit), if (isDark) WATER else DEEP, 0.16f * alpha, Stroke(maxOf(0.5f * density, unit)))
    drawPath(shape(1.8f * unit), down(0.25f to white(if (isDark) 0.40f else 0.75f), 0.75f to white(if (isDark) 0.14f else 0.35f)), alpha, Stroke(maxOf(0.6f * density, 1.5f * unit)))
}
