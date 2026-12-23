import AVFoundation
import ReciteEngine
import SwiftUI
import UIKit

// The end of a dialogue practice: how it went, and the same as a PDF, a sound file or a video to share.

struct ArabicPracticeReport {
    /// What the microphone heard in one line, as 16 kHz mono sound, and when each word had been said in it.
    struct Voice {
        var sound: [Float]
        var ends: [Double?]
        /// From the first to the last thing said; nil if the speech checker did not listen.
        var said: ClosedRange<Double>?

        /// Without the quiet around the voice, and louder if it was soft; the words' times moved with it.
        var cut: (sound: [Float], ends: [Double?]) {
            func at(_ seconds: Double) -> Int { min(sound.count, max(0, Int(seconds * QaidaWave.rate))) }
            // Next to a fan it is never quiet, so what the speech checker heard counts more than how loud it was.
            if let said {
                let from = at(said.lowerBound - 0.4), to = max(from, at(said.upperBound + 0.5)), lead = Double(from) / QaidaWave.rate
                return (QaidaWave.normalized(Array(sound[from..<to])), ends.map { $0.map { max(0, $0 - lead) } })
            }
            let loud = QaidaWave.normalized(sound)
            return (QaidaWave.trimmed(loud), ends)
        }
    }

    struct Line: Identifiable {
        let id: Int
        let line: ArabicLine
        /// Which of the learners it belonged to; nil for the app.
        let speaker: ArabicLine.Part?
        /// How its words were said; nil if they were not checked.
        var marks: [SaidWord?]?
        var voice: Voice?

        var isMine: Bool { speaker != nil }
        var words: [String] { line.spokenWords }
        func count(_ mark: SaidWord) -> Int { marks?.count { $0 == mark } ?? 0 }
        var checked: Int { marks?.count { $0 != nil } ?? 0 }
    }

    struct Word: Identifiable {
        let id: String
        let text: String
        let mark: SaidWord
        /// Its line in the dialogue, and its place in that line.
        let line: Int
        let place: Int
    }

    let title: String
    let position: String
    let topic: ArabicWords?
    var date = Date()
    let seconds: Double
    /// Two people said it to each other.
    let isTogether: Bool
    let lines: [Line]

    var mine: [Line] { lines.filter(\.isMine) }
    func count(_ mark: SaidWord) -> Int { mine.reduce(0) { $0 + $1.count(mark) } }
    var checked: Int { mine.reduce(0) { $0 + $1.checked } }
    /// The share of words said right, from 0 to 1; nil if none were checked.
    var ratio: Double? { checked == 0 ? nil : Double(count(.right)) / Double(checked) }
    var score: String? { ratio.map { $0.formatted(.percent.precision(.fractionLength(0)).rounded(rule: .down)) } }

    /// How many lines the learner said; the others were skipped.
    var said: Int { mine.count { $0.voice != nil } }

    var headline: String {
        guard said > 0 else { return "Nothing said this time" }
        guard let ratio else { return "Well done!" }
        return ratio == 1 && said == mine.count ? "Masha'Allah! All right" : ratio >= 0.9 ? "Very good" : ratio >= 0.6 ? "Good, keep going" : "Keep practising"
    }

    var details: [String] {
        var all: [String] = []
        if checked > 0 { all.append("\(count(.right)) of \(checked) words right") }
        all.append("\(said) of \(mine.count) \(mine.count == 1 ? "line" : "lines") said · \(QaidaLessonReport.duration(seconds))")
        if isTogether, checked > 0 {
            for part in [ArabicLine.Part.male, .female] {
                let own = mine.filter { $0.speaker == part }, words = own.reduce(0) { $0 + $1.checked }
                if words > 0 { all.append("\(part.title): \(own.reduce(0) { $0 + $1.count(.right) }) of \(words) words right") }
            }
        }
        return all
    }

