import CoreText
import SwiftUI

/// The Madinah Mushaf's own lettering (King Fahd Complex, QPC V2), as on Quran.com. Every page of that mushaf has its
/// own font, in which each word is one drawing. A page's font is downloaded when it is first read, then kept.
@Observable @MainActor
final class MadinahFont {
    static let shared = MadinahFont()

    /// A word as drawn by its page's font.
    struct Glyph: Hashable, Codable {
        let code: String
        let page: Int
    }

    private var pages: [Int: CTFontDescriptor] = [:]
    @ObservationIgnored private var loading: Set<Int> = []
    @ObservationIgnored private let folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("MadinahFont", isDirectory: true)

    func font(page: Int, size: CGFloat) -> Font? {
        pages[page].map { Font(CTFontCreateWithFontDescriptor($0, size, nil)) }
    }

    /// The page's font for measuring, once it is downloaded.
    func uiFont(page: Int, size: CGFloat) -> UIFont? {
        pages[page].map { CTFontCreateWithFontDescriptor($0, size, nil) as UIFont }
    }

    func load(_ page: Int) async {
        guard pages[page] == nil, (1...604).contains(page), loading.insert(page).inserted else { return }
        defer { loading.remove(page) }
        let file = folder.appendingPathComponent("v2-\(page).woff2")
        if let saved = try? Data(contentsOf: file), let font = CTFontManagerCreateFontDescriptorFromData(saved as CFData) {
            pages[page] = font
            return
        }
        guard let url = URL(string: "https://quran.com/fonts/quran/hafs/v2/woff2/p\(page).woff2"),
              let (data, response) = try? await URLSession.shared.data(from: url),
              (response as? HTTPURLResponse)?.statusCode == 200,
              let font = CTFontManagerCreateFontDescriptorFromData(data as CFData) else { return }
        pages[page] = font
        try? Download.makeFolder(folder)
        try? data.write(to: file, options: .atomic)
    }
}

/// An ayah in the Madinah Mushaf's lettering, with the word being recited in green. Until its page's font is there, or
/// without a connection, the same lettering as one ordinary font is used.
struct MadinahVerseText: View {
    let verse: FlowingVerse
    let size: CGFloat
    /// The word being recited, counted from 1.
    let current: Int?
    var spacing: CGFloat?
    @Environment(\.isReadingAloud) private var isReadingAloud
    @Environment(\.readingSpan) private var span

    private var pages: [Int] { Array(Set(verse.glyphs.map(\.page))).sorted() }

    var body: some View {
        line
            .foregroundStyle(Palette.ink)
            .arabicLineSpacing(spacing ?? size * 0.4, face: .madinah, size: size)
            .readStarts(!isReadingAloud ? [] : fonts == nil ? verse.hafs : verse.glyphs.map(\.code))
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .environment(\.layoutDirection, .rightToLeft)
            .accessibilityLabel(verse.arabic)
            .task(id: pages) {
                for page in pages { await MadinahFont.shared.load(page) }
            }
    }

    /// The pages' own fonts, once they are all there. They draw a little smaller than other Arabic fonts of the same size.
    private var fonts: [Int: Font]? {
        let fonts = Dictionary(uniqueKeysWithValues: pages.compactMap { page in
            MadinahFont.shared.font(page: page, size: size * 1.1).map { (page, $0) }
        })
        return !pages.isEmpty && fonts.count == pages.count ? fonts : nil
    }

    private var line: Text {
        let fonts = fonts ?? [:], drawn = !fonts.isEmpty
        let plain = ArabicFont.madinah.font(size: size)
        var line = AttributedString(), before = AttributedString(), read = AttributedString()
        for index in 0..<(drawn ? verse.glyphs.count : verse.hafs.count) {
            var part = AttributedString(drawn ? verse.glyphs[index].code : verse.hafs[index])
            part.font = drawn ? fonts[verse.glyphs[index].page] : plain
            if index + 1 == current, !isReadingAloud { part.foregroundColor = Palette.green }
            if index > 0 {
                var space = AttributedString(" ")
                space.font = drawn ? .system(size: size * 0.3) : plain
                line += space
            }
            if index + 1 == current, isReadingAloud {
                (before, read, line) = (line, part, AttributedString())
            } else if isReadingAloud, let current, index + 1 > current, index + 1 < current + span {
                read += line + part // the space before it
                line = AttributedString()
            } else { line += part }
        }
        return Text(before: before, reading: read, after: line)
    }
}
