package com.mujassir.daura.reciteengine

/** What a remark on a word is about. [key] is the name kept in lessons and synced, the same as on the iPhone. */
enum class Rule(val key: String) {
    // The recitation itself, checked in every mode.
    Word("word"), Letter("letter"), Vowel("vowel"), Shadda("shadda"),

    // Tajweed, each of which can be switched off.
    MaddNatural("maddNatural"), MaddSeparated("maddSeparated"), MaddJoined("maddJoined"), MaddNecessary("maddNecessary"),
    MaddAtStop("maddAtStop"), MaddSoft("maddSoft"), MaddBadal("maddBadal"), MaddEven("maddEven"), MaddExtra("maddExtra"),
    Ghunnah("ghunnah"), Qalqalah("qalqalah"), Ikhfa("ikhfa"), Iqlab("iqlab"), IdghamGhunnah("idghamGhunnah"), Idgham("idgham");

    companion object {
        /** The rules of tajweed the checker listens for, in the order they are usually taught. */
        val tajweed: List<Rule> = listOf(
            MaddNatural, MaddSeparated, MaddJoined, MaddNecessary, MaddAtStop, MaddSoft, MaddBadal, MaddEven, MaddExtra,
            Ghunnah, Ikhfa, Iqlab, IdghamGhunnah, Idgham, Qalqalah,
        )

        private val byKey = entries.associateBy { it.key }
        fun of(key: String?): Rule? = byKey[key]
    }
}