    /// The words to go over: different ones first. Each once.
    var focus: [Word] {
        var seen = Set<String>()
        return [SaidWord.wrong, .doubtful].flatMap { mark in
            mine.flatMap { line in zip(line.words, line.marks ?? []).enumerated().filter { $0.element.1 == mark }.map { Word(id: "\(line.id)-\($0.offset)", text: $0.element.0.trimmingCharacters(in: .punctuationCharacters), mark: mark, line: line.id, place: $0.offset) } }
        }
        .filter { seen.insert($0.text).inserted }
    }

    var fileName: String { "Arabic practice – \(position)".replacingOccurrences(of: " · ", with: ", ").replacingOccurrences(of: "/", with: "-") }

    /// The words, the first `said` of them in their colours.
    static func text(_ line: Line, said: Int? = nil, size: CGFloat, font: ArabicFont) -> AttributedString {
        var all = AttributedString()
        for (index, word) in line.words.enumerated() {
            var piece = font.styled(word + " ", size: size)
            if index < said ?? line.words.count, let marks = line.marks, marks.indices.contains(index), let mark = marks[index] {
                piece.foregroundColor = mark.color
            }
            all += piece
        }
        return all
    }

    static var font: ArabicFont { .resolve(UserDefaults.standard.string(forKey: ArabicFont.storageKey) ?? ArabicFont.standard.rawValue) }
}

// MARK: - On screen

private struct ArabicScoreRing: View {
    let report: ArabicPracticeReport
    var size: CGFloat = 88

    var body: some View {
        if let ratio = report.ratio, let score = report.score {
            let color = PracticeSummaryCard.color(ratio)
            ZStack {
                Circle().stroke(color.opacity(0.16), lineWidth: size * 0.09)
                Circle().trim(from: 0, to: ratio).stroke(color, style: StrokeStyle(lineWidth: size * 0.09, lineCap: .round)).rotationEffect(.degrees(-90))
                Text(score).font(.system(size: size * 0.24, weight: .bold).monospacedDigit()).minimumScaleFactor(0.7).padding(size * 0.12)
            }
            .frame(width: size, height: size)
        } else {
            Image(systemName: report.said > 0 ? "checkmark.seal.fill" : "mic.slash").font(.system(size: size * (report.said > 0 ? 0.7 : 0.45)))
                .foregroundStyle(report.said > 0 ? Palette.gold : Palette.muted).frame(width: size, height: size)
        }
    }
}

private struct ArabicTallies: View {
    let report: ArabicPracticeReport
    var size: CGFloat = 12

    var body: some View {
        HStack(spacing: 16) {
            ForEach([SaidWord.right, .doubtful, .wrong], id: \.self) { mark in
                HStack(spacing: 5) {
                    Circle().fill(mark.color).frame(width: 9, height: 9)
                    Text("\(report.count(mark)) \(mark.label.lowercased())")
                }
            }
        }
        .font(.system(size: size, weight: .medium).monospacedDigit())
        .lineLimit(1)
        .minimumScaleFactor(0.7)
    }
}

