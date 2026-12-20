import SwiftUI

// The meaning of the Qur'an read aloud after each ayah, from EveryAyah.com and QuranEnc.com: one recording per ayah.
// A downloaded surah (RecitationStore) plays from the iPhone; anything else streams.

struct TranslationVoice: Identifiable, Hashable {
    /// Above the reciters' numbers, as downloads are kept by number for both.
    let id: Int
    let language: String
    let reader: String
    /// The translation being read, and its number (QuranTranslation).
    let title: String
    let textID: Int
    /// The folder of recordings: at EveryAyah.com, or a whole address.
    let path: String
    /// Kilobytes of each surah's recordings.
    let sizes: [Int]

    /// For the screens shared with the reciters.
    var reciter: MushafReciter { .init(id: id, name: reader, arabic: title, style: language, photo: "") }

    func url(surah: Int, ayah: Int) -> URL {
        URL(string: "\(path.hasPrefix("https") ? path : "https://everyayah.com/data/\(path)")/\(Self.file(surah: surah, ayah: ayah))")!
    }

    static func file(surah: Int, ayah: Int) -> String { String(format: "%03d%03d.mp3", surah, ayah) }
    static func find(_ id: Int) -> TranslationVoice? { all.first { $0.id == id } }

    static let all: [TranslationVoice] = [
        .init(id: 1001, language: "English", reader: "Ibrahim Walk", title: "Saheeh International", textID: 20,
              path: "English/Sahih_Intnl_Ibrahim_Walk_192kbps", sizes: [
            957, 118786, 68880, 71964, 52137, 59648, 63552, 23479, 49405, 34297, 36594, 32267, 15944, 15831,
            14074, 34761, 31119, 31459, 20374, 27321, 23288, 24461, 21364, 25434, 18653, 29353, 23748, 28253,
            20609, 17463, 11230, 7651, 26940, 17383, 15852, 15718, 20226, 16315, 23635, 24773, 16591, 17756,
            18173, 8057, 9870, 12721, 10667, 11625, 6634, 8029, 7979, 6917, 7295, 7419, 7903, 9121, 11579, 9527,
            9175, 7084, 3934, 3510, 3641, 5074, 5529, 5075, 6243, 6513, 5900, 4593, 4642, 5570, 4035, 5530,
            3711, 5133, 4350, 3915, 4139, 3238, 2549, 1765, 3714, 2389, 2371, 1358, 1522, 2043, 3133, 1714,
            1381, 1690, 911, 689, 783, 1567, 568, 1745, 715, 972, 887, 669, 353, 737, 458, 424, 556, 303, 450,
            402, 498, 326, 452, 498
        ]),
        .init(id: 1002, language: "Urdu", reader: "Shamshad Ali Khan", title: "Fateh Muhammad Jalandhari", textID: 234,
              path: "translations/urdu_shamshad_ali_khan_46kbps", sizes: [
            251, 41712, 22243, 25954, 18972, 20648, 23802, 9284, 16189, 12070, 13014, 11963, 5821, 5559, 4720,
            11847, 8894, 10004, 5590, 8421, 8570, 9352, 7470, 8709, 6100, 8413, 7904, 8963, 6399, 4826, 3271,
            2431, 8596, 5510, 4391, 4410, 5548, 4425, 6884, 8086, 5301, 5094, 5191, 2079, 2753, 3750, 3537,
            3447, 2011, 2589, 2362, 1899, 2174, 2190, 2512, 2307, 3492, 2779, 2704, 1800, 1188, 930, 1116, 1563,
            1823, 1776, 1932, 1928, 1678, 1377, 1237, 1581, 1188, 1643, 1098, 1481, 1106, 1153, 1248, 940, 774,
            531, 1039, 770, 719, 457, 543, 625, 1032, 504, 504, 543, 346, 227, 211, 594, 170, 500, 242, 303,
            264, 227, 98, 227, 145, 127, 180, 129, 262, 143, 148, 117, 164, 191
        ]),
        .init(id: 1003, language: "Tamil", reader: "Tamil Reading", title: "Omar Sharif, abridged", textID: 9001,
              path: "https://d.quranenc.com/data/audio/tamil_omar_brief", sizes: [
            803, 118282, 74210, 81251, 59316, 66144, 75296, 28215, 54937, 39852, 42462, 40203, 19813, 18749, 17192,
            42574, 39104, 38889, 23395, 32699, 31618, 32918, 27936, 29662, 23276, 36508, 30111, 36204, 22841,
            21824, 12441, 9366, 30637, 21125, 17310, 18586, 26879, 21795, 28144, 29880, 21845, 20770, 25040, 9862,
            11252, 16439, 15915, 16384, 8292, 10897, 10190, 9807, 11450, 10877, 12581, 11752, 13431, 10464, 10936,
            9185, 4859, 4002, 4734, 5854, 7010, 6133, 8027, 8625, 7506, 6162, 5895, 7656, 5603, 7413, 5769, 6990,
            5564, 5273, 5164, 4095, 3209, 2335, 4254, 2704, 2713, 1802, 1973, 2901, 3799, 1994, 1788, 2080, 1094,
            668, 932, 2018, 555, 2038, 856, 1182, 973, 955, 370, 942, 564, 512, 744, 345, 590, 437, 567, 572, 553,
            726
        ]),
    ]
}

/// The written translation of the ayah being recited, shown over the mushaf page.
struct TranslationCard: View {
    let text: MushafText
    @State private var verses: [String] = []
    private var audio: MushafAudio { .shared }

