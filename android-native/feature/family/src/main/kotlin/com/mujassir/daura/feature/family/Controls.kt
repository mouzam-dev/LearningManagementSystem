package com.mujassir.daura.feature.family

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Boy
import androidx.compose.material.icons.rounded.Girl
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.Relation
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.Tints

/** The groups of a settings screen, one under another. */
@Composable
internal fun Form(padding: PaddingValues, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 640.dp), Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

/** A line of a settings card, at least 56 dp high. The whole line is the target. */
@Composable
internal fun Line(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, enabled: Boolean = true, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(enabled, role = Role.Button, onClick = onClick) else Modifier)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically, content = content,
)

@Composable
internal fun Words(title: String, subtitle: String? = null, modifier: Modifier = Modifier, color: Color = Daura.colors.ink) = Column(modifier) {
    Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = color)
    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)
}

@Composable
internal fun SwitchLine(title: String, on: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null, enabled: Boolean = true) = Row(
    Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Words(title, subtitle, Modifier.weight(1f))
    Switch(on, null, enabled = enabled)
}

/** Something to do, in the colour of what it does. */
@Composable
internal fun ActionLine(title: String, onClick: () -> Unit, color: Color = Daura.colors.green, enabled: Boolean = true) = Line(onClick = onClick, enabled = enabled) {
    Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = if (enabled) color else Daura.colors.muted)
}

@Composable
internal fun ValueLine(title: String, value: String, color: Color = Daura.colors.muted) = Line(Modifier.semantics(mergeDescendants = true) {}) {
    Text(title, Modifier.widthIn(max = 200.dp), style = MaterialTheme.typography.bodyLarge, color = Daura.colors.ink)
    Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = color, textAlign = androidx.compose.ui.text.style.TextAlign.End)
}

/** A number with minus and plus. */
@Composable
internal fun StepLine(title: String, value: Int, range: IntRange, onChange: (Int) -> Unit, step: Int = 1, text: String = "$value") = Line {
    Row(Modifier.weight(1f).semantics(mergeDescendants = true) { stateDescription = text }, Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Daura.colors.ink)
        Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Daura.colors.goldDeep)
    }
    IconButton({ onChange((value - step).coerceIn(range)) }, enabled = value > range.first) { Icon(Icons.Rounded.Remove, "$title: less") }
    IconButton({ onChange((value + step).coerceIn(range)) }, enabled = value < range.last) { Icon(Icons.Rounded.Add, "$title: more") }
}

/** What went wrong, read out as it appears. */
@Composable
internal fun Problem(text: String?, modifier: Modifier = Modifier) {
    if (text != null) Text(text, modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium, color = Daura.colors.red)
}

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = Daura.colors.muted)

@Composable
internal fun RoundIcon(icon: ImageVector, tint: Color, size: Dp = 40.dp, label: String? = null) = Box(
    Modifier.size(size).background(tint.copy(alpha = 0.14f), CircleShape).then(if (label != null) Modifier.clearAndSetSemantics { contentDescription = label } else Modifier),
    contentAlignment = Alignment.Center,
) { Icon(icon, null, Modifier.size(size * 0.6f), tint = tint) }

internal val Relation?.icon get() = when (this) { Relation.Son -> Icons.Rounded.Boy; Relation.Daughter -> Icons.Rounded.Girl; null -> Icons.Rounded.Person }
internal val Relation.tint get() = if (this == Relation.Son) Tints.blue else Tints.pink

@Composable
internal fun ChildIcon(child: Child, size: Dp = 40.dp) = RoundIcon(child.relation.icon, child.relation?.tint ?: Daura.colors.muted, size, child.relation?.title)

/** Asks for the system's permission to show notifications, after saying what they are for. Shows once a parent agreed or a child's phone was connected. */
@Composable
internal fun AlertPermission(model: FamilyViewModel) {
    val asking by model.alertAsk.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { model.alertsAnswered() }
    if (!asking) return
    AlertDialog(
        onDismissRequest = model::alertsAnswered,
        title = { Text(if (state.isParent) "Know when a lesson is finished?" else "Hear from your parent?") },
        text = { Text(if (state.isParent) "Daura can tell you when a child finishes a lesson, and how the week went. Android asks you next." else "Daura can tell you when a parent writes a note on your lesson. Android asks next.") },
        confirmButton = { TextButton({ if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Continue") } },
        dismissButton = { TextButton(model::alertsAnswered) { Text("Not Now") } },
    )
}
