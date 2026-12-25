package com.mujassir.daura.core.data.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SupportLanguageTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val settings = AppSettings(PreferenceDataStoreFactory.create(scope = scope) { File.createTempFile("settings", ".preferences_pb").also { it.delete() } }, scope)
    private val support = SupportLanguages(settings)
    @After fun end() = scope.cancel()

    @Test fun `choosing one also turns the translations to it`() {
        assertEquals(SupportLanguage.English, support.now)
        support.choose(SupportLanguage.Urdu)
        assertEquals(listOf("ur", "ur", "ur"), listOf(settings[Settings.salahLanguage], settings[Settings.duaLanguage], settings[Settings.hadithLanguage]))
        support.chose("ur")
        assertNull(support.offer.value)
        support.choose(SupportLanguage.English)
        assertEquals("en", settings[Settings.salahLanguage])
    }

    @Test fun `it offers a language for the whole app once`() {
        support.chose("ro"); support.chose("en")
        assertNull(support.offer.value)
        support.chose("ur")
        assertEquals(SupportLanguage.Urdu, support.offer.value)
        support.answered()
        support.chose("ur")
        assertNull(support.offer.value)
        assertEquals(SupportLanguage.English, support.now)
    }
}
