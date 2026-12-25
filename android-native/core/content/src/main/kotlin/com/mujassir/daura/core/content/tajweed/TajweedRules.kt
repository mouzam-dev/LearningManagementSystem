package com.mujassir.daura.core.content.tajweed

import com.mujassir.daura.core.data.settings.Explained
import com.mujassir.daura.reciteengine.Rule
import kotlinx.serialization.Serializable

/** The rules that have a colour in the Qur'an, in the order the guide lists them. [example]: a word that shows it, by its id. */
enum class TajweedColour(val title: String, val arabic: String, val example: Int, val about: Explained) {
    Necessary("Longest Madd", Rule.MaddNecessary.text.arabic, 35, Explained("Madd lazim: hold it for 6 counts.", "چھ حرکات کے برابر کھینچیں۔")),
    Joined("Joined Madd", Rule.MaddJoined.text.arabic, 81, Explained("Madd muttasil: hold it for 4 or 5 counts.", "چار یا پانچ حرکات کے برابر کھینچیں۔")),
    Separated("Madd of Choice", "مدّ منفصل وعارض", 58, Explained("Madd munfasil, 4 or 5 counts, and the madd before you stop at the end of an ayah, 2, 4 or 6.", "مدِّ منفصل چار یا پانچ حرکات، اور آیت کے آخر میں وقف سے پہلے کی مد دو، چار یا چھ حرکات۔")),
    Natural("Natural Madd", Rule.MaddNatural.text.arabic, 14, Explained("An ordinary long vowel: 2 counts. It is in nearly every line.", "عام مد: دو حرکات۔ یہ تقریباً ہر سطر میں ہے۔")),
    Nasal("Ghunnah", Rule.Ghunnah.text.arabic, 78, Explained("A doubled ن or م: hold the sound in your nose for 2 counts.", "{نّ} یا {مّ}: آواز کو دو حرکات کے برابر ناک میں روکیں۔")),
    Merged("Idgham with Ghunnah", Rule.IdghamGhunnah.text.arabic, 105, Explained("A نْ or tanwin goes into ي ن م و, or a مْ into م: hold it in your nose for 2 counts.", "{نْ} یا تنوین {ي ن م و} میں، یا {مْ} اگلی {م} میں مل جائے: دو حرکات کے برابر غنہ کریں۔")),
    MergedPlain("Idgham without Ghunnah", Rule.Idgham.text.arabic, 72, Explained("A نْ or tanwin goes straight into ل or ر, with no sound in your nose.", "{نْ} یا تنوین سیدھی {ل} یا {ر} میں مل جاتی ہے، غنہ کے بغیر۔")),
    Hidden("Ikhfa", Rule.Ikhfa.text.arabic, 122, Explained("Hide the نْ, tanwin or مْ before the next letter and hold it in your nose for 2 counts.", "{نْ}، تنوین یا {مْ} کو اگلے حرف سے پہلے چھپائیں اور دو حرکات کے برابر غنہ کریں۔")),
    Turned("Iqlab", Rule.Iqlab.text.arabic, 437, Explained("A نْ or tanwin before ب is said as a hidden م, for 2 counts.", "{ب} سے پہلے {نْ} یا تنوین چھپی ہوئی {م} کی طرح پڑھی جاتی ہے، دو حرکات کے برابر۔")),
    Qalqalah("Qalqalah", Rule.Qalqalah.text.arabic, 97, Explained("The letters ق ط ب ج د without a vowel: let the letter bounce.", "حروف {ق ط ب ج د} پر حرکت نہ ہو تو حرف کو جنبش دیں۔")),
    Heavy("Heavy Letters", "تفخيم", 27, Explained("Tafkhim: خ ص ض غ ط ق ظ, a heavy ر, and the ل of Allah after a fatha or damma. Say them with a full mouth.", "تفخیم: {خ ص ض غ ط ق ظ}، موٹی {ر}، اور لفظ اللہ کا {ل} جب اس سے پہلے زبر یا پیش ہو۔ انہیں منہ بھر کر پڑھیں۔")),
    Silent("Not Said", "لا يُنطق", 49, Explained("Letters that are written but not said when you read on.", "وہ حروف جو لکھے جاتے ہیں مگر ملا کر پڑھنے میں ادا نہیں ہوتے۔"));
}