    private var verse: Int? { audio.word.map { text.verseIndex(forWord: $0) } }
    private var surah: Int? { verse.map { text.verseSurah[$0] } }

    var body: some View {
        VStack(spacing: 0) { // a Group with nothing in it would never start loading the text
            if let translation = audio.translation, let verse, verses.indices.contains(text.verseAyah[verse] - 1) {
                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 6) {
                        if audio.voice != nil {
                            Image(systemName: "speaker.wave.2.fill")
                                .symbolEffect(.variableColor.iterative, options: .repeating, isActive: audio.translating)
                                .opacity(audio.translating ? 1 : 0.35)
                        }
                        Text("\(translation.language) · \(text.reference(verse))")
                    }
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(Palette.green)
                    ScrollView {
                        Text(verses[text.verseAyah[verse] - 1])
                            .foregroundStyle(Palette.ink)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .translationText(translation, font: .callout)
                    }
                    .frame(height: 76) // always the same, or the page above would change size with every ayah
                    .id(verse)
                }
                .padding(14)
                .background(Palette.card, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                .shadow(color: .black.opacity(0.12), radius: 10, y: 3)
                .padding(.horizontal)
            }
        }
        .task(id: "\(audio.translationID)-\(surah ?? 0)") {
            verses = []
            guard let translation = audio.translation, let surah else { return }
            if let voice = translation.voice, let saved = RecitationStore.shared.localTranslation(voice.id, surah) {
                verses = saved
            } else if let saved = await FlowingStore.saved("\(surah)-\(translation.id)") {
                verses = saved.map(\.translation)
            } else {
                verses = (try? await QuranAPI.translation(chapter: surah, id: translation.id)) ?? []
            }
        }
    }
}

/// Opens the translations.
struct TranslationButton: View {
    /// The translation in use; 0 for Arabic only.
    let selection: Int
    @State private var choosing = false

    var body: some View {
        Button { choosing = true } label: {
            Image(systemName: selection == 0 ? "character.bubble" : "character.bubble.fill")
                .font(.title3)
                .foregroundStyle(selection == 0 ? Palette.muted : Palette.green)
                .frame(width: 40, height: 44)
                .contentShape(Rectangle())
        }
        .accessibilityLabel("Translation")
        .accessibilityValue(QuranTranslation.find(selection).map { "\($0.language), \($0.translator)" } ?? "Arabic only")
        .sheet(isPresented: $choosing) { TranslationPickerSheet(selection: selection) }
    }
}
