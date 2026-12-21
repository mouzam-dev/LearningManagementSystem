import Foundation

struct Verse {
    var arabic: String
    var english: String
    var reference: String
}

let dailyVerses = [
    Verse(arabic: "فَٱذْكُرُونِىٓ أَذْكُرْكُمْ", english: "So remember Me; I will remember you.", reference: "Al-Baqarah 2:152"),
    Verse(arabic: "إِنَّ مَعَ ٱلْعُسْرِ يُسْرًا", english: "Indeed, with hardship comes ease.", reference: "Ash-Sharh 94:6"),
    Verse(arabic: "أَلَا بِذِكْرِ ٱللَّهِ تَطْمَئِنُّ ٱلْقُلُوبُ", english: "Truly, in the remembrance of Allah hearts find rest.", reference: "Ar-Ra'd 13:28"),
    Verse(arabic: "رَّبِّ زِدْنِى عِلْمًا", english: "My Lord, increase me in knowledge.", reference: "Ta-Ha 20:114"),
    Verse(arabic: "وَمَن يَتَوَكَّلْ عَلَى ٱللَّهِ فَهُوَ حَسْبُهُۥٓ", english: "Whoever puts their trust in Allah, He is enough for them.", reference: "At-Talaq 65:3"),
    Verse(arabic: "لَا يُكَلِّفُ ٱللَّهُ نَفْسًا إِلَّا وُسْعَهَا", english: "Allah does not burden a soul beyond what it can bear.", reference: "Al-Baqarah 2:286"),
    Verse(arabic: "لَا تَقْنَطُوا۟ مِن رَّحْمَةِ ٱللَّهِ", english: "Do not despair of the mercy of Allah.", reference: "Az-Zumar 39:53"),
]

/// The verse for the calendar day `date` falls on in `timeZone`, so it changes at local midnight.
func dailyVerse(on date: Date, timeZone: TimeZone = .current) -> Verse {
    let localSeconds = date.timeIntervalSince1970 + Double(timeZone.secondsFromGMT(for: date))
    return dailyVerses[Int(localSeconds / 86_400) % dailyVerses.count]
}
