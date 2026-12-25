package com.mujassir.daura.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextPainter
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.nastaliq
import kotlin.math.ceil

/** Pictures for what a widget cannot draw. All are white and get their colour from the widget, for light and dark. */
internal object Drawings {
    private fun paint(width: Float = 0f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        if (width > 0) { style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND }
    }

    private inline fun square(size: Int, draw: Canvas.(Float) -> Unit) =
        Bitmap.createBitmap(size.coerceAtLeast(1), size.coerceAtLeast(1), Bitmap.Config.ARGB_8888).also { Canvas(it).draw(size.toFloat()) }

    /** Part of a ring, clockwise from the top. */
    fun ring(size: Int, part: Float) = square(size) { s ->
        val line = s * 0.11f
        drawArc(line / 2, line / 2, s - line / 2, s - line / 2, -90f, 360 * part, false, paint(line))
    }

    /** A circle with a mark for each eighth and N at the top. */
    fun dial(size: Int) = square(size) { s ->
        val center = s / 2
        val letter = paint().apply { textSize = s * 0.17f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
        drawText("N", center, s * 0.16f, letter)
        val line = paint(s * 0.02f)
        val radius = s * 0.4f
        // Open at the top, for the letter.
        drawArc(center - radius, center - radius, center + radius, center + radius, -90f + 22, 316f, false, line)
        for (eighth in 1..7) {
            save()
            rotate(eighth * 45f, center, center)
            drawLine(center, center - radius, center, center - radius * (if (eighth % 2 == 0) 0.84f else 0.91f), line)
            restore()
        }
    }

    fun arrow(size: Int, degrees: Float) = square(size) { s ->
        val center = s / 2
        rotate(degrees, center, center)
        drawPath(Path().apply {
            moveTo(center, s * 0.22f)
            lineTo(s * 0.655f, s * 0.68f)
            lineTo(center, s * 0.6f)
            lineTo(s * 0.345f, s * 0.68f)
            close()
        }, paint())
    }

    /** [text] in the app's font, in the largest size up to [largest] that fits into [width] and [height]. */
    fun arabic(context: Context, text: String, font: ArabicFont, width: Dp, height: Dp, largest: Int): Bitmap {
        val density = Density(context.resources.displayMetrics.density)
        val measurer = TextMeasurer(createFontFamilyResolver(context), density, LayoutDirection.Rtl)
        val space = with(density) { Constraints(maxWidth = width.roundToPx().coerceAtLeast(1)) }
        val room = with(density) { height.toPx() }
        lateinit var layout: TextLayoutResult
        var size = largest
        while (true) {
            layout = measurer.measure(
                font.styled(text, size.sp, context.assets),
                TextStyle(
                    Color.White, size.sp, textAlign = TextAlign.Center, textDirection = TextDirection.Rtl, localeList = LocaleList("ar"),
                    lineHeight = (size * (if (font == ArabicFont.IndoPak) 2f else 1.7f)).sp, platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                constraints = space,
            )
            if (layout.size.height <= room && !layout.didOverflowWidth || size <= SMALLEST) break
            size -= 2
        }
        return picture(layout)
    }

    /**
     * Urdu in the app's Nastaliq, for the same reason: in the largest size up to [largest] sp that fits into [width] and
     * [height], and it grows with the phone's text size. [lines]: no more than these.
     */
    fun urdu(context: Context, text: String, width: Dp, height: Dp, largest: Int, weight: FontWeight, align: TextAlign, lines: Int = Int.MAX_VALUE): Bitmap {
        val density = Density(context.resources.displayMetrics.density)
        val measurer = TextMeasurer(createFontFamilyResolver(context), density, LayoutDirection.Rtl)
        val space = with(density) { Constraints(maxWidth = width.roundToPx().coerceAtLeast(1)) }
        val room = with(density) { height.toPx() }
        lateinit var layout: TextLayoutResult
        var size = largest * context.resources.configuration.fontScale
        while (true) {
            layout = measurer.measure(
                text,
                TextStyle(
                    Color.White, size.sp, weight, fontFamily = nastaliq(context.assets), textAlign = align, textDirection = TextDirection.Rtl, localeList = LocaleList("ur"),
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                constraints = space,
            )
            if (layout.size.height <= room && layout.lineCount <= lines && !layout.didOverflowWidth || size <= SMALLEST_URDU) break
            size -= 0.5f
        }
        return picture(layout)
    }

    private fun picture(layout: TextLayoutResult): Bitmap {
        val picture = Bitmap.createBitmap(layout.size.width.coerceAtLeast(1), ceil(layout.size.height.toFloat()).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        TextPainter.paint(ComposeCanvas(Canvas(picture)), layout)
        return picture
    }

    /** In sp. [width] and [height] in dp. Never below what is 10 sp without enlarged text. */
    fun fitting(text: String, largest: Int, fontScale: Float, width: Float, height: Float): TextUnit {
        var size = largest.toFloat()
        val smallest = 10 / fontScale.coerceAtLeast(1f)
        while (size > smallest) {
            // Ten times as large, so that rounding does not matter. Bold is wider: a little room is left for it.
            val paint = TextPaint().apply { textSize = size * fontScale * 10; typeface = Typeface.create(Typeface.DEFAULT, 500, false) }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, (width * 9.7f).toInt().coerceAtLeast(1)).build()
            val longest = text.split(' ').maxOf(paint::measureText)
            if (layout.height <= height * 10 && longest <= width * 9.5f) break
            size -= 0.5f
        }
        return size.sp
    }

    private const val SMALLEST = 14
    private const val SMALLEST_URDU = 8
}
