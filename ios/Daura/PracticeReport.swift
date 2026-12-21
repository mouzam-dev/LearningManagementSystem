import AVFoundation
import ReciteEngine
import SwiftUI
import UIKit

/// The end of a Nazra or Hifz practice, made into something to send: a picture when it fits on one page,
/// a PDF when it is longer, and the student's own recitation as a sound file.
struct PracticeReport {
    struct Ayah: Identifiable {
        let id: Int
        let number: Int
        /// Above the ayah, such as which attempt it was.
        var note: String?
        var words: [String]
        /// The words that were checked, by their place in the ayah.
        var levels: [Int: Follower.Level]
    }

    struct Tally {
        let count: Int
        let title: String
        let color: Color
    }

    var title: String
    var surah: String
    var ayat: String
    var date = Date()
    /// Such as "73%", shown large.
    var score: String?
    /// The score from 0 to 1, which sets its colour.
    var ratio = 1.0
    var headline: String
    var lines: [String] = []
    var tallies: [Tally] = []
    var rows: [Ayah] = []
    /// What the student recited, as heard.
    var recording: Recording?

    /// How an ayah went, by its last recitation.
    enum Outcome {
        case correct, improve, missed, partial

        var color: Color {
            switch self {
            case .correct: Palette.green
            case .improve: Palette.goldDeep
            case .missed: .red
            case .partial: Color(uiColor: .systemGray)
            }
        }
    }

    /// A word that was not right, to go over.
    struct FocusWord: Identifiable {
        let id: String
        let ayah: Int
        let word: String
        let level: Follower.Level
    }

    /// The last recitation of each ayah, in the order of the ayat.
    private var lastRows: [Ayah] {
        var last: [Int: Ayah] = [:]
        for row in rows { last[row.number] = row }
        return last.keys.sorted().compactMap { last[$0] }
    }

    var outcomes: [(number: Int, outcome: Outcome)] {
        lastRows.map { row in
            let levels = row.levels.values
            let outcome: Outcome = levels.contains(.likely) ? .missed
                : row.levels.count < row.words.count ? .partial
                : levels.contains { $0 == .tip || $0 == .maybe } ? .improve : .correct
            return (row.number, outcome)
        }
    }

    /// The words still to work on, by the last recitation of each ayah: missed ones first.
    var focusWords: [FocusWord] {
        let all = lastRows.flatMap { row in
            row.levels.filter { $0.value != .ok }.keys.sorted().compactMap { index -> FocusWord? in
                guard row.words.indices.contains(index), let level = row.levels[index] else { return nil }
                return FocusWord(id: "\(row.number)-\(index)", ayah: row.number, word: row.words[index], level: level)
            }
        }
        return all.filter { $0.level == .likely } + all.filter { $0.level != .likely }
    }

    static func color(_ level: Follower.Level) -> Color {
        switch level {
        case .ok: Palette.green
        case .tip, .maybe: Palette.goldDeep
        case .likely: .red
        }
    }

    /// The file's name, without its extension.
    var fileName: String {
        "\(title) – \(surah) \(ayat)".replacingOccurrences(of: "/", with: "-")
    }
}

// MARK: - Pages

/// The page drawn for the report: always light, whatever the app's appearance.
enum ReportPage {
    static let width: CGFloat = 595 // A4, in points
    static let height: CGFloat = 842
    static let margin: CGFloat = 36
    static var inner: CGFloat { width - margin * 2 }
}

