package com.mujassir.daura.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.ImportContacts
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mujassir.daura.core.content.quran.MushafKind
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.people.Who
import com.mujassir.daura.core.content.arabic.hasArabicCourse
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.IconTile
import com.mujassir.daura.core.design.LearnSection
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SupportTitle
import com.mujassir.daura.core.design.Tints
import com.mujassir.daura.core.design.rememberSlots

/** What the sidebar of a wide window opens, as on iPad: a tab's first screen, or a [route] of its own. */
enum class Section(val title: String, val group: String, val icon: ImageVector, private val color: Color?, val tab: Tab?, val route: Any? = null, val learn: LearnSection? = null) {
    Today("Today", "", Icons.Rounded.WbTwilight, Tints.orange, Tab.Today),
    Ask("Ask AI", "", Icons.Rounded.TravelExplore, null, Tab.Ask),
    Surahs("Surahs", "Qur’an", Icons.AutoMirrored.Rounded.MenuBook, null, Tab.Quran),
    Fifteen(MushafKind.Fifteen.title, "Qur’an", Icons.Rounded.Book, null, null, Routes.Mushaf(MushafKind.Fifteen.key)),
    Sixteen(MushafKind.Sixteen.title, "Qur’an", Icons.AutoMirrored.Rounded.LibraryBooks, Tints.brown, null, Routes.Mushaf(MushafKind.Sixteen.key)),
    Madinah(MushafKind.Madinah.title, "Qur’an", Icons.Rounded.ImportContacts, Tints.sea, null, Routes.Mushaf(MushafKind.Madinah.key)),
    Qaida(Stage.Qaida.title, "Learn", Icons.Rounded.AutoStories, Tints.brown, null, Routes.Qaida(), LearnSection.Qaida),
    Nazra(Stage.Nazra.title, "Learn", Icons.Rounded.Mic, Tints.red, null, Routes.Nazra(), LearnSection.Nazra),
    Hifz(Stage.Hifz.title, "Learn", Icons.Rounded.Psychology, Tints.purple, null, Routes.Hifz(), LearnSection.Hifz),
    Arabic("Learn Arabic", "Learn", Icons.Rounded.Translate, Tints.indigo, null, Routes.LearnArabic, LearnSection.Arabic),
    Duas("Duas", "Learn", Icons.Rounded.VolunteerActivism, Tints.teal, null, Routes.LearnDuas, LearnSection.Duas),
    Hadith("Hadith", "Learn", Icons.Rounded.FormatQuote, Tints.sea, null, Routes.LearnHadith, LearnSection.Hadith),
    Salah("Learn Salah", "Learn", Icons.Rounded.Mosque, Tints.orange, null, Routes.LearnSalah, LearnSection.Salah),
    Prayer("Prayer Times", "Prayer", Icons.Rounded.Schedule, null, null, Routes.Prayer),
    Tracker("Prayer Tracker", "Prayer", Icons.Rounded.CheckCircle, Tints.teal, null, Routes.Tracker),
    Qibla("Qibla", "Prayer", Icons.Rounded.Explore, null, null, Routes.Qibla),
    Settings("Settings", " ", Icons.Rounded.Settings, Tints.gray, Tab.Settings);

    /** White on it is readable in light and dark. */
    val tint: Color get() = color ?: Color(0xFF1F6438)
    fun title(isChild: Boolean) = if (this == Ask) Tab.Ask.title(isChild) else title

    /** A child has the places to learn in that a parent chose. */
    fun isFor(who: Who) = when (this) {
        Qaida -> Stage.Qaida in who.places
        Nazra -> Stage.Nazra in who.places
        Hifz -> Stage.Hifz in who.places
        Arabic -> who.hasArabicCourse
        Duas, Hadith, Salah -> !who.isChildView
        else -> true
    }

    companion object {
        /** Where a place that was asked for is: its own section, or that of its tab. */
        fun of(tab: Tab, route: Any?, who: Who): Section =
            entries.firstOrNull { route != null && it.route == route && it.isFor(who) } ?: entries.firstOrNull { it.tab == tab }
                ?: entries.first { it.learn != null && it.isFor(who) } // Learn has no screen of its own here
    }
}

@Composable
internal fun SectionList(chosen: Section?, who: Who, width: Dp, onHide: () -> Unit, onOpen: (Section) -> Unit) = Column(
    Modifier.width(width).fillMaxHeight().background(Daura.colors.stripe)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Top)),
) {
    Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 24.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Daura", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Daura.colors.ink)
        if (who.isOn) rememberSlots().family().SwitchProfileButton()
        IconButton(onHide) { Icon(Icons.AutoMirrored.Rounded.ViewSidebar, "Hide Sidebar", tint = Daura.colors.muted) }
    }
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 12.dp)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)).padding(bottom = 12.dp),
    ) {
        var group = ""
        for (section in Section.entries) if (section.isFor(who)) {
            if (section.group != group) {
                group = section.group
                if (group.isBlank()) Spacer(Modifier.height(16.dp))
                else Text(group, Modifier.padding(start = 12.dp, top = 18.dp, bottom = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = Daura.colors.muted)
            }
            SectionRow(section, section == chosen, who.isChildView) { onOpen(section) }
        }
    }
}

@Composable
private fun SectionRow(section: Section, isChosen: Boolean, isChild: Boolean, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).selectable(isChosen, role = Role.Tab, onClick = onOpen)
        .then(if (isChosen) Modifier.background(Daura.colors.ink.copy(alpha = 0.1f)) else Modifier).heightIn(min = 48.dp).padding(horizontal = 12.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    IconTile(section.icon, section.tint, size = 28.dp)
    // The name in the supporting language is left out where there is no room for both.
    FlowRow(Modifier.weight(1f), Arrangement.spacedBy(8.dp), maxLines = 1, itemVerticalAlignment = Alignment.CenterVertically) {
        Text(section.title(isChild), style = MaterialTheme.typography.bodyLarge, fontWeight = if (isChosen) FontWeight.SemiBold else FontWeight.Normal, color = Daura.colors.ink)
        section.learn?.let { SupportTitle(it) }
    }
}
