package com.mujassir.daura.core.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import java.io.File
import kotlin.math.ceil
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** A piece of a report that stays together on one page. It is [Reports.INNER] points wide. */
class ReportBlock(val height: Float, val draw: (Canvas) -> Unit)

/** Writes a report as one long picture or as A4 pages. Sizes are in points, as on paper. */
object Reports {
    const val WIDTH = 595
    const val HEIGHT = 842
    const val MARGIN = 36
    const val INNER = WIDTH - 2 * MARGIN
    private const val FOOTER = 24f

    enum class Format(val extension: String, val type: String) {
        /** One picture, as long as it needs to be. */
        Picture("png", "image/png"),
        Pdf("pdf", "application/pdf"),
    }

    /** Which blocks go on which page. A block taller than a page has one to itself. */
    internal fun pages(blocks: List<ReportBlock>): List<List<ReportBlock>> {
        val room = HEIGHT - 2 * MARGIN - FOOTER
        val pages = mutableListOf(mutableListOf<ReportBlock>())
        var used = 0f
        for (block in blocks) {
            if (used + block.height > room && pages.last().isNotEmpty()) { pages += mutableListOf<ReportBlock>(); used = 0f }
            pages.last() += block
            used += block.height
        }
        return pages
    }

    /** [footer]: at the bottom of each page, 24 points high, given the page and how many there are. */
    suspend fun write(blocks: List<ReportBlock>, format: Format, folder: File, name: String, footer: (Canvas, page: Int, pages: Int) -> Unit): File =
        withContext(Dispatchers.Default) {
            whole(File(folder, "$name.${format.extension}")) { part ->
                if (format == Format.Pdf) pdf(pages(blocks), part, footer) else picture(blocks, part, footer)
            }
        }

    private fun picture(blocks: List<ReportBlock>, file: File, footer: (Canvas, Int, Int) -> Unit) {
        val height = blocks.sumOf { it.height.toDouble() }.toFloat() + 2 * MARGIN + FOOTER
        // Sharp, but no taller than phones and chats can show.
        val scale = min(3f, 15_000 / height)
        val bitmap = Bitmap.createBitmap((WIDTH * scale).toInt(), ceil(height * scale).toInt(), Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            canvas.scale(scale, scale)
            draw(canvas, blocks)
            canvas.translate(MARGIN.toFloat(), height - MARGIN - FOOTER)
            footer(canvas, 1, 1)
            file.outputStream().buffered().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally { bitmap.recycle() }
    }

    private suspend fun pdf(pages: List<List<ReportBlock>>, file: File, footer: (Canvas, Int, Int) -> Unit) {
        val document = PdfDocument()
        try {
            pages.forEachIndexed { index, blocks ->
                currentCoroutineContext().ensureActive()
                val page = document.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, index + 1).create())
                draw(page.canvas, blocks)
                page.canvas.translate(MARGIN.toFloat(), HEIGHT - MARGIN - FOOTER)
                footer(page.canvas, index + 1, pages.size)
                document.finishPage(page)
            }
            file.outputStream().buffered().use(document::writeTo)
        } finally { document.close() }
    }

    private fun draw(canvas: Canvas, blocks: List<ReportBlock>) {
        var top = MARGIN.toFloat()
        for (block in blocks) {
            val saved = canvas.save()
            canvas.translate(MARGIN.toFloat(), top)
            block.draw(canvas)
            canvas.restoreToCount(saved)
            top += block.height
        }
    }
}
