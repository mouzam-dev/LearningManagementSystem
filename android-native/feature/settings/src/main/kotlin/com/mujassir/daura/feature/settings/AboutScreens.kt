package com.mujassir.daura.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatLineSpacing
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
    News(
        "Version 1.1.4",
        News("Reading Mode", "The Qur’an over the whole screen, moving up by itself at your speed. Its button is next to the play button.", Icons.Rounded.FormatLineSpacing, gold),
        News("Highlight with mic", "In Reading Mode, read aloud: the words light up as you say them and the page keeps your pace. Nothing is judged or recorded.", Icons.Rounded.Mic, Tints.red),
        News("Mark where you stopped", "In Reading Mode, with the mic off, press and hold a word. Its place is kept, and a green tick shows it. Hold it again to take the mark away.", Icons.Rounded.CheckCircle, green),
        News("Back to your ayah", "Close Daura while in Reading Mode and it opens there again: at your mark, or with the mic on at the ayah you last read. The words blink twice.", Icons.Rounded.Restore, Tints.indigo),
        News("Reading and listening", "Each keeps its own place in the Qur’an, with a card of its own on Today. Continue Reading opens straight in Reading Mode.", Icons.AutoMirrored.Rounded.MenuBook, green),
        News("View Options", "Ayat running on or each on a new line, the text size, the line height, ayah numbers and translation. In the menu of a surah.", Icons.Rounded.FormatSize, Tints.teal),
        News("Hadith", "Short sahih and hasan hadith in Learn, each with its sound, meaning, book and grade.", Icons.Rounded.FormatQuote, Tints.sea),
        News("Tajweed colours", "See the rules in colour while you read a surah ayah by ayah. Choose the Tarteel, Mushaf or Qamar colours in Settings, under Tajweed Colours.", Icons.Rounded.Palette, Tints.orange),
        News("Tajweed in Urdu", "With Urdu as your supporting language, tajweed is explained in Urdu.", Icons.Rounded.Translate, Tints.blue),
        News("Verse of the day in Urdu", "On Today and in its widget, in your supporting language.", Icons.Rounded.FormatQuote, green),
        News("A simpler surah screen", "The surah’s name in your Arabic font, and one menu with View Options and practice.", Icons.AutoMirrored.Rounded.MenuBook, gold),
        News("The next prayer at a glance", "Prayer Times opens with a ring that fills up to the next prayer.", Icons.Rounded.Schedule, Tints.indigo),
        News("Clearer location updates", "Update Location now tells you what it found, or what to turn on.", Icons.Rounded.MyLocation, Tints.teal),
        News("Made for tablets", "A list of sections at the side, two columns, and the mushaf as an open book when the tablet is on its side.", Icons.Rounded.TabletAndroid, Tints.gray),
    )
    News(
        "Version 1.1.0",
        News("Ask AI", "Ask in your own words, typed or spoken, and Daura opens the ayah, dua or lesson. It finds places in the app and does not write answers. It has its own tab; prayer times now open from Today.", Icons.Rounded.TravelExplore, green),
        News("Learn Salah", "The prayer in 64 short lessons, in English, Urdu or Roman Urdu. Daura remembers which ones you have read.", Icons.Rounded.Mosque, Tints.orange),
        News("Duas", "80 duas in short sets, each with its sound, meaning and source. Search them, and go on where you stopped.", Icons.Rounded.VolunteerActivism, Tints.teal),
        News("Supporting Language", "Choose Urdu in Settings to see Urdu names in Learn, and Urdu in Learn Salah and Duas.", Icons.Rounded.Language, Tints.blue),
        News("Arabic practice, word by word", "Follow each word as you say a dialogue, then get a report to share as sound, video or paper. Tap a word to hear it said correctly, then as you said it.", Icons.Rounded.RecordVoiceOver, Tints.indigo),
    )
    News(
        "Version 1.0.0",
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
}

@Composable
private fun News(version: String, vararg all: News?) = SettingsGroup(version) {
    all.filterNotNull().forEachIndexed { index, one ->
        if (index > 0) HorizontalDivider(Modifier.padding(start = 64.dp), color = Daura.colors.line)
        FeatureRow(one.title, one.icon, one.tint, Modifier.padding(vertical = 4.dp), subtitle = one.text)
    }
}

/**
 * What really happens to a person's data. It must agree with the Data safety form on Google Play.
 * [family]: the build has a family service. Without one, nothing is said about signing in, syncing or connecting a device.
 */
