import SwiftUI

// The written translations of the Qur'an the app offers, and the sheet to choose one: by language, with search.
// Most come from Quran.com; those with a key come from QuranEnc.com, whose text matches its recordings.

struct QuranTranslation: Identifiable, Hashable {
    let id: Int
    let translator: String
    let language: String
    /// The language's own name for itself, and its code.
    let native: String
    let code: String

    var rightToLeft: Bool { ["ur", "fa", "ps", "sd", "ckb", "ug", "dv", "he"].contains(code) }
    /// The recording of this translation, if there is one.
    var voice: TranslationVoice? { TranslationVoice.all.first { $0.textID == id } }
    /// Its name at QuranEnc.com, when it comes from there.
    var quranEncKey: String? { Self.quranEncKeys[id] }

    private static let quranEncKeys: [Int: String] = [
        9001: "tamil_omar_brief", 9002: "english_rwwad", 9003: "french_rashid", 9004: "portuguese_nasr",
        9005: "persian_ih", 9006: "dutch_center", 9007: "sinhalese_mahir", 9008: "vietnamese_rwwad",
        9009: "somali_yacob", 9010: "tagalog_rwwad", 9011: "azeri_musayev",
    ]

    /// The translator's name as their translation's readers write it; nil where it is the same.
    var nativeTranslator: String? { Self.nativeNames[id] }

    private static let nativeNames: [Int: String] = [
        234: "فتح محمد جالندھری",
        54: "محمد جوناگڑھی",
        97: "ابو الاعلیٰ مودودی",
        158: "ڈاکٹر اسرار احمد",
        151: "محمود الحسن",
        819: "وحید الدین خان",
        122: "अज़ीज़ुल हक़ उमरी",
        9001: "உமர் ஷரீப், சுருக்கம்",
        229: "உமர் ஷரீப்",
        133: "அப்துல் ஹமீத் பாகவி",
        50: "ஜான் டிரஸ்ட் பவுண்டேஷன்",
        161: "তাইসীরুল কুরআন",
        163: "মুজিবুর রহমান",
        213: "আবু বকর যাকারিয়া",
        37: "അബ്ദുൽ ഹമീദ് മദനി, കുഞ്ഞിമുഹമ്മദ് പറപ്പൂർ",
        80: "മുഹമ്മദ് കാരകുന്ന്, വാണിദാസ് എളയാവൂർ",
        224: "അബ്ദുൽ ഹമീദ് ഹൈദർ, കുഞ്ഞിമുഹമ്മദ്",
        227: "అబ్దుర్రహీమ్ బిన్ ముహమ్మద్",
        225: "રાબીલા અલ-ઉમરી",
        226: "मुहम्मद शफी अन्सारी",
        771: "ಕನ್ನಡ ಅನುವಾದ",
        120: "ৰফিকুল ইছলাম হাবীবুৰ ৰহমান",
        108: "अहले हदीस केन्द्रीय समाज, नेपाल",
        228: "රුව්වාද් පරිවර්තන මධ්‍යස්ථානය",
        238: "تاج محمود امروٽي",
        118: "زکریا عبدالسلام",
        135: "اسلام‌هاوس",
        29: "حسین تاجی گله‌داری",
        87: "ሙሐመድ ሳዲቅ እና ሙሐመድ ሳኒ ሐቢብ",
        75: "Əlixan Musayev",
        237: "Цветан Теофанов",
        56: "马坚",
        26: "Český překlad",
        86: "ރައީސުލްޖުމްހޫރިއްޔާގެ އޮފީސް",
        211: "Sentro ng Dar Al-Salam",
        30: "Suomenkielinen käännös",
        136: "Fondation islamique Montada",
        27: "Frank Bubenheim und Nadeem Elyas",
        233: "מרכז דאר א-סלאם",
        33: "Kementerian Agama",
        134: "Kompleks King Fahd",
        35: "三田了一",
        218: "サイード佐藤",
        222: "Халифа Алтай",
        219: "최영길",
        81: "بورهان محەممەد ئەمین",
        143: "موحەمەد ساڵح بامۆکی",
        41: "Norsk oversettelse",
        111: "Gaalii Abaaboor",
        782: "Liga Islamică și Culturală",
        45: "Эльмир Кулиев",
        46: "Maxamuud Maxamed Cabduh",
        83: "Isa García",
        140: "Fundación Islámica Montada",
        74: "Абдулмуҳаммад Оятӣ",
        139: "Хоҷа Мироф ва Хоҷа Мир",
        51: "ศูนย์กษัตริย์ฟะฮัดเพื่อการพิมพ์อัลกุรอาน",
        77: "Diyanet İşleri Başkanlığı",
        112: "Şaban Piriş",
        217: "Михайло Якубович",
        76: "مۇھەممەد سالىھ",
        127: "Муҳаммад Содиқ Муҳаммад Юсуф",
        55: "Muhammad Sodiq Muhammad Yusuf",
        220: "Trung tâm Dịch thuật Ruwwad",
        125: "Abu Roheemah Mikail Ẹkọyẹni",
    ]

