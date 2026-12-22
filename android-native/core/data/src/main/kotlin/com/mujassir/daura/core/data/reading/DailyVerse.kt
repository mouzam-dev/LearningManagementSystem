package com.mujassir.daura.core.data.reading

import java.time.LocalDate

data class DailyVerse(val arabic: String, val english: String, val reference: String) {
    val shared get() = "$arabic\n\n“$english”\n— $reference"

    companion object {
        val all = listOf(
            DailyVerse("فَٱذْكُرُونِىٓ أَذْكُرْكُمْ", "So remember Me; I will remember you.", "Al-Baqarah 2:152"),
            DailyVerse("إِنَّ مَعَ ٱلْعُسْرِ يُسْرًا", "Indeed, with hardship comes ease.", "Ash-Sharh 94:6"),
            DailyVerse("أَلَا بِذِكْرِ ٱللَّهِ تَطْمَئِنُّ ٱلْقُلُوبُ", "Truly, in the remembrance of Allah hearts find rest.", "Ar-Ra'd 13:28"),
            DailyVerse("رَّبِّ زِدْنِى عِلْمًا", "My Lord, increase me in knowledge.", "Ta-Ha 20:114"),
            DailyVerse("وَمَن يَتَوَكَّلْ عَلَى ٱللَّهِ فَهُوَ حَسْبُهُۥٓ", "Whoever puts their trust in Allah, He is enough for them.", "At-Talaq 65:3"),
            DailyVerse("لَا يُكَلِّفُ ٱللَّهُ نَفْسًا إِلَّا وُسْعَهَا", "Allah does not burden a soul beyond what it can bear.", "Al-Baqarah 2:286"),
            DailyVerse("لَا تَقْنَطُوا۟ مِن رَّحْمَةِ ٱللَّهِ", "Do not despair of the mercy of Allah.", "Az-Zumar 39:53"),
        )

        /** The verse of a day on this phone, the same as on the iPhone. It changes at midnight. */
        fun on(day: LocalDate) = all[Math.floorMod(day.toEpochDay(), all.size.toLong()).toInt()]
    }
}