private struct ReportHeader: View {
    let report: PracticeReport

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(report.title).font(.system(size: 22, weight: .bold))
                    Text("\(report.surah) · \(report.ayat)").font(.system(size: 14)).foregroundStyle(.secondary)
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 2) {
                    Text("Daura").font(.system(size: 14, weight: .semibold)).foregroundStyle(Palette.green)
                    Text(report.date.formatted(date: .abbreviated, time: .shortened)).font(.system(size: 11)).foregroundStyle(.secondary)
                }
            }
            HStack(spacing: 16) {
                if let score = report.score {
                    Text(score)
                        .font(.system(size: 21, weight: .bold).monospacedDigit())
                        .minimumScaleFactor(0.7)
                        .foregroundStyle(PracticeSummaryCard.color(report.ratio))
                        .padding(12)
                        .frame(width: 88, height: 88)
                        .background(Circle().stroke(PracticeSummaryCard.color(report.ratio).opacity(0.18), lineWidth: 6))
                        .overlay(Circle().trim(from: 0, to: report.ratio)
                            .stroke(PracticeSummaryCard.color(report.ratio), style: StrokeStyle(lineWidth: 6, lineCap: .round))
                            .rotationEffect(.degrees(-90)))
                }
                VStack(alignment: .leading, spacing: 4) {
                    Text(report.headline).font(.system(size: 17, weight: .semibold))
                    ForEach(report.lines, id: \.self) { Text($0).font(.system(size: 13)).foregroundStyle(.secondary) }
                }
                Spacer(minLength: 0)
            }
            .padding(14)
            .background(Palette.green.opacity(0.07), in: RoundedRectangle(cornerRadius: 14))
            if !report.tallies.isEmpty {
                HStack(spacing: 18) {
                    ForEach(report.tallies, id: \.title) { tally in
                        HStack(spacing: 6) {
                            Circle().fill(tally.color).frame(width: 9, height: 9)
                            Text("\(tally.count) \(tally.title)").font(.system(size: 12, weight: .medium).monospacedDigit())
                        }
                    }
                }
            }
            let focus = report.focusWords
            if !focus.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    Text("Words to work on").font(.system(size: 12, weight: .semibold)).foregroundStyle(.secondary)
                    Text(focus.prefix(24).reduce(into: AttributedString()) { line, word in
                        var piece = AttributedString(word.word + "   ")
                        piece.foregroundColor = PracticeReport.color(word.level)
                        line += piece
                    })
                    .font(ArabicFont.resolve(UserDefaults.standard.string(forKey: ArabicFont.storageKey) ?? "").font(size: 19))
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .environment(\.layoutDirection, .rightToLeft)
                }
            }
        }
        .padding(.bottom, 6)
    }
}

private struct ReportRow: View {
    let ayah: PracticeReport.Ayah
    let font: ArabicFont

    private var text: AttributedString {
        var all = AttributedString()
        for (index, word) in ayah.words.enumerated() {
            var piece = AttributedString(word + " ")
            piece.foregroundColor = ayah.levels[index].map(PracticeReport.color) ?? Color.black.opacity(0.35)
            all += piece
        }
        return all
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(ayah.note ?? "Ayah \(ayah.number)").font(.system(size: 11, weight: .semibold)).foregroundStyle(.secondary)
                Spacer()
                let checked = ayah.levels.count, right = ayah.levels.values.count { $0 == .ok }
                if checked > 0 {
                    Text("\(right) of \(ayah.words.count) correct")
                        .font(.system(size: 11, weight: .semibold).monospacedDigit())
                        .foregroundStyle(right == ayah.words.count ? Palette.green : Palette.goldDeep)
                }
            }
            Text(text)
                .font(font.font(size: 22))
                .lineSpacing(6)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                .environment(\.layoutDirection, .rightToLeft) // leading is the right-hand side
        }
        .padding(12)
        .background(Color(white: 0.97), in: RoundedRectangle(cornerRadius: 12))
        .padding(.bottom, 8)
    }
}

private struct ReportFooter: View {
    let page: Int
    let pages: Int
    var body: some View {
        HStack {
            HStack(spacing: 12) {
                ForEach([("Correct", Palette.green), ("Can be improved", Palette.goldDeep), ("Mistake or missed", Color.red)], id: \.0) { item in
                    HStack(spacing: 4) {
                        Circle().fill(item.1).frame(width: 7, height: 7)
                        Text(item.0)
                    }
                }
            }
            Spacer()
            if pages > 1 { Text("Page \(page) of \(pages)") }
        }
        .font(.system(size: 9))
        .foregroundStyle(.secondary)
    }
}

// MARK: - Files