/** A rule as tajweed.json names it, by its [letter]. */
enum class TajweedRule(val letter: Char, val colour: TajweedColour, val text: RuleText) {
    Necessary('N', TajweedColour.Necessary, Rule.MaddNecessary.text),
    Joined('J', TajweedColour.Joined, Rule.MaddJoined.text),
    Separated('S', TajweedColour.Separated, Rule.MaddSeparated.text),
    // A soft madd at a stop is held the same way.
    AtStop('A', TajweedColour.Separated, Rule.MaddAtStop.text.let { RuleText(it.title, it.arabic, Explained("A long vowel, or a وْ or يْ after a fatha, before the last letter when you stop on the word.", "جب لفظ پر وقف کریں تو آخری حرف سے پہلے مد کا حرف ہو، یا زبر کے بعد {وْ} یا {يْ}۔"), it.tip) }),
    Natural('R', TajweedColour.Natural, Rule.MaddNatural.text),
    Ghunnah('G', TajweedColour.Nasal, Rule.Ghunnah.text),
    Ikhfa('I', TajweedColour.Hidden, Rule.Ikhfa.text),
    Iqlab('B', TajweedColour.Turned, Rule.Iqlab.text),
    IdghamGhunnah('W', TajweedColour.Merged, Rule.IdghamGhunnah.text),
    Idgham('D', TajweedColour.MergedPlain, Rule.Idgham.text),
    Qalqalah('Q', TajweedColour.Qalqalah, Rule.Qalqalah.text),
    Silent('H', TajweedColour.Silent, RuleText("Not Said", "لا يُنطق", Explained("A letter that is written but not said when you read on.", "وہ حرف جو لکھا جاتا ہے مگر ملا کر پڑھنے میں ادا نہیں ہوتا۔"), Explained("Pass over it to the next letter.", "اسے چھوڑ کر اگلے حرف پر جائیں۔"))),
    MimIkhfa('K', TajweedColour.Hidden, RuleText("Ikhfa of Mim", "إخفاء شفوي", Explained("A مْ before ب is hidden lightly.", "{ب} سے پہلے {مْ} ہلکی سی چھپا کر پڑھی جاتی ہے۔"), Explained("Close your lips lightly and hold the sound in your nose for 2 counts.", "ہونٹ ہلکے سے ملائیں اور آواز دو حرکات کے برابر ناک میں روکیں۔"))),
    MimIdgham('V', TajweedColour.Merged, RuleText("Idgham of Mim", "إدغام شفوي", Explained("A مْ merges into the م after it.", "{مْ} اپنے بعد والی {م} میں مل جاتی ہے۔"), Explained("Say one doubled م and hold it in your nose for 2 counts.", "تشدید والی ایک {م} پڑھیں اور دو حرکات کے برابر غنہ کریں۔"))),
    LetterIdgham('M', TajweedColour.Silent, RuleText("Idgham of Letters", "إدغام", Explained("A letter without a vowel merges into the same or a close letter after it.", "ساکن حرف اپنے بعد آنے والے اسی یا قریبی حرف میں مل جاتا ہے۔"), Explained("Go straight into the next letter and double it.", "سیدھا اگلے حرف پر جائیں اور اسے تشدید سے پڑھیں۔"))),
    Heavy('T', TajweedColour.Heavy, RuleText("Heavy Letters", "تفخيم", Explained("The letters خ ص ض غ ط ق ظ are always heavy: the back of the tongue is raised.", "حروف {خ ص ض غ ط ق ظ} ہمیشہ موٹے پڑھے جاتے ہیں: زبان کا پچھلا حصہ اوپر اٹھتا ہے۔"), Explained("Fill your mouth with the sound. It is fullest with a fatha and least with a kasra.", "آواز سے منہ بھر لیں۔ زبر کے ساتھ حرف سب سے زیادہ موٹا اور زیر کے ساتھ سب سے کم ہوتا ہے۔"))),
    HeavyRa('E', TajweedColour.Heavy, RuleText("Heavy Ra", "تفخيم الراء", Explained("A ر is heavy with a fatha or damma, and mostly when it has no vowel and follows one of them.", "{ر} پر زبر یا پیش ہو تو موٹی پڑھی جاتی ہے، اور اکثر اس وقت بھی جب {ر} ساکن ہو اور اس سے پہلے زبر یا پیش ہو۔"), Explained("Raise the back of your tongue, and do not let the ر roll on.", "زبان کا پچھلا حصہ اوپر اٹھائیں، اور {ر} کو بار بار نہ دہرائیں۔"))),
    HeavyLam('L', TajweedColour.Heavy, RuleText("Heavy Lam of Allah", "تفخيم لام الجلالة", Explained("The ل of Allah is heavy after a fatha or damma, and light after a kasra.", "لفظ اللہ کا {ل} زبر یا پیش کے بعد موٹا، اور زیر کے بعد باریک پڑھا جاتا ہے۔"), Explained("Raise the back of your tongue for the ل only, and keep the ه light.", "زبان کا پچھلا حصہ صرف {ل} کے لیے اٹھائیں، اور {ه} کو باریک رکھیں۔")));

