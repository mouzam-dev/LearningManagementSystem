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

    /// Where the recordings come from.
    var source: String { path.contains("quranenc.com") ? "QuranEnc.com" : "EveryAyah.com" }
    /// The reader's name, or the translation's where the reader isn't named.
    var name: String { reader.isEmpty ? title : reader }
    /// Who reads it, for the list of translations.
    var credit: String { reader.isEmpty ? "Recording from \(source)" : "Read aloud by \(reader)" }

    /// For the screens shared with the reciters.
    var reciter: MushafReciter { .init(id: id, name: name, arabic: title, style: language, photo: "") }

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
        .init(id: 1003, language: "Tamil", reader: "", title: "Omar Sharif, abridged", textID: 9001,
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
        .init(id: 1004, language: "English", reader: "", title: "Rowwad Translation Center", textID: 9002,
              path: "https://d.quranenc.com/data/audio/english_rwwad", sizes: [
            439, 63179, 34415, 38805, 30323, 48208, 35651, 12722, 39259, 18529, 25120, 20650, 12813, 12523, 10911,
            28465, 22720, 22845, 15119, 21316, 18879, 18952, 15834, 18560, 13903, 22231, 17783, 19851, 13566, 11537,
            7479, 5149, 18553, 12523, 10852, 9888, 15166, 12403, 16586, 16869, 11227, 11292, 13182, 6145, 7009, 9050,
            7994, 8193, 5111, 5861, 6160, 5495, 5739, 6155, 4229, 7068, 5530, 4435, 4358, 5113, 3078, 2293, 2509,
            3915, 3990, 3638, 4596, 5120, 4135, 3302, 3295, 3905, 3199, 4147, 2812, 3822, 3290, 2907, 3392, 2544,
            1844, 1259, 2736, 1685, 1717, 1183, 1248, 1580, 2268, 1324, 1186, 1422, 761, 483, 531, 1277, 516, 1339,
            616, 811, 688, 621, 274, 631, 381, 331, 439, 339, 407, 370, 405, 287, 467, 430
        ]),
        .init(id: 1005, language: "French", reader: "", title: "Rashid Maash", textID: 9003,
              path: "https://d.quranenc.com/data/audio/french_rashid", sizes: [
            363, 68493, 37189, 37650, 28373, 31095, 35815, 12250, 24813, 18872, 20422, 18108, 9137, 8404, 7775,
            18284, 15435, 16154, 10997, 14992, 12875, 13761, 11358, 12669, 9627, 14977, 12676, 16212, 10997, 9105,
            6116, 4360, 13533, 9677, 8528, 8425, 10846, 8728, 12673, 13026, 8365, 9708, 9764, 4134, 5215, 6586, 5886,
            5824, 3553, 4442, 4345, 3581, 3804, 4360, 4962, 4868, 6094, 5017, 4873, 3698, 2233, 1786, 1864, 2958,
            2949, 2691, 3524, 3759, 2916, 2464, 2255, 2797, 2149, 2972, 2127, 2595, 2467, 2340, 2289, 2182, 1415,
            965, 2185, 1287, 1247, 804, 1086, 1351, 1791, 872, 892, 1068, 545, 404, 417, 861, 336, 1184, 481, 460,
            509, 346, 238, 428, 243, 224, 345, 177, 248, 237, 279, 218, 236, 275
        ]),
        .init(id: 1006, language: "Portuguese", reader: "", title: "Helmi Nasr, revised", textID: 9004,
              path: "https://d.quranenc.com/data/audio/portuguese_nasr", sizes: [
            165, 35320, 20118, 19900, 16168, 16426, 19152, 6798, 14121, 9546, 10584, 9820, 4597, 4556, 3757, 9761,
            8793, 8836, 5516, 7921, 6924, 7352, 5947, 7164, 4949, 7384, 6345, 7999, 5456, 4577, 2903, 2053, 7683,
            5008, 4158, 4048, 5095, 4559, 6547, 6709, 4400, 4648, 4684, 2183, 2694, 3695, 3049, 3296, 1857, 2178,
            2022, 1698, 1928, 2372, 2398, 2362, 3162, 2709, 2431, 1829, 1173, 848, 969, 1427, 1692, 1472, 1793, 1720,
            1488, 1241, 1330, 1537, 1078, 1496, 1034, 1365, 1161, 1034, 1081, 830, 584, 448, 1005, 615, 582, 352,
            408, 529, 789, 447, 420, 483, 236, 148, 190, 399, 136, 548, 193, 245, 231, 221, 96, 197, 111, 98, 132,
            71, 105, 101, 122, 61, 107, 115
        ]),
        .init(id: 1007, language: "Persian", reader: "", title: "Rowwad Translation Center", textID: 9005,
              path: "https://d.quranenc.com/data/audio/persian_ih", sizes: [
            1559, 149963, 80479, 86184, 63700, 73465, 77837, 30983, 56831, 40403, 42242, 36775, 19839, 19107, 16237,
            42409, 37341, 37098, 21507, 31048, 27759, 29504, 23756, 28418, 20726, 30623, 24467, 31086, 20716, 19634,
            11884, 8142, 29367, 20617, 17008, 18286, 25385, 18259, 26167, 27482, 17601, 18225, 20277, 8720, 10700,
            14457, 12903, 5279, 7282, 9540, 9306, 8418, 9782, 10475, 11571, 11490, 14073, 11426, 9684, 7438, 4584,
            3740, 4012, 5867, 6701, 5837, 7899, 8854, 7243, 6299, 5357, 6485, 4611, 7357, 5178, 6201, 6213, 5372,
            6208, 4232, 3701, 2645, 2145, 3202, 3207, 1975, 2409, 2920, 4774, 2455, 2408, 1082, 1175, 1011, 1155,
            3000, 652, 2433, 1108, 1630, 1153, 1251, 318, 1110, 657, 636, 696, 492, 906, 505, 730, 460, 584, 611
        ]),
        .init(id: 1008, language: "Dutch", reader: "", title: "Dutch Islamic Center", textID: 9006,
              path: "https://d.quranenc.com/data/audio/dutch_center", sizes: [
            290, 42229, 26008, 25411, 18196, 20789, 23155, 8638, 17732, 12266, 12812, 12146, 5719, 5624, 4462, 12836,
            12133, 11665, 6945, 10024, 8636, 9605, 8090, 9103, 6043, 9796, 8170, 9891, 6877, 6085, 3785, 2883, 9524,
            5751, 5017, 5222, 6724, 5655, 8683, 9069, 5571, 5911, 6165, 2349, 3134, 5489, 3790, 4496, 2871, 2465,
            3150, 2265, 2361, 2483, 3494, 3491, 3921, 3269, 3214, 2354, 1357, 1111, 1171, 1755, 2183, 1899, 2149,
            2317, 1758, 1605, 1602, 3242, 1358, 2122, 1291, 1757, 1323, 1277, 1447, 1223, 864, 657, 1083, 736, 739,
            453, 608, 739, 931, 522, 541, 637, 297, 211, 268, 559, 169, 518, 427, 251, 316, 208, 174, 284, 144, 114,
            291, 102, 309, 272, 129, 287, 154, 180
        ]),
        .init(id: 1009, language: "Sinhala", reader: "", title: "Rowwad Translation Center", textID: 9007,
              path: "https://d.quranenc.com/data/audio/sinhalese_mahir", sizes: [
            740, 120398, 72751, 76382, 59628, 64465, 67257, 25854, 51047, 35709, 39711, 37028, 17267, 17325, 15617,
            37004, 33194, 36567, 23123, 33455, 28054, 28476, 23467, 26267, 19472, 32850, 24439, 28031, 20726, 15968,
            10540, 7518, 27053, 17715, 15436, 15722, 22898, 16653, 22920, 25333, 16283, 16791, 17851, 7880, 9512,
            12224, 10977, 11593, 7128, 7711, 8484, 7508, 8259, 8466, 10129, 9746, 11571, 9264, 8652, 7283, 4333,
            3234, 3644, 5437, 5925, 5511, 6899, 7538, 6253, 5307, 5236, 6340, 4123, 5909, 3935, 5536, 4408, 4540,
            4403, 3658, 2894, 2062, 4053, 2791, 2424, 1399, 1920, 2387, 3564, 1881, 1763, 2047, 1243, 740, 772, 2028,
            577, 1811, 884, 1081, 931, 853, 402, 892, 565, 532, 736, 360, 606, 470, 594, 343, 485, 523
        ]),
        .init(id: 1010, language: "Vietnamese", reader: "", title: "Rowwad Translation Center", textID: 9008,
              path: "https://d.quranenc.com/data/audio/vietnamese_rwwad", sizes: [
            622, 88285, 49721, 51497, 39438, 45463, 48377, 19693, 35990, 25514, 27618, 24777, 13419, 13370, 10959,
            25886, 25511, 23342, 14997, 20750, 17549, 17200, 15919, 17418, 12451, 20539, 16134, 19618, 13772, 12864,
            8007, 5417, 17804, 12606, 10781, 11176, 15428, 12698, 17037, 17094, 11983, 12247, 13557, 6053, 7093,
            8582, 7728, 7474, 5102, 5343, 6153, 5539, 5737, 5673, 6816, 6770, 8579, 6842, 6373, 4693, 2982, 2360,
            2636, 3957, 3713, 3569, 4816, 5012, 4570, 3994, 3662, 4482, 3146, 4503, 2984, 3687, 3382, 3135, 3510,
            2203, 1720, 1223, 2619, 1656, 1558, 1054, 1211, 1516, 2079, 1283, 1062, 1314, 753, 505, 576, 1158, 403,
            1152, 702, 595, 638, 677, 197, 481, 360, 295, 446, 269, 409, 270, 350, 317, 333, 302
        ]),
        .init(id: 1011, language: "Somali", reader: "", title: "Abdullah Hasan Yaqoub", textID: 9009,
              path: "https://d.quranenc.com/data/audio/somali_yacob", sizes: [
            708, 90599, 51462, 55628, 40022, 42699, 51094, 18345, 35207, 25721, 28184, 25083, 13434, 11980, 12212,
            26619, 24531, 24328, 14937, 20760, 20603, 19271, 18007, 19176, 15120, 24389, 18281, 22270, 14196, 11333,
            7233, 4886, 18422, 12638, 10752, 11450, 16833, 12884, 16767, 17304, 11274, 11311, 12433, 5713, 6724,
            8939, 8095, 7613, 5594, 7296, 7102, 6222, 6773, 6971, 7959, 9221, 8479, 7459, 7606, 5895, 3541, 3091,
            3187, 4664, 4546, 4069, 5463, 6285, 5157, 4272, 3731, 4510, 3321, 5011, 3751, 4227, 3905, 3597, 3544,
            2766, 2305, 1669, 2892, 2044, 2081, 1351, 1742, 2019, 3049, 1736, 1485, 1559, 1027, 595, 722, 1521, 523,
            1615, 657, 935, 915, 530, 344, 686, 414, 433, 621, 387, 571, 388, 488, 240, 463, 377
        ]),
        .init(id: 1012, language: "Filipino", reader: "", title: "Rowwad Translation Center", textID: 9010,
              path: "https://d.quranenc.com/data/audio/tagalog_rwwad", sizes: [
            672, 110062, 61756, 66138, 48913, 56022, 67671, 24403, 47212, 32412, 36576, 31589, 15227, 16344, 15607,
            35164, 29385, 27900, 17437, 24310, 21489, 21084, 19206, 22040, 16204, 25555, 20396, 23548, 16869, 14330,
            8798, 6392, 22492, 14723, 12551, 12506, 18055, 14003, 19877, 20488, 13373, 13916, 14663, 6269, 7838,
            10191, 9546, 10074, 5754, 6638, 7151, 5940, 6300, 7069, 7793, 8274, 10320, 8266, 7785, 6353, 3724, 2970,
            3258, 4613, 5138, 4852, 5720, 6366, 5381, 4468, 4416, 5125, 3635, 5154, 3463, 4341, 4582, 4039, 4154,
            3134, 2400, 1779, 3440, 2116, 2180, 1436, 1523, 2039, 2852, 1748, 1517, 1786, 989, 561, 733, 1463, 491,
            1727, 723, 947, 727, 676, 285, 669, 499, 341, 467, 225, 527, 432, 415, 277, 415, 387
        ]),
        .init(id: 1013, language: "Azerbaijani", reader: "", title: "Alikhan Musayev, revised", textID: 9011,
              path: "https://d.quranenc.com/data/audio/azeri_musayev", sizes: [
            454, 91898, 54034, 58732, 42464, 50122, 55770, 20088, 40879, 27756, 31636, 29749, 14746, 14386, 12981,
            28856, 26213, 26990, 16422, 22398, 20786, 19350, 18334, 20630, 15044, 23252, 19703, 21626, 15699, 12390,
            8272, 6321, 21984, 14863, 12703, 12705, 17004, 13054, 17606, 18654, 12500, 13318, 14862, 6651, 6989,
            10657, 9628, 10002, 5624, 6582, 7332, 6102, 6683, 6842, 6890, 7831, 9282, 7925, 8655, 5826, 3260, 2907,
            2858, 4272, 4595, 4169, 5498, 6366, 4631, 4312, 3656, 4947, 3672, 4933, 3185, 4823, 4379, 3932, 4127,
            2845, 2386, 1527, 3189, 1830, 2129, 1325, 1761, 1721, 2699, 1657, 1434, 1967, 802, 664, 799, 1531, 516,
            1503, 753, 907, 669, 723, 392, 741, 483, 351, 562, 283, 509, 399, 380, 235, 412, 551
        ]),
        .init(id: 1014, language: "Bosnian", reader: "", title: "Besim Korkut", textID: 126,
              path: "translations/besim_korkut_ajet_po_ajet", sizes: [
            768, 107023, 60635, 65907, 48714, 54073, 56460, 20635, 41411, 28454, 29823, 25871, 12996, 13281, 10912,
            29454, 24869, 25500, 17362, 24425, 20523, 22085, 18387, 19765, 14497, 22973, 19409, 21927, 16035, 12816,
            8349, 5726, 21401, 15746, 13640, 12142, 14597, 12933, 20588, 21001, 13721, 13866, 15134, 6286, 7860,
            10286, 8687, 9068, 5612, 6480, 6423, 5415, 5819, 6590, 6192, 6829, 9230, 7425, 7539, 5773, 3684, 2825,
            3226, 4747, 4765, 4798, 5662, 5428, 4770, 3889, 3907, 4720, 3302, 4668, 3451, 4362, 3603, 3505, 3580,
            2650, 2242, 1587, 2991, 2133, 2051, 1238, 1690, 1827, 2797, 1556, 1303, 1506, 924, 574, 676, 1497, 493,
            1784, 736, 828, 676, 678, 342, 586, 461, 284, 485, 294, 570, 392, 446, 315, 388, 369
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
