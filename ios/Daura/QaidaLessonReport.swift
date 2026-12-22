import AVFoundation
import SwiftUI
import UIKit

/// A letter or line of a lesson as a small tile, coloured by how it went.
struct QaidaItemTile: View {
    let mark: QaidaMark
    var result: QaidaItemResult?
    var size: CGFloat = 52
    /// For pictures drawn off screen (reports), where `.task` never runs: the crop, made beforehand.
    var crop: UIImage?
    /// With the mark it shows, as the tile can be given another one.
    @State private var loaded: (mark: String, image: UIImage?)?

    private var color: Color { result?.color ?? Palette.muted }
    private var arabic: Bool { QaidaBook.isLetter(mark.label) }

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.2, style: .continuous)
                .fill(Color.white)
            RoundedRectangle(cornerRadius: size * 0.2, style: .continuous)
                .fill(color.opacity(result == nil ? 0.04 : 0.12))
            if arabic {
                Text(mark.label)
                    .arabicFont(size: size * (mark.label.count > 3 ? 0.3 : 0.48))
                    .foregroundStyle(Color.black)
                    .minimumScaleFactor(0.4)
                    .lineLimit(1)
                    .padding(.horizontal, 3)
            } else if let image = crop ?? (loaded?.mark == mark.id ? loaded?.image : nil) {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFit()
                    .padding(size * 0.08)
                    .blendMode(.multiply)
            } else {
                Text(QaidaBook.title(mark))
                    .font(.system(size: size * 0.2, weight: .semibold))
                    .foregroundStyle(Color.black.opacity(0.6))
                    .minimumScaleFactor(0.5)
            }
        }
        .frame(width: arabic ? size : size * 1.6, height: size)
        .overlay(
            RoundedRectangle(cornerRadius: size * 0.2, style: .continuous)
                .strokeBorder(color.opacity(result == nil ? 0.3 : 0.9), lineWidth: result == nil ? 1 : 2)
        )
        .task(id: mark.id) {
            guard crop == nil, !arabic, loaded?.mark != mark.id else { return }
            let mark = mark
            let image = await Task.detached(priority: .utility) { QaidaItemTile.image(for: mark) }.value
            if !Task.isCancelled { loaded = (mark.id, image) }
        }
        .accessibilityElement()
        .accessibilityLabel("\(QaidaBook.placeName(mark))\(result.map { ", \($0.label)" } ?? "")")
    }

    /// The highlighted part of the page, for a line or a joined letter. From any thread.
    nonisolated static func image(for mark: QaidaMark) -> UIImage? {
        guard let box = mark.boxes.first, let page = qaidaPageImage(mark.page) else { return nil }
        return QaidaGlyph.crop(page, box: box)
    }
}

// MARK: - Report

/// The report of the whole lesson after one attempt, to share.
struct QaidaLessonReport {
    let lesson: QaidaLessonPlan
    /// The whole lesson: after practising the missed ones, together with the attempt they were missed in.
    let attempt: QaidaAttempt
    /// How the missed ones alone went, when those were practised.
    let missedScore: Double?

    init(lesson: QaidaLessonPlan, attempt: QaidaAttempt) {
        self.lesson = lesson
        self.attempt = lesson.complete(attempt)
        missedScore = attempt.kind == .missed ? attempt.score : nil
    }

    var passed: Bool { attempt.score >= lesson.minimum - 0.0001 }
    var attemptTitle: String { lesson.title(of: attempt) }

    var fileName: String {
        let day = attempt.date.formatted(.dateTime.year().month(.twoDigits).day(.twoDigits))
        return "Qaida – \(lesson.name) – \(day)".replacingOccurrences(of: "/", with: "-")
    }

    static func duration(_ seconds: Double) -> String {
        let total = Int(seconds.rounded())
        if total < 60 { return "\(total) s" }
        let minutes = total / 60, rest = total % 60
        return rest == 0 ? "\(minutes) min" : "\(minutes) min \(rest) s"
    }

    static func percent(_ value: Double) -> String { "\(Int((value * 100).rounded()))%" }
}

private struct QaidaReportHeader: View {
    let report: QaidaLessonReport
    let crops: [String: UIImage]

