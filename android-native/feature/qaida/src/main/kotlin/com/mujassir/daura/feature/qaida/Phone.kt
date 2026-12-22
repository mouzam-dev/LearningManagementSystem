package com.mujassir.daura.feature.qaida

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.recitemodel.ReciteModel

/** The screen does not go dark while [on]. */
@Composable
internal fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}

/** When the app is left. Turning the phone is not leaving. */
@Composable
internal fun OnLeaving(leave: () -> Unit) {
    val activity = LocalActivity.current
    val now by rememberUpdatedState(leave)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (activity?.isChangingConfigurations != true) now() }
}

/** A microphone with rings going out from it, or how the try went. It stands still when animations are turned off. */
@Composable
internal fun ListeningSign(size: Dp, sign: ImageVector? = null, color: Color = Daura.colors.gold) = Box(Modifier.size(size * 1.9f), Alignment.Center) {
    if (sign == null) {
        val pulse by rememberInfiniteTransition(label = "listening").animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "ring")
        Canvas(Modifier.fillMaxSize()) {
            for (ring in 0 until 3) {
                val at = (pulse + ring / 3f) % 1f
                drawCircle(color.copy(alpha = 0.45f * (1 - at)), radius = size.toPx() / 2 * (0.9f + 0.9f * at), style = Stroke(3.dp.toPx()))
            }
        }
    }
    Box(Modifier.size(size).background(color, CircleShape), Alignment.Center) { Icon(sign ?: Icons.Rounded.Mic, null, Modifier.size(size * 0.5f), tint = Color.White) }
}

/** Offers the speech checker while it is not on the phone. Nothing once it is. */
@Composable
internal fun CheckerDownload(state: ReciteModel.State, size: String, modifier: Modifier = Modifier, onDownload: () -> Unit) {
    if (state.ready) return
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        val progress = state.progress
        if (progress != null) {
            Note("Downloading the speech checker… ${(progress * 100).toInt()}%")
            LinearProgressIndicator({ progress }, Modifier.size(240.dp, 6.dp), color = Daura.colors.gold, trackColor = Daura.colors.line, drawStopIndicator = {})
        } else OutlinedButton(onDownload) { Text("Download speech checker ($size)") }
        state.error?.let { Text(it, Modifier.liveText(), color = Daura.colors.red) }
    }
}