/// How the practice went, at its end.
struct ArabicReportCard: View {
    let report: ArabicPracticeReport
    /// The words to work on, and the one opened.
    let focus: [ArabicPracticeReport.Word]
    @Binding var chosen: Int?

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack(spacing: 18) {
                ArabicScoreRing(report: report).foregroundStyle(Palette.ink)
                VStack(alignment: .leading, spacing: 4) {
                    Text(report.headline).font(.title3.weight(.bold)).foregroundStyle(Palette.ink)
                    Text(report.position).font(.subheadline.weight(.medium)).foregroundStyle(Palette.green)
                    ForEach(report.details, id: \.self) { Text($0).font(.subheadline).foregroundStyle(Palette.muted) }
                }
                Spacer(minLength: 0)
            }
            .accessibilityElement(children: .combine)
            if report.checked > 0 {
                VStack(alignment: .leading, spacing: 8) {
                    GeometryReader { space in
                        let shown = [SaidWord.right, .doubtful, .wrong].filter { report.count($0) > 0 }
                        let room = space.size.width - CGFloat(shown.count - 1) * 3
                        HStack(spacing: 3) {
                            ForEach(shown, id: \.self) { mark in
                                RoundedRectangle(cornerRadius: 4).fill(mark.color).frame(width: max(6, room * CGFloat(report.count(mark)) / CGFloat(report.checked)))
                            }
                        }
                    }
                    .frame(height: 10)
                    .accessibilityHidden(true)
                    ArabicTallies(report: report).foregroundStyle(Palette.ink)
                }
            }
            if !focus.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Words to work on").font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink)
                    Text("Tap a word to hear it said correctly, then as you said it.").font(.footnote).foregroundStyle(Palette.muted)
                    WordFlow(spacing: 8, lineSpacing: 8) {
                        ForEach(Array(focus.enumerated()), id: \.element.id) { index, word in
                            Button { chosen = index } label: {
                                ArabicLabel(word.text, size: 22).foregroundStyle(word.mark.color)
                                    .padding(.horizontal, 10).padding(.vertical, 5)
                                    .frame(minWidth: 44, minHeight: 44)
                                    .background(word.mark.color.opacity(chosen == index ? 0.2 : 0.09), in: RoundedRectangle(cornerRadius: 10))
                                    .overlay { if chosen == index { RoundedRectangle(cornerRadius: 10).strokeBorder(word.mark.color, lineWidth: 1.5) } }
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("\(word.text), \(word.mark.label)")
                            .accessibilityHint("Plays the word")
                        }
                    }
                    .environment(\.layoutDirection, .rightToLeft)
                }
            }
        }
        .card(padding: 18)
    }
}

// MARK: - One word

/// Cuts single words out of the app's clips and the learner's lines.
@MainActor
enum ArabicWordSound {
    /// Each word of a line as a sound file; nil for one that was not heard.
    static func words(_ sound: [Float], of line: ArabicLine) async -> [Data?] {
        let words = line.spokenWords
        guard sound.count > 3200, let heard = await ArabicLineChecker.shared.listen(sound) else { return words.map { _ in nil } }
        return await Task.detached(priority: .userInitiated) {
            heard.parts(words, count: sound.count).map { $0.flatMap { file(Array(sound[$0])) } }
        }.value
    }

    /// As the app says it, cut from the line's own clip.
    static func clear(_ place: Int, of line: ArabicLine) async -> Data? {
        guard let name = line.audio, let url = try? await ArabicClips.shared.fetch(name) else { return nil }
        let sound = await Task.detached(priority: .userInitiated) { QaidaSound.read(url, from: 0, to: 27) }.value
        let all = await words(sound ?? [], of: line)
        return all.indices.contains(place) ? all[place] : nil
    }

    /// Louder if it was soft, and faded in and out over 10 ms, or it clicks.
    private nonisolated static func file(_ part: [Float]) -> Data? {
        var part = QaidaWave.normalized(part)
        for i in 0..<min(160, part.count / 2) {
            part[i] *= Float(i) / 160
            part[part.count - 1 - i] *= Float(i) / 160
        }
        return QaidaWave.data(part)
    }

    /// Which word of the Qur'an it is, for a reciter to read. Nil if the line counts its words differently, or it is not a
    /// quoted one. `text` is only needed to go from one ayah to the next.
    static func recited(_ place: Int, of line: ArabicLine, text: MushafText?) -> WordPlayer.Word? {
        guard let quotes = line.quran, quotes.count == 1, let quote = quotes.first else { return nil }
        let words = line.spokenWords
        var quoted = Array(words.indices)
        if let open = words.firstIndex(where: { $0.contains("﴿") }), let close = words.firstIndex(where: { $0.contains("﴾") }), open <= close {
            quoted = Array(open...close)
        }
        var numbers: [WordPlayer.Word] = []
        for ayah in quote.from[0]...max(quote.from[0], quote.to[0]) {
            var last = quote.to[1]
            if ayah != quote.to[0] {
                guard let text, let verse = text.verseIndex(surah: quote.s, ayah: ayah) else { return nil }
                last = text.verseWords(verse).count - 1 // the last one is the ayah's number
            }
            let first = ayah == quote.from[0] ? quote.from[1] : 1
            guard first <= last else { return nil }
            numbers += (first...last).map { .init(surah: quote.s, ayah: ayah, number: $0) }
        }
        // A pause sign may stand by itself.
        quoted.removeAll { index in !words[index].unicodeScalars.contains { ("\u{0621}"..."\u{064A}").contains($0) } }
        // The Mushaf writes يا together with the word after it.
        var groups: [[Int]] = [], joins = false
        for index in quoted {
            if joins { groups[groups.count - 1].append(index) } else { groups.append([index]) }
            joins = String(String.UnicodeScalarView(words[index].unicodeScalars.filter { ("\u{0621}"..."\u{064A}").contains($0) })) == "يا"
        }
        guard groups.count == numbers.count, let at = groups.firstIndex(where: { $0.contains(place) }) else { return nil }
        return numbers[at]
    }
}

