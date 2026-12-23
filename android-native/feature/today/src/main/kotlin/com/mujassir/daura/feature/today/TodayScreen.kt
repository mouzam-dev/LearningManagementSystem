package com.mujassir.daura.feature.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.data.prayer.Hijri
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraScreen
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.SectionTitle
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
    val scope = rememberCoroutineScope()
    val format = rememberTimeFormat()
    var customizing by rememberSaveable { mutableStateOf(false) }
    val reorder = rememberReorder(list, state.cards, model::arranged)
    // Letting go of a card that was held is not a tap on it.
    val open = remember(onOpen, reorder) { { route: Any -> if (reorder.held == null) onOpen(route) } }

    LifecycleStartEffect(model) {
        if (model.shown()) scope.launch { list.scrollToItem(0) }
        onStopOrDispose {}
    }

    // Customizing is also at the end of the screen; here it is seen without scrolling there.
    DauraScreen("Today", actions = { IconButton({ customizing = true }) { Icon(Icons.Rounded.Tune, "Customize Today") } }) { padding ->
        LazyColumn(
            state = list, contentPadding = PaddingValues(16.dp, padding.calculateTopPadding(), 16.dp, padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item("date") {
                val day = format.day(state.day)
                // The big prayer card shows the Hijri date itself.
                val hijri = TodayCard.Prayer in state.layout.hidden || state.size != PrayerCardSize.Big
                Text(if (hijri) "${Hijri.english(state.day)} · $day" else day, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, color = Daura.colors.muted)
            }
            items(reorder.shown, { it.key }, { it.key }) { card ->
                Box(reorderable(reorder, card)) {
                    Box(Modifier.holdToDrag(reorder, card)) {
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
                            TodayCard.Shortcuts -> Titled("Shortcuts") { ShortcutsCard(state.who.places, state.who.isChildView, open) }
                            TodayCard.Verse -> Titled("Verse of the day") { VerseCard(state.verse) }
                        }
                    }
                }
            }
            item("customize") {
                Box(Modifier.fillMaxWidth().animateItem(), Alignment.Center) {
                    FilledTonalButton({ customizing = true }) {
                        Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp))
                        Text("Customize Today", Modifier.padding(start = 8.dp))
                    }
                }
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
