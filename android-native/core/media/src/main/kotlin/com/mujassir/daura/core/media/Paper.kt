package com.mujassir.daura.core.media

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

// What reports and videos are drawn with. They look the same on every phone and in every theme: light, and in points.

/** The colours on paper, always those of the light theme. */
object PaperColors {
    val green = Color(0xFF1F6438)
    val gold = Color(0xFFA2761C)
    val goldDeep = Color(0xFF835D18)
    val red = Color(0xFFC62828)
    val gray = Color(0xFF8E8E93)
    val ink = Color(0xFF000000)
    val soft = Color(0xFF6A6C70)

    /** 90% or more is green, 60% or more gold, below that red. */
    fun score(score: Double) = if (score >= 0.9) green else if (score >= 0.6) goldDeep else red
}

/**
 * Text that is laid out once, so that its height is known before it is drawn. It becomes smaller, down to [smallest] of its size,
 * to fit in [lines].
 */
class PaperText(
    text: CharSequence, size: Float, width: Float, color: Color = PaperColors.ink, bold: Boolean = false, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
    lines: Int = 1, smallest: Float = 0.6f, face: Typeface = Typeface.DEFAULT, rightToLeft: Boolean = false,
) {
    val layout: StaticLayout
    val height: Float get() = layout.height.toFloat()
    /** Of the widest line. */
    val width: Float get() = (0 until layout.lineCount).maxOfOrNull(layout::getLineWidth) ?: 0f

    init {
        fun made(size: Float, most: Int) = StaticLayout.Builder.obtain(text, 0, text.length, TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = size
            this.color = color.toArgb()
            typeface = if (bold && face == Typeface.DEFAULT) Typeface.create(Typeface.DEFAULT, 700, false) else face
        }, width.toInt().coerceAtLeast(1)).setAlignment(align).setIncludePad(face != Typeface.DEFAULT)
            .setTextDirection(if (rightToLeft) TextDirectionHeuristics.RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setMaxLines(most).setEllipsize(TextUtils.TruncateAt.END).build()
        var now = size
        while (now > size * smallest && made(now, Int.MAX_VALUE).lineCount > lines) now *= 0.93f
        layout = made(now, lines)
    }

    fun draw(canvas: Canvas, x: Float, y: Float) {
        val saved = canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restoreToCount(saved)
    }
}

/** Draws text and gives the place under it. */
fun Canvas.text(
    text: CharSequence, x: Float, y: Float, size: Float, width: Float, color: Color = PaperColors.ink, bold: Boolean = false,
    align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL, lines: Int = 1, face: Typeface = Typeface.DEFAULT, rightToLeft: Boolean = false,
): Float = PaperText(text, size, width, color, bold, align, lines, face = face, rightToLeft = rightToLeft).run { draw(this@text, x, y); y + height }

private fun fill(color: Color) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb() }
private fun line(color: Color, width: Float) = fill(color).apply { style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND }

fun Canvas.box(area: RectF, round: Float, color: Color) = drawRoundRect(area, round, round, fill(color))
/** The line lies inside [area]. */
fun Canvas.frame(area: RectF, round: Float, color: Color, width: Float) =
    drawRoundRect(RectF(area).apply { inset(width / 2, width / 2) }, round - width / 2, round - width / 2, line(color, width))
fun Canvas.dot(x: Float, y: Float, radius: Float, color: Color) = drawCircle(x, y, radius, fill(color))

/** A ring filled to [value], with [label] in it. */
fun Canvas.scoreRing(value: Double, label: String, area: RectF, width: Float, size: Float) {
    val color = PaperColors.score(value)
    val ring = RectF(area).apply { inset(width / 2, width / 2) }
    drawArc(ring, 0f, 360f, false, line(color.copy(alpha = 0.18f), width))
    drawArc(ring, -90f, (360 * value.coerceIn(0.0, 1.0)).toFloat(), false, line(color, width))
    val text = PaperText(label, size, area.width(), color, bold = true, align = Layout.Alignment.ALIGN_CENTER)
    text.draw(this, area.left, area.centerY() - text.height / 2)
}

/** Three stars, filled from the left: 90% fills two and most of the third. */
fun Canvas.stars(score: Double, x: Float, y: Float, size: Float) = repeat(3) { star ->
    val left = x + star * (size + 2)
    val shape = starShape(left + size / 2, y + size / 2, size / 2)
    drawPath(shape, line(PaperColors.gray, 1f))
    val part = (score * 3 - star).coerceIn(0.0, 1.0).toFloat()
    if (part > 0) {
        val saved = save()
        clipRect(left, y - 1, left + size * part, y + size + 1)
        drawPath(shape, fill(PaperColors.gold))
        restoreToCount(saved)
    }
}

private fun starShape(x: Float, y: Float, radius: Float) = android.graphics.Path().apply {
    for (point in 0 until 10) {
        val far = if (point % 2 == 0) radius else radius * 0.42f
        val angle = Math.toRadians(-90.0 + point * 36)
        val px = x + far * Math.cos(angle).toFloat()
        val py = y + far * Math.sin(angle).toFloat()
        if (point == 0) moveTo(px, py) else lineTo(px, py)
    }
    close()
}
