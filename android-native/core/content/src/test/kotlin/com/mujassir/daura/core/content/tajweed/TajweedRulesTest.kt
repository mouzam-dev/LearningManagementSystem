package com.mujassir.daura.core.content.tajweed

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.quran.QuranContent
import java.io.File
import java.security.MessageDigest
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class TajweedRulesTest {
    private val files = ContentFiles(ApplicationProvider.getApplicationContext())
    private val content = QuranContent(files, CoroutineScope(Dispatchers.Default))

    @Test fun `the outlines are made from the words, rules and fonts of now`() {
        val digest = MessageDigest.getInstance("SHA-256")
        for (name in listOf("tajweed.json", "mushaf-text.json", "mushaf-madinah-words.json", "IndoPakNastaleeq.ttf", "UthmanicHafs.ttf")) digest.update(File("../../../ios/Daura/Resources/$name").readBytes())
        val made = runBlocking { files.json("quran/tajweed-shapes.json", TajweedShapes.File.serializer()) }.source
        assertEquals("Run tools/tajweed_shapes.py", digest.digest().joinToString("") { "%02x".format(it) }, made)
    }

    @Test fun `every word has its rules, within its outlines`() {
        val shapes = runBlocking { content.tajweed() }
        for (id in 1..83_668) for (word in listOf(shapes.indopak(id)!!, shapes.hafs(id)!!)) for ((_, places) in word.runs) assertTrue("$id", places.first >= 0 && places.last < word.parts)
        assertNull(shapes.hafs(83_669))
        // The word the guide shows for each colour has it, in both fonts.
        for (colour in TajweedColour.entries) for (word in listOf(shapes.indopak(colour.example)!!, shapes.hafs(colour.example)!!)) assertTrue(colour.name, word.runs.any { it.first.colour == colour })
    }

    @Test fun `every rule has a letter and both languages`() {
        assertEquals(TajweedRule.entries.size, TajweedRule.entries.map { it.letter }.toSet().size)
        for (rule in TajweedRule.entries) assertTrue(rule.name, listOf(rule.text.meaning, rule.text.tip).all { it.english.isNotEmpty() && it.urdu.isNotEmpty() })
        assertEquals(TajweedText.APART, TajweedText.features("فِیْ"))
        assertNull(TajweedText.features("وَلَاۤ"))
    }
}
