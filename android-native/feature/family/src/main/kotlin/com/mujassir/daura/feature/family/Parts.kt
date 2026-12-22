package com.mujassir.daura.feature.family

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.data.family.FamilyComment
import com.mujassir.daura.core.data.family.FamilyComments
import com.mujassir.daura.core.data.family.FamilySession
import com.mujassir.daura.core.data.family.FamilyState
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Who
import com.mujassir.daura.core.design.Daura
import com.mujassir.daura.core.design.DauraCard
import com.mujassir.daura.core.design.FamilyParts
import com.mujassir.daura.core.design.SettingsGroup
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** What other screens show of the family. */
@Singleton
class Parts @Inject constructor(private val people: People, private val session: FamilySession, private val comments: FamilyComments) : FamilyParts {
    @Composable
    override fun SwitchProfileButton() {
        val who by people.who.collectAsStateWithLifecycle()
        if (!who.isOn) return
        val child = if (who.isMyself) null else who.child
        val name = if (who.isMyself) "Myself" else child?.firstName ?: "Profile"
        TextButton({ people.choose() }, Modifier.semantics { contentDescription = "$name. Switch profile" }) {
            Row(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Icon(child?.relation.icon, null, Modifier.size(20.dp))
                Text(name, Modifier.widthIn(max = 140.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    @Composable
    override fun ProfileSection(modifier: Modifier) {
        val who by people.who.collectAsStateWithLifecycle()
        if (!who.isOn) return
        SettingsGroup("Profile", modifier = modifier) {
            val child = who.only?.let { id -> who.all.firstOrNull { it.id == id } }
            Line {
                if (child != null) ChildIcon(child) else RoundIcon(Icons.Rounded.Person, Daura.colors.green)
                Words(child?.name ?: who.parentName ?: "Myself")
            }
            HorizontalDivider(color = Daura.colors.line)
            Line(onClick = { people.choose() }) {
                RoundIcon(Icons.Rounded.SwitchAccount, Daura.colors.green)
                Words("Switch Profile", color = Daura.colors.green)
            }
        }
    }

    @Composable
    override fun accountSubtitle(): String {
        val who by people.who.collectAsStateWithLifecycle()
        val state by session.state.collectAsStateWithLifecycle()
        return subtitle(who, state)
    }

    /** Written by a signed-in parent, and read on the child's device and in their profile. */
    @Composable
    override fun Comments(attempt: UUID, child: UUID?, modifier: Modifier) {
        val who by people.who.collectAsStateWithLifecycle()
        val state by session.state.collectAsStateWithLifecycle()
        val all by comments.all.collectAsStateWithLifecycle()
        val list = remember(all, attempt) { all.filter { it.attempt == attempt } }
        // Not in a child's profile on a parent's phone: there it is only read.
        val writes = state.managesChildren && who.canPlan
        if (child == null || !writes && list.isEmpty()) return
        var text by rememberSaveable(attempt) { mutableStateOf("") }
        var deleted by remember(attempt) { mutableStateOf<FamilyComment?>(null) }

        DauraCard(modifier) {
            Text(if (writes) "Your Comments" else "From Your Parent", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = Daura.colors.muted)
            for (comment in list) androidx.compose.runtime.key(comment.id) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(comment.body, style = MaterialTheme.typography.bodyLarge, color = Daura.colors.ink)
                        Text(comment.date.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)),
                            style = MaterialTheme.typography.bodySmall, color = Daura.colors.muted)
                    }
                    if (writes) IconButton({ comments.delete(comment.id); deleted = comment }) { Icon(Icons.Rounded.Delete, "Delete comment", tint = Daura.colors.red) }
                }
            }
            deleted?.let { comment ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Note("Comment deleted.", Modifier.weight(1f))
                    TextButton({ comments.restore(comment); deleted = null }) { Text("Undo") }
                }
            }
            if (writes) OutlinedTextField(text, { text = it.take(FamilyComments.LIMIT) }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Write a comment") }, maxLines = 4, trailingIcon = {
                IconButton({ if (comments.save(attempt, child, text)) { text = ""; deleted = null } }, enabled = text.isNotBlank()) { Icon(Icons.AutoMirrored.Rounded.Send, "Send") }
            })
        }
    }
}

/** The second line of "Account Setup". */
internal fun subtitle(who: Who, state: FamilyState): String {
    fun children(count: Int) = if (count == 1) "1 child" else "$count children"
    val away = who.all.count { it.id in who.away }
    return when {
        who.isPaired -> "Connected to a parent"
        state.needsConsent -> "One more step"
        who.all.isEmpty() -> "Just me"
        away == 0 -> "You and ${children(who.all.size)} on this phone"
        else -> "You and ${children(who.all.size)}, $away on their own device"
    }
}
