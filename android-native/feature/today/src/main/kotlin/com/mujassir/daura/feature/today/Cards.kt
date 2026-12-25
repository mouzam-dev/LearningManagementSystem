package com.mujassir.daura.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.data.lessons.LearningCard
import com.mujassir.daura.core.data.people.Relation
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.reading.DailyVerse
import com.mujassir.daura.core.data.reading.QuranPlayback
import com.mujassir.daura.core.data.settings.SupportLanguage
import com.mujassir.daura.core.design.ArabicLabel
import com.mujassir.daura.core.design.ArabicText
import com.mujassir.daura.core.design.Badge
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.IconTile
import com.mujassir.daura.core.design.LearnSection
import com.mujassir.daura.core.design.LocalSupportLanguage
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SupportTitle
import com.mujassir.daura.core.design.Tints
import com.mujassir.daura.core.design.inNastaliq
import com.mujassir.daura.core.design.rememberHaptics
import com.mujassir.daura.feature.prayer.TimeFormat
import com.mujassir.daura.feature.prayer.shareText
import com.mujassir.daura.feature.quran.ReciterAvatar
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
private fun Chevron() = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Daura.colors.muted)

@Composable
private fun Tile(icon: ImageVector, tint: Color) = Box(Modifier.size(56.dp).background(tint.copy(alpha = 0.13f), MaterialTheme.shapes.medium), Alignment.Center) {
    Icon(icon, null, Modifier.size(28.dp), tint = tint)
}

@Composable
private fun Line(text: String, color: Color = Daura.colors.muted) = Text(text, style = MaterialTheme.typography.bodyMedium, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)

// Qur'an

/** Reading and listening each have a card and a place of their own. The second is the player while a recitation is on. */
@Composable
internal fun QuranCard(model: TodayViewModel, onOpen: (Any) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val reading by model.reading.collectAsStateWithLifecycle()
    val player = model.playback
    ReadCard(reading) {
        onOpen(when (val it = reading) {
            is Reading.Page -> Routes.Mushaf(it.kind.key, reading = true)
            is Reading.Flowing -> Routes.FlowingReader(reading = true)
            // Nobody has read yet: the list of surahs and mushafs, to choose from.
            else -> Routes.Quran
        })
    }
    if (player == null) return@Column
    val listening by model.listening.collectAsStateWithLifecycle()
    val reciter by model.reciter.collectAsStateWithLifecycle()
    val now by player.now.collectAsStateWithLifecycle()
    var starting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val open = {
        val place = listening
        onOpen(when (val it = reading) {
            is Reading.Page -> Routes.Mushaf(it.kind.key, verse = place?.verse ?: -1, listening = place != null)
            else -> if (place != null) Routes.FlowingReader(place.surah, place.ayah, listening = true) else if (it is Reading.Flowing) Routes.FlowingReader() else Routes.Quran
        })
    }
    if (now.status == QuranPlayback.Status.Idle) ListenCard(listening, now.reciter, reciter, model.photos, open) {
        PlayButton(if (starting) null else Icons.Rounded.PlayArrow, if (listening == null) "Listen" else "Continue listening") {
            haptics.tick()
            starting = true
            scope.launch { try { player.listenFromPlace() } finally { starting = false } }
        }
    } else NowPlaying(now, open) { haptics.tick(); player.toggle() }
}

/** The surah and ayah: in Urdu, when that is the supporting language and [urdu] is known. */
@Composable
private fun Place(text: String, urdu: String?) {
    val style = MaterialTheme.typography.titleMedium
    val shown = urdu?.takeIf { LocalSupportLanguage.current == SupportLanguage.Urdu }
    Text(shown ?: text, style = if (shown == null) style else style.inNastaliq(), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Caption(text: String, color: Color) = Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = color)

@Composable
private fun ReadCard(reading: Reading?, onOpen: () -> Unit) = DauraCard(padding = 0.dp) {
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open Reading Mode where you left off", onClick = onOpen).padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Tile(Icons.AutoMirrored.Rounded.MenuBook, Daura.colors.goldDeep)
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            if (reading != Reading.New) Caption("Continue Reading", Daura.colors.goldDeep)
            Place(
                when (reading) {
                    null -> ""
                    Reading.New -> "Read the Qur'an"
                    is Reading.Page -> "${reading.kind.title} · Page ${reading.page}"
                    is Reading.Flowing -> "${reading.name} · Ayah ${reading.ayah}"
                },
                (reading as? Reading.Flowing)?.inUrdu,
            )
            if (reading == Reading.New) Line("By surah, or page by page in a mushaf")
        }
        Chevron()
    }
}