    static let languages: [Language] = [
        .init("English", "English", "en", [
            (20, "Saheeh International"),
            (9002, "Rowwad Translation Center"),
            (203, "Al-Hilali & Khan"),
            (84, "Mufti Taqi Usmani"),
            (85, "M. A. S. Abdel Haleem"),
            (22, "Abdullah Yusuf Ali"),
            (19, "Marmaduke Pickthall"),
            (95, "Abul Ala Maududi"),
        ]),
        .init("Urdu", "اردو", "ur", [
            (234, "Fateh Muhammad Jalandhari"),
            (54, "Muhammad Junagarhi"),
            (97, "Abul Ala Maududi"),
            (158, "Dr. Israr Ahmad"),
            (151, "Mahmud al-Hasan"),
            (819, "Wahiduddin Khan"),
        ]),
        .init("Hindi", "हिन्दी", "hi", [
            (122, "Azizul Haque al-Umari"),
        ]),
        .init("Tamil", "தமிழ்", "ta", [
            (9001, "Omar Sharif, abridged"),
            (229, "Omar Sharif"),
            (133, "Abdul Hameed Baqavi"),
            (50, "Jan Trust Foundation"),
        ]),
        .init("Bengali", "বাংলা", "bn", [
            (161, "Taisirul Quran"),
            (163, "Mujibur Rahman"),
            (213, "Abu Bakr Zakaria"),
        ]),
        .init("Malayalam", "മലയാളം", "ml", [
            (37, "Abdul Hameed & Kunhi Mohammed"),
            (80, "Karakunnu & Elayavoor"),
            (224, "Abdul-Hamid Haidar & Kunhi Mohammed"),
        ]),
        .init("Telugu", "తెలుగు", "te", [
            (227, "Abder-Rahim ibn Muhammad"),
        ]),
        .init("Gujarati", "ગુજરાતી", "gu", [
            (225, "Rabila Al-Umry"),
        ]),
        .init("Marathi", "मराठी", "mr", [
            (226, "Muhammad Shafi'i Ansari"),
        ]),
        .init("Kannada", "ಕನ್ನಡ", "kn", [
            (771, "Kannada Translation"),
        ]),
        .init("Assamese", "অসমীয়া", "as", [
            (120, "Rafeequl Islam Habibur-Rahman"),
        ]),
        .init("Nepali", "नेपाली", "ne", [
            (108, "Ahl al-Hadith Society of Nepal"),
        ]),
        .init("Sinhala", "සිංහල", "si", [
            (9007, "Rowwad Translation Center"),
            (228, "Ruwwad Center"),
        ]),
        .init("Sindhi", "سنڌي", "sd", [
            (238, "Taj Mehmood Amroti"),
        ]),
        .init("Pashto", "پښتو", "ps", [
            (118, "Zakaria Abulsalam"),
        ]),
        .init("Persian", "فارسی", "fa", [
            (9005, "Rowwad Translation Center"),
            (135, "IslamHouse"),
            (29, "Hussein Taji Kal Dari"),
        ]),
        .init("Albanian", "Shqip", "sq", [
            (89, "Sherif Ahmeti"),
            (88, "Hasan Efendi Nahi"),
        ]),
        .init("Amharic", "አማርኛ", "am", [
            (87, "Sadiq and Sani"),
        ]),
        .init("Azerbaijani", "Azərbaycanca", "az", [
            (9011, "Alikhan Musayev, revised"),
            (75, "Alikhan Musayev"),
        ]),
        .init("Bosnian", "Bosanski", "bs", [
            (126, "Besim Korkut"),
        ]),
        .init("Bulgarian", "Български", "bg", [
            (237, "Tzvetan Theophanov"),
        ]),
        .init("Chinese", "中文", "zh-Hans", [
            (56, "Ma Jian"),
        ]),
        .init("Czech", "Čeština", "cs", [
            (26, "Czech Translation"),
        ]),
        .init("Dhivehi", "ދިވެހި", "dv", [
            (86, "Office of the President, Maldives"),
        ]),
        .init("Dutch", "Nederlands", "nl", [
            (9006, "Dutch Islamic Center"),
            (235, "Malak Faris Abdalsalaam"),
            (144, "Sofian S. Siregar"),
        ]),
        .init("Filipino", "Filipino", "fil", [
            (9010, "Rowwad Translation Center"),
            (211, "Dar Al-Salam Center"),
        ]),
        .init("Finnish", "Suomi", "fi", [
            (30, "Finnish Translation"),
        ]),
        .init("French", "Français", "fr", [
            (9003, "Rashid Maash"),
            (31, "Muhammad Hamidullah"),
            (136, "Montada Islamic Foundation"),
        ]),
        .init("German", "Deutsch", "de", [
            (27, "Bubenheim & Nadeem"),
            (208, "Abu Reda Muhammad ibn Ahmad"),
        ]),
        .init("Hausa", "Hausa", "ha", [
            (32, "Abubakar Gumi"),
        ]),
        .init("Hebrew", "עברית", "he", [
            (233, "Dar Al-Salam Center"),
        ]),
        .init("Indonesian", "Bahasa Indonesia", "id", [
            (33, "Ministry of Islamic Affairs"),
            (134, "King Fahad Quran Complex"),
        ]),
        .init("Italian", "Italiano", "it", [
            (153, "Hamza Roberto Piccardo"),
        ]),
        .init("Japanese", "日本語", "ja", [
            (35, "Ryoichi Mita"),
            (218, "Saeed Sato"),
        ]),
        .init("Kazakh", "Қазақша", "kk", [
            (222, "Khalifa Altay"),
        ]),
        .init("Korean", "한국어", "ko", [
            (219, "Hamed Choi"),
        ]),
        .init("Kurdish", "کوردی", "ckb", [
            (81, "Burhan Muhammad-Amin"),
            (143, "Muhammad Saleh Bamoki"),
        ]),
        .init("Malay", "Bahasa Melayu", "ms", [
            (39, "Abdullah Muhammad Basmeih"),
        ]),
        .init("Norwegian", "Norsk", "no", [
            (41, "Norwegian Translation"),
        ]),
        .init("Oromo", "Afaan Oromoo", "om", [
            (111, "Ghali Apapur Apaghuna"),
        ]),
        .init("Polish", "Polski", "pl", [
            (42, "Józef Bielawski"),
        ]),
        .init("Portuguese", "Português", "pt", [
            (9004, "Helmi Nasr, revised"),
            (103, "Helmi Nasr"),
            (43, "Samir El-Hayek"),
        ]),
        .init("Romanian", "Română", "ro", [
            (44, "George Grigore"),
            (782, "Islamic and Cultural League"),
        ]),
        .init("Russian", "Русский", "ru", [
            (45, "Elmir Kuliev"),
        ]),
        .init("Somali", "Soomaali", "so", [
            (9009, "Abdullah Hasan Yaqoub"),
            (46, "Mahmud Muhammad Abduh"),
        ]),
        .init("Spanish", "Español", "es", [
            (83, "Isa Garcia"),
            (140, "Montada Islamic Foundation"),
        ]),
        .init("Swahili", "Kiswahili", "sw", [
            (49, "Ali Muhsin Al-Barwani"),
        ]),
        .init("Swedish", "Svenska", "sv", [
            (48, "Knut Bernström"),
        ]),
        .init("Tajik", "Тоҷикӣ", "tg", [
            (74, "Abdolmohammad Ayati"),
            (139, "Khawaja Mirof & Khawaja Mir"),
        ]),
        .init("Thai", "ไทย", "th", [
            (51, "King Fahad Quran Complex"),
        ]),
        .init("Turkish", "Türkçe", "tr", [
            (77, "Diyanet"),
            (112, "Shaban Britch"),
            (52, "Elmalılı Hamdi Yazır"),
        ]),
        .init("Ukrainian", "Українська", "uk", [
            (217, "Mikhailo Yaqubovic"),
        ]),
        .init("Uyghur", "ئۇيغۇرچە", "ug", [
            (76, "Muhammad Saleh"),
        ]),
        .init("Uzbek", "Oʻzbekcha", "uz", [
            (127, "Muhammad Sodik Muhammad Yusuf"),
            (55, "Muhammad Sodik Muhammad Yusuf (Latin)"),
        ]),
        .init("Vietnamese", "Tiếng Việt", "vi", [
            (9008, "Rowwad Translation Center"),
            (220, "Ruwwad Center"),
        ]),
        .init("Yoruba", "Yorùbá", "yo", [
            (125, "Abu Rahimah Mikael Aykyuni"),
        ]),
    ]
    static let all = languages.flatMap(\.translations)

