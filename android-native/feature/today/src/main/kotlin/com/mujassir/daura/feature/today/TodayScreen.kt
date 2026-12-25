package com.mujassir.daura.feature.today

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.data.prayer.Hijri
import com.mujassir.daura.core.design.CardsWidth
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SectionTitle
import com.mujassir.daura.core.design.isWide
import com.mujassir.daura.core.design.screenEdge
import com.mujassir.daura.feature.prayer.NextPrayerCard
import com.mujassir.daura.feature.prayer.PrayerCardSize
import com.mujassir.daura.feature.prayer.PrayerTrackerCard
import com.mujassir.daura.feature.prayer.rememberTimeFormat
import kotlinx.coroutines.launch

/** Cards that each person shows, hides and puts in order. */
@Composable
fun TodayScreen(onOpen: (Any) -> Unit, model: TodayViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val format = rememberTimeFormat()
    var customizing by rememberSaveable { mutableStateOf(false) }
    val reorder = rememberReorder(list, state.cards, model::arranged)
    // Letting go of a card that was held is not a tap on it.
    val open = remember(onOpen, reorder) { { route: Any -> if (reorder.held == null) onOpen(route) } }

    LifecycleStartEffect(model) {
        if (model.shown()) scope.launch { list.scrollToItem(0); scroll.scrollTo(0) }
        onStopOrDispose {}
    }

    val show: @Composable (TodayCard, Int) -> Unit = { card, shortcuts ->
        when (card) {
            TodayCard.Prayer -> {
                val place by model.place.collectAsStateWithLifecycle()
                NextPrayerCard(place, size = state.size, onOpen = { open(Routes.Prayer) })
            }
            TodayCard.Tracker -> Titled("Prayer tracker") { PrayerTrackerCard({ open(Routes.Tracker) }) }
            TodayCard.Quran -> Titled("Qur'an") { QuranCard(model, open) }
            TodayCard.Children -> Titled("Children") { ChildrenCard(model, format, open) }
            TodayCard.Qaida, TodayCard.Nazra, TodayCard.Hifz -> LearningRow(card, state.learning[card.stage]) {
                open(if (card == TodayCard.Qaida) Routes.Qaida() else if (card == TodayCard.Nazra) Routes.Nazra() else Routes.Hifz())
            }
            TodayCard.Arabic -> ArabicRow(state.arabic) { open(Routes.LearnArabic) }
            TodayCard.Shortcuts -> Titled("Shortcuts") { ShortcutsCard(state.who.places, state.who.isChildView, shortcuts, open) }
            TodayCard.Verse -> Titled("Verse of the day") { VerseCard(state.verse) }
        }
    }
    @Composable fun Date() {
        val day = format.day(state.day)
        // The big prayer card shows the Hijri date itself.
        val hijri = TodayCard.Prayer in state.layout.hidden || state.size != PrayerCardSize.Big
        Text(if (hijri) "${Hijri.english(state.day)} · $day" else day, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, color = Daura.colors.muted)
    }

    // Customizing is also at the end of the screen; here it is seen without scrolling there.
    DauraScreen("Today", actions = { IconButton({ customizing = true }) { Icon(Icons.Rounded.Tune, "Customize Today") } }, widest = Dp.Infinity) { padding ->
        if (isWide) return@DauraScreen Columns(state.cards, state.size, state.who.all.size, scroll, padding, { Date() }, show) { customizing = true }
        LazyColumn(
            state = list, contentPadding = PaddingValues(16.dp, padding.calculateTopPadding(), 16.dp, padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item("date") {
                Date()
            }
            items(reorder.shown, { it.key }, { it.key }) { card ->
                Box(reorderable(reorder, card)) {
                    Box(Modifier.holdToDrag(reorder, card)) {
                        show(card, 4)
                    }
                }
            }
            item("customize") {
                Customize(Modifier.animateItem()) { customizing = true }
            }
        }
    }
    if (customizing) CustomizeSheet(state.layout, state.size, model::save, model::save) { customizing = false }
}

@Composable
private fun Titled(title: String, content: @Composable () -> Unit) = Column {
    SectionTitle(title)
    content()
}

@Composable
private fun Customize(modifier: Modifier = Modifier, onClick: () -> Unit) = Box(modifier.fillMaxWidth(), Alignment.Center) {
    FilledTonalButton(onClick) {
        Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp))
        Text("Customize Today", Modifier.padding(start = 8.dp))
    }
}

/**
 * The cards of a wide window, in one column as wide as a phone's or in two. They keep their order: each goes into the
 * shorter column. They are put in order in Customize Today.
 */
@Composable
private fun Columns(
    cards: List<TodayCard>, size: PrayerCardSize, children: Int, scroll: ScrollState, padding: PaddingValues,
    date: @Composable () -> Unit, show: @Composable (TodayCard, Int) -> Unit, onCustomize: () -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
    val count = if (maxWidth >= 880.dp) 2 else 1
    // One column has room for all the shortcuts beside each other.
    val shortcuts = if (count == 1 && maxWidth >= 640.dp) 6 else 4
    Box(Modifier.fillMaxSize().verticalScroll(scroll).padding(padding), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = if (count == 2) CardsWidth else 680.dp).padding(horizontal = screenEdge).padding(bottom = 24.dp), Arrangement.spacedBy(20.dp)) {
            date()
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                for (column in TodayColumns.of(cards, count, size, children)) Column(Modifier.weight(1f), Arrangement.spacedBy(20.dp)) {
                    for (card in column) key(card) { show(card, shortcuts) }
                }
            }
            Customize(onClick = onCustomize)
        }
    }
}

internal object TodayColumns {
    /** About how tall a card is, to keep the columns even. */
    private fun height(card: TodayCard, size: PrayerCardSize, children: Int) = when (card) {
        TodayCard.Prayer -> when (size) { PrayerCardSize.Big -> 4.2; PrayerCardSize.Medium -> 3.0; else -> 1.6 }
        TodayCard.Verse -> 2.4
        TodayCard.Tracker -> 2.2
        TodayCard.Quran -> 1.8
        TodayCard.Children -> 0.5 + 0.9 * children
        TodayCard.Shortcuts -> 2.6
        TodayCard.Qaida, TodayCard.Nazra, TodayCard.Hifz, TodayCard.Arabic -> 1.1
    }

    fun of(cards: List<TodayCard>, count: Int, size: PrayerCardSize, children: Int): List<List<TodayCard>> {
        val columns = List(count) { mutableListOf<TodayCard>() }
        val heights = DoubleArray(count)
        for (card in cards) {
            val shortest = heights.indices.minBy { heights[it] }
            columns[shortest] += card
            heights[shortest] += height(card, size, children) + 0.4
        }
        return columns
    }
}
