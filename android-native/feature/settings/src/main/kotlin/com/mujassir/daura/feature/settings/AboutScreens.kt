package com.mujassir.daura.feature.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mujassir.daura.core.data.BuildConfig
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.FeatureRow
import com.mujassir.daura.core.design.SettingsGroup
import com.mujassir.daura.core.design.Tints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** This build has a family service, so a parent can sign in. */
private val hasFamily = BuildConfig.FAMILY_API_URL.isNotEmpty()

private class News(val title: String, val text: String, val icon: ImageVector, val tint: Color)

@Composable
fun WhatsNewScreen(onBack: () -> Unit) = Page("What’s New", onBack) {
    val green = Daura.colors.green
    val gold = Daura.colors.goldDeep
    val news = listOfNotNull(
        News("Daura for Android", "The Qur’an, the prayer, and lessons for you and your children, in one app without ads.", Icons.AutoMirrored.Rounded.MenuBook, green),
        News("Nazra Quran and Practice Hifz", "Recite and have each word checked, right on your phone.", Icons.Rounded.Mic, Tints.red),
        News("Noorani Qaida", "Tap a letter to hear it, or let the page play from the top.", Icons.Rounded.Translate, gold),
        News("Learn Arabic", "Four books of dialogues, words and quizzes, with meanings in English and Urdu. Practise a dialogue out loud, alone or with a partner. In Learn.", Icons.Rounded.RecordVoiceOver, Tints.indigo),
        News("Lessons day by day", "Plan lessons for each child, choose the days off, and follow their scores and progress.", Icons.Rounded.EventNote, green),
        News("Quizzes", "Choose what a quiz covers, how much it asks and the passing marks. The app picks at random, and your child answers without the reciter’s help.", Icons.Rounded.Checklist, Tints.orange),
        News("Profiles on one device", "Share one phone with your children. Each opens their own lessons with a tap; you plan in Myself, which you can lock. In Settings, under Account Setup.", Icons.Rounded.Group, Tints.blue),
        if (hasFamily) News("Family", "Plan a lesson on your phone and it appears on your child’s own device. See who practised today, their scores and what they missed. In Settings, under Account Setup.", Icons.Rounded.FamilyRestroom, green) else null,
        News("Prayer times and tracker", "Times for where you are, reminders, and a streak for the five prayers.", Icons.Rounded.Schedule, Tints.teal),
        News("Qibla compass", "A compass card with the Kaaba marked, and a tap when you face it.", Icons.Rounded.Explore, green),
        News("Widgets", "Prayer times, the prayer tracker, the Qur’an and lessons on your Home Screen.", Icons.Rounded.GridView, Tints.indigo),
        News("Appearance", "Choose System, Light or Dark in Settings.", Icons.Rounded.Contrast, Tints.gray),
    )
    SettingsGroup("Version 1.0.0") {
        news.forEachIndexed { index, one ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = 64.dp), color = Daura.colors.line)
            FeatureRow(one.title, one.icon, one.tint, Modifier.padding(vertical = 4.dp), subtitle = one.text)
        }
    }
}

/** What really happens to a person's data. It must agree with the Data safety form on Google Play. */
internal fun privacyTexts(): List<String> = listOf(
    "Daura has no ads and no analytics, and does not sell your information. It works fully without an account; nothing below about families applies unless a parent signs in.",
    "Your approximate location is used on this phone to work out prayer times and the Qibla, only after you ask for it, and is not sent to Daura. Finding it, and the name of the place, is done by the phone’s own location services, which Google runs on most phones. Without it, prayer times come from your time zone.",
    "In the Noorani Qaida, Nazra Quran and Practice Hifz, your recitation is checked on this phone and is not sent anywhere for that. In practice on your own, a recording is held in memory for your report, and saved as a temporary file only when you share it. Recordings of lessons are kept on this phone so you can review them, until you delete them, and leave it only when you share, or if a parent turns on syncing them under Account Setup.",
    "The camera is used only if you turn on Record video for a Noorani Qaida lesson, or Require camera for a quiz, or to scan the code that connects a child’s device. The clips of your child are kept on this phone with the lesson’s recordings, are left out of backups, and leave it only inside a lesson video that you choose to share, or if a parent turns on Sync Video Recording under Account Setup. Deleting an attempt or its recordings deletes them. The code is read on this phone by Google’s scanner, which may send Google technical figures about how it runs, but not the picture.",
    "Finding ayat by their meaning sends the words you type to Daura’s server. They are not kept with anything that identifies you.",
    "Qur’an text, translations, recitations, lesson audio and the speech checker are downloaded from Quran.com, QuranEnc.com, EveryAyah.com and Daura’s own servers. Like any website, those servers see your internet address when you download.",
    "Your settings, reading place, prayer log, lessons and results are kept on this phone. If you have turned on Android’s backup, they are part of it, encrypted, in your own Google account. Recordings, clips and downloads are not. You can turn off location, microphone, camera and notifications for Daura in the phone’s settings.",
    "If you share this phone with your children, you can lock your part with your fingerprint, face or screen lock. Android checks it; Daura only learns whether it was you.",
)

