import AVFoundation
import SwiftUI
import UIKit
import WebKit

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

            if player.waiting {
                Text("Loading the recitation…")
                    .font(.caption)
                    .foregroundStyle(Palette.muted)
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
                error = "Could not play the audio. Check your connection and try again."
                stop()
            }
        }
        .onDisappear { player.close() }
        .background {
            // YouTube will not play unless its player is in the view tree, so it stays here unseen.
            QaidaPlayerView(player: player)
                .frame(width: 2, height: 2)
                .opacity(0.01)
                .allowsHitTesting(false)
                .accessibilityHidden(true)
        }
    }

    private func setPage(_ value: Int) {
        page = min(39, max(0, value))
        model.rememberQaida(page)
        stop()
    }

    private func play(_ mark: QaidaMark) {
        error = nil
        active = mark
        player.play(video: mark.video, start: mark.start, rate: speed, followPage: false)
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
        guard let current = active else { return }
        if time + 0.05 < current.end { return }
        if player.followPage, let index = pageMarks.firstIndex(of: current), pageMarks.indices.contains(index + 1) {
            let next = pageMarks[index + 1]
            active = next
            player.play(video: next.video, start: next.start, rate: speed, followPage: true)
        } else {
            stop()
        }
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
                    ForEach(marks) { mark in
                        ForEach(Array(mark.boxes.enumerated()), id: \.offset) { _, box in
                            let rect = frame(box, in: geo.size, image: CGSize(width: width, height: height))
                            Button {
                                onTap(mark)
                            } label: {
                                RoundedRectangle(cornerRadius: 4)
                                    .fill(active == mark ? Color.yellow.opacity(0.45) : Color.clear)
                            }
                            .buttonStyle(.plain)
                            .frame(width: rect.width, height: rect.height)
                            .position(x: rect.midX, y: rect.midY)
                            .accessibilityLabel("Listen: \(mark.label)")
                        }
                    }
                }
            }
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
final class QaidaPlayer: NSObject, WKScriptMessageHandler, WKNavigationDelegate {
    var playing = false
    var waiting = false
    var showing = false
    var followPage = false
    var onTime: ((Double) -> Void)?
    var onError: (() -> Void)?

    let webView: WKWebView
    private var ready = false
    private var pending: (video: String, start: Double, rate: Double)?
    private var timer: Timer?
    private var currentVideo = ""

    override init() {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        let controller = WKUserContentController()
        config.userContentController = controller
        webView = WKWebView(frame: .zero, configuration: config)
        super.init()
        controller.add(self, name: "qaida")
        webView.navigationDelegate = self
        webView.isOpaque = false
        webView.backgroundColor = .black
        webView.scrollView.isScrollEnabled = false
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    func play(video: String, start: Double, rate: Double, followPage: Bool) {
        showing = true
        waiting = true
        self.followPage = followPage
        pending = (video, start, rate)
        if webView.url == nil {
            webView.loadHTMLString(Self.page, baseURL: URL(string: "https://www.youtube-nocookie.com"))
        } else if ready {
            startPending()
        }
    }

    func pause() {
        waiting = false
        playing = false
        timer?.invalidate()
        webView.evaluateJavaScript("pauseClip()")
    }

    func close() {
        pause()
        showing = false
        pending = nil
    }

    func setRate(_ rate: Double) {
        webView.evaluateJavaScript("setRate(\(rate))")
    }

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let body = message.body as? [String: Any], let event = body["event"] as? String else { return }
        DispatchQueue.main.async {
            switch event {
            case "ready":
                self.ready = true
                self.startPending()
            case "playing":
                self.waiting = false
                self.playing = true
                self.startClock()
            case "paused":
                self.playing = false
            case "error":
                self.onError?()
            default:
                break
            }
        }
    }

    private func startPending() {
        guard let pending else { return }
        currentVideo = pending.video
        let video = pending.video.replacingOccurrences(of: "'", with: "")
        webView.evaluateJavaScript("playClip('\(video)', \(pending.start), \(pending.rate))")
    }

    private func startClock() {
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: 0.1, repeats: true) { [weak self] _ in
            self?.webView.evaluateJavaScript("currentTime()") { value, _ in
                let time = (value as? Double) ?? (value as? NSNumber)?.doubleValue
                if let time { self?.onTime?(time) }
            }
        }
    }

    private static let page = """
    <!doctype html>
    <html>
    <head>
      <meta name="viewport" content="width=device-width, initial-scale=1">
      <style>html,body,#player{margin:0;width:100%;height:100%;background:#000}</style>
    </head>
    <body>
      <div id="player"></div>
      <script src="https://www.youtube.com/iframe_api"></script>
      <script>
        var player;
        function post(event) { window.webkit.messageHandlers.qaida.postMessage({event: event}); }
        function onYouTubeIframeAPIReady() {
          player = new YT.Player('player', {
            width: '100%',
            height: '100%',
            playerVars: { playsinline: 1, controls: 0, rel: 0, modestbranding: 1 },
            events: {
              onReady: function() { post('ready'); },
              onStateChange: function(e) {
                if (e.data === 1) post('playing');
                if (e.data === 2 || e.data === 0) post('paused');
              },
              onError: function() { post('error'); }
            }
          });
        }
        function playClip(id, start, rate) {
          if (!player || !player.loadVideoById) { post('error'); return; }
          var current = player.getVideoData ? player.getVideoData().video_id : '';
          if (current === id) {
            player.seekTo(start, true);
            player.setPlaybackRate(rate);
            player.playVideo();
          } else {
            player.loadVideoById({ videoId: id, startSeconds: start });
            player.setPlaybackRate(rate);
          }
        }
        function pauseClip() { if (player && player.pauseVideo) player.pauseVideo(); }
        function setRate(rate) { if (player && player.setPlaybackRate) player.setPlaybackRate(rate); }
        function currentTime() { return player && player.getCurrentTime ? player.getCurrentTime() : 0; }
      </script>
    </body>
    </html>
    """
}

private struct QaidaPlayerView: UIViewRepresentable {
    let player: QaidaPlayer
    func makeUIView(context: Context) -> WKWebView { player.webView }
    func updateUIView(_ uiView: WKWebView, context: Context) {}
}
