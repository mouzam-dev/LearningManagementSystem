import SwiftUI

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

struct Feature: Identifiable {
    var id: String
    var title: String
    var symbol: String
    var gold: Bool
}

struct HomeView: View {
    @Environment(AppModel.self) private var model
    @State private var showAccount = false

    private var verse: Verse {
        dailyVerses[Int(Date().timeIntervalSince1970 / 86_400) % dailyVerses.count]
    }

    private let features: [Feature] = [
        Feature(id: "qaida", title: "Noorani Qaida", symbol: "textformat", gold: true),
        Feature(id: "recite", title: "Recite & check", symbol: "mic", gold: false),
        Feature(id: "memorize", title: "Memorize", symbol: "eye", gold: true),
        Feature(id: "quran", title: "Qur'an", symbol: "book", gold: false),
        Feature(id: "hadith", title: "Hadith", symbol: "text.book.closed", gold: true),
        Feature(id: "arabic", title: "Learn Arabic", symbol: "character.book.closed", gold: false),
        Feature(id: "salah", title: "Salah", symbol: "figure.stand", gold: true),
        Feature(id: "times", title: "Prayer times", symbol: "clock", gold: false),
        Feature(id: "duas", title: "Duas", symbol: "hands.sparkles", gold: true),
        Feature(id: "qibla", title: "Qibla", symbol: "location.north.line", gold: false),
        Feature(id: "mosques", title: "Mosques", symbol: "building.columns", gold: true),
        Feature(id: "translate", title: "Translate", symbol: "waveform", gold: false),
    ]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HeroCard {
                    Text("Verse of the day · \(verse.reference)")
                        .font(.caption)
                        .foregroundStyle(.white.opacity(0.8))
                    Text(verse.arabic)
                        .font(.system(size: 26))
                        .frame(maxWidth: .infinity, alignment: .trailing)
                        .environment(\.layoutDirection, .rightToLeft)
                        .padding(.top, 6)
                    Text("“\(verse.english)”")
                        .font(.subheadline)
                        .padding(.top, 4)
                }

                if model.qaidaPage > 0 {
                    NavigationLink { QaidaView() } label: {
                        HStack(spacing: 12) {
                            Text("ب")
                                .font(.title)
                                .frame(width: 44, height: 44)
                                .background(Palette.gold.opacity(0.15))
                                .clipShape(RoundedRectangle(cornerRadius: 12))
                            VStack(alignment: .leading) {
                                Text("Noorani Qaida").font(.headline).foregroundStyle(Palette.ink)
                                Text("Page \(model.qaidaPage) of 39").font(.subheadline).foregroundStyle(Palette.muted)
                                ProgressView(value: Double(model.qaidaPage), total: 39).tint(Palette.gold)
                            }
                            Spacer()
                        }
                        .padding()
                        .background(Palette.card)
                        .clipShape(RoundedRectangle(cornerRadius: 16))
                    }
                }

                if model.user?.role == "Student" {
                    NavigationLink { MyCoursesView() } label: {
                        Label("My courses", systemImage: "graduationcap")
                            .font(.headline)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding()
                            .background(Palette.card)
                            .clipShape(RoundedRectangle(cornerRadius: 16))
                    }
                }

                Text("Everything").font(.headline).foregroundStyle(Palette.ink)
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 3), spacing: 10) {
                    ForEach(features) { feature in
                        NavigationLink { destination(feature.id) } label: {
                            VStack(spacing: 8) {
                                Image(systemName: feature.symbol)
                                    .font(.title3)
                                    .foregroundStyle(feature.gold ? Palette.goldDeep : Palette.green)
                                    .frame(width: 42, height: 42)
                                    .background((feature.gold ? Palette.gold : Palette.green).opacity(0.12))
                                    .clipShape(RoundedRectangle(cornerRadius: 12))
                                Text(feature.title)
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(Palette.ink)
                                    .multilineTextAlignment(.center)
                            }
                            .frame(maxWidth: .infinity, minHeight: 96)
                            .padding(8)
                            .background(Palette.card)
                            .clipShape(RoundedRectangle(cornerRadius: 16))
                        }
                    }
                }
            }
            .padding()
            .padding(.bottom, 88)
        }
        .dauraScreen()
        .navigationTitle("As-salamu alaykum")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { showAccount = true } label: {
                    Image(systemName: model.isSignedIn ? "person.crop.circle.fill" : "person.crop.circle")
                }
            }
        }
        .sheet(isPresented: $showAccount) { AccountView() }
    }

    @ViewBuilder
    private func destination(_ id: String) -> some View {
        switch id {
        case "qaida": QaidaView()
        case "recite": ReciteView(memorize: false)
        case "memorize": ReciteView(memorize: true)
        case "quran": QuranListView()
        case "hadith": HadithCollectionsView()
        case "arabic": ArabicBooksView()
        case "salah": SalahView()
        case "times": PrayerTimesView()
        case "duas": DuasView()
        case "qibla": QiblaView()
        case "mosques": MosquesView()
        default: TranslateView()
        }
    }
}
