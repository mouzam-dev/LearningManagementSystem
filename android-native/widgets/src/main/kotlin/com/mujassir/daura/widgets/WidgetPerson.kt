package com.mujassir.daura.widgets

import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.Profile
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.people.Who

/** Whose widgets these are. */
data class WidgetPerson(
    /** As [Who.person]. */
    val person: String,
    /** Where they learn. */
    val places: List<Stage>,
    /** The app is open for them, so what the features tell is about them. Otherwise only what was kept is. */
    val isLive: Boolean,
) {
    companion object {
        /**
         * The person using the app (agreed rule A1), or null while the profile screen waits.
         *
         * Android often stops the app and starts it again only for a widget. It then begins in Myself, or with the lock on at
         * the profile screen, although the phone is still in a child's hands. So until the app itself is opened, the child
         * who used it last ([lastChild], a key or empty) stays. Myself behind the lock never does.
         */
        fun of(who: Who, isOpened: Boolean, lastChild: String): WidgetPerson? {
            if (!isOpened && who.isOn) who.here.firstOrNull { it.id.key == lastChild }?.let {
                return WidgetPerson(it.id.key, it.places, isLive = (who.profile as? Profile.OfChild)?.id == it.id)
            }
            if (who.isChoosing) return null
            // Also while a parent visits a setting from the child's profile.
            val child = who.only?.let { id -> who.all.firstOrNull { it.id == id } }
            return WidgetPerson(who.person, child?.places ?: Stage.entries, isLive = true)
        }

        /** What to keep as `lastChild`: empty for Myself, for nobody, and on a child's own device, which needs no reminder. */
        fun lastChild(who: Who): String = if (who.isOn && who.role !is FamilyRole.OwnDevice) (who.profile as? Profile.OfChild)?.id?.key.orEmpty() else ""
    }
}