    static func find(_ id: Int) -> QuranTranslation? { all.first { $0.id == id } }

    struct Language: Identifiable {
        let name: String
        let native: String
        let translations: [QuranTranslation]
        var id: String { name }

        init(_ name: String, _ native: String, _ code: String, _ list: [(Int, String)]) {
            self.name = name
            self.native = native
            translations = list.map { .init(id: $0.0, translator: $0.1, language: name, native: native, code: code) }
        }
    }
}

extension View {
    /// The writing direction, size and lettering that suit a translation's language.
    func translationText(_ translation: QuranTranslation?, font: Font) -> some View {
        let rightToLeft = translation?.rightToLeft == true
        return self
            .font(rightToLeft ? .title3 : font)
            .typesettingLanguage(.init(identifier: translation?.code ?? "en"))
            .environment(\.layoutDirection, rightToLeft ? .rightToLeft : .leftToRight)
    }
}

/// A translator's round photo, or their initials where no free photo exists.
struct TranslatorAvatar: View {
    let translation: QuranTranslation
    var size: CGFloat

    var body: some View {
        Group {
            if let url = Bundle.main.url(forResource: "translator-\(translation.id)", withExtension: "jpg"),
               let photo = UIImage(contentsOfFile: url.path) {
                Image(uiImage: photo).resizable().scaledToFill()
            } else {
                ZStack {
                    Palette.green.opacity(0.15)
                    Text(initials)
                        .font(.system(size: size * 0.34, weight: .semibold))
                        .foregroundStyle(Palette.green)
                }
            }
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
        .overlay(Circle().strokeBorder(Palette.gold.opacity(0.5), lineWidth: 1))
        .accessibilityHidden(true)
    }

    private var initials: String {
        translation.translator.split(separator: " ").compactMap(\.first).filter(\.isLetter).prefix(2).map(String.init).joined().uppercased()
    }
}

/// Every translation by language, with search. Looks like the list of reciters.
struct TranslationPickerSheet: View {
    /// The translation in use; 0 for Arabic only.
    let selection: Int
    @Environment(\.dismiss) private var dismiss
    @State private var search = ""
    private var audio: MushafAudio { .shared }

