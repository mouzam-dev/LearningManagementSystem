package com.mujassir.daura.core.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/** The few touches the app uses. The phone's own vibration settings are followed. */
class DauraHaptics(private val feedback: HapticFeedback) {
    /** A choice was made, or a page turned. */
    fun tick() = feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
    /** Something went well: a prayer ticked, a lesson passed, the Qibla met. */
    fun success() = feedback.performHapticFeedback(HapticFeedbackType.Confirm)
    fun reject() = feedback.performHapticFeedback(HapticFeedbackType.Reject)
    fun grab() = feedback.performHapticFeedback(HapticFeedbackType.LongPress)
}

@Composable
fun rememberHaptics(): DauraHaptics {
    val feedback = LocalHapticFeedback.current
    return remember(feedback) { DauraHaptics(feedback) }
}