// MARK: - Files

@MainActor
enum ArabicReportExporter {
    static func pdf(_ report: ArabicPracticeReport) throws -> URL {
        let font = ArabicPracticeReport.font
        return try ReportExporter.file(named: report.fileName, as: .pdf, blocks: [AnyView(ArabicPageHeader(report: report, font: font))]
            + report.lines.map { AnyView(ArabicPageRow(line: $0, font: font)) }) { page, pages in AnyView(ArabicPageFooter(page: page, pages: pages)) }
    }

    /// One line of the dialogue as it is heard: the learner's own voice, or the app's clip.
    private struct Part {
        let line: ArabicPracticeReport.Line
        let sound: [Float]
        let ends: [Double?]
        var length: Double { Double(sound.count) / QaidaWave.rate }
    }

    private static func parts(_ report: ArabicPracticeReport) async -> [Part] {
        var parts: [Part] = []
        for line in report.lines {
            var file: URL?
            if !line.isMine, let name = line.line.audio { file = try? await ArabicClips.shared.fetch(name) }
            let voice = line.voice, found = file
            let made = await Task.detached(priority: .userInitiated) { () -> (sound: [Float], ends: [Double?]) in
                if let voice { return voice.cut }
                return (found.flatMap { QaidaSound.read($0, from: 0, to: 60) }.map(QaidaWave.normalized) ?? [], [])
            }.value
            parts.append(Part(line: line, sound: made.sound, ends: made.ends))
        }
        return parts
    }

    private static func folder(_ name: String) throws -> URL {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(name, isDirectory: true)
        try? FileManager.default.removeItem(at: folder)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        return folder
    }

    /// The dialogue from beginning to end.
    static func audio(_ report: ArabicPracticeReport) async throws -> URL {
        let sound = await parts(report).filter { !$0.sound.isEmpty }.flatMap { $0.sound + QaidaWave.silence(0.5) }
        guard !sound.isEmpty else { throw CocoaError(.fileNoSuchFile) }
        return try await QaidaLessonExporter.soundFile(sound, named: report.fileName, in: folder("recordings"))
    }

