import AVFoundation
import SwiftUI
import UIKit

/// A video of a Qur'an lesson, to share: the ayat are added to the screen one by one as they are recited, then the report.
@MainActor
enum QuranVideoExporter {
    private static let intro = 2.0

    /// The recitations of an attempt, by the ayah's number.
    struct Voices {
        var sounds: [Int: [Float]] = [:]
        /// When each word begins in its ayah's sound, where that is known.
        var starts: [Int: [Double?]] = [:]
        /// One take, as in Hifz: the ayat follow each other as they were recited, with nothing between them.
        var flow = false
        /// When each ayah's sound begins, by the clock, where that was kept.
        var at: [Int: Double] = [:]
        /// The camera recording of a quiz answer, and when its first picture was taken, by the clock.
        var film: URL?
        var filmStart: Double?
        var isEmpty: Bool { sounds.isEmpty }
    }

    /// The best recitation kept of each ayah.
    static func sounds(_ lesson: QuranLessonPlan, _ attempt: QuranAttempt) -> Voices {
        var all = Voices(flow: lesson.isFlow(attempt))
        let film = QuranQuizPractice.clip(for: attempt.id)
        if lesson.quiz != nil, FileManager.default.fileExists(atPath: film.path) {
            all.film = film
            all.filmStart = (try? String(contentsOf: QuranQuizPractice.clipStart(for: attempt.id), encoding: .utf8)).flatMap(Double.init)
        }
        for ayah in lesson.complete(attempt).ayat {
            guard let url = QuranLessonStore.recordingURL(ayah, attempt: attempt.id), let data = try? Data(contentsOf: url), data.count > 44 else { continue }
            let samples = data.dropFirst(44).withUnsafeBytes { Array($0.bindMemory(to: Int16.self)) }.map { Float($0) / 32768 }
            if let starts = ayah.starts {
                // Cut where it was recited, with the times of its words: trimming it would move them.
                all.sounds[ayah.ayah] = all.flow ? samples : QaidaWave.normalized(samples)
                all.starts[ayah.ayah] = starts
                all.at[ayah.ayah] = ayah.at
            } else {
                all.sounds[ayah.ayah] = QaidaWave.normalized(QaidaWave.trimmed(samples))
                all.at[ayah.ayah] = ayah.at.map { $0 + Double(QaidaWave.lead(samples)) / QaidaWave.rate }
            }
        }
        return all
    }

    /// The child's voice alone, one ayah after another.
    static func audioFile(_ report: PracticeReport, sounds voices: Voices) async throws -> URL {
        let sounds = voices.sounds
        let sound = report.rows.compactMap { sounds[$0.number] }.flatMap { $0 + QaidaWave.silence(voices.flow ? 0 : 0.5) }
        guard !sound.isEmpty else { throw CocoaError(.fileNoSuchFile) }
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("recordings", isDirectory: true)
        try? FileManager.default.removeItem(at: folder)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        return try await QaidaLessonExporter.soundFile(sound, named: report.fileName, in: folder)
    }

    /// `progress` is told how much is done, 0...1.
    static func file(_ report: PracticeReport, name: String, sounds voices: Voices, progress: @escaping (Double) -> Void) async throws -> URL {
        let sounds = voices.sounds
        guard !report.rows.isEmpty, !sounds.isEmpty else { throw CocoaError(.fileNoSuchFile) }
        let font = ArabicFont.resolve(UserDefaults.standard.string(forKey: ArabicFont.storageKey) ?? ArabicFont.standard.rawValue)
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("videos", isDirectory: true)
        try? FileManager.default.removeItem(at: folder)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)

        // A phone that goes to sleep stops the video being made.
        UIApplication.shared.isIdleTimerDisabled = true
        defer { UIApplication.shared.isIdleTimerDisabled = false }

        // The child as the camera saw them, in the bottom left corner, where the answer was filmed.
        var frames: QaidaClipFrames?, filmed = 0.0, shown = 0.0
        if let film = voices.film {
            frames = await QaidaClipFrames(film)
            filmed = (try? await AVURLAsset(url: film).load(.duration).seconds) ?? 0
        }
        /// The voice still to come from an ayah on: without the times, the camera is taken to have stopped with the voice.
        func rest(from index: Int) -> Double {
            report.rows[index...].reduce(0) { $0 + Double((sounds[$1.number] ?? []).count) / QaidaWave.rate }
        }

