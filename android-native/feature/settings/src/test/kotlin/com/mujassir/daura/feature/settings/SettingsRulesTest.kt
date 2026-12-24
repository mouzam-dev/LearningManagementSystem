package com.mujassir.daura.feature.settings

import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.Profile
import com.mujassir.daura.core.data.people.Who
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SettingsRulesTest {
    private val child = Child(name = "Aisha")
    private val shared = Who(all = listOf(child), sharing = true, locked = true)

    @Test fun `who sees which rows`() {
        val open = SettingsRows(forParents = false, locked = false)
        assertEquals(open, SettingsRows.of(Who()))
        assertEquals(open.copy(locked = true), SettingsRows.of(shared))
        val inProfile = shared.copy(profile = Profile.OfChild(child.id))
        assertEquals(SettingsRows(forParents = true, locked = true), SettingsRows.of(inProfile))
        assertEquals(SettingsRows(forParents = true, locked = true), SettingsRows.of(inProfile.copy(visiting = true)))
        assertEquals(SettingsRows(forParents = true, locked = false), SettingsRows.of(inProfile.copy(locked = false)))
        val connected = SettingsRows.of(Who(all = listOf(child), role = FamilyRole.OwnDevice(child.id)))
        assertEquals(open, connected)
    }

    @Test fun `the privacy text is about this phone`() {
        val texts = privacyTexts(true) + familyPrivacyTexts()
        for (word in listOf("iPhone", "iOS", "Apple", "Face ID", "Touch ID", "iPad")) assertFalse(word, texts.any { word in it })
    }

    @Test fun `without a family service the privacy text does not speak of one`() {
        val texts = privacyTexts(false)
        for (word in listOf("sign", "Sync", "sync", "connect", "Account Setup", "scan", "families")) assertFalse(word, texts.any { word in it })
        assertEquals(privacyTexts(true).size, texts.size)
    }
}
