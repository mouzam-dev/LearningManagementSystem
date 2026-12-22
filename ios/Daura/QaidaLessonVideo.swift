import Accelerate
import AVFoundation
import SwiftUI
import UIKit

/// A video of a lesson, to share: every item on the screen in turn while it is recited, then the report.
@MainActor
enum QaidaVideoExporter {
    /// Upright, as phones and chats show it. In points; the video has twice as many pixels.
    nonisolated static let canvas = CGSize(width: 360, height: 640)
    nonisolated static let scale: CGFloat = 2
    /// Where the sound wave is drawn, the same on every slide.
    nonisolated static let wave = CGRect(x: 40, y: 316, width: 280, height: 40)
    /// Where the child is shown, when the lesson was filmed: the bottom left corner, beside the ones recited so far.
    nonisolated static let corner = CGRect(x: 20, y: 462, width: 118, height: 118)
    private static let intro = 2.0

    /// `progress` is told how much is done, 0...1.
    /// `child` shows the camera clips of the tries in a corner, where the lesson was filmed.
    static func file(_ report: QaidaLessonReport, teacherFirst: Bool, child: Bool = false, progress: @escaping (Double) -> Void) async throws -> URL {
        let pieces = try await QaidaLessonExporter.pieces(report, teacherFirst: teacherFirst)
        guard !pieces.isEmpty else { throw CocoaError(.fileNoSuchFile) }
        let filmed = child && pieces.contains { $0.clip != nil }
        let items = report.attempt.items.compactMap { item in QaidaBook.mark(item.mark).map { ($0, item.result) } }
        let marks = Set(items.map(\.0) + report.lesson.weakest).filter { !QaidaBook.isLetter($0.label) }
        let crops: [String: UIImage] = await Task.detached(priority: .userInitiated) {
            Dictionary(uniqueKeysWithValues: marks.compactMap { mark in QaidaItemTile.image(for: mark).map { (mark.id, $0) } })
        }.value

        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("videos", isDirectory: true)
        try? FileManager.default.removeItem(at: folder)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)

        // A phone that goes to sleep stops the video being made.
        UIApplication.shared.isIdleTimerDisabled = true
        defer { UIApplication.shared.isIdleTimerDisabled = false }

        let silent = folder.appendingPathComponent("picture.mp4")
        let writer = try QaidaVideoWriter(to: silent)
        let count = (pieces.map(\.number).max() ?? 0) + 1
        try await writer.add(slide(QaidaVideoCover(report: report)), seconds: intro)
        let mine = pieces.filter { !$0.teacher }
        for (index, piece) in pieces.enumerated() {
            try Task.checkCancellation()
            func view(done: Int) -> QaidaVideoSlide {
                QaidaVideoSlide(report: report, piece: piece, count: count, crop: crops[piece.mark.id], done: Array(mine.prefix(done)), crops: crops, filmed: filmed)
            }
            // While the teacher recites, the child is a still picture: the start of their try.
            var film: QaidaVideoWriter.Film?
            if filmed, let clip = piece.clip, let frames = await QaidaClipFrames(clip) {
                film = QaidaVideoWriter.Film(frames: frames, start: piece.clipStart, still: piece.teacher)
            }
            // Once recited, the item joins the ones before it in the line underneath.
            let after = piece.teacher ? [] : [(from: Double(piece.sound.count) / QaidaWave.rate, slide: try slide(view(done: piece.number + 1)))]
            try await writer.add(slide(view(done: piece.number)), seconds: piece.seconds, sound: piece.sound, later: after, film: film)
            progress(Double(index + 1) / Double(pieces.count) * 0.95)
        }
        // The report, on as many slides as it needs, each long enough to read.
        let pages = QaidaVideoReport.pages(report, items)
        var outro = 0.0
        for index in pages.indices {
            let seconds = index == 0 ? 7.0 : 5.0
            let view = QaidaVideoReport(report: report, rows: pages[index], page: index + 1, pages: pages.count, size: QaidaVideoReport.size(items.count), crops: crops)
            try await writer.add(slide(view), seconds: seconds)
            outro += seconds
        }
        try await writer.finish()

