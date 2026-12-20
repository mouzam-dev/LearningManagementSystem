import AVFoundation
import SwiftUI
import UIKit

struct QaidaMark: Decodable, Identifiable, Hashable {
    var video: String
    var page: Int
    var start: Double
    var end: Double
    var label: String
    var boxes: [[Double]]
    var id: String { "\(page)-\(start)-\(label)" }
}

struct QaidaView: View {
    @Environment(AppModel.self) private var model
    @State private var page = 0
    @State private var active: QaidaMark?
    @State private var player = QaidaPlayer()
    @State private var speed = 1.0
    @State private var error: String?

    private let marks: [QaidaMark] = Bundle.main.decode("qaida-marks.json")
    private let lessons: [(Int, String, Int)] = [
        (1, "Single letters", 1), (2, "Joined letters", 3), (3, "Harakat", 7), (4, "Letters of madd", 10),
        (5, "Letters of leen", 16), (6, "Practice", 18), (7, "Tanween", 19), (8, "Tanween and noon sakin", 20),
        (9, "Izhar", 21), (10, "Ikhfa", 22), (11, "Jazm", 23), (12, "Practice: sukoon", 24), (13, "Tashdeed", 25),
        (14, "Rules of raa", 26), (15, "Qamari and shamsi", 27), (16, "Name of Allah", 27), (17, "Rules of waqf", 28),
        (18, "Tashdeed after tashdeed", 29), (19, "Madd", 29), (20, "Tashdeed after madd", 30), (21, "Huroof muqattaat", 30),
        (22, "Meem sakin", 31), (23, "Iqlab", 32), (24, "Idgham", 33), (25, "Rasm ul khatt", 35),
        (26, "Signs of waqf", 37), (27, "Applying all the rules", 38),
    ]

    private var pageMarks: [QaidaMark] { marks.filter { $0.page == page } }

    var body: some View {
        VStack(spacing: 0) {
            if !pageMarks.isEmpty {
                HStack {
                    Text(active?.label ?? "Tap any letter or word")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(Palette.ink)
                    Spacer()
                    if player.playing || player.waiting {
                        Button("Stop") { stop() }
                    } else {
                        Button("Play page") { playPage() }
                    }
                }
                .padding(.horizontal)
                .padding(.vertical, 8)
            }

            if let error {
                Text(error).font(.footnote).foregroundStyle(.red).padding(.horizontal)
            }

            ScrollView {
                if let image = pageImage(page) {
                    QaidaPageCanvas(image: image, marks: pageMarks, active: active) { mark in
                        play(mark)
                    }
                    .padding(.horizontal, 8)
                    .padding(.bottom, 12)
                } else {
                    ContentUnavailableView("Page missing", systemImage: "photo")
                }
            }

            HStack {
                Button("Previous") { setPage(page - 1) }.disabled(page == 0)
                Spacer()
                VStack {
                    Text(page == 0 ? "Cover" : (lessons.last { $0.2 <= page }?.1 ?? "Qaida"))
                        .font(.caption.weight(.semibold))
                    Text("Page \(page) of 39").font(.caption2).foregroundStyle(Palette.muted)
                }
                Spacer()
                Button("Next") { setPage(page + 1) }.disabled(page == 39)
            }
            .padding()
            .background(Palette.card)
        }
        .navigationTitle("Noorani Qaida")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu("Lessons") {
                    Button("Cover") { setPage(0) }
                    ForEach(lessons, id: \.0) { lesson in
                        Button("\(lesson.0). \(lesson.1)") { setPage(lesson.2) }
                    }
                }
            }
            ToolbarItem(placement: .topBarTrailing) {
                Menu("Speed") {
                    Button("1×") { setSpeed(1) }
                    Button("0.75×") { setSpeed(0.75) }
                    Button("0.5×") { setSpeed(0.5) }
                }
            }
        }
        .onAppear {
            page = min(39, max(0, model.qaidaPage))
            player.onTime = { time in tick(time) }
            player.onError = {
                error = "This recitation is not on the phone yet."
                stop()
            }
            player.preload(videos: Set(pageMarks.map(\.video)))
        }
        .onChange(of: page) { _, _ in
            player.preload(videos: Set(pageMarks.map(\.video)))
        }
        .onDisappear { player.close() }
    }

    private func setPage(_ value: Int) {
        page = min(39, max(0, value))
        model.rememberQaida(page)
        stop()
    }

    private func play(_ mark: QaidaMark) {
        error = nil
        active = mark
        player.play(video: mark.video, start: mark.start, rate: speed, followPage: true)
    }

    private func playPage() {
        guard let first = pageMarks.first else { return }
        error = nil
        active = first
        player.play(video: first.video, start: first.start, rate: speed, followPage: true)
    }

    private func stop() {
        active = nil
        player.followPage = false
        player.pause()
    }

    private func setSpeed(_ value: Double) {
        speed = value
        player.setRate(value)
    }

    private func tick(_ time: Double) {
        guard let current = active, time.isFinite else { return }
        // Right after a tap the player can still report the previous position.
        if player.seeking {
            if time < current.start - 0.35 || time >= current.end { return }
            player.seeking = false
        }
        if player.followPage {
            var current = current
            while let index = pageMarks.firstIndex(of: current), pageMarks.indices.contains(index + 1) {
                let next = pageMarks[index + 1]
                if next.video != current.video {
                    if time + 0.05 < current.end { return }
                    active = next
                    player.play(video: next.video, start: next.start, rate: speed, followPage: true)
                    return
                }
                if time + 0.05 < next.start { return }
                active = next
                current = next
            }
        }
        if time + 0.05 < current.end { return }
        stop()
    }

    private func pageImage(_ page: Int) -> UIImage? {
        let name = String(format: "%02d", page)
        let url = Bundle.main.url(forResource: name, withExtension: "webp", subdirectory: "qaida")
            ?? Bundle.main.url(forResource: name, withExtension: "webp")
        guard let url, let data = try? Data(contentsOf: url) else { return nil }
        return UIImage(data: data)
    }
}