    /// The dialogue line by line as it is heard, each word taking its colour when it is said, then the report.
    static func video(_ report: ArabicPracticeReport, progress: @escaping (Double) -> Void) async throws -> URL {
        // A phone that goes to sleep stops the video being made.
        UIApplication.shared.isIdleTimerDisabled = true
        defer { UIApplication.shared.isIdleTimerDisabled = false }
        let parts = await parts(report), font = ArabicPracticeReport.font, folder = try folder("videos"), intro = 2.0
        guard parts.contains(where: { !$0.sound.isEmpty }) else { throw CocoaError(.fileNoSuchFile) }

        let silent = folder.appendingPathComponent("picture.mp4")
        let writer = try QaidaVideoWriter(to: silent)
        var sound = QaidaWave.silence(intro)
        try await writer.add(QaidaVideoExporter.slide(ArabicVideoCover(report: report)), seconds: intro)
        for (index, part) in parts.enumerated() {
            try Task.checkCancellation()
            // A line without a sound is shown for a moment, so that the dialogue is whole.
            let seconds = part.sound.isEmpty ? 1.8 : part.length + 0.5, count = part.line.words.count
            func slide(_ said: Int) throws -> CGImage { try QaidaVideoExporter.slide(ArabicVideoPage(report: report, index: index, said: said, font: font)) }
            var later: [(from: Double, slide: CGImage)] = []
            if part.line.marks != nil, !part.sound.isEmpty {
                let times = part.ends.isEmpty ? QuranVideoExporter.starts(part.line.words, seconds: part.length) : part.ends
                for (place, time) in times.enumerated().prefix(count) {
                    guard let time, time < part.length else { continue }
                    later.append((time, try slide(place + 1)))
                }
                later.append((max(0, part.length - 0.05), try slide(count)))
            }
            try await writer.add(slide(part.sound.isEmpty || later.isEmpty ? count : 0), seconds: seconds, later: later)
            sound += part.sound + QaidaWave.silence(seconds - part.length)
            progress(Double(index + 1) / Double(parts.count) * 0.95)
        }
        // The report, on as many slides as it needs, each long enough to read.
        let rows = report.mine, first = 5, next = 9
        var pages = [Array(rows.prefix(first))], rest = rows.dropFirst(first)
        while !rest.isEmpty {
            pages.append(Array(rest.prefix(next)))
            rest = rest.dropFirst(next)
        }
        for index in pages.indices {
            let seconds = index == 0 ? 7.0 : 5.0
            try await writer.add(QaidaVideoExporter.slide(ArabicVideoReport(report: report, rows: pages[index], page: index + 1, pages: pages.count, font: font)), seconds: seconds)
            sound += QaidaWave.silence(seconds)
        }
        try await writer.finish()

        let voice = try await QaidaLessonExporter.soundFile(sound, named: "voice", in: folder)
        let url = folder.appendingPathComponent(report.fileName + ".mp4")
        try await QaidaVideoExporter.join(picture: silent, voice: voice, to: url)
        try? FileManager.default.removeItem(at: silent)
        try? FileManager.default.removeItem(at: voice)
        progress(1)
        return url
    }
}

// MARK: - PDF

private struct ArabicPageHeader: View {
    let report: ArabicPracticeReport
    let font: ArabicFont

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Arabic Dialogue Practice").font(.system(size: 22, weight: .bold))
                    Text(report.position).font(.system(size: 14)).foregroundStyle(.secondary)
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 2) {
                    Text("Daura").font(.system(size: 14, weight: .semibold)).foregroundStyle(Palette.green)
                    Text(report.date.formatted(date: .abbreviated, time: .shortened)).font(.system(size: 11)).foregroundStyle(.secondary)
                }
            }
            if let topic = report.topic?.ar { Text(font.styled(topic, size: 24)).foregroundStyle(Palette.goldDeep).frame(maxWidth: .infinity, alignment: .trailing) }
            HStack(spacing: 16) {
                ArabicScoreRing(report: report)
                VStack(alignment: .leading, spacing: 4) {
                    Text(report.headline).font(.system(size: 17, weight: .semibold))
                    ForEach(report.details, id: \.self) { Text($0).font(.system(size: 13)).foregroundStyle(.secondary) }
                }
                Spacer(minLength: 0)
            }
            .padding(14)
            .background(Palette.green.opacity(0.07), in: RoundedRectangle(cornerRadius: 14))
            if report.checked > 0 { ArabicTallies(report: report) }
            let focus = report.focus
            if !focus.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    Text("Words to work on").font(.system(size: 12, weight: .semibold)).foregroundStyle(.secondary)
                    Text(focus.prefix(24).reduce(into: AttributedString()) { line, word in
                        var piece = font.styled(word.text + "   ", size: 19)
                        piece.foregroundColor = word.mark.color
                        line += piece
                    })
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .environment(\.layoutDirection, .rightToLeft)
                }
            }
            Text("The dialogue").font(.system(size: 12, weight: .semibold)).foregroundStyle(.secondary)
        }
        .padding(.bottom, 8)
    }
}