        let sound = QaidaWave.silence(intro) + pieces.flatMap { $0.sound + QaidaWave.silence($0.gap) } + QaidaWave.silence(outro)
        let voice = try await QaidaLessonExporter.soundFile(sound, named: "voice", in: folder)
        let url = folder.appendingPathComponent(report.fileName + (teacherFirst ? " – with teacher" : "") + (filmed ? " – on camera" : "") + ".mp4")
        try await join(picture: silent, voice: voice, to: url)
        try? FileManager.default.removeItem(at: silent)
        try? FileManager.default.removeItem(at: voice)
        progress(1)
        return url
    }

    static func slide(_ view: some View) throws -> CGImage {
        let renderer = ImageRenderer(content: view
            .frame(width: canvas.width, height: canvas.height)
            .background(Color(red: 0.965, green: 0.957, blue: 0.933))
            .foregroundStyle(Color.black)
            .environment(\.colorScheme, .light)
            .environment(\.dynamicTypeSize, .large))
        renderer.scale = scale
        renderer.isOpaque = true
        guard let image = renderer.cgImage else { throw CocoaError(.fileWriteUnknown) }
        return image
    }

    static func join(picture: URL, voice: URL, to url: URL) async throws {
        let film = AVMutableComposition()
        for (source, type) in [(picture, AVMediaType.video), (voice, .audio)] {
            let asset = AVURLAsset(url: source)
            guard let track = try await asset.loadTracks(withMediaType: type).first,
                  let target = film.addMutableTrack(withMediaType: type, preferredTrackID: kCMPersistentTrackID_Invalid) else {
                throw CocoaError(.fileReadCorruptFile)
            }
            try target.insertTimeRange(try await track.load(.timeRange), of: track, at: .zero)
        }
        guard let export = AVAssetExportSession(asset: film, presetName: AVAssetExportPresetPassthrough) else { throw CocoaError(.fileWriteUnknown) }
        export.shouldOptimizeForNetworkUse = true
        try await export.export(to: url, as: .mp4)
    }
}

