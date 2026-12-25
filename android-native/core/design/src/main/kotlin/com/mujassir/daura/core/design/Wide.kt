package com.mujassir.daura.core.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * The sections of the app beside its screens, in a window as wide as a tablet's. A phone, and a narrow window, has the
 * tabs instead and no sidebar.
 */
@Stable
class Sidebar(isOpen: Boolean = true) {
    /** Left open by the person. */
    var isOpen by mutableStateOf(isOpen)
    /** A section's own first screen shows, so there is nothing to go back to. */
    var isAtSection by mutableStateOf(false)
    private var covers by mutableIntStateOf(0)
    val isShown get() = isOpen && covers == 0
    val canOpen get() = !isOpen && covers == 0

    /** While this is on screen nothing else can be opened beside it. */
    @Composable
    fun Covered() = DisposableEffect(this) { covers++; onDispose { covers-- } }

    companion object { val Saver = Saver<Sidebar, Boolean>({ it.isOpen }, { Sidebar(it) }) }
}

/** null where the app has tabs. */
val LocalSidebar = staticCompositionLocalOf<Sidebar?> { null }

/** Whether content spreads out: cards in grids and columns, lists and text in a readable column. */
val isWide: Boolean @Composable get() = LocalSidebar.current != null

/** Takes the whole window, for a lesson or a quiz that would be lost by going elsewhere. */
@Composable
fun WholeWindow() { LocalSidebar.current?.Covered() }

/** What a top bar starts with: the sidebar, if it is hidden, and the way back. */
@Composable
fun NavigationButtons(onBack: (() -> Unit)?) {
    val sidebar = LocalSidebar.current
    Row {
        if (sidebar?.canOpen == true) IconButton({ sidebar.isOpen = true }) { Icon(Icons.AutoMirrored.Rounded.ViewSidebar, "Show Sidebar") }
        if (onBack != null && sidebar?.isAtSection != true) BackButton(onBack)
    }
}

/** The widest a list or text gets, so that its lines stay easy to follow. */
val ReadableWidth = 760.dp
/** The widest a page of cards gets. */
val CardsWidth = 1180.dp

/** The space at the sides of a screen of cards. */
val screenEdge: Dp @Composable get() = if (isWide) 28.dp else 16.dp

/** What [DauraScreen] adds at each side to keep to a column. Zero on a phone. */
val PaddingValues.side: Dp get() = calculateStartPadding(LayoutDirection.Ltr)

internal class Margins(private val base: PaddingValues, private val margin: Dp) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = base.calculateLeftPadding(layoutDirection) + margin
    override fun calculateRightPadding(layoutDirection: LayoutDirection) = base.calculateRightPadding(layoutDirection) + margin
    override fun calculateTopPadding() = base.calculateTopPadding()
    override fun calculateBottomPadding() = base.calculateBottomPadding()
}

/** As many cards beside each other as fit when each is at least [min] wide, all of the same width, and as tall as the tallest beside them. */
@Composable
fun <T> CardGrid(items: List<T>, min: Dp, modifier: Modifier = Modifier, gap: Dp = 12.dp, card: @Composable (T) -> Unit) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val across = ((maxWidth + gap) / (min + gap)).toInt().coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        for (line in items.chunked(across)) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(gap)) {
            for (one in line) Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) { card(one) }
            repeat(across - line.size) { Box(Modifier.weight(1f)) }
        }
    }
}
