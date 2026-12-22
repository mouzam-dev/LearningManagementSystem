package com.mujassir.daura.feature.qaida

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaMark
import kotlin.math.abs
import kotlin.math.roundToInt

/** The smallest box that holds the point, which is in pixels of the book's pictures. */
internal fun markAt(marks: List<QaidaMark>, x: Float, y: Float): QaidaMark? = marks
    .flatMap { mark -> mark.boxes.map { mark to it } }
    .filter { (_, box) -> x >= box[0] && x <= box[2] && y >= box[1] && y <= box[3] }
    .minByOrNull { (_, box) -> (box[2] - box[0]).toLong() * (box[3] - box[1]) }?.first

/** A page of the book. Its letters and lines can be tapped, and [active] is highlighted. White in both themes, as printed. */
@Composable
internal fun PageCanvas(page: Int, marks: List<QaidaMark>, active: QaidaMark?, modifier: Modifier = Modifier, action: String = "Listen", onTap: (QaidaMark) -> Unit) {
    val content = rememberContent()
    val picture by produceState(content.pageNow(page), page) { value = content.page(page) }
    val tap by rememberUpdatedState(onTap)
    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(QaidaBook.WIDTH / QaidaBook.HEIGHT.toFloat()), Alignment.Center) {
        val width = constraints.maxWidth
        val scale = width / QaidaBook.WIDTH.toFloat()
        val image = remember(picture) { picture?.asImageBitmap() }
        if (image == null) CircularProgressIndicator()
        Box(Modifier.fillMaxSize().drawBehind {
            if (image == null) return@drawBehind
            drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium)
            for (box in active?.boxes.orEmpty()) drawRoundRect(
                HIGHLIGHT, Offset(box[0] * scale, box[1] * scale), Size((box[2] - box[0]) * scale, (box[3] - box[1]) * scale), CornerRadius(6.dp.toPx()), blendMode = BlendMode.Multiply)
        }.pointerInput(marks, scale) { detectTapGestures { at -> markAt(marks, at.x / scale, at.y / scale)?.let { tap(it) } } }.semantics { isTraversalGroup = true }) {
            // For TalkBack: a button on each letter and line, in the order of the book.
            marks.forEachIndexed { index, mark ->
                val box = mark.boxes.firstOrNull() ?: return@forEachIndexed
                val density = androidx.compose.ui.platform.LocalDensity.current
                with(density) {
                    Box(Modifier.offset { IntOffset((box[0] * scale).roundToInt(), (box[1] * scale).roundToInt()) }.size(((box[2] - box[0]) * scale).toDp(), ((box[3] - box[1]) * scale).toDp()).semantics {
                        contentDescription = "$action: ${mark.title}"
                        role = Role.Button
                        selected = mark == active
                        traversalIndex = index.toFloat()
                        onClick { tap(mark); true }
                    })
                }
            }
        }
    }
}

private val HIGHLIGHT = Color(0.99f, 0.83f, 0.30f)

/** How far a page is enlarged and moved. */
@Stable
internal class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var x by mutableFloatStateOf(0f)
        private set
    var y by mutableFloatStateOf(0f)
        private set
    val isZoomed get() = scale > 1f

    fun reset() { scale = 1f; x = 0f; y = 0f }

    fun zoom(by: Float, center: Offset, view: IntSize) {
        val next = (scale * by).coerceIn(1f, MOST)
        // The point between the fingers stays where it is.
        x = center.x - (center.x - x) * next / scale
        y = center.y - (center.y - y) * next / scale
        scale = next
        move(Offset.Zero, view)
    }

    /** Moves within its edges, and gives what was left over. */
    fun move(by: Offset, view: IntSize): Offset {
        val wantedX = x + by.x
        val wantedY = y + by.y
        x = wantedX.coerceIn(view.width * (1 - scale), 0f)
        y = wantedY.coerceIn(view.height * (1 - scale), 0f)
        return Offset(wantedX - x, wantedY - y)
    }

    private companion object { const val MOST = 4f }
}

/**
 * Pinch to zoom around a page that scrolls. While it is enlarged a finger moves the page, and dragging well past its side
 * turns it: [onTurn] gets +1 for the next page, which lies to the left in an Arabic book, and -1 for the one before.
 */
@Composable
internal fun Zoomable(zoom: ZoomState, scroll: ScrollState, modifier: Modifier = Modifier, onTurn: (Int) -> Unit, content: @Composable () -> Unit) {
    val turn by rememberUpdatedState(onTurn)
    Box(modifier.clipToBounds().pointerInput(zoom, scroll) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var moving = false
            var travelled = Offset.Zero
            var beyond = 0f
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val fingers = event.changes.count { it.pressed }
                if (fingers == 0) { if (moving) event.changes.forEach { it.consume() }; break }
                val pan = event.calculatePan()
                if (fingers > 1) {
                    moving = true
                    beyond = 0f
                    zoom.zoom(event.calculateZoom(), event.calculateCentroid(useCurrent = false), size)
                } else if (zoom.isZoomed) {
                    travelled += pan
                    if (travelled.getDistance() > viewConfiguration.touchSlop) moving = true
                } else if (!moving) continue
                if (!moving) continue
                val rest = zoom.move(pan, size)
                scroll.dispatchRawDelta(-rest.y / zoom.scale)
                if (fingers == 1 && abs(travelled.x) > abs(travelled.y)) {
                    beyond += rest.x
                    if (abs(beyond) > TURN.toPx()) { turn(if (beyond > 0) 1 else -1); beyond = Float.NEGATIVE_INFINITY; event.changes.forEach { it.consume() }; break }
                }
                event.changes.forEach { it.consume() }
            }
        }
    }) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            scaleX = zoom.scale
            scaleY = zoom.scale
            translationX = zoom.x
            translationY = zoom.y
            transformOrigin = TransformOrigin(0f, 0f)
        }) { content() }
    }
}

private val TURN = 90.dp
