package com.mujassir.daura.feature.today

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import com.mujassir.daura.core.design.DauraHaptics
import com.mujassir.daura.core.design.rememberHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Dragging the cards of a lazy list into a new order. The new order lives here while a card is held, and is handed over
 * once, when it is let go.
 */
@Stable
class Reorder internal constructor(private val list: LazyListState, private val scope: CoroutineScope, private val haptics: DauraHaptics) {
    internal var cards by mutableStateOf<List<TodayCard>>(emptyList())
    internal var onDone: (TodayCard, List<TodayCard>) -> Unit = { _, _ -> }
    private var dragging by mutableStateOf<List<TodayCard>?>(null)
    /** The card in the hand. A tap that ends a drag opens nothing. */
    var held by mutableStateOf<TodayCard?>(null)
        private set
    internal var offset by mutableFloatStateOf(0f)
        private set
    /** The list as it was measured before the last swap. Until it is measured again its places are out of date. */
    private var measured: LazyListLayoutInfo? = null

    /** In the order to show now. */
    val shown: List<TodayCard> get() = dragging ?: cards

    internal fun start(card: TodayCard) {
        dragging = cards
        offset = 0f
        measured = null
        held = card
        haptics.grab()
    }

    internal fun drag(by: Float) { offset += by; swap() }

    private fun swap() {
        val info = list.layoutInfo
        val card = held ?: return
        val order = dragging ?: return
        if (info === measured) return
        val item = info.visibleItemsInfo.firstOrNull { it.key == card.key } ?: return
        val top = item.offset + offset
        val target = info.visibleItemsInfo.firstOrNull { other ->
            val middle = other.offset + other.size / 2f
            TodayCard.of(other.key.toString()) in order && (other.index > item.index && top + item.size > middle || other.index < item.index && top < middle)
        } ?: return
        val from = order.indexOf(card)
        val to = order.indexOf(TodayCard.of(target.key.toString()))
        val place = if (to > from) target.offset + target.size - item.size else target.offset
        offset -= place - item.offset
        measured = info
        // Otherwise the list would scroll along with its first card.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        dragging = order.toMutableList().apply { add(to, removeAt(from)) }
        haptics.tick()
    }

    internal fun end() {
        val card = held ?: return
        val order = dragging ?: return
        scope.launch {
            animate(offset, 0f) { value, _ -> offset = value }
            if (order != cards) { cards = order; onDone(card, order) }
            held = null
            dragging = null
        }
    }

    /** Scrolls while the card is held at an edge. */
    internal suspend fun scrollAtEdges() {
        while (held != null) {
            withFrameNanos {}
            val info = list.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == held?.key } ?: continue
            val top = item.offset + offset
            val bottom = top + item.size
            val edge = (info.viewportEndOffset - info.viewportStartOffset) * 0.08f
            val past = when {
                item.size > info.viewportEndOffset - info.viewportStartOffset - 2 * edge -> 0f
                top < info.viewportStartOffset + edge -> top - info.viewportStartOffset - edge
                bottom > info.viewportEndOffset - edge -> bottom - info.viewportEndOffset + edge
                else -> 0f
            }
            if (past != 0f) drag(list.scrollBy((past * 0.12f).coerceIn(-24f, 24f)))
        }
    }
}

@Composable
fun rememberReorder(list: LazyListState, cards: List<TodayCard>, onDone: (TodayCard, List<TodayCard>) -> Unit): Reorder {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val done by rememberUpdatedState(onDone)
    val reorder = remember(list) { Reorder(list, scope, haptics) }
    // Only when the saved order changes: right after a drop the old one may still come by.
    remember(reorder, cards) { cards.also { reorder.cards = it } }
    reorder.onDone = { card, order -> done(card, order) }
    LaunchedEffect(reorder.held) { if (reorder.held != null) reorder.scrollAtEdges() }
    return reorder
}

/** On a lazy item whose key is the card's: it follows the finger while held, and moves aside for others. */
@Composable
fun LazyItemScope.reorderable(reorder: Reorder, card: TodayCard): Modifier {
    val isHeld = reorder.held == card
    return if (isHeld) Modifier.zIndex(1f).graphicsLayer {
        translationY = reorder.offset
        scaleX = 1.02f
        scaleY = 1.02f
    } else Modifier.animateItem()
}

/** Holding the card picks it up. */
fun Modifier.holdToDrag(reorder: Reorder, card: TodayCard) = pointerInput(reorder, card) {
    detectDragGesturesAfterLongPress({ reorder.start(card) }, reorder::end, reorder::end) { change, by -> change.consume(); reorder.drag(by.y) }
}

/** A handle picks the card up at once. */
fun Modifier.handleToDrag(reorder: Reorder, card: TodayCard) = pointerInput(reorder, card) {
    detectDragGestures({ reorder.start(card) }, reorder::end, reorder::end) { change, by -> change.consume(); reorder.drag(by.y) }
}
