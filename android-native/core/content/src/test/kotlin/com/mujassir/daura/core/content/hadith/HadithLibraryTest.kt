package com.mujassir.daura.core.content.hadith

import android.app.Application
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.content.prayer.SalahLanguage
import com.mujassir.daura.core.data.net.Downloader
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class HadithLibraryTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    /** Two books with three chapters, in the form of the real file. The texts are only for this test. */
    private val bytes = File(context.cacheDir, "books-${System.nanoTime()}.db").also { file ->
        BundledSQLiteDriver().open(file.path).use { db ->
            db.execSQL("CREATE TABLE book(id INTEGER PRIMARY KEY, slug TEXT, en TEXT, ar TEXT, ur TEXT, count INTEGER)")
            db.execSQL("CREATE TABLE chapter(id INTEGER PRIMARY KEY, book INTEGER, number TEXT, en TEXT, ar TEXT, first INTEGER, count INTEGER, span TEXT, data BLOB)")
            db.execSQL("CREATE TABLE place(book INTEGER, label TEXT, hadith INTEGER, PRIMARY KEY(book, label)) WITHOUT ROWID")
            db.execSQL("INSERT INTO book VALUES(1, 'bukhari', 'Sahih al-Bukhari', 'صحيح البخاري', 'صحیح بخاری', 3), (4, 'abudawud', 'Sunan Abi Dawud', 'سنن أبي داود', 'سنن ابوداؤد', 1)")
            fun chapter(id: Int, book: Int, first: Int, count: Int, json: String) = db.prepare("INSERT INTO chapter VALUES(?, ?, '1', 'Chapter', 'كتاب', ?, ?, '1', ?)").use {
                it.bindLong(1, id.toLong()); it.bindLong(2, book.toLong()); it.bindLong(3, first.toLong()); it.bindLong(4, count.toLong())
                it.bindBlob(5, ByteArrayOutputStream().also { out -> XZOutputStream(out, LZMA2Options()).use { xz -> xz.write(json.toByteArray()) } }.toByteArray())
                it.step()
            }
            chapter(1, 1, 1, 2, """[{"n":"1","ar":"الصَّبْرُ","en":"Words about patience","ur":"صبر کے بارے میں","ce":"Heading","k":0},{"n":"2, 3","ar":"وَالسَّفَرُ","en":"Words about journeys","k":0}]""")
            chapter(2, 1, 3, 1, """[{"n":"8a","ar":"العلم","en":"Knowledge, and patience with it","k":0}]""")
            chapter(3, 4, 4, 1, """[{"n":"5","ar":"صبر","en":"Weak words of patience","g":[["Someone","Daif"]],"k":2}]""")
            db.execSQL("INSERT INTO place VALUES(1, '1', 1), (1, '2', 2), (1, '3', 2), (1, '8a', 3), (4, '5', 4)")
        }
    }.readBytes()
    private val sum = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private var status = 200
    private var asked = 0
    private val http = OkHttpClient.Builder().addInterceptor {
        asked++
        Response.Builder().request(it.request()).protocol(Protocol.HTTP_1_1).code(status).message("").body(bytes.toResponseBody()).build()
    }.build()
    private fun library(checksum: String = sum) = HadithLibrary(context, Downloader(http), CoroutineScope(SupervisorJob() + Dispatchers.Default), "https://books.test/books.db", checksum)
    private fun HadithLibrary.wait(until: (HadithLibrary.State) -> Boolean) = runBlocking { withTimeout(20_000) { state.first(until) } }
    private fun HadithLibrary.names(query: String) = runBlocking { find(query).map { it.name } }

    @Test fun `the books are downloaded once, read and searched`() = runBlocking {
        val library = library()
        assertFalse(library.isDownloaded)
        library.prepare(inBackground = true)
        val text = library.wait { it.canSearch }.text!!
        assertEquals(listOf(2, 1), text.books.map { text.chapters(it).size })
        assertEquals(listOf("Bukhari 1", "Bukhari 2, 3"), text.entries(text.chapters[0]).map { it.name })
        assertEquals("Heading", text.entries(text.chapters[0])[0].hadith.ce)
        assertEquals(2, text.chapterOf(3)!!.id)
        // Words, in any spelling and with what is written onto their front.
        assertEquals(setOf("Bukhari 1", "Bukhari 8a", "Abu Dawud 5"), library.names("patience").toSet())
        assertEquals(setOf("Bukhari 1", "Abu Dawud 5"), library.names("صبر").toSet())
        assertEquals(listOf("Bukhari 2, 3"), library.names("السفر"))
        assertEquals(listOf("Bukhari 2, 3"), library.names("journey"))
        assertEquals(listOf("Bukhari 1"), library.names("صبر کے"))
        assertEquals(emptyList<String>(), library.names("patience journeys"))
        assertEquals(emptyList<String>(), library.names("\" OR *"))
        // By its number, in English, Arabic and Urdu.
        for (name in listOf("Bukhari 3", "bukhari:2", "Sahih al-Bukhari 2", "صحیح بخاری 3", "صحيح البخاري 2")) assertEquals(name, listOf("Bukhari 2, 3"), library.names(name))
        assertEquals(listOf("Bukhari 8a"), library.names("Bukhari 8"))
        assertTrue(library.isNamed("Abu Dawud 5"))
        assertFalse(library.isNamed("Bukhari 99") || library.isNamed("patience"))
        // Ask AI gets no weak ones, unless it is asked for by its number.
        assertEquals(setOf("hadith:bukhari:1", "hadith:bukhari:8a"), library.suggest(listOf("patience", "صبر"), "What about patience?").map { it.place }.toSet())
        assertEquals(listOf("hadith:abudawud:5"), library.suggest(emptyList(), "Abu Dawud 5").map { it.place })

        // The next start needs neither the internet nor a new index.
        status = 500
        val again = library()
        assertTrue(again.isDownloaded)
        again.prepare()
        again.wait { it.canSearch }
        assertEquals(1, asked)
    }

    @Test fun `what goes wrong can be tried again`() {
        val wrong = library(checksum = "0")
        wrong.prepare()
        assertNull(wrong.wait { it.error != null }.text)
        assertFalse(wrong.isDownloaded)
        status = 404
        val library = library()
        library.prepare()
        library.wait { it.error != null }
        status = 200
        // The job that failed ends a moment after it said so.
        Thread.sleep(200)
        library.prepare()
        assertNull(library.wait { it.canSearch }.error)
    }

    @Test fun `an index that was interrupted goes on`() {
        val file = File(context.cacheDir, "text-${System.nanoTime()}.db").apply { writeBytes(bytes) }
        val index = File(context.cacheDir, "index-${System.nanoTime()}.db")
        val text = HadithText(file)
        assertTrue(runCatching { HadithIndex.build(text, index) { if (it > 0.5f) error("closed") } }.isFailure)
        assertFalse(HadithIndex.isWhole(index, text))
        HadithIndex.build(text, index) {}
        assertTrue(HadithIndex.isWhole(index, text))
        assertEquals(3, HadithIndex.find(listOf("patience"), index).size)
    }

    @Test fun `a piece of a long hadith is around the words looked for`() {
        val book = HadithBook(1, "bukhari", "Sahih al-Bukhari", "", "", 1)
        val long = "a ".repeat(1000) + "Patience is light " + "b ".repeat(1000)
        val piece = HadithEntry(1, book, FullHadith("1", en = long)).piece(listOf("patience"))
        assertTrue(piece.length < 600 && "Patience is light" in piece)
        val one = HadithEntry(1, book, FullHadith("1", ar = "ع", en = "Short", g = listOf(listOf("Someone", "Sahih"))))
        assertEquals("Short", one.piece(listOf("patience")))
        // Without Urdu the English is shared.
        assertEquals("ع\n\nShort\n\n— Bukhari 1 (Sahih, Someone)", one.shared(SalahLanguage.Urdu))
        assertNotNull(one.place)
        assertFalse(HadithEntry(1, book, FullHadith("Introduction 5")).isAskable)
    }
}