@MainActor
enum ReportExporter {
    /// A picture of the report, or a PDF when it is longer than one page.
    static func reportFile(_ report: PracticeReport) throws -> URL {
        let font = ArabicFont.resolve(UserDefaults.standard.string(forKey: ArabicFont.storageKey) ?? ArabicFont.standard.rawValue)
        let header = AnyView(ReportHeader(report: report))
        let rows = report.rows.map { AnyView(ReportRow(ayah: $0, font: font)) }
        return try file(named: report.fileName, blocks: [header] + rows) { page, pages in
            AnyView(ReportFooter(page: page, pages: pages))
        }
    }

    /// Blocks laid out on A4 pages, one after another: a picture when they fit on one page, otherwise a PDF.
    /// `footer` is given the page number and the number of pages.
    static func file(named name: String, blocks: [AnyView], footer: (Int, Int) -> AnyView) throws -> URL {
        let footerHeight: CGFloat = 24
        let room = ReportPage.height - ReportPage.margin * 2 - footerHeight

        // Every block's height, to see what fits on a page.
        let heights = blocks.map(height)
        var pages: [[AnyView]] = [[]]
        var used: CGFloat = 0
        for (block, blockHeight) in zip(blocks, heights) {
            if used + blockHeight > room, !(pages.last?.isEmpty ?? true) {
                pages.append([])
                used = 0
            }
            pages[pages.count - 1].append(block)
            used += blockHeight
        }

        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("reports", isDirectory: true)
        try? FileManager.default.removeItem(at: folder)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)

        if pages.count == 1 {
            let view = page(pages[0], footer: footer(1, 1), fixedHeight: false)
            let renderer = ImageRenderer(content: view)
            renderer.scale = 3
            guard let data = renderer.uiImage?.pngData() else { throw CocoaError(.fileWriteUnknown) }
            let url = folder.appendingPathComponent(name + ".png")
            try data.write(to: url)
            return url
        }

        let url = folder.appendingPathComponent(name + ".pdf")
        var box = CGRect(x: 0, y: 0, width: ReportPage.width, height: ReportPage.height)
        let info = [kCGPDFContextTitle: name, kCGPDFContextCreator: "Daura"] as CFDictionary
        guard let pdf = CGContext(url as CFURL, mediaBox: &box, info) else { throw CocoaError(.fileWriteUnknown) }
        for (index, blocks) in pages.enumerated() {
            let renderer = ImageRenderer(content: page(blocks, footer: footer(index + 1, pages.count), fixedHeight: true))
            renderer.render { _, draw in
                pdf.beginPDFPage(nil)
                draw(pdf)
                pdf.endPDFPage()
            }
        }
        pdf.closePDF()
        return url
    }

    /// The student's recitation as a compressed sound file.
    static func recordingFile(_ report: PracticeReport) async throws -> URL {
        guard let recording = report.recording,
              let wave = recording.part(0...(Double(recording.sound.count) / 32000)) else { throw CocoaError(.fileNoSuchFile) }
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("recordings", isDirectory: true)
        try? FileManager.default.removeItem(at: folder)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let source = folder.appendingPathComponent("recitation.wav")
        try wave.write(to: source)
        let url = folder.appendingPathComponent(report.fileName + ".m4a")
        guard let export = AVAssetExportSession(asset: AVURLAsset(url: source), presetName: AVAssetExportPresetAppleM4A) else {
            return source
        }
        try await export.export(to: url, as: .m4a)
        try? FileManager.default.removeItem(at: source)
        return url
    }

    private static func height(_ view: AnyView) -> CGFloat {
        var result: CGFloat = 0
        ImageRenderer(content: view.frame(width: ReportPage.inner).environment(\.colorScheme, .light)).render { size, _ in
            result = size.height
        }
        return result
    }

    private static func page(_ blocks: [AnyView], footer: AnyView, fixedHeight: Bool) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(blocks.indices, id: \.self) { blocks[$0] }
            if fixedHeight { Spacer(minLength: 0) }
            footer.padding(.top, 8)
        }
        .frame(width: ReportPage.inner, height: fixedHeight ? ReportPage.height - ReportPage.margin * 2 : nil, alignment: .top)
        .padding(ReportPage.margin)
        .background(Color.white)
        .foregroundStyle(Color.black)
        .environment(\.colorScheme, .light)
    }
}

