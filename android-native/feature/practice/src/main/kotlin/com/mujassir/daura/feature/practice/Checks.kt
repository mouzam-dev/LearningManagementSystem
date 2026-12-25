package com.mujassir.daura.feature.practice

import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.WordLevel
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Explained
import com.mujassir.daura.core.data.settings.setting
import com.mujassir.daura.reciteengine.Follower
import com.mujassir.daura.reciteengine.Rule
import kotlinx.serialization.Serializable

/** How closely a recitation is checked. Tajweed tips never make a word wrong. */
enum class CheckMode(val key: String, val title: String, val about: Explained) {
    Basic("basic", "Basic", Explained("Checks the words, letters and vowels.", "الفاظ، حروف اور حرکات کی جانچ۔")),
    Tajweed("tajweed", "Tajweed", Explained("Also gives tips on tajweed. Tips do not lower the score.", "تجوید کے مشورے بھی۔ ان سے نمبر کم نہیں ہوتے۔"));

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: Basic
        fun of(tajweed: Boolean) = if (tajweed) Tajweed else Basic
    }
}

/** The settings of the free practices. Lessons have their own, so these never change what a lesson does. */
object PracticeSettings {
    val nazraTab = setting("nazra.tab", "ayah")
    val hifzTab = setting("hifz.tab", "practice")
    val reciter = setting("lesson.reciter", 12)
    val speed = setting("lesson.speed", 1.0)
    val repeats = setting("lesson.repeat", 1)
    fun ayah(surah: Int) = setting("lesson.ayah.$surah", 1)
    fun ayat(practice: QuranPractice, surah: Int) = setting(if (practice == QuranPractice.Hifz) "hifz.ayat.$surah" else "lesson.ayat.$surah", "")
    /** How much of the words shows before they are recited: 0 nothing, 1 the first word, 2 all. */
    val shown = setting("hifz.prompt", 0)
    fun mode(practice: QuranPractice) = setting("check.${practice.key}", CheckMode.Basic.key)
    /** The rules of tajweed switched off, with commas. */
    val off = setting("check.tajweed.off", "")

    fun numbers(saved: String): Set<Int> = saved.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
    fun rules(saved: String): Set<String> = saved.split(',').filter { it.isNotBlank() }.toSet()
    fun rules(off: Set<String>): String = Rule.tajweed.map { it.key }.filter { it in off }.joinToString(",")
}

/** How a word was recited, as the student sees it. */
@Serializable
data class Mark(
    val level: WordLevel, val rules: List<String> = emptyList(), val notes: List<String> = emptyList(),
    /** When it was said, in seconds of its recording; null when it was not heard. */
    val from: Double? = null, val to: Double? = null,
    /** Which recording that is, where the microphone was opened several times. */
    val take: Int = 0,
) {
    val isRight get() = level.isRight
}

/** What is checked: a mode, and the rules of tajweed left on. */
class Checks(val mode: CheckMode, private val off: Set<String>) {
    constructor(mode: CheckMode, settings: AppSettings) : this(mode, PracticeSettings.rules(settings[PracticeSettings.off]))

    /** A tip counts only in Tajweed, and only for the rules left on. Done before anything is kept. */
    fun judge(word: Follower.Word, take: Int = 0): Mark {
        val level = when (word.level) {
            Follower.Level.Ok -> WordLevel.Ok
            Follower.Level.Tip -> WordLevel.Tip
            Follower.Level.Maybe -> WordLevel.Maybe
            Follower.Level.Likely -> WordLevel.Likely
        }
        val (from, to) = word.time?.start to word.time?.endInclusive
        if (level != WordLevel.Tip) return Mark(level, word.rules.map { it.key }, word.notes, from, to, take)
        val kept = word.notes.zip(word.rules).filter { mode == CheckMode.Tajweed && it.second.key !in off }
        return Mark(if (kept.isEmpty()) WordLevel.Ok else level, kept.map { it.second.key }, kept.map { it.first }, from, to, take)
    }

    companion object {
        /** A word that was left out. */
        val skipped = Mark(WordLevel.Likely, listOf(Rule.Word.key), listOf("skipped"))
    }
}

/** What was heard, in plain words, where a note says it: the notes themselves are for people who know the engine. */
fun heardInstead(rule: Rule, note: String): Explained? {
    if ("dropped" in note) return Explained("The vowel was not lengthened", "مد کے حرف کو کھینچا نہیں گیا")
    if (!rule.key.startsWith("madd")) return null
    val (held, wanted) = Regex("""(\d+) counts instead of (\d+) counts""").find(note)?.destructured ?: return null
    return Explained(
        "Held for about $held ${if (held == "1") "count" else "counts"} instead of $wanted",
        "تقریباً $held ${if (held == "1") "حرکت" else "حرکات"} کے برابر کھینچا گیا، $wanted ہونی چاہییں",
    )
}
