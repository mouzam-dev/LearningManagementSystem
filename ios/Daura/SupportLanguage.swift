import SwiftUI

/// The language shown beside the app's English in Learn. To add one, add its case here with its titles, and its text to
/// Learn Salah, Duas and Hadith; offer it only once all of that is there.
enum SupportLanguage: String, CaseIterable, Identifiable {
    case english = "en", urdu = "ur"

    static let key = "support.language"
    static var current: SupportLanguage { UserDefaults.standard.string(forKey: key).flatMap(Self.init) ?? .english }
    var id: String { rawValue }

    var name: String {
        switch self {
        case .english: "English"
        case .urdu: "Urdu (اردو)"
        }
    }

    /// A section's name in this language; none in English, which it has already.
    func title(_ section: LearnSection) -> String? {
        switch self {
        case .english: nil
        case .urdu:
            switch section {
            case .qaida: "نورانی قاعدہ"
            case .nazra: "ناظرہ قرآن"
            case .hifz: "حفظ قرآن"
            case .arabic: "عربی سیکھیں"
            case .duas: "دعائیں"
            case .hadith: "احادیث"
            case .salah: "نماز سیکھیں"
            }
        }
    }

    /// Also turns the translations of Learn Salah, Duas and Hadith to it. Each can be changed again in its own menu.
    func choose() {
        let defaults = UserDefaults.standard
        defaults.set(rawValue, forKey: Self.key)
        defaults.set((self == .urdu ? SalahLanguage.urdu : .english).rawValue, forKey: SalahLanguage.storageKey)
        for book in [LearnBook.duas, .hadith] { defaults.set((self == .urdu ? DuaMeaning.urdu : .english).rawValue, forKey: book.meaning) }
        Task { @MainActor in WidgetSync.refresh() } // the verse widget shows it
    }

    /// Before there was this setting each section had its own language. The first time, they all take this one's.
    static func start() {
        if UserDefaults.standard.string(forKey: key) == nil { SupportLanguage.english.choose() }
    }
}

/// Asks, once, whether the whole app should have the language someone chose for the translations of Learn Salah, Duas or Hadith.
@MainActor @Observable
final class SupportOffer {
    static let shared = SupportOffer()
    private static let askedKey = "support.asked"

    /// The language to ask about; RootView shows the question.
    var language: SupportLanguage?

    private init() {}

    func chose(_ chosen: SupportLanguage) {
        let defaults = UserDefaults.standard
        guard chosen != .english, chosen != .current, !defaults.bool(forKey: Self.askedKey) else { return }
        defaults.set(true, forKey: Self.askedKey)
        language = chosen
    }
}

enum LearnSection { case qaida, nazra, hifz, arabic, duas, hadith, salah }

/// A section's name in the supporting language, to stand after the English one. Nothing when that is English.
struct SupportTitle: View {
    var section: LearnSection
    var font = Font.subheadline
    @AppStorage(SupportLanguage.key) private var language = SupportLanguage.english

    var body: some View {
        if let title = language.title(section) {
            Text(title).font(font).urdu(language == .urdu).foregroundStyle(Palette.green).lineLimit(1).fixedSize()
        }
    }
}