/** [place]: null until something was played. */
@Composable
private fun ListenCard(place: Reading.Flowing?, name: String, reciter: Reciter, photos: ReciterPhotos, onOpen: () -> Unit, button: @Composable () -> Unit) = DauraCard(padding = 0.dp) {
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open the Qur'an where the recitation stopped", onClick = onOpen).padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        ReciterAvatar(reciter, photos, 56.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            if (place != null) Caption("Continue Listening", Daura.colors.green)
            Place(place?.let { "${it.name} · Ayah ${it.ayah}" } ?: "Listen to the Qur'an", place?.inUrdu)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.RecordVoiceOver, null, Modifier.size(16.dp), tint = Daura.colors.muted)
                Line(name)
            }
        }
        button()
    }
}

@Composable
private fun NowPlaying(now: QuranPlayback.Now, onOpen: () -> Unit, onToggle: () -> Unit) {
    val playing = now.status == QuranPlayback.Status.Playing
    DauraCard(Modifier.border(1.dp, Daura.colors.green.copy(alpha = 0.35f), MaterialTheme.shapes.large), padding = 0.dp) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open the Qur'an at the recitation", onClick = onOpen).padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Tile(Icons.Rounded.GraphicEq, Daura.colors.green)
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Text(if (now.status == QuranPlayback.Status.Paused) "Paused" else "Now Playing", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = Daura.colors.green)
                Place(now.place ?: "Starting…", now.placeInUrdu)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (now.offline) Icons.Rounded.PhoneAndroid else Icons.Rounded.Wifi, if (now.offline) "Downloaded" else "Streaming", Modifier.size(14.dp), tint = Daura.colors.muted)
                    Line(now.reciter)
                }
            }
            PlayButton(if (now.status == QuranPlayback.Status.Loading) null else if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", onToggle)
        }
    }
}

/** null: it is starting. */
@Composable
private fun PlayButton(icon: ImageVector?, label: String, onClick: () -> Unit) {
    FilledIconButton(onClick, Modifier.size(48.dp), enabled = icon != null) {
        if (icon == null) CircularProgressIndicator(Modifier.size(22.dp).semantics { contentDescription = "Starting" }, strokeWidth = 2.dp) else Icon(icon, label)
    }
}

// Learning

/** The Qaida, Nazra or Hifz of whoever is using the app. [card] comes from the practice feature. */
@Composable
internal fun LearningRow(which: TodayCard, card: LearningCard?, onOpen: () -> Unit) {
    val tint = if (which == TodayCard.Qaida) Daura.colors.goldDeep else which.tint
    DauraCard(Modifier.fillMaxWidth(), onOpen, 14.dp) {
        Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            if (which == TodayCard.Qaida) Box(Modifier.size(56.dp).background(Daura.colors.gold.copy(alpha = 0.15f), MaterialTheme.shapes.medium).clearAndSetSemantics {}, Alignment.Center) {
                ArabicLabel("ب", size = 30.sp, color = tint)
            } else Tile(which.icon, tint)
            Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(which.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    SupportTitle(
                        when (which) {
                            TodayCard.Qaida -> LearnSection.Qaida
                            TodayCard.Nazra -> LearnSection.Nazra
                            else -> LearnSection.Hifz
                        },
                    )
                }
                if (card == null || card.title.isEmpty()) Line(
                    when (which) {
                        TodayCard.Qaida -> "Start with the single letters"
                        TodayCard.Nazra -> "Listen to a reciter, then recite"
                        else -> "Recite a surah from memory"
                    },
                ) else {
                    Line(card.title, Daura.colors.ink)
                    if (card.detail.isNotEmpty()) Line(card.detail, if (card.state == LearningCard.State.Late) Daura.colors.goldDeep else Daura.colors.muted)
                }
                card?.progress?.let { Bar(it, if (which == TodayCard.Qaida) Daura.colors.gold else tint) }
            }
            Chevron()
        }
    }
}

/** Where Learn Arabic goes on, and how much of that unit is done. */
@Composable
internal fun ArabicRow(now: ArabicPlaceNow?, onOpen: () -> Unit) = DauraCard(Modifier.fillMaxWidth(), onOpen, 14.dp) {
    val tint = TodayCard.Arabic.tint
    Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).background(tint.copy(alpha = 0.13f), MaterialTheme.shapes.medium).clearAndSetSemantics {}, Alignment.Center) { ArabicLabel("ض", size = 26.sp, color = tint) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(TodayCard.Arabic.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                SupportTitle(LearnSection.Arabic)
            }
            Line(now?.text.orEmpty())
            Bar(now?.share ?: 0f, tint)
        }
        Chevron()
    }
}

@Composable
private fun Bar(progress: Float, color: Color, modifier: Modifier = Modifier) =
    LinearProgressIndicator({ progress }, modifier.fillMaxWidth(), color = color, trackColor = color.copy(alpha = 0.16f), drawStopIndicator = {})