internal fun familyPrivacyTexts(): List<String> = listOf(
    "A parent can sign in, with Google or an email address, to share lessons with a child’s device. Daura then keeps on its server: the parent’s email address and name; each child’s name and age as the parent entered them; the lessons planned; and each result, which is when the child practised, for how long, the score, and which letters, words or ayat were missed. A parent agrees to this before anything about a child is sent.",
    "With Google, Google tells Daura the parent’s email address and name, and learns that they signed in to Daura.",
    "A child does not sign in and gives no email address. Their device is connected with a one-time code from the parent’s device, and a parent can disconnect it at any time.",
    "Voice recordings stay on the child’s device unless a parent turns on Sync Voice Recording. They are then kept on Daura’s server so the parent can listen, until the attempt or the family’s data is deleted.",
    "Camera clips stay on the child’s device unless a parent turns on Sync Video Recording. Small copies of the clips of Noorani Qaida lessons and quizzes are then sent over Wi-Fi so the parent can watch, and are deleted from Daura’s server after 30 days, or sooner with the attempt or the family’s data.",
    "Only the parents of a family and each child’s own device can see this. It is not used for advertising or tracking. To alert a parent when a lesson is finished, the device’s notification address is kept on Daura’s server, and Google’s Firebase Cloud Messaging delivers the alert. In a family that also uses other kinds of phone, the maker of that phone delivers it there.",
    "A parent can delete the family’s data, or their account, in Settings under Account Setup, Account and Data. It is removed from the server at once and from backups within 30 days.",
)

@Composable
fun PrivacyScreen(onBack: () -> Unit) = Page("Privacy", onBack) {
    privacyTexts().forEach { Paragraph(it) }
    if (hasFamily) {
        Heading("Family")
        familyPrivacyTexts().forEach { Paragraph(it) }
    }
}

@Composable
fun TermsScreen(onBack: () -> Unit) = Page("Terms of Service", onBack) {
    Paragraph("Daura is for learning to read the Qur’an and for the prayer. Use it for your own study.")
    Paragraph("Recitations, translations and lesson material belong to their owners. Use them for your own study.")
    Paragraph("Prayer times, the Qibla, and translations are aids. Check them against a reliable local source when the result matters.")
    Paragraph("The app is provided as it is. Features can change as Daura is updated.")
    HorizontalDivider(color = Daura.colors.line)
    Heading("Sources and credits")
    credits.forEach { Small(it) }
    HorizontalDivider(color = Daura.colors.line)
    Heading("Licences")
    val context = LocalContext.current
    val licences by produceState(emptyList<String>()) { value = licences(context) }
    // In pieces, as one text of this length is slow to lay out.
    SelectionContainer { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { licences.forEach { Small(it) } } }
    Small(LIBRARIES)
}

private val credits = listOf(
    "Qur’an text and the 15-line and 16-line Indo-Pak page layouts: Quranic Universal Library (qul.tarteel.ai).",
    "Madinah Mushaf: King Fahd Glorious Quran Printing Complex, with its page layout and lettering from Quran.com.",
    "Recitations, word timings and reciters’ photos: Quran.com. Ayah recordings: EveryAyah.com.",
    "Translations: Quran.com and QuranEnc.com. Recorded translations: EveryAyah.com and QuranEnc.com.",
    "Noorani Qaida pages: original by Qamar Apps (qamarapps.com), cover redesigned and some pages removed, licensed under CC BY-SA 4.0 (creativecommons.org/licenses/by-sa/4.0).",
    "Prayer times: Umm al-Qura method, calculated on this phone.",
)

/** The licences of the speech model, the Qur'an font and the Urdu font, which ask to be shown with them. */
private suspend fun licences(context: Context): List<String> = withContext(Dispatchers.IO) {
    listOf("recite-license.txt", "uthmanic-hafs-license.txt", "noto-nastaliq-urdu-license.txt").flatMap { name ->
        context.assets.open(name).bufferedReader().use { it.readText() }.trim().split(Regex("\\n\\s*\\n"))
    }
}

private const val LIBRARIES = "Daura is built with Kotlin, AndroidX, Jetpack Compose, Media3, Hilt, OkHttp and ZXing, under the Apache License 2.0 " +
    "(apache.org/licenses/LICENSE-2.0), and with ONNX Runtime, copyright Microsoft Corporation, under the MIT License (opensource.org/license/mit)."

@Composable
private fun Page(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) = DauraScreen(title, onBack) { padding ->
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(14.dp), content = content)
}

@Composable
private fun Paragraph(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge, color = Daura.colors.ink)

@Composable
private fun Small(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = Daura.colors.ink)

@Composable
private fun Heading(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
