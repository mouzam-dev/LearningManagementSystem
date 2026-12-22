package com.mujassir.daura.feature.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.IconTile
import com.mujassir.daura.core.design.rememberHaptics
import com.mujassir.daura.feature.prayer.PrayerCardSize
import kotlinx.coroutines.launch

/** Every card, also those not showing now: show, hide and put in order. Changes count at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomizeSheet(layout: TodayLayout, size: PrayerCardSize, onLayout: (TodayLayout) -> Unit, onSize: (PrayerCardSize) -> Unit, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val list = rememberLazyListState()
    val reorder = rememberReorder(list, layout.order) { _, order -> onLayout(layout.copy(order = order)) }
    ModalBottomSheet(onDismiss, sheetState = sheet, containerColor = Daura.colors.card) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Customize Today", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            TextButton({ scope.launch { sheet.hide(); onDismiss() } }) { Text("Done") }
        }
        LazyColumn(state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
            items(reorder.shown, { it.key }) { card ->
                val on = card !in layout.hidden
                val place = layout.order.indexOf(card)
                Column(reorderable(reorder, card).fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f).toggleable(on, role = Role.Switch) { haptics.tick(); onLayout(layout.show(card, it)) }
                                .semantics {
                                    customActions = listOfNotNull(
                                        CustomAccessibilityAction("Move up") { onLayout(layout.move(card, -1)); true }.takeIf { place > 0 },
                                        CustomAccessibilityAction("Move down") { onLayout(layout.move(card, 1)); true }.takeIf { place < layout.order.lastIndex },
                                    )
                                }.padding(start = 24.dp, top = 10.dp, bottom = 10.dp),
                            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                        ) {
                            IconTile(card.icon, card.tint)
                            Column(Modifier.weight(1f)) {
                                Text(card.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(card.detail, style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                            }
                            Switch(on, null)
                        }
                        // For TalkBack the row itself has "Move up" and "Move down".
                        Box(Modifier.size(56.dp).handleToDrag(reorder, card).clearAndSetSemantics {}, Alignment.Center) { Icon(Icons.Rounded.DragHandle, null, tint = Daura.colors.muted) }
                    }
                    if (card == TodayCard.Prayer && on) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 72.dp, end = 24.dp, bottom = 10.dp)) {
                        PrayerCardSize.entries.forEachIndexed { index, one ->
                            SegmentedButton(one == size, { haptics.tick(); onSize(one) }, SegmentedButtonDefaults.itemShape(index, PrayerCardSize.entries.size)) { Text(one.title, maxLines = 1) }
                        }
                    }
                }
            }
            item("note") {
                Text("Drag to reorder. Turn a widget off to hide it from Today.", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                TextButton({ onLayout(TodayLayout()); onSize(PrayerCardSize.Big) }, Modifier.padding(horizontal = 12.dp), enabled = layout != TodayLayout() || size != PrayerCardSize.Big) { Text("Reset to Default") }
            }
        }
    }
}