/// Writes slides one after another as H.264, with the wave of the sound filling up as it plays.
actor QaidaVideoWriter {
    /// A camera clip to show in the corner while a slide is up.
    struct Film: @unchecked Sendable {
        let frames: QaidaClipFrames
        /// Where in the clip the slide's sound starts.
        let start: Double
        /// One picture throughout, instead of the clip playing.
        let still: Bool
    }

    private static let rate = 15.0
    private static let bars = 40

    private let writer: AVAssetWriter
    private let input: AVAssetWriterInput
    private let adaptor: AVAssetWriterInputPixelBufferAdaptor
    private let width: Int, height: Int
    private let wave: CGRect
    private let corner: CGRect
    private var time = 0.0
    private var frame = 0

    init(to url: URL) throws {
        let scale = QaidaVideoExporter.scale
        width = Int(QaidaVideoExporter.canvas.width * scale)
        height = Int(QaidaVideoExporter.canvas.height * scale)
        let area = QaidaVideoExporter.wave
        // Core Graphics counts from the bottom.
        wave = CGRect(x: area.minX * scale, y: CGFloat(height) - area.maxY * scale, width: area.width * scale, height: area.height * scale)
        let place = QaidaVideoExporter.corner
        corner = CGRect(x: place.minX * scale, y: CGFloat(height) - place.maxY * scale, width: place.width * scale, height: place.height * scale)
        writer = try AVAssetWriter(outputURL: url, fileType: .mp4)
        input = AVAssetWriterInput(mediaType: .video, outputSettings: [
            AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: width, AVVideoHeightKey: height,
            AVVideoCompressionPropertiesKey: [AVVideoAverageBitRateKey: 900_000, AVVideoMaxKeyFrameIntervalDurationKey: 2]
        ])
        input.expectsMediaDataInRealTime = false
        adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: input, sourcePixelBufferAttributes: [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
            kCVPixelBufferWidthKey as String: width, kCVPixelBufferHeightKey as String: height
        ])
        writer.add(input)
        guard writer.startWriting() else { throw writer.error ?? CocoaError(.fileWriteUnknown) }
        writer.startSession(atSourceTime: .zero)
    }

    /// `later` are pictures that take the place of the slide, each from so many seconds in: words lighting up as they are said.
    func add(_ slide: CGImage, seconds: Double, sound: [Float] = [], later: [(from: Double, slide: CGImage)] = [], film: Film? = nil) async throws {
        let start = time
        time += seconds
        let peaks = Self.peaks(sound)
        let length = Double(sound.count) / QaidaWave.rate
        // Counted from the start of the video, so that picture and sound stay together to the end.
        while Double(frame) / Self.rate < time {
            while !input.isReadyForMoreMediaData {
                guard writer.status == .writing else { throw writer.error ?? CocoaError(.fileWriteUnknown) }
                try await Task.sleep(for: .milliseconds(5))
            }
            let played = length > 0 ? (Double(frame) / Self.rate - start) / length : 0
            let at = Double(frame) / Self.rate - start
            let face = film.flatMap { $0.frames.image(at: $0.start + ($0.still ? 0 : at)) }
            let buffer = try draw(later.last { $0.from <= at }?.slide ?? slide, peaks: peaks, played: played, face: face)
            guard adaptor.append(buffer, withPresentationTime: CMTime(value: CMTimeValue(frame), timescale: CMTimeScale(Self.rate))) else {
                throw writer.error ?? CocoaError(.fileWriteUnknown)
            }
            frame += 1
        }
    }

    func finish() async throws {
        input.markAsFinished()
        writer.endSession(atSourceTime: CMTime(seconds: time, preferredTimescale: 600))
        await writer.finishWriting()
        guard writer.status == .completed else { throw writer.error ?? CocoaError(.fileWriteUnknown) }
    }

    private static func peaks(_ sound: [Float]) -> [CGFloat] {
        guard sound.count >= bars else { return [] }
        let part = sound.count / bars
        let levels = (0..<bars).map { vDSP.rootMeanSquare(sound[($0 * part)..<(($0 + 1) * part)]) }
        let top = max(levels.max() ?? 0, 0.001)
        return levels.map { CGFloat(max(0.08, $0 / top)) }
    }

    private func draw(_ slide: CGImage, peaks: [CGFloat], played: Double, face: CGImage? = nil) throws -> CVPixelBuffer {
        var made: CVPixelBuffer?
        if let pool = adaptor.pixelBufferPool { CVPixelBufferPoolCreatePixelBuffer(nil, pool, &made) }
        guard let buffer = made else { throw CocoaError(.fileWriteUnknown) }
        CVPixelBufferLockBaseAddress(buffer, [])
        defer { CVPixelBufferUnlockBaseAddress(buffer, []) }
        guard let context = CGContext(data: CVPixelBufferGetBaseAddress(buffer), width: width, height: height, bitsPerComponent: 8,
                                      bytesPerRow: CVPixelBufferGetBytesPerRow(buffer), space: CGColorSpace(name: CGColorSpace.sRGB)!,
                                      bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue) else {
            throw CocoaError(.fileWriteUnknown)
        }
        context.draw(slide, in: CGRect(x: 0, y: 0, width: width, height: height))
        let step = wave.width / CGFloat(Self.bars)
        for (index, peak) in peaks.enumerated() {
            let done = (Double(index) + 0.5) / Double(Self.bars) <= played
            context.setFillColor(done ? CGColor(srgbRed: 0.64, green: 0.46, blue: 0.12, alpha: 1) : CGColor(srgbRed: 0.82, green: 0.80, blue: 0.75, alpha: 1))
            let bar = CGRect(x: wave.minX + CGFloat(index) * step + step * 0.2, y: wave.midY - wave.height * peak / 2, width: step * 0.6, height: wave.height * peak)
            context.addPath(CGPath(roundedRect: bar, cornerWidth: min(bar.width, bar.height) / 2, cornerHeight: min(bar.width, bar.height) / 2, transform: nil))
            context.fillPath()
        }
        if let face {
            // The child, in a rounded frame with a white edge.
            let round = corner.width * 0.2
            let frame = CGPath(roundedRect: corner, cornerWidth: round, cornerHeight: round, transform: nil)
            context.saveGState()
            context.addPath(frame)
            context.clip()
            // Filled, and cut at the sides if it is not square.
            let ratio = CGFloat(face.width) / CGFloat(max(1, face.height))
            let size = ratio > 1 ? CGSize(width: corner.height * ratio, height: corner.height) : CGSize(width: corner.width, height: corner.width / ratio)
            context.interpolationQuality = .medium
            context.draw(face, in: CGRect(x: corner.midX - size.width / 2, y: corner.midY - size.height / 2, width: size.width, height: size.height))
            context.restoreGState()
            context.addPath(frame)
            context.setStrokeColor(CGColor(srgbRed: 1, green: 1, blue: 1, alpha: 1))
            context.setLineWidth(5)
            context.strokePath()
        }
        return buffer
    }
}

// MARK: - Slides

private struct QaidaVideoCover: View {
    let report: QaidaLessonReport

    var body: some View {
        let lesson = report.lesson
        VStack(spacing: 14) {
            Spacer()
            Text("Noorani Qaida").font(.system(size: 15, weight: .semibold)).foregroundStyle(Palette.goldDeep)
            Text(lesson.child.isEmpty ? "My recitation" : lesson.name).font(.system(size: 34, weight: .bold)).minimumScaleFactor(0.5).lineLimit(2)
            Text(lesson.topic).font(.system(size: 19, weight: .semibold))
            if let arabic = lesson.arabic { Text(arabic).arabicFont(size: 30).foregroundStyle(Palette.goldDeep).lineLimit(1).minimumScaleFactor(0.6) }
            Text(lesson.range).font(.system(size: 14)).foregroundStyle(.secondary)
            Spacer()
            QaidaVideoFooter(date: report.attempt.date)
        }
        .multilineTextAlignment(.center)
        .padding(28)
    }
}

