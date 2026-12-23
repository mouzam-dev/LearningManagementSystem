package com.mujassir.daura.feature.arabic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MixedTextTest {
    private fun runs(text: String) = MixedRuns.of(text)

    @Test fun `text in one language is one run`() {
        assertEquals(listOf(MixedRuns.Run("What is your name?", false)), runs("What is your name?").runs)
        assertEquals(listOf(MixedRuns.Run("كَيْفَ حالُك", true)), runs("كَيْفَ حالُك").runs)
        assertTrue(runs("أَنا ... مُسْلِم").isArabic)
        assertEquals("أَنا ... مُسْلِم", runs("أَنا ... مُسْلِم").text)
    }

    @Test fun `a sentence keeps its order around Arabic words`() {
        val mixed = runs("From مِصْر → مِصْرِيّ, an Egyptian")
        assertFalse(mixed.isArabic)
        assertEquals("From مِصْر \u200E→ \u200Eمِصْرِيّ, an Egyptian", mixed.text)
        assertEquals(listOf(false, true, false, true, false), mixed.runs.map { it.isArabic })
        assertEquals("Say أَنا\u200E, \u200Eهُوَ", runs("Say أَنا, هُوَ").text)
    }

    @Test fun `one Arabic sentence with a blank or a dash is left whole`() {
        for (text in listOf("Fill in: أَنا ___ مُسْلِم", "Read هَلْ … أَنْتَ", "From مِصْرِيّ ← مِصْر", "Say أَنا - هُوَ")) assertEquals(text, runs(text).text)
    }
}