    var body: some View {
        let attempt = report.attempt, lesson = report.lesson
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(lesson.child.isEmpty ? "Noorani Qaida lesson" : lesson.name).font(.system(size: 22, weight: .bold))
                    Text("Noorani Qaida · \(lesson.range)").font(.system(size: 13)).foregroundStyle(.secondary)
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 2) {
                    Text("Daura").font(.system(size: 14, weight: .semibold)).foregroundStyle(Palette.green)
                    Text(attempt.date.formatted(date: .abbreviated, time: .shortened)).font(.system(size: 11)).foregroundStyle(.secondary)
                }
            }
            HStack(spacing: 16) {
                let color = PracticeSummaryCard.color(attempt.score)
                Text(QaidaLessonReport.percent(attempt.score))
                    .font(.system(size: 21, weight: .bold).monospacedDigit())
                    .foregroundStyle(color)
                    .frame(width: 88, height: 88)
                    .background(Circle().stroke(color.opacity(0.18), lineWidth: 6))
                    .overlay(Circle().trim(from: 0, to: attempt.score)
                        .stroke(color, style: StrokeStyle(lineWidth: 6, lineCap: .round))
                        .rotationEffect(.degrees(-90)))
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text(report.passed ? "Passed" : "Not passed yet")
                            .font(.system(size: 17, weight: .semibold))
                        if report.passed { QaidaStars(score: attempt.score, size: 14) }
                    }
                    Text("Score \(QaidaLessonReport.percent(attempt.score)), minimum \(QaidaLessonReport.percent(lesson.minimum))")
                    Text("\(report.attemptTitle) · \(QaidaLessonReport.duration(attempt.seconds))")
                    Text(lesson.isQuiz ? "Quiz · \(attempt.items.count) asked at random, once each"
                         : "\(attempt.items.count) items · played \(lesson.repeats)× · \(lesson.tries) \(lesson.tries == 1 ? "try" : "tries") each")
                }
                .font(.system(size: 13))
                .foregroundStyle(.secondary)
                Spacer(minLength: 0)
            }
            .padding(14)
            .background(Palette.green.opacity(0.07), in: RoundedRectangle(cornerRadius: 14))

            HStack(spacing: 18) {
                ForEach([QaidaItemResult.right, .close, .missed, .skipped], id: \.self) { result in
                    let count = attempt.count(result)
                    if count > 0 || result != .skipped {
                        HStack(spacing: 6) {
                            Circle().fill(result.color).frame(width: 9, height: 9)
                            Text("\(count) \(result.label.lowercased())").font(.system(size: 12, weight: .medium).monospacedDigit())
                        }
                    }
                }
            }

            let weakest = lesson.weakest
            if !weakest.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    Text("Work on next").font(.system(size: 12, weight: .semibold)).foregroundStyle(.secondary)
                    HStack(spacing: 6) {
                        ForEach(weakest, id: \.id) { mark in
                            QaidaItemTile(mark: mark, result: attempt.items.first { $0.mark == mark.id }?.result, size: 36, crop: crops[mark.id])
                        }
                    }
                    .environment(\.layoutDirection, .rightToLeft)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            Text("Every item").font(.system(size: 12, weight: .semibold)).foregroundStyle(.secondary)
        }
        .padding(.bottom, 8)
    }
}

private struct QaidaReportRow: View {
    let items: [(QaidaMark, QaidaItemResult)]
    let crops: [String: UIImage]

    var body: some View {
        HStack(spacing: 6) {
            ForEach(items.indices, id: \.self) { index in
                QaidaItemTile(mark: items[index].0, result: items[index].1, size: 48, crop: crops[items[index].0.id])
            }
            Spacer(minLength: 0)
        }
        .environment(\.layoutDirection, .rightToLeft) // the Qaida reads from the right
        .padding(.bottom, 6)
    }
}

private struct QaidaReportFooter: View {
    let page: Int
    let pages: Int