private struct QaidaVideoSlide: View {
    let report: QaidaLessonReport
    let piece: QaidaLessonExporter.Piece
    let count: Int
    let crop: UIImage?
    /// The items recited before this one, which add up in a line underneath.
    let done: [QaidaLessonExporter.Piece]
    let crops: [String: UIImage]
    /// Whether the child is shown in the corner, which the line leaves free.
    var filmed = false
    private static let area: CGFloat = 178
    private var width: CGFloat { filmed ? 186 : 300 }

    private var line: some View {
        WordFlow(spacing: 5, lineSpacing: 5) {
            // Only the last ones can be seen, so only those are drawn.
            ForEach(Array(done.suffix(48).enumerated()), id: \.offset) { _, item in
                QaidaItemTile(mark: item.mark, result: item.result, size: 36, crop: crops[item.mark.id])
            }
        }
        .environment(\.layoutDirection, .rightToLeft)
        .frame(width: width)
    }

    private var reciter: String {
        if piece.teacher { return "Teacher" }
        let name = report.lesson.child.trimmingCharacters(in: .whitespaces)
        return name.split(separator: " ").first.map(String.init) ?? "Me"
    }

    var body: some View {
        ZStack(alignment: .top) {
            VStack(spacing: 8) {
                Text("\(piece.number + 1) of \(count)").font(.system(size: 14, weight: .semibold).monospacedDigit()).foregroundStyle(.secondary)
                ZStack(alignment: .leading) {
                    Capsule().fill(Color.black.opacity(0.08))
                    Capsule().fill(Palette.green).frame(width: 280 * CGFloat(piece.number + 1) / CGFloat(max(1, count)))
                }
                .frame(width: 280, height: 6)
            }
            .offset(y: 36)
            QaidaItemTile(mark: piece.mark, result: piece.teacher ? nil : piece.result, size: QaidaBook.isLetter(piece.mark.label) ? 170 : 140, crop: crop)
                .frame(width: 320, height: 180)
                .offset(y: 78)
            Label(reciter, systemImage: piece.teacher ? "speaker.wave.2.fill" : "mic.fill")
                .font(.system(size: 21, weight: .bold))
                .foregroundStyle(piece.teacher ? Palette.goldDeep : Palette.green)
                .frame(width: 300)
                .lineLimit(1)
                .offset(y: 272)
            if !piece.teacher {
                Label(piece.result.label, systemImage: piece.result.symbol)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(piece.result.color)
                    .offset(y: 368)
            }
            // From the top while there is room; after that the newest are at the bottom and the first ones are cut off.
            ViewThatFits(in: .vertical) {
                line.fixedSize(horizontal: false, vertical: true)
                Color.clear.frame(width: width, height: Self.area)
                    .overlay(alignment: .bottom) { line.fixedSize(horizontal: false, vertical: true) }
                    .clipped()
            }
            .frame(width: 300, height: Self.area, alignment: .topTrailing)
            .offset(y: 402)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .overlay(alignment: .bottom) { QaidaVideoFooter(date: nil).padding(28) }
    }
}

/// The report at the end: the score, what to work on, and every item in its colour.
private struct QaidaVideoReport: View {
    typealias Item = (QaidaMark, QaidaItemResult)

    let report: QaidaLessonReport
    let rows: [[Item]]
    let page: Int
    let pages: Int
    let size: CGFloat
    let crops: [String: UIImage]

    private static let inner: CGFloat = 316
    private static let gap: CGFloat = 5

    /// Smaller for a long lesson, to keep it to a few slides.
    static func size(_ count: Int) -> CGFloat { count > 60 ? 33 : 40 }

    private static func width(_ mark: QaidaMark, _ size: CGFloat) -> CGFloat { QaidaBook.isLetter(mark.label) ? size : size * 1.6 }

