package com.mujassir.daura.core.data.family

import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.json.key
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// What the family service says and is told (family/ in this repository; document 06, section 18).

@Serializable
data class FamilyAccount(
    val id: String, val email: String? = null, val name: String? = null, val notifyLessons: Boolean? = null, val notifyWeekly: Boolean? = null,
)

@Serializable data class FamilySignedIn(val token: String, val created: Boolean = false, val account: FamilyAccount)

/** Which ways of signing in the service offers. Until it has said so, none is shown (agreed rule A10: never Apple's). */
@Serializable data class FamilySignInOptions(val google: Boolean = false, val email: Boolean = false)

/** The family as a parent sees it, or as much of it as a child's device is told. */
@Serializable
data class FamilyInfo(
    /** owner, parent or child. */
    val role: String,
    val account: FamilyAccount? = null,
    val family: Settings,
    val members: List<Member>? = null,
    val devices: List<ConnectedDevice>? = null,
    /** On a child's device: the child it belongs to. */
    val child: JsonObject? = null,
) {
    @Serializable
    data class Settings(
        val id: String? = null, val recordings: Boolean = false, val videos: Boolean = false, val timeZone: String? = null,
        /** When a parent agreed to keep the children's results on the service. */
        val consentAt: String? = null,
    )

    @Serializable data class Member(val id: String, val role: String, val name: String? = null, val email: String? = null, val me: Boolean = false)

    @Serializable
    data class ConnectedDevice(
        val id: String, val childId: String, val name: String, val platform: String? = null, val connectedAt: String? = null, val lastSeenAt: String? = null,
    ) {
        /** In words, such as "iPad"; the platform decides, since the name is the owner's own. */
        val kind get() = when (platform) { "Android" -> "Android phone"; "iPadOS" -> "iPad"; else -> "iPhone" }
    }

    val isOwner get() = role == "owner"
    fun devicesOf(child: UUID) = devices.orEmpty().filter { it.childId.equals(child.key, ignoreCase = true) }
}

/** The code behind "Connect a Device". */
@Serializable data class FamilyPairing(val code: String, val link: String, val expiresAt: String)
@Serializable data class FamilyPaired(val key: String, val child: JsonObject, val family: FamilyInfo.Settings)
@Serializable data class FamilyInvite(val code: String, val expiresAt: String)

/** One record going to the service or coming from it. */
@Serializable
data class FamilyChange(
    /** child, lesson, attempt, track or comment. */
    val type: String, val id: String, val changedAt: String? = null, val deleted: Boolean? = null, val data: JsonObject? = null,
)

@Serializable data class FamilySyncRequest(val cursor: Long, val full: Boolean? = null, val changes: List<FamilyChange>)

@Serializable
data class FamilySyncResponse(
    val cursor: Long, val more: Boolean = false, val changes: List<FamilyChange> = emptyList(), val rejected: List<Rejected> = emptyList(),
    val family: FamilyInfo.Settings = FamilyInfo.Settings(),
) {
    /** [reason]: forbidden, invalid, stale, deleted or gone. */
    @Serializable data class Rejected(val type: String, val id: String, val reason: String)
}

@Serializable
data class FamilyRecordingList(val recordings: List<File> = emptyList()) {
    @Serializable data class File(val name: String, val size: Long = 0)
}

/** Times outside the records: UTC with milliseconds, which compare as text on the service. */
object FamilyTime {
    private val format = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)
    fun text(time: Instant): String = format.format(time)
    fun read(text: String?): Instant? = text?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }
}

/** The links of a pairing code, and the code as it is typed. */
object PairingCode {
    /** The code in whatever a camera read or a person typed: a `daura://pair` link, or the letters themselves. */
    fun find(text: String): String? {
        val clean = text.trim()
        if (clean.startsWith("daura://pair", ignoreCase = true)) {
            return clean.substringAfter('?', "").split('&').firstOrNull { it.startsWith("code=") }?.substringAfter('=')?.let(::letters)?.takeIf { it.isNotEmpty() }
        }
        if ("://" in clean) return null // some other QR code
        return letters(clean).takeIf { it.length == 8 }
    }

    /** Capitals and digits only, at most eight: what the field keeps. A link that was pasted becomes its code. */
    fun typed(text: String): String = ((if ("://" in text) find(text) else null) ?: letters(text)).take(8)

    private fun letters(text: String) = text.uppercase(Locale.ROOT).filter { it in 'A'..'Z' || it in '0'..'9' }
    fun spaced(code: String) = if (code.length > 4) "${code.take(4)} ${code.drop(4)}" else code
}

internal inline fun <reified T> T.toJson(): String = DauraJson.encodeToString(kotlinx.serialization.serializer<T>(), this)