internal fun privacyTexts(family: Boolean = hasFamily): List<String> = listOf(
    "Daura has no ads and no analytics, and does not sell your information. " +
        if (family) "It works fully without an account; nothing below about families applies unless a parent signs in." else "There are no accounts.",
    "Your approximate location is used on this phone to work out prayer times and the Qibla, only after you ask for it, and is not sent to Daura. Finding it, and the name of the place, is done by the phone’s own location services, which Google runs on most phones. Without it, prayer times come from your time zone.",
    "In the Noorani Qaida, Nazra Quran and Practice Hifz, your recitation is checked on this phone and is not sent anywhere for that. In practice on your own, and in Learn Arabic, a recording is held in memory for your report, and saved as a temporary file only when you share it. Recordings of lessons are kept on this phone so you can review them, until you delete them, and leave it only when you share" + (if (family) ", or if a parent turns on syncing them under Account Setup." else "."),
    "The camera is used only if you turn on Record video for a Noorani Qaida lesson, or Require camera for a quiz" + (if (family) ", or to scan the code that connects a child’s device" else "") + ". The clips of your child are kept on this phone with the lesson’s recordings, are left out of backups, and leave it only inside a lesson video that you choose to share" + (if (family) ", or if a parent turns on Sync Video Recording under Account Setup" else "") + ". Deleting an attempt or its recordings deletes them." +
        if (family) " The code is read on this phone by Google’s scanner, which may send Google technical figures about how it runs, but not the picture." else "",
    "Ask AI works only after you allow it. Your question is then sent through Daura’s service on Cloudflare to Claude, an AI made by Anthropic, which names the matching places in the app. Your last two questions and the places found for them go with it, so you can ask a follow-up, and so do short pieces of the hadith found on this phone; the app forgets them when you tap Start Over or close it. A random number for this phone goes with it to Daura’s service, to limit how much is asked in a day; your name, voice and children’s details do not. Daura does not keep the questions. Anthropic normally deletes them within 30 days. A child’s profile never uses the AI. You can turn it off in the menu of Ask AI.",
    "When you ask by voice, the phone’s own speech recognition turns it into text. On most phones that is Google’s, which may send the sound to Google under its own privacy policy. A child’s profile has no asking by voice.",
    "Without the AI, search looks for your words in the app, and sends them to Daura’s server to find matching ayat. A child’s search stays on the phone.",
    "Qur’an text, translations, recitations, lesson audio and the speech checker are downloaded from Quran.com, MP3Quran.net, QuranEnc.com, EveryAyah.com and Daura’s own servers. Like any website, those servers see your internet address when you download.",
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

/** The policy on the web, the same address as in the Play Console. Google Play asks for a link to it in the app. */
private const val PRIVACY_POLICY = "https://mujassir.com/daura-ilmiyah/privacy/"
private const val TERMS = "https://mujassir.com/daura-ilmiyah/terms/"

@Composable
fun PrivacyScreen(onBack: () -> Unit) = Page("Privacy", onBack) {
    WebLink("Read the Full Privacy Policy", PRIVACY_POLICY)
    privacyTexts().forEach { Paragraph(it) }
    if (hasFamily) {
        Heading("Family")
        familyPrivacyTexts().forEach { Paragraph(it) }
    }
}

/** Opens in the browser. A phone without one keeps the text on the screen. */
@Composable
private fun WebLink(title: String, address: String) {
    val context = LocalContext.current
    OutlinedButton({
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) } catch (_: ActivityNotFoundException) { }
    }, Modifier.heightIn(min = 48.dp)) { Text(title) }
}

@Composable
fun TermsScreen(onBack: () -> Unit) = Page("Terms of Service", onBack) {
    WebLink("Read the Full Terms", TERMS)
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
    "Recitations, word timings and reciters’ photos: Quran.com. Recitations of Muhammad Ayyub and Ali Al-Hudhaify: MP3Quran.net. Photo of Ali Al-Hudhaify: from a video by the YouTube channel آيات (youtube.com/watch?v=RNuE0D6Bb-M), cropped, licensed under CC BY 3.0 (creativecommons.org/licenses/by/3.0). Ayah recordings: EveryAyah.com.",
    "Translations: Quran.com and QuranEnc.com. Recorded translations: EveryAyah.com and QuranEnc.com. Tamil translation by Omar Sharif, abridged, and its recording: QuranEnc.com, version 1.0.2.",
    "The six hadith books: Arabic, English and numbers from Sunnah.com; grades by the scholars named with each hadith. Urdu translations: Maulana Dawud Raz (Bukhari), Sultan Mahmood Jalalpuri (Muslim) and Dr. Abdur Rahman Farywai (Nasa’i, Abu Dawud, Tirmidhi and Ibn Majah), by way of the Hadith API of fawazahmed0 and IslamicUrduBooks.com.",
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
    "(apache.org/licenses/LICENSE-2.0), and with ONNX Runtime, copyright Microsoft Corporation, under the MIT License (opensource.org/license/mit). " +
    "The hadith books are read with XZ for Java, under the 0BSD License, and SQLite, which is in the public domain."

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