    companion object { private val byLetter = entries.associateBy { it.letter }; fun of(letter: Char) = byLetter[letter] }
}

/**
 * Which outlines of a word a rule falls on: [parts] counts the closed lines its glyphs are drawn with, from the left, and
 * [runs] are ranges of them. Where two overlap, the later one is on top. A pause mark after a space is not counted.
 */
class TajweedWord internal constructor(val parts: Int, val runs: List<Pair<TajweedRule, IntRange>>)

/** The coloured letters of every word, for the two Qur'an fonts. Made by `tools/tajweed_shapes.py`. */
class TajweedShapes internal constructor(private val ways: List<String>, private val hafs: List<Int>, private val indopak: List<Int>) {
    private val made = arrayOfNulls<TajweedWord>(ways.size)
    fun hafs(id: Int) = word(hafs, id)
    fun indopak(id: Int) = word(indopak, id)

    private fun word(list: List<Int>, id: Int): TajweedWord? {
        val way = list.getOrNull(id - 1) ?: return null
        return made[way] ?: read(ways[way]).also { made[way] = it }
    }

    @Serializable internal class File(val source: String, val ways: List<String>, val hafs: List<Int>, val indopak: List<Int>)

    companion object {
        /** Such as "12 E7:3 R3:1": 12 outlines, a heavy ر on three from the eighth, a madd on the fourth. */
        internal fun read(way: String): TajweedWord {
            val pieces = way.split(' ').filter { it.isNotEmpty() }
            return TajweedWord(pieces.first().toInt(), pieces.drop(1).mapNotNull { run ->
                val (first, count) = run.drop(1).split(':').map { it.toInt() }
                TajweedRule.of(run[0])?.let { it to (first until first + count) }
            })
        }
    }
}

/**
 * The letters of لا in the Indo-Pak font are one glyph, and stay so. Its other joined pairs, such as فی, would hide a
 * colour on the second letter, so a coloured word without لا is set without them. `tools/tajweed_shapes.py` and iOS too.
 */
object TajweedText {
    private val lamAlif = Regex("ل[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED]*[اأإآٱ]")
    const val APART = "'liga' 0"
    fun features(indopakWord: String): String? = if (lamAlif.containsMatchIn(indopakWord)) null else APART
}