    var body: some View {
        HStack {
            HStack(spacing: 12) {
                ForEach([QaidaItemResult.right, .close, .missed, .skipped], id: \.self) { result in
                    HStack(spacing: 4) {
                        Circle().fill(result.color).frame(width: 7, height: 7)
                        Text(result.label)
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

struct QaidaStars: View {
    /// 0...1 of the three stars is filled: 90% fills two, and most of the third.
    let score: Double
    var size: CGFloat = 16

    var body: some View {
        HStack(spacing: 2) {
            ForEach(0..<3, id: \.self) { star in
                let part = min(1, max(0, score * 3 - Double(star)))
                Image(systemName: "star")
                    .foregroundStyle(Palette.muted.opacity(0.5))
                    .overlay {
                        Image(systemName: "star.fill")
                            .foregroundStyle(Palette.gold)
                            .mask(alignment: .leading) {
                                GeometryReader { geo in Rectangle().frame(width: geo.size.width * part) }
                            }
                    }
            }
        }
        .font(.system(size: size, weight: .semibold))
        .accessibilityElement()
        .accessibilityLabel("\((score * 3).formatted(.number.precision(.fractionLength(0...1)))) of 3 stars")
    }
}

// MARK: - Files

@MainActor
enum QaidaLessonExporter {
    static func reportFile(_ report: QaidaLessonReport, as format: ReportExporter.Format) async throws -> URL {
        let pairs: [(QaidaMark, QaidaItemResult)] = report.attempt.items.compactMap { item in
            QaidaBook.mark(item.mark).map { ($0, item.result) }
        }
        let shown = Set(pairs.map(\.0.id)).union(report.lesson.weakest.map(\.id))
        let marks = shown.compactMap(QaidaBook.mark).filter { !QaidaBook.isLetter($0.label) }
        // Cropping the page is slow, so do it away from the screen.
        let crops: [String: UIImage] = await Task.detached(priority: .userInitiated) {
            var found: [String: UIImage] = [:]
            for mark in marks { found[mark.id] = QaidaItemTile.image(for: mark) }
            return found
        }.value

        // Arabic letters are narrow tiles, lines wide ones: put as many on a row as fit.
        var rows: [[(QaidaMark, QaidaItemResult)]] = [[]]
        var used: CGFloat = 0
        for pair in pairs {
            let width: CGFloat = (QaidaBook.isLetter(pair.0.label) ? 48 : 48 * 1.6) + 6
            if used + width > ReportPage.inner, !(rows.last?.isEmpty ?? true) {
                rows.append([])
                used = 0
            }
            rows[rows.count - 1].append(pair)
            used += width
        }
        let blocks = [AnyView(QaidaReportHeader(report: report, crops: crops))]
            + rows.filter { !$0.isEmpty }.map { AnyView(QaidaReportRow(items: $0, crops: crops)) }
        return try ReportExporter.file(named: report.fileName, as: format, blocks: blocks) { page, pages in
            AnyView(QaidaReportFooter(page: page, pages: pages))
        }
    }

    /// One recitation in the shared sound or video: the child's try, or the teacher's before it.
    struct Piece {
        let mark: QaidaMark
        let result: QaidaItemResult
        /// The place of the item among those shared, from 0.
        let number: Int
        let teacher: Bool
        let sound: [Float]
        /// Seconds of quiet after it.
        let gap: Double
        /// The camera clip of the child's try, and where in it the sound starts.
        var clip: URL?
        var clipStart = 0.0
        var seconds: Double { Double(sound.count) / QaidaWave.rate + gap }
    }

    /// The child's kept tries, in the order of the lesson. With `teacherFirst`, each is preceded by the teacher's
    /// recitation of the same item.
    static func pieces(_ report: QaidaLessonReport, teacherFirst: Bool) async throws -> [Piece] {
        var pieces: [Piece] = [], number = 0
        for item in report.attempt.items {
            guard let mark = QaidaBook.mark(item.mark),
                  let url = QaidaLessonStore.recordingURL(item, attempt: report.attempt.id) else { continue }
            let child = await Task.detached(priority: .userInitiated) { QaidaWave.normalized(QaidaWave.read(url) ?? []) }.value
            guard !child.isEmpty else { continue }
            let clip = QaidaLessonStore.clipURL(item, attempt: report.attempt.id)
            if teacherFirst {
                let file = try await QaidaAudio.shared.fetch(mark.video)
                let teacher = await Task.detached(priority: .userInitiated) {
                    QaidaWave.normalized(QaidaSound.read(file, from: mark.start, to: mark.end) ?? [])
                }.value
                if !teacher.isEmpty { pieces.append(Piece(mark: mark, result: item.result, number: number, teacher: true, sound: teacher, gap: 0.5, clip: clip, clipStart: item.clipStart ?? 0)) }
            }
            pieces.append(Piece(mark: mark, result: item.result, number: number, teacher: false, sound: child, gap: teacherFirst ? 1.2 : 0.7, clip: clip, clipStart: item.clipStart ?? 0))
            number += 1
        }
        return pieces
    }

    static func audioFile(_ report: QaidaLessonReport, teacherFirst: Bool) async throws -> URL {
        let sound = try await pieces(report, teacherFirst: teacherFirst).flatMap { $0.sound + QaidaWave.silence($0.gap) }
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("recordings", isDirectory: true)
        try? FileManager.default.removeItem(at: folder)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        return try await soundFile(sound, named: report.fileName + (teacherFirst ? " – with teacher" : ""), in: folder)
    }

    static func soundFile(_ sound: [Float], named name: String, in folder: URL) async throws -> URL {
        guard let wave = QaidaWave.data(sound) else { throw CocoaError(.fileNoSuchFile) }
        let source = folder.appendingPathComponent("qaida.wav")
        try wave.write(to: source)
        let url = folder.appendingPathComponent(name + ".m4a")
        guard let export = AVAssetExportSession(asset: AVURLAsset(url: source), presetName: AVAssetExportPresetAppleM4A) else {
            return source
        }
        try await export.export(to: url, as: .m4a)
        try? FileManager.default.removeItem(at: source)
        return url
    }
}

/// Plays one of the child's kept tries, or the teacher's recitation of an item.
@Observable @MainActor
final class QaidaClipPlayer: NSObject, AVAudioPlayerDelegate {
    /// What is playing: an item's id, with "teacher-" in front for the teacher.
    private(set) var playing: String?
    @ObservationIgnored private var player: AVAudioPlayer?

    func play(_ url: URL, id: String) {
        stop()
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
        guard let next = try? AVAudioPlayer(contentsOf: url) else { return }
        next.delegate = self
        next.play()
        player = next
        playing = id
    }

    func stop() {
        player?.stop()
        player = nil
        playing = nil
    }

    nonisolated func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        Task { @MainActor in
            guard self.player === player else { return }
            self.player = nil
            self.playing = nil
        }
    }
}
