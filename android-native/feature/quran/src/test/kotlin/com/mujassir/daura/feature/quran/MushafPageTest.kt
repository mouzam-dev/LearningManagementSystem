package com.mujassir.daura.feature.quran

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.quran.MushafKind
import com.mujassir.daura.core.content.quran.MushafLine
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.design.DauraColors
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Lays out pages with the real fonts. They are also saved as pictures in the folder DAURA_PAGES, when that is set, to look at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class MushafPageTest {
    private val files = ContentFiles(ApplicationProvider.getApplicationContext())
    private val content = QuranContent(files, CoroutineScope(Dispatchers.Default))
    private val faces = MushafFaces(files.typeface(ContentFiles.INDOPAK), files.typeface(ContentFiles.HAFS))

    private fun ink(kind: MushafKind, page: Int, own: Typeface? = null) = runBlocking {
        PageInk.of(content.layout(kind), page, content.text(), if (kind.isIndoPak) null else content.madinah(), MushafFaces(faces.indoPak, faces.hafs, own))
    }

    @Test fun `every page fits, and its words are those of the layout`() = runBlocking {
        for (kind in MushafKind.entries) {
            val layout = content.layout(kind)
            for (page in listOf(1, 2, 3, 50, 77, 293, 529, 548, 604, 610).filter { it <= layout.pages }) for ((width, height) in listOf(1080f to 1900f, 960f to 1500f, 1080f to 2300f)) {
                val ink = ink(kind, page)
                val geometry = PageGeometry(ink, width, height, 3f)
                val name = "${kind.key} $page $width"
                assertEquals(name, layout.lines(page).size, ink.lines.size)
                layout.lines(page).forEachIndexed { index, line ->
                    val cells = geometry.cells.filter { it.line == index }
                    val gone = setOf(3487, 23788, 34313).takeIf { kind == MushafKind.Madinah }.orEmpty()
                    assertEquals(name, line.words.filter { it !in gone }, cells.map { it.word.id })
                    if (line.kind != MushafLine.Kind.Ayah) return@forEachIndexed
                    // From right to left without touching, inside the frame.
                    cells.zipWithNext { a, b -> assertTrue(name, b.right < a.left) }
                    assertTrue(name, cells.first().right <= geometry.inner.right - 23.9f && cells.last().left >= geometry.inner.left + 23.9f)
                    if (!line.centered && cells.size > 1) {
                        assertEquals(name, geometry.inner.right - 24, cells.first().right, 0.5f)
                        assertEquals(name, geometry.inner.left + 24, cells.last().left, 0.5f)
                    }
                }
                assertTrue(name, geometry.size <= geometry.lineHeight * 0.62f + 0.01f)
            }
        }
    }

    @Test fun `touches find words`() {
        val geometry = PageGeometry(ink(MushafKind.Fifteen, 3), 1080f, 1900f, 3f)
        for (cell in geometry.cells) assertEquals(cell.word.id, geometry.wordAt(geometry.box(cell).center)?.id)
        assertNull(geometry.wordAt(Offset(10f, 600f)))
        assertNull(geometry.wordAt(Offset(540f, 20f)))
        // One band on each line, with no gaps.
        val verse = geometry.ink.verses[1]
        assertEquals(geometry.cells.filter { it.word.verse == verse }.map { it.line }.distinct().size, geometry.bands(verse).size)
    }

    @Test fun `draws`() {
        val folder = System.getenv("DAURA_PAGES")
        val colors = DauraColors(
            green = Color(0xFF1F6438), greenDeep = Color(0xFF133C29), gold = Color(0xFFA2761C), goldDeep = Color(0xFF835D18), tip = Color(0xFFCC8700), ink = Color(0xFF232930),
            canvas = Color(0xFFF6F4EF), card = Color.White, line = Color(0xFFE2DCCF), stripe = Color(0xFFEFECE5), muted = Color(0xFF6A6C70), red = Color.Red, heroTop = Color.Green, isDark = false,
        )
        val shown = listOf(MushafKind.Madinah to 1, MushafKind.Madinah to 50, MushafKind.Madinah to 604, MushafKind.Fifteen to 1, MushafKind.Fifteen to 3, MushafKind.Fifteen to 293, MushafKind.Sixteen to 548, MushafKind.Sixteen to 45)
        for ((kind, page) in shown) for (own in listOf(false, true)) {
            val file = folder?.let { File("$it/p$page.ttf") }?.takeIf { own && kind == MushafKind.Madinah && it.exists() }
            if (own && file == null) continue
            val geometry = PageGeometry(ink(kind, page, file?.let { Typeface.Builder(it).build() }), 1080f, 1900f, 2.625f)
            val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
            CanvasDrawScope().draw(Density(2.625f), LayoutDirection.Ltr, Canvas(bitmap.asImageBitmap()), Size(1080f, 1900f)) {
                drawRect(colors.card)
                val word = geometry.cells[7].word
                drawMarks(geometry, PageMarks(word.verse, word.id), colors)
                drawPage(geometry, PagePaints(geometry), setOf(word.verse), colors)
            }
            assertTrue(bitmap.getPixel(540, 0) != 0)
            if (folder != null) File(folder, "${kind.key}-$page${if (own) "-own" else ""}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }
}