private struct QaidaPageCanvas: View {
    let image: UIImage
    let marks: [QaidaMark]
    let active: QaidaMark?
    var onTap: (QaidaMark) -> Void

    var body: some View {
        let width = CGFloat(image.cgImage?.width ?? 1200)
        let height = CGFloat(image.cgImage?.height ?? 1738)
        Image(uiImage: image)
            .resizable()
            .scaledToFit()
            .overlay {
                GeometryReader { geo in
                    ZStack {
                        ForEach(marks) { mark in
                            ForEach(Array(mark.boxes.enumerated()), id: \.offset) { _, box in
                                let rect = frame(box, in: geo.size, image: CGSize(width: width, height: height))
                                RoundedRectangle(cornerRadius: 4)
                                    .fill(active == mark ? Color(red: 0.99, green: 0.83, blue: 0.30) : Color.clear)
                                    .blendMode(.multiply)
                                    .frame(width: rect.width, height: rect.height)
                                    .position(x: rect.midX, y: rect.midY)
                                    .allowsHitTesting(false)
                                    .accessibilityLabel("Listen: \(mark.label)")
                                    .accessibilityAddTraits(.isButton)
                                    .accessibilityAction { onTap(mark) }
                            }
                        }
                        Color.clear
                            .contentShape(Rectangle())
                            .highPriorityGesture(
                                SpatialTapGesture().onEnded { value in
                                    if let mark = mark(at: value.location, in: geo.size, image: CGSize(width: width, height: height)) {
                                        onTap(mark)
                                    }
                                }
                            )
                    }
                }
            }
    }

    private func mark(at point: CGPoint, in size: CGSize, image: CGSize) -> QaidaMark? {
        var best: (QaidaMark, CGFloat)?
        for mark in marks {
            for box in mark.boxes {
                let rect = frame(box, in: size, image: image)
                guard rect.contains(point) else { continue }
                let area = rect.width * rect.height
                if best == nil || area < best!.1 { best = (mark, area) }
            }
        }
        return best?.0
    }