        let silent = folder.appendingPathComponent("picture.mp4")
        let writer = try QaidaVideoWriter(to: silent)
        var sound = QaidaWave.silence(intro)
        try await writer.add(QaidaVideoExporter.slide(QuranVideoCover(report: report, name: name)), seconds: intro)
        for (index, row) in report.rows.enumerated() {
            try Task.checkCancellation()
            let voice = sounds[row.number] ?? []
            // An ayah without a recording is shown for a moment, so that the report is whole.
            let length = Double(voice.count) / QaidaWave.rate
            // One take goes on to the next ayah as the voice does, without a pause.
            let seconds = voice.isEmpty ? 1.5 : voices.flow ? length : length + 0.6
            func slide(_ said: Int) throws -> CGImage {
                try QaidaVideoExporter.slide(QuranVideoPage(report: report, index: index, said: said, font: font, filmed: frames != nil))
            }
            // The words take their colour one by one as they are recited; all at once where there is no voice.
            var later: [(from: Double, slide: CGImage)] = []
            if !voice.isEmpty, let heard = voices.starts[row.number] {
                // Each word as it was heard. One that was left out takes its colour with the next that was heard.
                for (place, time) in heard.enumerated().prefix(row.words.count) {
                    if let time { later.append((max(0, time), try slide(place + 1))) }
                }
                later.sort { $0.from < $1.from }
                later.append((max(0, length - 0.1), try slide(row.words.count)))
            } else if !voice.isEmpty {
                for (place, time) in starts(row.words, seconds: length).enumerated() {
                    later.append((time, try slide(place + 1)))
                }
            }
            // Without its sound, so that no wave is drawn: the page is the ayat alone.
            var film: QaidaVideoWriter.Film?
            if let frames {
                if voice.isEmpty {
                    film = .init(frames: frames, start: shown, still: true)
                } else {
                    let known = voices.filmStart.flatMap { start in voices.at[row.number].map { $0 - start } }
                    // Never back: the clip is read forwards.
                    let start = max(shown, known ?? (filmed - rest(from: index) - 0.5))
                    film = .init(frames: frames, start: start, still: false)
                    shown = start + seconds
                }
            }
            try await writer.add(slide(voice.isEmpty ? row.words.count : 0), seconds: seconds, later: later, film: film)
            sound += voice + QaidaWave.silence(seconds - Double(voice.count) / QaidaWave.rate)
            progress(Double(index + 1) / Double(report.rows.count) * 0.95)
        }
        // The report, on as many slides as it needs, each long enough to read.
        let first = 6, next = 12
        var pages = [Array(report.rows.prefix(first))], rest = report.rows.dropFirst(first)
        while !rest.isEmpty {
            pages.append(Array(rest.prefix(next)))
            rest = rest.dropFirst(next)
        }
        for index in pages.indices {
            let seconds = index == 0 ? 7.0 : 5.0
            let view = QuranVideoReport(report: report, name: name, rows: pages[index], page: index + 1, pages: pages.count)
            try await writer.add(QaidaVideoExporter.slide(view), seconds: seconds)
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

extension QuranVideoExporter {
    /// About when each word begins in a recitation so long: by the letters in each word, as recordings keep no times.
    /// The voice has a fifth of a second of quiet before and after it (`QaidaWave.trimmed`).
    static func starts(_ words: [String], seconds: Double) -> [Double] {
        let weights = words.map { Double($0.unicodeScalars.count { $0.properties.generalCategory == .otherLetter }) + 1.5 }
        let total = max(1, weights.reduce(0, +)), quiet = min(0.2, seconds / 4), span = seconds - quiet * 2
        var before = 0.0
        return weights.map { weight in
            defer { before += weight }
            return quiet + span * before / total
        }
    }
}

private struct QuranVideoCover: View {
    let report: PracticeReport
    let name: String

    var body: some View {
        VStack(spacing: 12) {
            Spacer()
            Text(report.title).font(.system(size: 15, weight: .semibold)).foregroundStyle(Palette.goldDeep)
            Text(name.isEmpty ? "My recitation" : name).font(.system(size: 34, weight: .bold)).minimumScaleFactor(0.5).lineLimit(2)
            Text(report.surah).font(.system(size: 21, weight: .semibold))
            Text(report.ayat).font(.system(size: 15)).foregroundStyle(.secondary)
            Spacer()
            QaidaVideoFooter(date: report.date)
        }
        .multilineTextAlignment(.center)
        .padding(28)
    }
}

/// The lesson as it is recited: each ayah is added on a line of its own, and its words take their colours as the
/// voice reaches them. When the screen is full the earlier ayat move up, so that the one being recited stays in view.
private struct QuranVideoPage: View {
    let report: PracticeReport
    /// The ayah being recited, among the report's rows.
    let index: Int
    /// How many of its words have been recited so far; the others are still black.
    let said: Int
    let font: ArabicFont
    /// Whether the child is shown in the bottom left corner, which the ayat then leave free.
    var filmed = false
    private var area: CGFloat { filmed ? 356 : 468 }

    /// Only the last ayat can be seen, so only those are drawn.
    private var rows: [(place: Int, row: PracticeReport.Ayah)] {
        (max(0, index - 11)...index).map { ($0, report.rows[$0]) }
    }

    private func text(_ row: PracticeReport.Ayah, said: Int) -> AttributedString {
        var all = AttributedString()
        for (place, word) in row.words.enumerated() {
            var piece = AttributedString(word + " ")
            piece.foregroundColor = place < said ? row.levels[place].map(PracticeReport.color) ?? Color.black.opacity(0.35) : Color.black
            all += piece
        }
        return all
    }

    private var lines: some View {
        VStack(spacing: 6) {
            ForEach(rows, id: \.place) { place, row in
                HStack(alignment: .top, spacing: 8) {
                    Text("\(row.number)")
                        .font(.system(size: 11, weight: .bold).monospacedDigit())
                        .foregroundStyle(place == index ? Color.white : Palette.goldDeep)
                        .frame(minWidth: 22, minHeight: 22)
                        .background(place == index ? AnyShapeStyle(Palette.green) : AnyShapeStyle(Palette.gold.opacity(0.18)), in: Circle())
                        .padding(.top, 8)
                    Text(text(row, said: place == index ? said : row.words.count))
                        .font(font.font(size: 24))
                        .lineSpacing(8)
                        .multilineTextAlignment(.leading)
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(Palette.green.opacity(place == index ? 0.09 : 0), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
        }
        .environment(\.layoutDirection, .rightToLeft)
        .frame(width: 324)
    }

    var body: some View {
        VStack(spacing: 14) {
            VStack(spacing: 8) {
                Text("\(report.surah) · Ayah \(report.rows[index].number)").font(.system(size: 14, weight: .semibold).monospacedDigit()).foregroundStyle(.secondary).lineLimit(1)
                ZStack(alignment: .leading) {
                    Capsule().fill(Color.black.opacity(0.08))
                    Capsule().fill(Palette.green).frame(width: 280 * CGFloat(index + 1) / CGFloat(max(1, report.rows.count)))
                }
                .frame(width: 280, height: 6)
            }
            .padding(.top, 30)
            // From the top while there is room; after that the newest ayah is at the bottom and the first ones are cut off.
            ViewThatFits(in: .vertical) {
                lines.fixedSize(horizontal: false, vertical: true)
                Color.clear.frame(width: 324, height: area)
                    .overlay(alignment: .bottom) { lines.fixedSize(horizontal: false, vertical: true) }
                    .clipped()
            }
            .frame(height: area, alignment: .top)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .overlay(alignment: .bottom) { QaidaVideoFooter(date: nil).padding(28) }
    }
}

/// The report at the end: the score, the tallies, and how each ayah went.
private struct QuranVideoReport: View {
    let report: PracticeReport
    let name: String
    let rows: [PracticeReport.Ayah]
    let page: Int
    let pages: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .firstTextBaseline) {
                Text(name.isEmpty ? "My report" : name).font(.system(size: 21, weight: .bold)).lineLimit(1).minimumScaleFactor(0.6)
                Spacer()
                if pages > 1 { Text("\(page) of \(pages)").font(.system(size: 12).monospacedDigit()).foregroundStyle(.secondary) }
            }
            Text("\(report.surah) · \(report.ayat)").font(.system(size: 12)).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.7).padding(.top, 2)
            if page == 1 { score }
            Text(page == 1 ? "Every ayah" : "Every ayah, continued")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(.secondary)
                .padding(.top, 14)
                .padding(.bottom, 7)
            VStack(spacing: 6) {
                ForEach(rows) { row in
                    let right = row.levels.values.count { $0.isCorrect }, all = right == row.words.count
                    HStack(spacing: 10) {
                        Image(systemName: all ? "checkmark.circle.fill" : "circle.lefthalf.filled").foregroundStyle(all ? Palette.green : Palette.goldDeep)
                        Text("Ayah \(row.number)").font(.system(size: 15, weight: .semibold))
                        Spacer()
                        Text("\(right) of \(row.words.count) words").font(.system(size: 14).monospacedDigit()).foregroundStyle(.secondary)
                    }
                    .padding(.horizontal, 12)
                    .frame(height: 34)
                    .background(Color.white.opacity(0.7), in: RoundedRectangle(cornerRadius: 10))
                }
            }
            Spacer(minLength: 0)
            QaidaVideoFooter(date: report.date)
        }
        .padding(.horizontal, 22)
        .padding(.top, 28)
        .padding(.bottom, 24)
    }

    @ViewBuilder
    private var score: some View {
        let color = PracticeSummaryCard.color(report.ratio)
        HStack(spacing: 14) {
            ZStack {
                Circle().stroke(color.opacity(0.18), lineWidth: 8)
                Circle().trim(from: 0, to: report.ratio).stroke(color, style: StrokeStyle(lineWidth: 8, lineCap: .round)).rotationEffect(.degrees(-90))
                Text(report.score ?? "").font(.system(size: 19, weight: .bold).monospacedDigit())
            }
            .frame(width: 78, height: 78)
            VStack(alignment: .leading, spacing: 3) {
                Text(report.headline).font(.system(size: 17, weight: .bold)).lineLimit(2).minimumScaleFactor(0.7)
                ForEach(report.lines.filter { $0 != name }.prefix(3), id: \.self) { Text($0).font(.system(size: 12)).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.7) }
            }
        }
        .padding(.top, 14)
        HStack(spacing: 14) {
            ForEach(report.tallies.indices, id: \.self) { index in
                let tally = report.tallies[index]
                HStack(spacing: 5) {
                    Circle().fill(tally.color).frame(width: 9, height: 9)
                    Text("\(tally.count) \(tally.title)").font(.system(size: 12, weight: .semibold))
                }
            }
        }
        .lineLimit(1)
        .minimumScaleFactor(0.7)
        .padding(.top, 12)
    }
}

// MARK: - Sharing an attempt

/// The ways to share an attempt, each closed until its title is tapped: the report, the recording, the video.
struct QuranAttemptShare: View {
    /// Made when it is shared, which takes a moment.
    let report: () -> PracticeReport
    let sounds: () -> QuranVideoExporter.Voices
    let name: String
    let hasRecording: Bool

