package com.mujassir.daura.core.audio

import com.mujassir.daura.core.data.settings.setting
import java.util.Locale

/** Somebody whose recordings can be played and downloaded: a reciter of the Qur'an, or the voice of a translation. */
sealed interface Speaker {
    /** Below 1000 for reciters (Quran.com's numbers; ours from 901), above for voices: downloads are kept by this number for both. */
    val id: Int
    val name: String

    companion object {
        fun find(id: Int): Speaker? = Voice.find(id) ?: Reciter.all.firstOrNull { it.id == id }
    }
}

data class Reciter(override val id: Int, override val name: String, val arabic: String, val style: String, val photo: String) : Speaker {
    /** The photo comes with the app: [photo] is its place in the assets. */
    val hasOwnPhoto get() = photo.startsWith("reciter-times/")
    /** null: it comes with the app, or there is none and initials are shown. */
    val photoUrl get() = if (photo.isEmpty() || hasOwnPhoto) null else "https://static.qurancdn.com/images/reciters/$photo"
    /** The times come with the app (assets/reciter-times), as Quran.com does not have them. */
    val isBundled get() = id in 901..999
    val isMurattal get() = style == "Murattal"

    companion object {
        /** He leaves time to repeat after every ayah. Lessons use him unless another was chosen. */
        const val MUALLIM = 12
        val all = listOf(
            Reciter(7, "Mishary Rashid Alafasy", "مشاري راشد العفاسي", "Murattal", "6/mishary-rashid-alafasy-profile.jpeg"),
            Reciter(2, "AbdulBaset AbdulSamad", "عبد الباسط عبد الصمد", "Murattal", "1/abdelbasset-profile.jpeg"),
            Reciter(1, "AbdulBaset AbdulSamad", "عبد الباسط عبد الصمد", "Mujawwad", "1/abdelbasset-profile.jpeg"),
            Reciter(3, "Abdur-Rahman as-Sudais", "عبد الرحمن السديس", "Murattal", "2/abdul-rahman-al-sudais-profile.jpeg"),
            Reciter(10, "Sa'ud ash-Shuraim", "سعود الشريم", "Murattal", "8/saoud-shuraim-profile.jpeg"),
            Reciter(6, "Mahmoud Khalil Al-Husary", "محمود خليل الحصري", "Murattal", "5/mahmoud-khalil-al-hussary-profile.png"),
            Reciter(12, "Mahmoud Khalil Al-Husary", "محمود خليل الحصري", "Muallim", "5/mahmoud-khalil-al-hussary-profile.png"),
            Reciter(9, "Mohamed Siddiq al-Minshawi", "محمد صديق المنشاوي", "Murattal", "7/mohamed-siddiq-el-minshawi-profile.jpeg"),
            Reciter(4, "Abu Bakr al-Shatri", "أبو بكر الشاطري", "Murattal", "3/abu-bakr-al-shatri-pofile.jpeg"),
            Reciter(5, "Hani ar-Rifai", "هاني الرفاعي", "Murattal", "4/hani-ar-rifai-profile.jpeg"),
            Reciter(97, "Yasser Ad-Dussary", "ياسر الدوسري", "Murattal", "20/yasser-profile.png"),
            Reciter(161, "Khalifah Al-Tunaiji", "خليفة الطنيجي", "Murattal", "11/khalifa-al-tunaiji-profile.jpeg"),
            // From MP3Quran.net.
            Reciter(901, "Muhammad Ayyub", "محمد أيوب", "Murattal", "reciter-times/901/photo.png"),
            Reciter(902, "Ali Al-Hudhaify", "علي الحذيفي", "Murattal", "reciter-times/902/photo.jpg"),
        )
        /** Said under the lists of reciters. */
        const val SOURCES = "Recitations, timings and photos from Quran.com. Muhammad Ayyub and Ali Al-Hudhaify from MP3Quran.net."
        /** An unknown number is the first. */
        fun find(id: Int) = all.firstOrNull { it.id == id } ?: all.first()
    }
}