    private func frame(_ box: [Double], in size: CGSize, image: CGSize) -> CGRect {
        guard box.count == 4, image.width > 0, image.height > 0 else { return .zero }
        let scale = min(size.width / image.width, size.height / image.height)
        let drawn = CGSize(width: image.width * scale, height: image.height * scale)
        let origin = CGPoint(x: (size.width - drawn.width) / 2, y: (size.height - drawn.height) / 2)
        return CGRect(
            x: origin.x + box[0] * scale,
            y: origin.y + box[1] * scale,
            width: (box[2] - box[0]) * scale,
            height: (box[3] - box[1]) * scale
        )
    }
}

@Observable
final class QaidaPlayer {
    var playing = false
    var waiting = false
    var seeking = false
    var followPage = false
    var onTime: ((Double) -> Void)?
    var onError: (() -> Void)?

    private var player: AVPlayer?
    private var currentVideo = ""
    private var timeObserver: Any?
    private var statusObserver: NSKeyValueObservation?
    private var rate = 1.0
    private var items: [String: AVPlayerItem] = [:]
    private var playID = 0

    init() {
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    func preload(videos: Set<String>) {
        for video in videos where items[video] == nil {
            if let url = Self.url(for: video) {
                items[video] = AVPlayerItem(url: url)
            }
        }
    }

    func play(video: String, start: Double, rate: Double, followPage: Bool) {
        self.followPage = followPage
        self.rate = rate
        waiting = true
        playing = false
        seeking = true
        player?.pause()
        playID += 1
        let id = playID
        guard let url = Self.url(for: video) else {
            waiting = false
            seeking = false
            onError?()
            return
        }
        if currentVideo != video || player == nil {
            removeObserver()
            statusObserver = nil
            let item = items[video] ?? AVPlayerItem(url: url)
            items[video] = item
            let next = AVPlayer(playerItem: item)
            next.automaticallyWaitsToMinimizeStalling = false
            player = next
            currentVideo = video
            addObserver()
        }
        beginPlayback(id: id, start: start)
    }

    func pause() {
        playID += 1
        statusObserver = nil
        player?.pause()
        playing = false
        waiting = false
        seeking = false
    }

    func close() {
        pause()
        removeObserver()
        player = nil
        currentVideo = ""
    }

    private func beginPlayback(id: Int, start: Double) {
        guard let item = player?.currentItem else {
            waiting = false
            onError?()
            return
        }
        if item.status == .failed {
            waiting = false
            onError?()
            return
        }
        if item.status != .readyToPlay {
            statusObserver = item.observe(\.status, options: [.new]) { [weak self] item, _ in
                DispatchQueue.main.async {
                    guard let self, self.playID == id else { return }
                    if item.status == .readyToPlay {
                        self.statusObserver = nil
                        self.seekAndPlay(id: id, start: start)
                    } else if item.status == .failed {
                        self.statusObserver = nil
                        self.waiting = false
                        self.onError?()
                    }
                }
            }
            return
        }
        seekAndPlay(id: id, start: start)
    }

    private func seekAndPlay(id: Int, start: Double) {
        let time = CMTime(seconds: start, preferredTimescale: 600)
        player?.seek(to: time, toleranceBefore: .zero, toleranceAfter: .zero) { [weak self] finished in
            DispatchQueue.main.async {
                guard let self, self.playID == id else { return }
                guard finished else {
                    self.waiting = false
                    return
                }
                self.player?.playImmediately(atRate: Float(self.rate))
                self.waiting = false
                self.playing = true
                if let now = self.player?.currentTime().seconds, now.isFinite, now >= start - 0.35, now < start + 1 {
                    self.seeking = false
                }
            }
        }
    }

    func setRate(_ rate: Double) {
        self.rate = rate
        if playing { player?.rate = Float(rate) }
    }

    private func addObserver() {
        timeObserver = player?.addPeriodicTimeObserver(forInterval: CMTime(seconds: 0.05, preferredTimescale: 600), queue: .main) { [weak self] time in
            self?.onTime?(time.seconds)
        }
    }

    private func removeObserver() {
        if let timeObserver { player?.removeTimeObserver(timeObserver) }
        timeObserver = nil
    }

    private static func url(for video: String) -> URL? {
        Bundle.main.url(forResource: video, withExtension: "m4a", subdirectory: "qaida-audio")
            ?? Bundle.main.url(forResource: video, withExtension: "m4a")
    }
}
