package com.mujassir.daura.shell

import com.mujassir.daura.core.data.people.Who
import com.mujassir.daura.core.design.Routes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SectionTest {
    private val who = Who()

    @Test fun `a link opens the section it is about`() {
        assertEquals(Section.Nazra, Section.of(Tab.Learn, Routes.Nazra(), who))
        assertEquals(Section.Prayer, Section.of(Tab.Today, Routes.Prayer, who))
        assertEquals(Section.Surahs, Section.of(Tab.Quran, null, who))
        // Learn is a list of what the sidebar has; other screens open on top of a section.
        assertEquals(Section.Qaida, Section.of(Tab.Learn, null, who))
        assertEquals(Section.Settings, Section.of(Tab.Settings, Routes.Pair("1"), who))
    }

    @Test fun `every section opens something`() {
        for (section in Section.entries) assertTrue(section.name, (section.tab == null) != (section.route == null))
        assertEquals(Section.entries, Section.entries.filter { it.isFor(who) })
    }
}