// MARK: - Buttons

/// Share the report and the recording, shown under the result of a practice.
struct ReportShareButtons: View {
    let report: () -> PracticeReport
    var hasRecording: Bool
    @State private var sharing: [URL] = []
    @State private var preparing: Kind?
    @State private var failed = false

    private enum Kind { case report, recording }

    var body: some View {
        HStack(spacing: 14) {
            button("Share Report", "square.and.arrow.up", .report)
            if hasRecording { button("Share Recording", "waveform", .recording) }
        }
        .sheet(isPresented: Binding(get: { !sharing.isEmpty }, set: { if !$0 { sharing = [] } })) {
            ShareSheet(items: sharing).ignoresSafeArea()
        }
        .alert("Could not prepare it", isPresented: $failed) { Button("OK", role: .cancel) {} }
    }

    private func button(_ title: String, _ symbol: String, _ kind: Kind) -> some View {
        Button {
            preparing = kind
            Task {
                defer { preparing = nil }
                do {
                    let value = report()
                    sharing = [kind == .report ? try ReportExporter.reportFile(value) : try await ReportExporter.recordingFile(value)]
                } catch {
                    failed = true
                }
            }
        } label: {
            // The icon says what it is; the title is for VoiceOver.
            Group {
                if preparing == kind { ProgressView().controlSize(.small) } else { Image(systemName: symbol) }
            }
            .font(.title3.weight(.semibold))
            .foregroundStyle(Palette.green)
            .frame(width: 52, height: 52)
            .background(Palette.green.opacity(0.12), in: Circle())
        }
        .buttonStyle(.plain)
        .disabled(preparing != nil)
        .accessibilityLabel(title)
    }
}

struct ShareSheet: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }
    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

// MARK: - On screen

/// How a practice went, at its end: the score, how each ayah went, the words to work on, and sharing.
struct PracticeSummaryCard: View {
    /// Without the recording, which is only put together for sharing.
    let report: PracticeReport
    /// The report with its recording, to share.
    let share: () -> PracticeReport
    var hasRecording: Bool
    /// Such as practising the weak ayat again.
    var again: (title: String, action: () -> Void)?
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue
    @State private var allWords = false

    static func color(_ ratio: Double) -> Color {
        ratio >= 0.9 ? Palette.green : ratio >= 0.6 ? Palette.goldDeep : .red
    }