    /// As many as fit beside each other, and how many rows fit under the score or on a slide of their own.
    static func pages(_ report: QaidaLessonReport, _ items: [Item]) -> [[[Item]]] {
        let size = size(items.count)
        var rows: [[Item]] = [], used: CGFloat = 0
        for item in items {
            let width = width(item.0, size)
            if rows.isEmpty || used + width > inner { rows.append([]); used = 0 }
            rows[rows.count - 1].append(item)
            used += width + gap
        }
        let first = Int((report.lesson.weakest.isEmpty ? 320 : 250) / (size + gap)), next = Int(500 / (size + gap))
        var pages = [Array(rows.prefix(first))], rest = rows.dropFirst(first)
        while !rest.isEmpty {
            pages.append(Array(rest.prefix(next)))
            rest = rest.dropFirst(next)
        }
        return pages
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .firstTextBaseline) {
                Text(report.lesson.child.isEmpty ? "My report" : report.lesson.name).font(.system(size: 21, weight: .bold)).lineLimit(1).minimumScaleFactor(0.6)
                Spacer()
                if pages > 1 { Text("\(page) of \(pages)").font(.system(size: 12).monospacedDigit()).foregroundStyle(.secondary) }
            }
            if page == 1 { score }
            Text(page == 1 ? "Every item" : "Every item, continued")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(.secondary)
                .padding(.top, 14)
                .padding(.bottom, 7)
            VStack(alignment: .leading, spacing: Self.gap) {
                ForEach(rows.indices, id: \.self) { row in tiles(rows[row], size: size) }
            }
            .environment(\.layoutDirection, .rightToLeft) // the Qaida reads from the right
            Spacer(minLength: 0)
            QaidaVideoFooter(date: report.attempt.date)
        }
        .padding(.horizontal, 22)
        .padding(.top, 28)
        .padding(.bottom, 24)
    }

    private func tiles(_ items: [Item], size: CGFloat) -> some View {
        HStack(spacing: Self.gap) {
            ForEach(items.indices, id: \.self) { QaidaItemTile(mark: items[$0].0, result: items[$0].1, size: size, crop: crops[items[$0].0.id]) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder
    private var score: some View {
        let attempt = report.attempt, lesson = report.lesson, color = PracticeSummaryCard.color(attempt.score)
        Text(lesson.range).font(.system(size: 12)).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.7).padding(.top, 2)
        HStack(spacing: 14) {
            ZStack {
                Circle().stroke(color.opacity(0.18), lineWidth: 8)
                Circle().trim(from: 0, to: attempt.score)
                    .stroke(color, style: StrokeStyle(lineWidth: 8, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                Text(QaidaLessonReport.percent(attempt.score)).font(.system(size: 21, weight: .bold).monospacedDigit()).foregroundStyle(color)
            }
            .frame(width: 84, height: 84)
            VStack(alignment: .leading, spacing: 5) {
                Text(report.passed ? "Lesson passed!" : "Keep practising").font(.system(size: 19, weight: .bold))
                if report.passed { QaidaStars(score: attempt.score, size: 18) }
                Text("Pass at \(QaidaLessonReport.percent(lesson.minimum)) · \(QaidaLessonReport.duration(attempt.seconds))").font(.system(size: 12)).foregroundStyle(.secondary)
                Text(report.attemptTitle).font(.system(size: 12)).foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
        }
        .padding(13)
        .background(Color.white, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .padding(.top, 10)
        HStack(spacing: 12) {
            ForEach([QaidaItemResult.right, .close, .missed, .skipped], id: \.self) { result in
                if attempt.count(result) > 0 || result != .skipped {
                    HStack(spacing: 5) {
                        Circle().fill(result.color).frame(width: 8, height: 8)
                        Text("\(attempt.count(result)) \(result.label.lowercased())")
                    }
                }
            }
        }
        .font(.system(size: 12, weight: .medium))
        .lineLimit(1)
        .minimumScaleFactor(0.7)
        .padding(.top, 12)
        let next = lesson.weakest
        if !next.isEmpty {
            Text("Work on next").font(.system(size: 13, weight: .semibold)).foregroundStyle(.secondary).padding(.top, 14).padding(.bottom, 7)
            tiles(Self.fitting(next).map { mark in (mark, attempt.items.first { $0.mark == mark.id }?.result ?? .skipped) }, size: 36)
                .environment(\.layoutDirection, .rightToLeft)
        }
    }

    /// The first ones, on one row.
    private static func fitting(_ marks: [QaidaMark]) -> [QaidaMark] {
        var used: CGFloat = 0
        return Array(marks.prefix { mark in
            used += width(mark, 36) + gap
            return used <= inner + gap
        })
    }
}

struct QaidaVideoFooter: View {
    let date: Date?

    var body: some View {
        HStack {
            Text("Daura").font(.system(size: 15, weight: .bold)).foregroundStyle(Palette.green)
            Spacer()
            if let date { Text(date.formatted(date: .abbreviated, time: .omitted)).font(.system(size: 13)).foregroundStyle(.secondary) }
        }
    }
}
