import Foundation

struct Verse {
    var arabic: String
    var english: String
    /// Word for word from Muhammad Junagarhi's translation (Quran.com, 54): the part of the ayah that `arabic` shows.
    var urdu: String
    var reference: String
    /// The surah's name as Urdu writes it.
    var surah: String

    /// The reference in Urdu. The marks keep its numbers in order there.
    var urduReference: String { "سورۃ \(surah) \u{2068}\(reference.split(separator: " ").last ?? "")\u{2069}" }
}

let dailyVerses = [
    Verse(arabic: "فَٱذْكُرُونِىٓ أَذْكُرْكُمْ", english: "So remember Me; I will remember you.",
          urdu: "اس لئے تم میرا ذکر کرو، میں بھی تمہیں یاد کروں گا", reference: "Al-Baqarah 2:152", surah: "البقرہ"),
    Verse(arabic: "إِنَّ مَعَ ٱلْعُسْرِ يُسْرًا", english: "Indeed, with hardship comes ease.",
          urdu: "بیشک مشکل کے ساتھ آسانی ہے", reference: "Ash-Sharh 94:6", surah: "الشرح"),
    Verse(arabic: "أَلَا بِذِكْرِ ٱللَّهِ تَطْمَئِنُّ ٱلْقُلُوبُ", english: "Truly, in the remembrance of Allah hearts find rest.",
          urdu: "یاد رکھو اللہ کے ذکر سے ہی دلوں کو تسلی حاصل ہوتی ہے", reference: "Ar-Ra'd 13:28", surah: "الرعد"),
    Verse(arabic: "رَّبِّ زِدْنِى عِلْمًا", english: "My Lord, increase me in knowledge.",
          urdu: "پروردگار! میرا علم بڑھا", reference: "Ta-Ha 20:114", surah: "طٰہٰ"),
    Verse(arabic: "وَمَن يَتَوَكَّلْ عَلَى ٱللَّهِ فَهُوَ حَسْبُهُۥٓ", english: "Whoever puts their trust in Allah, He is enough for them.",
          urdu: "جو شخص اللہ پر توکل کرے گا اللہ اسے کافی ہوگا", reference: "At-Talaq 65:3", surah: "الطلاق"),
    Verse(arabic: "لَا يُكَلِّفُ ٱللَّهُ نَفْسًا إِلَّا وُسْعَهَا", english: "Allah does not burden a soul beyond what it can bear.",
          urdu: "اللہ تعالیٰ کسی جان کو اس کی طاقت سے زیادہ تکلیف نہیں دیتا", reference: "Al-Baqarah 2:286", surah: "البقرہ"),
    Verse(arabic: "لَا تَقْنَطُوا۟ مِن رَّحْمَةِ ٱللَّهِ", english: "Do not despair of the mercy of Allah.",
          urdu: "تم اللہ کی رحمت سے ناامید نہ ہو جاؤ", reference: "Az-Zumar 39:53", surah: "الزمر"),
]

/// The verse for the calendar day `date` falls on in `timeZone`, so it changes at local midnight.
func dailyVerse(on date: Date, timeZone: TimeZone = .current) -> Verse {
    let localSeconds = date.timeIntervalSince1970 + Double(timeZone.secondsFromGMT(for: date))
    return dailyVerses[Int(localSeconds / 86_400) % dailyVerses.count]
}
