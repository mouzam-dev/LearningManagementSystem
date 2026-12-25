package com.mujassir.daura.core.data.reading

import com.mujassir.daura.core.data.settings.SupportLanguage
import java.time.LocalDate

data class DailyVerse(
    val arabic: String, val english: String,
    /** Word for word from Muhammad Junagarhi's translation (Quran.com, 54): the part of the ayah that [arabic] shows. */
    val urdu: String,
    val reference: String,
    /** The surah's name as Urdu writes it. */
    val surah: String,
) {
    /** The marks keep its numbers in order. */
    val urduReference get() = "سورۃ $surah \u2068${reference.substringAfterLast(' ')}\u2069"

    /** One translation only, in the supporting language. */
    fun shared(language: SupportLanguage) = when (language) {
        SupportLanguage.English -> "$arabic\n\n“$english”\n— $reference"
        SupportLanguage.Urdu -> "$arabic\n\n$urdu\n— $urduReference"
    }

    companion object {
        val all = listOf(
            DailyVerse(
                "فَٱذْكُرُونِىٓ أَذْكُرْكُمْ", "So remember Me; I will remember you.",
                "اس لئے تم میرا ذکر کرو، میں بھی تمہیں یاد کروں گا", "Al-Baqarah 2:152", "البقرہ",
            ),
            DailyVerse(
                "إِنَّ مَعَ ٱلْعُسْرِ يُسْرًا", "Indeed, with hardship comes ease.",
                "بیشک مشکل کے ساتھ آسانی ہے", "Ash-Sharh 94:6", "الشرح",
            ),
            DailyVerse(
                "أَلَا بِذِكْرِ ٱللَّهِ تَطْمَئِنُّ ٱلْقُلُوبُ", "Truly, in the remembrance of Allah hearts find rest.",
                "یاد رکھو اللہ کے ذکر سے ہی دلوں کو تسلی حاصل ہوتی ہے", "Ar-Ra'd 13:28", "الرعد",
            ),
            DailyVerse(
                "رَّبِّ زِدْنِى عِلْمًا", "My Lord, increase me in knowledge.",
                "پروردگار! میرا علم بڑھا", "Ta-Ha 20:114", "طٰہٰ",
            ),
            DailyVerse(
                "وَمَن يَتَوَكَّلْ عَلَى ٱللَّهِ فَهُوَ حَسْبُهُۥٓ", "Whoever puts their trust in Allah, He is enough for them.",
                "جو شخص اللہ پر توکل کرے گا اللہ اسے کافی ہوگا", "At-Talaq 65:3", "الطلاق",
            ),
            DailyVerse(
                "لَا يُكَلِّفُ ٱللَّهُ نَفْسًا إِلَّا وُسْعَهَا", "Allah does not burden a soul beyond what it can bear.",
                "اللہ تعالیٰ کسی جان کو اس کی طاقت سے زیادہ تکلیف نہیں دیتا", "Al-Baqarah 2:286", "البقرہ",
            ),
            DailyVerse(
                "لَا تَقْنَطُوا۟ مِن رَّحْمَةِ ٱللَّهِ", "Do not despair of the mercy of Allah.",
                "تم اللہ کی رحمت سے ناامید نہ ہو جاؤ", "Az-Zumar 39:53", "الزمر",
            ),
        )

        /** The verse of a day on this phone, the same as on the iPhone. It changes at midnight. */
        fun on(day: LocalDate) = all[Math.floorMod(day.toEpochDay(), all.size.toLong()).toInt()]
    }
}