private struct ArabicPageRow: View {
    let line: ArabicPracticeReport.Line
    let font: ArabicFont

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(line.isMine ? (line.voice == nil ? "Not said" : line.checked > 0 ? "\(line.count(.right)) of \(line.checked) right" : "Said") : "Daura")
                    .font(.system(size: 11, weight: .semibold).monospacedDigit())
                    .foregroundStyle(line.isMine && line.checked > 0 ? (line.count(.right) == line.checked ? Palette.green : Palette.goldDeep) : Color.secondary)
                Spacer()
                if let who = line.line.who { Text(font.styled(who, size: 15)).foregroundStyle(line.line.part?.tint ?? Palette.green) }
            }
            Text(ArabicPracticeReport.text(line, size: 21, font: font))
                .lineSpacing(6)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                .environment(\.layoutDirection, .rightToLeft)
            MeaningText(line.line.meaning).font(.system(size: 12)).foregroundStyle(Color.black.opacity(0.7))
        }
        .padding(12)
        .background(line.isMine ? Color(white: 0.97) : Color.white, in: RoundedRectangle(cornerRadius: 12))
        .overlay { if !line.isMine { RoundedRectangle(cornerRadius: 12).strokeBorder(Color(white: 0.92)) } }
        .padding(.bottom, 8)
    }
}

private struct ArabicPageFooter: View {
    let page: Int
    let pages: Int

    var body: some View {
        HStack(spacing: 12) {
            ForEach([SaidWord.right, .doubtful, .wrong], id: \.self) { mark in
                HStack(spacing: 4) {
                    Circle().fill(mark.color).frame(width: 7, height: 7)
                    Text(mark.label)
                }
            }
            Text("Checked by the app, which can be wrong.")
            Spacer()
            if pages > 1 { Text("Page \(page) of \(pages)") }
        }
        .font(.system(size: 9))
        .foregroundStyle(.secondary)
    }
}

// MARK: - Video

private struct ArabicVideoCover: View {
    let report: ArabicPracticeReport

    var body: some View {
        VStack(spacing: 14) {
            Spacer()
            Text("Learn Arabic").font(.system(size: 15, weight: .semibold)).foregroundStyle(Palette.goldDeep)
            Text(report.isTogether ? "Our dialogue" : "My dialogue").font(.system(size: 34, weight: .bold))
            if let topic = report.topic {
                if let arabic = topic.ar { Text(ArabicPracticeReport.font.styled(arabic, size: 28)).foregroundStyle(Palette.goldDeep) }
                Text(topic.en).font(.system(size: 17, weight: .semibold))
            }
            Text(report.position).font(.system(size: 14)).foregroundStyle(.secondary)
            Spacer()
            QaidaVideoFooter(date: report.date)
        }
        .multilineTextAlignment(.center)
        .padding(28)
    }
}

/// The dialogue as it is heard, like messages. When the screen is full the earlier lines move up.
private struct ArabicVideoPage: View {
    let report: ArabicPracticeReport
    let index: Int
    /// How many words of the line now heard have their colour.
    let said: Int
    let font: ArabicFont
    private static let area: CGFloat = 480

    /// The first voice of the dialogue is on the right.
    private func isFirst(_ line: ArabicLine) -> Bool { line.who == report.lines.first?.line.who }

