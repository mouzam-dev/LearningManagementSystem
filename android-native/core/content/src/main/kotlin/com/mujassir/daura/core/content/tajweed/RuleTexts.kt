package com.mujassir.daura.core.content.tajweed

import com.mujassir.daura.core.data.settings.Explained
import com.mujassir.daura.reciteengine.Rule

// The rules, explained in English and Urdu. Their names stay Arabic in Urdu. Arabic inside an Urdu sentence is marked as
// {letters}, for the chosen Arabic font. iOS has the same texts in Tajweed.swift and TajweedUrdu.swift.

/** [meaning]: what the rule is. [tip]: what to do about it. */
class RuleText(val title: String, val arabic: String, val meaning: Explained, val tip: Explained)

private val texts = mapOf(
    Rule.Word to RuleText(
        "Word", "كلمة",
        Explained("The word was left out or not heard.", "لفظ رہ گیا یا سنائی نہیں دیا۔"),
        Explained("Listen to the word, then recite the ayah again without a gap.", "لفظ سنیں، پھر رکے بغیر آیت دوبارہ پڑھیں۔"),
    ),
    Rule.Letter to RuleText(
        "Letter", "حرف",
        Explained("A letter did not sound right, or one was dropped or added.", "کوئی حرف درست ادا نہیں ہوا، رہ گیا یا زیادہ ہو گیا۔"),
        Explained("Listen to the word and copy where each letter comes from.", "لفظ سنیں اور ہر حرف کو اس کے مخرج سے ادا کریں۔"),
    ),
    Rule.Vowel to RuleText(
        "Vowel", "حركة",
        Explained("A short vowel (fatha, kasra or damma) did not sound right.", "زبر، زیر یا پیش درست ادا نہیں ہوا۔"),
        Explained("Listen for the vowel, then say the word slowly.", "حرکت کو غور سے سنیں، پھر لفظ آہستہ پڑھیں۔"),
    ),
    Rule.Shadda to RuleText(
        "Shadda", "شدّة",
        Explained("A letter with a shadda is said twice, joined together.", "تشدید والا حرف دو بار، ملا کر پڑھا جاتا ہے۔"),
        Explained("Rest on the letter for a moment before you go on.", "آگے بڑھنے سے پہلے حرف پر ذرا ٹھہریں۔"),
    ),
    Rule.MaddNatural to RuleText(
        "Natural Madd", "مدّ طبيعي",
        Explained("A long vowel with no hamza or sukun after it.", "مد کا وہ حرف جس کے بعد ہمزہ یا سکون نہ ہو۔"),
        Explained("Hold it for 2 counts, no more and no less.", "دو حرکات کے برابر کھینچیں، نہ کم نہ زیادہ۔"),
    ),
    Rule.MaddSeparated to RuleText(
        "Madd Munfasil", "مدّ منفصل",
        Explained("A long vowel ends a word and the next word begins with a hamza.", "مد کا حرف لفظ کے آخر میں ہو اور اگلا لفظ ہمزہ سے شروع ہو۔"),
        Explained("Hold it for 4 or 5 counts. Some ways of reciting use 2.", "چار یا پانچ حرکات کے برابر کھینچیں۔ بعض طریقوں میں دو حرکات بھی ہیں۔"),
    ),
    Rule.MaddJoined to RuleText(
        "Madd Muttasil", "مدّ متّصل",
        Explained("A long vowel with a hamza after it in the same word.", "مد کے حرف کے بعد اسی لفظ میں ہمزہ ہو۔"),
        Explained("Hold it for 4 or 5 counts, never as short as 2.", "چار یا پانچ حرکات کے برابر کھینچیں، دو حرکات جتنا مختصر کبھی نہ کریں۔"),
    ),
    Rule.MaddNecessary to RuleText(
        "Madd Lazim", "مدّ لازم",
        Explained("A long vowel before a letter that always has a sukun or shadda.", "مد کے حرف کے بعد ایسا حرف ہو جس پر ہمیشہ سکون یا تشدید ہو۔"),
        Explained("Hold it for a full 6 counts.", "پوری چھ حرکات کے برابر کھینچیں۔"),
    ),
    Rule.MaddAtStop to RuleText(
        "Madd ʿArid", "مدّ عارض للسكون",
        Explained("A long vowel before the last letter, when you stop on the word.", "جب لفظ پر وقف کریں تو آخری حرف سے پہلے مد کا حرف ہو۔"),
        Explained("Hold it for 2, 4 or 6 counts, and keep to one of them.", "دو، چار یا چھ حرکات کے برابر کھینچیں، اور ایک ہی مقدار پر قائم رہیں۔"),
    ),
    Rule.MaddSoft to RuleText(
        "Madd Lin", "مدّ لين",
        Explained("A وْ or يْ after a fatha, before the last letter when you stop.", "زبر کے بعد {وْ} یا {يْ}، جب وقف کرتے ہوئے آخری حرف سے پہلے ہو۔"),
        Explained("Hold it softly for 2, 4 or 6 counts when you stop.", "وقف میں نرمی سے دو، چار یا چھ حرکات کے برابر کھینچیں۔"),
    ),
    Rule.MaddBadal to RuleText(
        "Madd Badal", "مدّ بدل",
        Explained("A long vowel straight after a hamza.", "ہمزہ کے فوراً بعد مد کا حرف ہو۔"),
        Explained("Hold it for 2 counts, like a natural madd.", "مدِّ طبعی کی طرح دو حرکات کے برابر کھینچیں۔"),
    ),
    Rule.MaddEven to RuleText(
        "Even Madd", "تسوية المدود",
        Explained("Every madd of the same kind is held equally long in one recitation.", "ایک تلاوت میں ایک قسم کی ہر مد برابر کھینچی جاتی ہے۔"),
        Explained("Pick one length for this kind of madd and keep it to the end.", "اس مد کی ایک مقدار چن لیں اور آخر تک وہی رکھیں۔"),
    ),
    Rule.MaddExtra to RuleText(
        "Extra Madd", "مدّ زائد",
        Explained("A short vowel was stretched where there is no madd.", "جہاں مد نہیں ہے وہاں حرکت کو کھینچا گیا۔"),
        Explained("Keep the vowel short and go straight to the next letter.", "حرکت مختصر رکھیں اور فوراً اگلے حرف پر جائیں۔"),
    ),
    Rule.Ghunnah to RuleText(
        "Ghunnah", "غنّة",
        Explained("The nasal sound of نّ and مّ.", "{نّ} اور {مّ} کی ناک سے نکلنے والی آواز۔"),
        Explained("Hold the sound in your nose for 2 counts.", "آواز کو دو حرکات کے برابر ناک میں روکیں۔"),
    ),
    Rule.Qalqalah to RuleText(
        "Qalqalah", "قلقلة",
        Explained("The letters ق ط ب ج د bounce lightly when they have a sukun.", "حروف {ق ط ب ج د} ساکن ہوں تو ہلکی سی جنبش کے ساتھ ادا ہوتے ہیں۔"),
        Explained("Let the letter bounce, without adding a vowel.", "حرف کو جنبش دیں، مگر کوئی حرکت نہ بڑھائیں۔"),
    ),
    Rule.Ikhfa to RuleText(
        "Ikhfa", "إخفاء",
        Explained("A نْ or tanwin before one of 15 letters is hidden, between clear and merged.", "پندرہ حروف میں سے کسی سے پہلے {نْ} یا تنوین چھپا کر پڑھی جاتی ہے، اظہار اور ادغام کے درمیان۔"),
        Explained("Keep your tongue off the ن and hold the sound in your nose for 2 counts.", "زبان کو {ن} کی جگہ نہ لگائیں اور آواز دو حرکات کے برابر ناک میں روکیں۔"),
    ),
    Rule.Iqlab to RuleText(
        "Iqlab", "إقلاب",
        Explained("A نْ or tanwin before ب turns into a hidden م.", "{ب} سے پہلے {نْ} یا تنوین، چھپی ہوئی {م} سے بدل جاتی ہے۔"),
        Explained("Close your lips lightly and hold the sound in your nose for 2 counts.", "ہونٹ ہلکے سے ملائیں اور آواز دو حرکات کے برابر ناک میں روکیں۔"),
    ),
    Rule.IdghamGhunnah to RuleText(
        "Idgham with Ghunnah", "إدغام بغنّة",
        Explained("A نْ or tanwin merges into ي ن م و with a nasal sound.", "{نْ} یا تنوین {ي ن م و} میں غنہ کے ساتھ مل جاتی ہے۔"),
        Explained("Do not say the ن. Go into the next letter and hold it in your nose for 2 counts.", "{ن} نہ پڑھیں۔ اگلے حرف میں ملا کر دو حرکات کے برابر غنہ کریں۔"),
    ),
    Rule.Idgham to RuleText(
        "Idgham without Ghunnah", "إدغام بلا غنّة",
        Explained("A نْ or tanwin merges into ل or ر with no nasal sound.", "{نْ} یا تنوین {ل} یا {ر} میں غنہ کے بغیر مل جاتی ہے۔"),
        Explained("Do not say the ن. Go straight into the ل or ر.", "{ن} نہ پڑھیں۔ سیدھا {ل} یا {ر} پر جائیں۔"),
    ),
)
val Rule.text: RuleText get() = texts.getValue(this)

/** Checked in both modes, and what is checked. The others are checked only in Tajweed. */
val basicRules = listOf(
    Rule.Word to Explained("Every word is recited, and in order.", "ہر لفظ پڑھا جائے، اور ترتیب سے پڑھا جائے۔"),
    Rule.Letter to Explained("Each letter sounds right, with none dropped or added.", "ہر حرف درست ادا ہو، نہ کوئی رہے نہ بڑھے۔"),
    Rule.Vowel to Explained("Fatha, kasra, damma and sukun.", "زبر، زیر، پیش اور سکون۔"),
    Rule.Shadda to Explained("The letter with a shadda is doubled.", "تشدید والا حرف دہرا ادا ہو۔"),
)

class RuleGroup(val title: String, val arabic: String, val rules: List<Rule>)
val ruleGroups = listOf(
    RuleGroup("Madd", "مدّ", Rule.tajweed.filter { it.key.startsWith("madd") }),
    RuleGroup("Nun, Mim and Tanwin", "نون وميم وتنوين", listOf(Rule.Ghunnah, Rule.Ikhfa, Rule.Iqlab, Rule.IdghamGhunnah, Rule.Idgham)),
    RuleGroup("Letters", "حروف", listOf(Rule.Qalqalah)),
)