    private var query: String { search.trimmingCharacters(in: .whitespaces) }

    private var results: [QuranTranslation.Language] {
        guard !query.isEmpty else { return QuranTranslation.languages }
        return QuranTranslation.languages.compactMap { language in
            if language.name.localizedStandardContains(query) || language.native.localizedStandardContains(query) { return language }
            let found = language.translations.filter { 
                $0.translator.localizedStandardContains(query) || $0.nativeTranslator?.localizedStandardContains(query) == true
            }
            return found.isEmpty ? nil : .init(language, found)
        }
    }

    var body: some View {
        NavigationStack {
            Group {
                if Device.isPad {
                    TranslationGrid(selection: selection, choose: choose)
                } else {
                    list
                }
            }
            .navigationTitle("Translation")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
        }
        .pickerPresentation()
    }

    private var list: some View {
            List {
                if query.isEmpty {
                    Section {
                        arabicOnly
                        if let chosen = QuranTranslation.find(selection) {
                            row(chosen, showLanguage: true)
                            if chosen.voice != nil {
                                Toggle("Read Aloud After Each Ayah", isOn: Binding(
                                    get: { audio.voice?.textID == chosen.id },
                                    set: { audio.readAloud($0, translation: chosen.id) }
                                ))
                                .tint(Palette.green)
                            }
                        }
                    }
                }
                ForEach(results) { language in
                    Section {
                        ForEach(language.translations) { row($0) }
                    } header: {
                        Text(language.name == language.native ? language.name : "\(language.name) · \(language.native)")
                    }
                }
                if query.isEmpty {
                    Section {} footer: {
                        Text("Translations from Quran.com and QuranEnc.com. Recordings from EveryAyah.com and QuranEnc.com.\n\nPhotos from Wikimedia Commons, cropped: Taqi Usmani by Iqra Bangla (CC BY 3.0), Wahiduddin Khan by Goodword (CC BY-SA 3.0), Muhammad Karakunnu by Zuhairali (CC BY-SA 4.0), Abubakar Gumi by Real_avdulmouhd (CC BY-SA 4.0), Abdolmohammad Ayati by Mohsen Norouzi Fard (CC BY 4.0). Others are in the public domain.")
                    }
                }
            }
            .listStyle(.insetGrouped)
            .dauraScreen()
            .overlay { if results.isEmpty { ContentUnavailableView.search(text: query) } }
            .searchable(text: $search, placement: .navigationBarDrawer(displayMode: .always), prompt: "Language or translator")
            .autocorrectionDisabled()
    }

