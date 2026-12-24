package com.mujassir.daura.feature.today

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.design.Tints

/** The cards of Today, in the order a new person sees them. */
enum class TodayCard(val key: String, val title: String, val detail: String, val icon: ImageVector, val tint: Color, val stage: Stage? = null) {
    Prayer("prayer", "Next Prayer", "Hijri date, now and next prayer, and a timeline", Icons.Rounded.Schedule, Color(0xFF1F6438)),
    Tracker("tracker", "Prayer Tracker", "Tick off the five prayers and keep a streak", Icons.Rounded.CheckCircle, Tints.teal),
    Quran("quran", "Qur'an", "Now playing, and continue reading or listening", Icons.AutoMirrored.Rounded.MenuBook, Color(0xFF1F6438)),
    Children("children", "Children", "Each child's lesson, progress and practice today. Shows once you've added a child in Settings.", Icons.Rounded.FamilyRestroom, Tints.pink),
    Qaida("qaida", "Noorani Qaida", "Pick up your lesson. Shows once you've opened the Qaida.", Icons.Rounded.Translate, Color(0xFF835D18), Stage.Qaida),
    Nazra("nazra", "Nazra Quran", "Recite after a reciter, from the surah you practised last", Icons.Rounded.Mic, Tints.red, Stage.Nazra),
    Hifz("hifz", "Practice Hifz", "Recite from memory, with the ayat you've memorised", Icons.Rounded.Psychology, Tints.purple, Stage.Hifz),
    Arabic("arabic", "Learn Arabic", "Go on with your lesson. Shows once you've opened Learn Arabic.", Icons.Rounded.Language, Tints.indigo),
    Shortcuts("shortcuts", "Shortcuts", "Qibla, duas, Nazra, Hifz and more", Icons.Rounded.GridView, Tints.indigo),
    Verse("verse", "Verse of the Day", "A new ayah each day. Comes first when you open Today for the first time that day.", Icons.Rounded.FormatQuote, Color(0xFFA2761C));

    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } }
}

/** The order of one person's cards, and which are hidden. Kept as "prayer,quran,-qaida": a "-" marks a hidden one. */
data class TodayLayout(val order: List<TodayCard> = TodayCard.entries, val hidden: Set<TodayCard> = emptySet()) {
    override fun toString() = order.joinToString(",") { if (it in hidden) "-${it.key}" else it.key }

    fun visible(qaidaStarted: Boolean, hasChildren: Boolean, places: List<Stage>, arabicStarted: Boolean): List<TodayCard> = order.filter {
        it !in hidden && (it != TodayCard.Qaida || qaidaStarted) && (it != TodayCard.Children || hasChildren) && (it.stage == null || it.stage in places) &&
            (it != TodayCard.Arabic || arabicStarted)
    }

    fun show(card: TodayCard, shown: Boolean) = copy(hidden = if (shown) hidden - card else hidden + card)

    /** One step up or down. */
    fun move(card: TodayCard, by: Int): TodayLayout {
        val from = order.indexOf(card)
        val to = (from + by).coerceIn(order.indices)
        return copy(order = order.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** [some] of the cards in a new order. They share the places they had; the others, which the screen did not show, stay. */
    fun arranged(some: List<TodayCard>): TodayLayout {
        val next = some.iterator()
        return copy(order = order.map { if (it in some) next.next() else it })
    }

    companion object {
        /** Unknown and repeated names are passed over. A card of a later version goes after the one it follows by default. */
        fun of(saved: String): TodayLayout {
            val order = mutableListOf<TodayCard>()
            val hidden = mutableSetOf<TodayCard>()
            for (part in saved.split(',')) {
                val card = TodayCard.of(part.removePrefix("-")) ?: continue
                if (card in order) continue
                order += card
                if (part.startsWith("-")) hidden += card
            }
            TodayCard.entries.forEachIndexed { index, card ->
                if (card !in order) order.add(if (index == 0) 0 else order.indexOf(TodayCard.entries[index - 1]) + 1, card)
            }
            return TodayLayout(order, hidden)
        }
    }
}