    var body: some View {
        let voice = name.isEmpty ? "Your voice" : "Child’s voice"
        SharePanel(audioDetail: "\(voice), every ayah one after another", hasRecording: hasRecording,
                   pdf: { try ReportExporter.reportFile(report(), as: .pdf) },
                   audio: { try await QuranVideoExporter.audioFile(report(), sounds: sounds()) },
                   video: { try await QuranVideoExporter.file(report(), name: name, sounds: sounds(), progress: $0) })
    }
}

/// One panel, closed until it is tapped, with a row for each thing of a practice that can be shared.
struct SharePanel: View {
    let audioDetail: String
    let hasRecording: Bool
    let pdf: () async throws -> URL
    let audio: () async throws -> URL
    /// Told how much of it is done, 0...1.
    let video: (@escaping (Double) -> Void) async throws -> URL
    @State private var open: Set<String> = []
    /// Counts the times a panel was opened.
    @State private var opened = 0
    @State private var preparing: String?
    @State private var made = 0.0
    @State private var sharing: [URL] = []
    @State private var failed = false

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            group("Share", hasRecording ? "PDF, audio or video" : "PDF", symbol: "square.and.arrow.up",
                  note: hasRecording ? "The video is made on this device, with the full report at the end. Keep the app open while it is made." : nil) {
                row("Share PDF", "The report, for printing or a teacher", symbol: "doc.richtext", id: "pdf", make: pdf)
                if hasRecording {
                    Divider().padding(.leading, 66)
                    row("Share Audio", audioDetail, symbol: "waveform", id: "voice", make: audio)
                    Divider().padding(.leading, 66)
                    row("Share Video", "The words in their colours, then the report", symbol: "video", id: "video") { try await video { made = $0 } }
                }
            }
        }
        .sheet(isPresented: Binding(get: { !sharing.isEmpty }, set: { if !$0 { sharing = [] } })) {
            ShareSheet(items: sharing).ignoresSafeArea()
        }
        .alert("Could not prepare it", isPresented: $failed) { Button("OK", role: .cancel) {} } message: {
            Text("Please try again, and keep the app open.")
        }
    }

    private func group(_ title: String, _ detail: String, symbol: String, note: String? = nil, @ViewBuilder rows: () -> some View) -> some View {
        let isOpen = open.contains(title)
        return VStack(alignment: .leading, spacing: 8) {
            VStack(spacing: 0) {
                Button {
                    withAnimation(.snappy) { if isOpen { open.remove(title) } else { open.insert(title) } }
                    // It is at the end of the screen: once open, it is brought up into view.
                    if !isOpen { opened += 1 }
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: symbol).font(.body.weight(.semibold)).foregroundStyle(Palette.green).frame(width: 40)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(title).font(.body.weight(.semibold)).foregroundStyle(Palette.ink)
                            Text(detail).font(.caption).foregroundStyle(Palette.muted)
                        }
                        .multilineTextAlignment(.leading)
                        Spacer(minLength: 8)
                        Image(systemName: "chevron.down")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Palette.muted)
                            .rotationEffect(.degrees(isOpen ? 180 : 0))
                            .frame(width: 24)
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityValue(isOpen ? "Open" : "Closed")
                if isOpen {
                    Divider()
                    rows()
                }
            }
            .background(Palette.green.opacity(0.07), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            if isOpen, let note { Text(note).font(.caption).foregroundStyle(Palette.muted) }
        }
        .background { BringIntoView(trigger: opened) }
    }

    private func row(_ title: String, _ detail: String, symbol: String, id: String, make: @escaping () async throws -> URL) -> some View {
        Button {
            preparing = id
            made = 0
            Task {
                defer { preparing = nil }
                do { sharing = [try await make()] } catch { failed = true }
            }
        } label: {
            HStack(spacing: 12) {
                Image(systemName: symbol)
                    .font(.body.weight(.semibold))
                    .foregroundStyle(Palette.green)
                    .frame(width: 40, height: 40)
                    .background(Palette.green.opacity(0.12), in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.body.weight(.semibold)).foregroundStyle(Palette.ink)
                    Text(preparing == id ? (made > 0 ? "Making the video… \(QaidaLessonReport.percent(made))" : "Getting it ready…") : detail)
                        .font(.caption).foregroundStyle(Palette.muted)
                }
                .multilineTextAlignment(.leading)
                Spacer(minLength: 8)
                Group {
                    if preparing == id { ProgressView().controlSize(.small) } else { Image(systemName: "square.and.arrow.up") }
                }
                .font(.body.weight(.semibold))
                .foregroundStyle(Palette.goldDeep)
                .frame(width: 24)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(preparing != nil)
        .accessibilityHint("Opens the share sheet")
    }
}