/** Where each child is, and whether they have practised today: a row for each place a child learns in. */
@Composable
internal fun ChildrenCard(model: TodayViewModel, format: TimeFormat, onOpen: (Any) -> Unit) {
    val rows by remember(model, format) { model.children(format::shortDay) }.collectAsStateWithLifecycle(null)
    DauraCard(padding = 0.dp) {
        val shown = rows ?: return@DauraCard Box(Modifier.heightIn(min = 84.dp))
        shown.forEachIndexed { index, entry ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = 72.dp), color = Daura.colors.line)
            ChildLine(entry) {
                onOpen(when (entry.stage) { Stage.Qaida -> Routes.Qaida(); Stage.Nazra -> Routes.Nazra(lessons = true); Stage.Hifz -> Routes.Hifz(lessons = true) }.also { model.select(entry.child) })
            }
        }
    }
}

@Composable
private fun ChildLine(entry: ChildEntry, onOpen: () -> Unit) {
    val child = entry.child
    val row = entry.row
    val tint = when (child.relation) { Relation.Son -> Tints.blue; Relation.Daughter -> Tints.pink; null -> Daura.colors.muted }
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Open ${child.firstName}’s lessons", onClick = onOpen).semantics(mergeDescendants = true) {}.padding(horizontal = 14.dp, vertical = 12.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).background(tint.copy(alpha = 0.14f), CircleShape), Alignment.Center) { Icon(Icons.Rounded.Person, child.relation?.title, tint = tint) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                Text(child.firstName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (row.streak > 1) Row(Modifier.padding(end = 4.dp).clearAndSetSemantics { contentDescription = "${row.streak} days in a row" }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LocalFireDepartment, null, Modifier.size(15.dp), tint = Tints.orange)
                        Small("${row.streak}", Daura.colors.goldDeep)
                    }
                    if (row.secondsToday > 0) {
                        Icon(Icons.Rounded.CheckCircle, null, Modifier.size(15.dp), tint = Daura.colors.green)
                        Small("${maxOf(1, (row.secondsToday / 60).roundToInt())} min today", Daura.colors.green)
                    } else Small("Not yet today", Daura.colors.muted)
                }
            }
            Line(row.plan)
            val progress = row.progress
            if (progress == null) Text(row.progressText, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
            else Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Bar(progress, Daura.colors.green, Modifier.weight(1f).clearAndSetSemantics {})
                Text(row.progressText, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
            }
        }
        Chevron()
    }
}

@Composable
private fun Small(text: String, color: Color) = Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = color)

// Shortcuts and the verse

private class Shortcut(val title: String, val icon: ImageVector, val tint: Color, val route: Any)

@Composable
internal fun ShortcutsCard(places: List<Stage>, isChild: Boolean, across: Int, onOpen: (Any) -> Unit) {
    val green = Color(0xFF1F6438)
    val shortcuts = remember(places, isChild) {
        listOfNotNull(
            Shortcut("Qibla", Icons.Rounded.Explore, green, Routes.Qibla),
            Shortcut("Duas", Icons.Rounded.VolunteerActivism, Tints.teal, if (isChild) Routes.Duas() else Routes.LearnDuas),
            Shortcut("Salah", Icons.Rounded.Mosque, Tints.orange, Routes.LearnSalah),
            if (Stage.Nazra in places) Shortcut("Nazra", Icons.Rounded.Mic, Tints.red, Routes.Nazra()) else null,
            if (Stage.Hifz in places) Shortcut("Hifz", Icons.Rounded.Psychology, Tints.purple, Routes.Hifz()) else null,
            Shortcut("Prayer", Icons.Rounded.Schedule, Tints.indigo, Routes.Prayer),
        )
    }
    DauraCard(padding = 10.dp) {
        for (line in shortcuts.chunked(across)) Row(Modifier.fillMaxWidth()) {
            for (one in line) Column(
                Modifier.weight(1f).clip(MaterialTheme.shapes.medium).clickable { onOpen(one.route) }.padding(vertical = 7.dp),
                Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally,
            ) {
                IconTile(one.icon, one.tint, size = 54.dp)
                Text(one.title, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
            }
            repeat(across - line.size) { Box(Modifier.weight(1f)) }
        }
    }
}

@Composable
internal fun VerseCard(verse: DailyVerse) {
    val context = LocalContext.current
    val language = LocalSupportLanguage.current
    DauraCard(padding = 18.dp) {
        ArabicText(verse.arabic, size = 28.sp)
        // One translation only, in the supporting language.
        if (language == SupportLanguage.Urdu) Text(verse.urdu, Modifier.fillMaxWidth().padding(top = 10.dp), textAlign = TextAlign.Right, style = MaterialTheme.typography.bodyLarge.inNastaliq())
        else Text("“${verse.english}”", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            if (language == SupportLanguage.Urdu) Badge(verse.urduReference, Daura.colors.goldDeep, style = MaterialTheme.typography.labelSmall.inNastaliq())
            else Badge(verse.reference, Daura.colors.goldDeep)
            IconButton({ shareText(context, verse.shared(language)) }) { Icon(Icons.Rounded.Share, "Share verse", tint = Daura.colors.green) }
        }
    }
}