    private var bubbles: some View {
        VStack(spacing: 10) {
            // Only the last ones can be seen, so only those are drawn.
            ForEach(report.lines[max(0, index - 7)...index]) { line in
                let now = line.id == index, tint = line.line.part?.tint ?? Palette.green
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 5) {
                        if let who = line.line.who { Text(font.styled(who, size: 14)) }
                        Image(systemName: line.isMine ? "mic.fill" : "speaker.wave.2.fill").font(.system(size: 9))
                    }
                    .foregroundStyle(tint)
                    Text(ArabicPracticeReport.text(line, said: now ? said : nil, size: 21, font: font))
                        .lineSpacing(5)
                        .multilineTextAlignment(.leading)
                    MeaningText(line.line.meaning, short: true).font(.system(size: 11)).foregroundStyle(Color.black.opacity(0.55))
                        .environment(\.layoutDirection, .leftToRight)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(line.isMine ? Color.white : tint.opacity(0.1), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay { RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(tint.opacity(now ? 0.8 : 0), lineWidth: 1.5) }
                .frame(maxWidth: 286, alignment: isFirst(line.line) ? .leading : .trailing)
                .frame(maxWidth: .infinity, alignment: isFirst(line.line) ? .leading : .trailing)
            }
        }
        .environment(\.layoutDirection, .rightToLeft)
        .frame(width: 324)
        .fixedSize(horizontal: false, vertical: true)
    }

    var body: some View {
        VStack(spacing: 14) {
            VStack(spacing: 8) {
                Text("\(report.title) · \(index + 1) of \(report.lines.count)").font(.system(size: 14, weight: .semibold).monospacedDigit()).foregroundStyle(.secondary)
                ZStack(alignment: .leading) {
                    Capsule().fill(Color.black.opacity(0.08))
                    Capsule().fill(Palette.green).frame(width: 280 * CGFloat(index + 1) / CGFloat(max(1, report.lines.count)))
                }
                .frame(width: 280, height: 6)
            }
            .padding(.top, 30)
            // From the top while there is room; after that the newest is at the bottom and the first ones are cut off.
            ViewThatFits(in: .vertical) {
                bubbles
                Color.clear.frame(width: 324, height: Self.area).overlay(alignment: .bottom) { bubbles }.clipped()
                    .mask(LinearGradient(stops: [.init(color: .clear, location: 0.02), .init(color: .black, location: 0.08)], startPoint: .top, endPoint: .bottom))
            }
            .frame(height: Self.area, alignment: .top)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .overlay(alignment: .bottom) { QaidaVideoFooter(date: nil).padding(28) }
    }
}

private struct ArabicVideoReport: View {
    let report: ArabicPracticeReport
    let rows: [ArabicPracticeReport.Line]
    let page: Int
    let pages: Int
    let font: ArabicFont

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .firstTextBaseline) {
                Text(report.isTogether ? "Our report" : "My report").font(.system(size: 21, weight: .bold))
                Spacer()
                if pages > 1 { Text("\(page) of \(pages)").font(.system(size: 12).monospacedDigit()).foregroundStyle(.secondary) }
            }
            Text(report.position).font(.system(size: 12)).foregroundStyle(.secondary).padding(.top, 2)
            if page == 1 {
                HStack(spacing: 14) {
                    ArabicScoreRing(report: report, size: 78)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(report.headline).font(.system(size: 17, weight: .bold)).lineLimit(1).minimumScaleFactor(0.7)
                        ForEach(report.details, id: \.self) { Text($0).font(.system(size: 12)).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.7) }
                    }
                }
                .padding(.top, 14)
                if report.checked > 0 { ArabicTallies(report: report).padding(.top, 12) }
            }
            VStack(spacing: 6) {
                ForEach(rows) { line in
                    HStack(spacing: 10) {
                        Text(line.voice == nil ? "–" : line.checked > 0 ? "\(line.count(.right))/\(line.checked)" : "✓")
                            .font(.system(size: 13, weight: .semibold).monospacedDigit()).foregroundStyle(.secondary)
                        Text(ArabicPracticeReport.text(line, size: 17, font: font))
                            .lineLimit(1)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .environment(\.layoutDirection, .rightToLeft)
                    }
                    .padding(.horizontal, 12)
                    .frame(height: 44)
                    .background(Color.white.opacity(0.7), in: RoundedRectangle(cornerRadius: 10))
                }
            }
            .padding(.top, 16)
            Spacer(minLength: 0)
            QaidaVideoFooter(date: report.date)
        }
        .padding(.horizontal, 22)
        .padding(.top, 28)
        .padding(.bottom, 24)
    }
}
