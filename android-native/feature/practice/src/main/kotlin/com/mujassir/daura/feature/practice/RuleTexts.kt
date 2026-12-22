package com.mujassir.daura.feature.practice

import com.mujassir.daura.reciteengine.Rule

// The rules, explained.

/** [meaning]: what the rule is. [tip]: what to do about it. */
class RuleText(val title: String, val arabic: String, val meaning: String, val tip: String)

private val texts = mapOf(
    Rule.Word to RuleText(
        "Word", "كلمة", "The word was left out or not heard.",
        "Listen to the word, then recite the ayah again without a gap.",
    ),
    Rule.Letter to RuleText(
        "Letter", "حرف", "A letter did not sound right, or one was dropped or added.",
        "Listen to the word and copy where each letter comes from.",
    ),
    Rule.Vowel to RuleText(
        "Vowel", "حركة", "A short vowel (fatha, kasra or damma) did not sound right.",
        "Listen for the vowel, then say the word slowly.",
    ),
    Rule.Shadda to RuleText(
        "Shadda", "شدّة", "A letter with a shadda is said twice, joined together.",
        "Rest on the letter for a moment before you go on.",
    ),
    Rule.MaddNatural to RuleText(
        "Natural Madd", "مدّ طبيعي", "A long vowel with no hamza or sukun after it.",
        "Hold it for 2 counts, no more and no less.",
    ),
    Rule.MaddSeparated to RuleText(
        "Madd Munfasil", "مدّ منفصل", "A long vowel ends a word and the next word begins with a hamza.",
        "Hold it for 4 or 5 counts. Some ways of reciting use 2.",
    ),
    Rule.MaddJoined to RuleText(
        "Madd Muttasil", "مدّ متّصل", "A long vowel with a hamza after it in the same word.",
        "Hold it for 4 or 5 counts, never as short as 2.",
    ),
    Rule.MaddNecessary to RuleText(
        "Madd Lazim", "مدّ لازم", "A long vowel before a letter that always has a sukun or shadda.",
        "Hold it for a full 6 counts.",
    ),
    Rule.MaddAtStop to RuleText(
        "Madd ʿArid", "مدّ عارض للسكون", "A long vowel before the last letter, when you stop on the word.",
        "Hold it for 2, 4 or 6 counts, and keep to one of them.",
    ),
    Rule.MaddSoft to RuleText(
        "Madd Lin", "مدّ لين", "A وْ or يْ after a fatha, before the last letter when you stop.",
        "Hold it softly for 2, 4 or 6 counts when you stop.",
    ),
    Rule.MaddBadal to RuleText(
        "Madd Badal", "مدّ بدل", "A long vowel straight after a hamza.",
        "Hold it for 2 counts, like a natural madd.",
    ),
    Rule.MaddEven to RuleText(
        "Even Madd", "تسوية المدود", "Every madd of the same kind is held equally long in one recitation.",
        "Pick one length for this kind of madd and keep it to the end.",
    ),
    Rule.MaddExtra to RuleText(
        "Extra Madd", "مدّ زائد", "A short vowel was stretched where there is no madd.",
        "Keep the vowel short and go straight to the next letter.",
    ),
    Rule.Ghunnah to RuleText(
        "Ghunnah", "غنّة", "The nasal sound of نّ and مّ.",
        "Hold the sound in your nose for 2 counts.",
    ),
    Rule.Qalqalah to RuleText(
        "Qalqalah", "قلقلة", "The letters ق ط ب ج د bounce lightly when they have a sukun.",
        "Let the letter bounce, without adding a vowel.",
    ),
    Rule.Ikhfa to RuleText(
        "Ikhfa", "إخفاء", "A نْ or tanwin before one of 15 letters is hidden, between clear and merged.",
        "Keep your tongue off the ن and hold the sound in your nose for 2 counts.",
    ),
    Rule.Iqlab to RuleText(
        "Iqlab", "إقلاب", "A نْ or tanwin before ب turns into a hidden م.",
        "Close your lips lightly and hold the sound in your nose for 2 counts.",
    ),
    Rule.IdghamGhunnah to RuleText(
        "Idgham with Ghunnah", "إدغام بغنّة", "A نْ or tanwin merges into ي ن م و with a nasal sound.",
        "Do not say the ن. Go into the next letter and hold it in your nose for 2 counts.",
    ),
    Rule.Idgham to RuleText(
        "Idgham without Ghunnah", "إدغام بلا غنّة", "A نْ or tanwin merges into ل or ر with no nasal sound.",
        "Do not say the ن. Go straight into the ل or ر.",
    ),
)
val Rule.text: RuleText get() = texts.getValue(this)

/** Checked in both modes, and what is checked. The others are checked only in Tajweed. */
val basicRules = listOf(
    Rule.Word to "Every word is recited, and in order.", Rule.Letter to "Each letter sounds right, with none dropped or added.",
    Rule.Vowel to "Fatha, kasra, damma and sukun.", Rule.Shadda to "The letter with a shadda is doubled.",
)

class RuleGroup(val title: String, val arabic: String, val rules: List<Rule>)
val ruleGroups = listOf(
    RuleGroup("Madd", "مدّ", Rule.tajweed.filter { it.key.startsWith("madd") }),
    RuleGroup("Nun, Mim and Tanwin", "نون وميم وتنوين", listOf(Rule.Ghunnah, Rule.Ikhfa, Rule.Iqlab, Rule.IdghamGhunnah, Rule.Idgham)),
    RuleGroup("Letters", "حروف", listOf(Rule.Qalqalah)),
)