/** A translation read aloud, one recording for each ayah, from EveryAyah.com or, with a whole address as [path], QuranEnc.com, which does not name its readers: [name] is the translation's then. */
data class Voice(
    override val id: Int, val language: String, override val name: String, /** The translation's number and translator. */ val translation: Int, val translator: String,
    private val path: String, /** Kilobytes of each surah. */ val sizes: List<Int>,
) : Speaker {
    fun url(surah: Int, ayah: Int) = "${if (path.startsWith("https")) path else "https://everyayah.com/data/$path"}/${file(surah, ayah)}"
    /** Who reads it, for the list of translations. */
    val credit get() = if (name == translator) "Recording from QuranEnc.com" else "Read aloud by $name"

    companion object {
        fun file(surah: Int, ayah: Int) = String.format(Locale.ROOT, "%03d%03d.mp3", surah, ayah)
        fun find(id: Int) = all.firstOrNull { it.id == id }
        fun of(translation: Int) = all.firstOrNull { it.translation == translation }
        val all by lazy {
            listOf(
                Voice(1001, "English", "Ibrahim Walk", 20, "Saheeh International", "English/Sahih_Intnl_Ibrahim_Walk_192kbps", walk),
                Voice(1002, "Urdu", "Shamshad Ali Khan", 234, "Fateh Muhammad Jalandhari", "translations/urdu_shamshad_ali_khan_46kbps", khan),
                Voice(1003, "Tamil", "Omar Sharif, abridged", 9001, "Omar Sharif, abridged", "https://d.quranenc.com/data/audio/tamil_omar_brief", omar),
            )
        }

        private val walk = listOf(
        957, 118786, 68880, 71964, 52137, 59648, 63552, 23479, 49405, 34297, 36594, 32267, 15944, 15831, 14074, 34761, 31119, 31459, 20374,
        27321, 23288, 24461, 21364, 25434, 18653, 29353, 23748, 28253, 20609, 17463, 11230, 7651, 26940, 17383, 15852, 15718, 20226, 16315,
        23635, 24773, 16591, 17756, 18173, 8057, 9870, 12721, 10667, 11625, 6634, 8029, 7979, 6917, 7295, 7419, 7903, 9121, 11579, 9527,
        9175, 7084, 3934, 3510, 3641, 5074, 5529, 5075, 6243, 6513, 5900, 4593, 4642, 5570, 4035, 5530, 3711, 5133, 4350, 3915, 4139, 3238,
        2549, 1765, 3714, 2389, 2371, 1358, 1522, 2043, 3133, 1714, 1381, 1690, 911, 689, 783, 1567, 568, 1745, 715, 972, 887, 669, 353,
        737, 458, 424, 556, 303, 450, 402, 498, 326, 452, 498,
        )
        private val khan = listOf(
        251, 41712, 22243, 25954, 18972, 20648, 23802, 9284, 16189, 12070, 13014, 11963, 5821, 5559, 4720, 11847, 8894, 10004, 5590, 8421,
        8570, 9352, 7470, 8709, 6100, 8413, 7904, 8963, 6399, 4826, 3271, 2431, 8596, 5510, 4391, 4410, 5548, 4425, 6884, 8086, 5301, 5094,
        5191, 2079, 2753, 3750, 3537, 3447, 2011, 2589, 2362, 1899, 2174, 2190, 2512, 2307, 3492, 2779, 2704, 1800, 1188, 930, 1116, 1563,
        1823, 1776, 1932, 1928, 1678, 1377, 1237, 1581, 1188, 1643, 1098, 1481, 1106, 1153, 1248, 940, 774, 531, 1039, 770, 719, 457, 543,
        625, 1032, 504, 504, 543, 346, 227, 211, 594, 170, 500, 242, 303, 264, 227, 98, 227, 145, 127, 180, 129, 262, 143, 148, 117, 164,
        191,
        )
        private val omar = listOf(
        803, 118282, 74210, 81251, 59316, 66144, 75296, 28215, 54937, 39852, 42462, 40203, 19813, 18749, 17192, 42574, 39104, 38889, 23395, 32699,
        31618, 32918, 27936, 29662, 23276, 36508, 30111, 36204, 22841, 21824, 12441, 9366, 30637, 21125, 17310, 18586, 26879, 21795, 28144, 29880,
        21845, 20770, 25040, 9862, 11252, 16439, 15915, 16384, 8292, 10897, 10190, 9807, 11450, 10877, 12581, 11752, 13431, 10464, 10936, 9185,
        4859, 4002, 4734, 5854, 7010, 6133, 8027, 8625, 7506, 6162, 5895, 7656, 5603, 7413, 5769, 6990, 5564, 5273, 5164, 4095,
        3209, 2335, 4254, 2704, 2713, 1802, 1973, 2901, 3799, 1994, 1788, 2080, 1094, 668, 932, 2018, 555, 2038, 856, 1182,
        973, 955, 370, 942, 564, 512, 744, 345, 590, 437, 567, 572, 553, 726,
        )
    }
}

/** The settings of listening and reading. Everyone on the phone shares them. */
object ListenSettings {
    val reciter = setting("mushaf.reciter", 7)
    /** How fast the readers' reciter speaks. Lessons have a speed of their own. */
    val speed = setting("mushaf.speed", 1.0)
    /** One translation for both readers. */
    val translation = setting("quran.translation", 20)
    /** Under each ayah in the flowing reader. */
    val showTranslation = setting("quran.showTranslation", false)
    /** Somebody chose to listen with the translation: it shows over the mushaf and may be read aloud. */
    val listenTranslation = setting("mushaf.listenTranslation", false)
    val readAloud = setting("mushaf.readTranslation", true)
    /** Of the Arabic in the flowing reader, 20 to 52 sp. */
    val arabicSize = setting("quran.arabicSize", 28)
    /** The flowing reader's look: a number beside each ayah, the step of its line height from 1 to 5, and the ayat in one running text. */
    val ayahNumbers = setting("flowing.ayahNumbers", false)
    val lineHeight = setting("flowing.lineHeight", 3)
    val continuous = setting("flowing.continuous", false)
    /** How fast the page moves in Reading Mode, 1 to 10. */
    val readingSpeed = setting("quran.readingSpeed", 3)
    /** Reading Mode listens to the user instead, marks the words as they read them and moves at their pace. */
    val readingMic = com.mujassir.daura.core.data.settings.Settings.readingMic
}