/// Scrolls the screen it is on so that the view behind which it is placed can be seen whole, each time `trigger` changes.
struct BringIntoView: UIViewRepresentable {
    let trigger: Int

    func makeUIView(context: Context) -> Marker {
        let view = Marker()
        view.isUserInteractionEnabled = false
        view.seen = trigger
        return view
    }

    func updateUIView(_ view: Marker, context: Context) {
        guard view.seen != trigger else { return }
        view.seen = trigger
        // After it has opened, and the screen around it has made room.
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { [weak view] in view?.show() }
    }

    final class Marker: UIView {
        var seen = 0

        func show() {
            var above = superview
            while let view = above, !(view is UIScrollView) { above = view.superview }
            guard let scroll = above as? UIScrollView else { return }
            scroll.layoutIfNeeded()
            let place = convert(bounds, to: scroll).insetBy(dx: 0, dy: -20)
            let inset = scroll.adjustedContentInset
            let seenFrom = scroll.contentOffset.y + inset.top, seenTo = scroll.contentOffset.y + scroll.bounds.height - inset.bottom
            var to = scroll.contentOffset.y
            if place.maxY > seenTo { to += place.maxY - seenTo }
            // Its top stays in view when it is taller than the screen.
            if place.minY < seenFrom + (to - scroll.contentOffset.y) { to = place.minY - inset.top }
            let last = max(-inset.top, scroll.contentSize.height + inset.bottom - scroll.bounds.height)
            scroll.setContentOffset(CGPoint(x: scroll.contentOffset.x, y: min(max(to, -inset.top), last)), animated: true)
        }
    }
}