    private var arabicOnly: some View {
        Button { choose(0) } label: {
            HStack(spacing: 14) {
                Image(systemName: "book.closed.fill")
                    .foregroundStyle(Palette.green)
                    .frame(width: 50, height: 50)
                    .background(Circle().fill(Palette.green.opacity(0.15)))
                VStack(alignment: .leading, spacing: 3) {
                    Text("Arabic Only").font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                    Text("No translation").font(.subheadline).foregroundStyle(Palette.muted)
                }
                Spacer(minLength: 4)
                if selection == 0 { tick }
            }
            .padding(.vertical, 2)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(selection == 0 ? .isSelected : [])
    }

    private var tick: some View {
        Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(Palette.green)
    }

    private func row(_ translation: QuranTranslation, showLanguage: Bool = false) -> some View {
        let selected = translation.id == selection
        return Button { choose(translation.id) } label: {
            HStack(spacing: 14) {
                TranslatorAvatar(translation: translation, size: 50)
                VStack(alignment: .leading, spacing: 3) {
                    Text(translation.translator)
                        .font(.body.weight(.medium))
                        .foregroundStyle(Palette.ink)
                        .lineLimit(1)
                    HStack(spacing: 6) {
                        Text(translation.nativeTranslator ?? translation.native)
                            .font(.subheadline)
                            .typesettingLanguage(.init(identifier: translation.code))
                            .foregroundStyle(Palette.green)
                            .lineLimit(1)
                        if showLanguage && translation.nativeTranslator != nil {
                            Text(translation.language).font(.subheadline).foregroundStyle(Palette.muted).fixedSize()
                        }
                        if translation.voice != nil {
                            HStack(spacing: 4) {
                                Image(systemName: "speaker.wave.2.fill")
                                Text("Audio")
                            }
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(Palette.goldDeep)
                                .padding(.horizontal, 7)
                                .padding(.vertical, 2)
                                .background(Capsule().fill(Palette.gold.opacity(0.22)))
                            .fixedSize()
                        }
                    }
                    if let voice = translation.voice {
                        Text(voice.credit).font(.caption).foregroundStyle(Palette.muted).lineLimit(1)
                    }
                }
                Spacer(minLength: 4)
                if selected { tick }
            }
            .padding(.vertical, 2)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityLabel("\(translation.translator), \(translation.language)\(translation.voice.map { ", \($0.credit)" } ?? "")")
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private func choose(_ id: Int) {
        audio.setTranslation(id)
        dismiss()
    }
}

private extension QuranTranslation.Language {
    init(_ language: Self, _ translations: [QuranTranslation]) {
        name = language.name
        native = language.native
        self.translations = translations
    }
}