    private var total: Int { report.tallies.reduce(0) { $0 + $1.count } }

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            header
            if total > 0 { bar }
            let outcomes = report.outcomes
            if outcomes.count > 1 { ayat(outcomes) }
            let focus = report.focusWords
            if !focus.isEmpty { words(focus) }
            if let again {
                Button(action: again.action) {
                    Label(again.title, systemImage: "target")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                }
                .buttonStyle(.borderedProminent)
                .tint(Palette.green)
            }
            ReportShareButtons(report: share, hasRecording: hasRecording)
                .frame(maxWidth: .infinity)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(padding: 18)
    }

    private var header: some View {
        HStack(spacing: 18) {
            if let score = report.score {
                let color = Self.color(report.ratio)
                ZStack {
                    Circle().stroke(color.opacity(0.15), lineWidth: 9)
                    Circle().trim(from: 0, to: report.ratio)
                        .stroke(color, style: StrokeStyle(lineWidth: 9, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                    Text(score).font(.title3.weight(.bold).monospacedDigit()).foregroundStyle(Palette.ink)
                        .minimumScaleFactor(0.7)
                        .padding(10)
                }
                .frame(width: 88, height: 88)
            }
            VStack(alignment: .leading, spacing: 4) {
                Text(report.headline).font(.title3.weight(.bold)).foregroundStyle(Palette.ink)
                Text("\(report.surah) · \(report.ayat)").font(.subheadline.weight(.medium)).foregroundStyle(Palette.green)
                ForEach(report.lines, id: \.self) { Text($0).font(.subheadline).foregroundStyle(Palette.muted) }
            }
            Spacer(minLength: 0)
        }
        .accessibilityElement(children: .combine)
    }

    /// The words, as a bar in three colours.
    private var bar: some View {
        VStack(alignment: .leading, spacing: 8) {
            GeometryReader { geo in
                let shown = report.tallies.filter { $0.count > 0 }
                let room = geo.size.width - CGFloat(max(0, shown.count - 1)) * 3
                HStack(spacing: 3) {
                    ForEach(shown, id: \.title) { tally in
                        RoundedRectangle(cornerRadius: 4).fill(tally.color)
                            .frame(width: max(6, room * CGFloat(tally.count) / CGFloat(total)))
                    }
                }
            }
            .frame(height: 10)
            HStack(spacing: 16) {
                ForEach(report.tallies, id: \.title) { tally in
                    HStack(spacing: 5) {
                        Circle().fill(tally.color).frame(width: 8, height: 8)
                        Text("\(tally.count)").fontWeight(.semibold).foregroundStyle(Palette.ink)
                        Text(tally.title).foregroundStyle(Palette.muted)
                    }
                }
            }
            .font(.caption.monospacedDigit())
        }
        .accessibilityElement(children: .combine)
    }

    private func ayat(_ outcomes: [(number: Int, outcome: PracticeReport.Outcome)]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Ayat").font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink)
            WordFlow(spacing: 6, lineSpacing: 6) {
                ForEach(outcomes, id: \.number) { item in
                    Text("\(item.number)")
                        .font(.caption.weight(.bold).monospacedDigit())
                        .foregroundStyle(item.outcome == .partial ? Palette.muted : item.outcome.color)
                        .frame(minWidth: 32, minHeight: 28)
                        .padding(.horizontal, 4)
                        .background(item.outcome.color.opacity(item.outcome == .correct ? 0.14 : 0.12), in: RoundedRectangle(cornerRadius: 8))
                        .overlay {
                            if item.outcome == .partial {
                                RoundedRectangle(cornerRadius: 8).strokeBorder(Palette.muted.opacity(0.4), style: StrokeStyle(lineWidth: 1, dash: [3]))
                            }
                        }
                        .accessibilityLabel("Ayah \(item.number), \(label(item.outcome))")
                }
            }
            if outcomes.contains(where: { $0.outcome == .partial }) {
                Text("A dashed ayah was not recited to the end.").font(.caption).foregroundStyle(Palette.muted)
            }
        }
    }

    private func label(_ outcome: PracticeReport.Outcome) -> String {
        switch outcome {
        case .correct: "all correct"
        case .improve: "can be improved"
        case .missed: "a mistake or a missed word"
        case .partial: "not recited to the end"
        }
    }

    private func words(_ focus: [PracticeReport.FocusWord]) -> some View {
        let face = ArabicFont.resolve(arabicFont)
        let shown = allWords ? focus : Array(focus.prefix(12))
        return VStack(alignment: .leading, spacing: 8) {
            Text("Words to work on").font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink)
            WordFlow(spacing: 8, lineSpacing: 8) {
                ForEach(shown) { word in
                    let color = PracticeReport.color(word.level)
                    VStack(spacing: 2) {
                        Text(face.styled(word.word, size: 21)).foregroundStyle(color)
                        Text("\(word.ayah)").font(.caption2.weight(.semibold).monospacedDigit()).foregroundStyle(Palette.muted)
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 5)
                    .background(color.opacity(0.09), in: RoundedRectangle(cornerRadius: 10))
                    .accessibilityElement(children: .combine)
                    .accessibilityLabel("\(word.word), ayah \(word.ayah), \(word.level == .likely ? "a mistake or missed" : "can be improved")")
                }
            }
            .environment(\.layoutDirection, .rightToLeft)
            if focus.count > 12 {
                Button(allWords ? "Show Fewer" : "Show All \(focus.count) Words") { withAnimation { allWords.toggle() } }
                    .font(.caption.weight(.semibold))
                    .tint(Palette.green)
            }
        }
    }
}
