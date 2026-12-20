import AVFoundation
import Speech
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

struct QaidaLesson: Identifiable {
    var number: Int
    var english: String
    var arabic: String
    var page: Int
    var id: Int { number }
}

struct QaidaView: View {
    @Environment(AppModel.self) private var model
    @AppStorage("qaida-speed") private var speed = 1.0
    @AppStorage("qaida-letter-delay") private var letterDelay = 0.0
    @AppStorage("qaida-recite-along") private var reciteAlong = false
    @AppStorage("qaida-voice-instructions") private var voiceInstructions = false
    @State private var page = 0
    @State private var active: QaidaMark?
    @State private var player = QaidaPlayer()
    @State private var listener = QaidaReciteListener()
    @State private var coach = QaidaVoiceCoach()
    @State private var awaitingRecite = false
    @State private var heardRecitation = false
    @State private var recitationStarted = false
    @State private var listenTimeout: Task<Void, Never>?
    @State private var listenPrompt = "Listening…"
    @State private var praiseIndex = 0
    @State private var error: String?
    @State private var forward = true
    @State private var showLessons = false
    @State private var showPlayback = false
    @State private var gap: Task<Void, Never>?

    private let marks: [QaidaMark] = Bundle.main.decode("qaida-marks.json")
    private let lessons: [QaidaLesson] = [
        QaidaLesson(number: 1, english: "Single letters", arabic: "الحروف المفردة", page: 1),
        QaidaLesson(number: 2, english: "Joined letters", arabic: "الحروف المركبة", page: 3),
        QaidaLesson(number: 3, english: "Harakat", arabic: "الحركات", page: 7),
        QaidaLesson(number: 4, english: "Letters of madd", arabic: "حروف المد", page: 10),
        QaidaLesson(number: 5, english: "Letters of leen", arabic: "حروف اللين", page: 16),
        QaidaLesson(number: 6, english: "Practice", arabic: "التمرين", page: 18),
        QaidaLesson(number: 7, english: "Tanween", arabic: "التنوين", page: 19),
        QaidaLesson(number: 8, english: "Tanween and noon sakin", arabic: "التنوين والنون الساكنة", page: 20),
        QaidaLesson(number: 9, english: "Izhar", arabic: "الإظهار", page: 21),
        QaidaLesson(number: 10, english: "Ikhfa", arabic: "الإخفاء", page: 22),
        QaidaLesson(number: 11, english: "Jazm", arabic: "الجزم", page: 23),
        QaidaLesson(number: 12, english: "Practice: sukoon", arabic: "تمرين السكون", page: 24),
        QaidaLesson(number: 13, english: "Tashdeed", arabic: "التشديد", page: 25),
        QaidaLesson(number: 14, english: "Rules of raa", arabic: "أحكام الراء", page: 26),
        QaidaLesson(number: 15, english: "Qamari and shamsi", arabic: "القمرية والشمسية", page: 27),
        QaidaLesson(number: 16, english: "Name of Allah", arabic: "لفظ الجلالة", page: 27),
        QaidaLesson(number: 17, english: "Rules of waqf", arabic: "أحكام الوقف", page: 28),
        QaidaLesson(number: 18, english: "Tashdeed after tashdeed", arabic: "التشديد بعد التشديد", page: 29),
        QaidaLesson(number: 19, english: "Madd", arabic: "المد", page: 29),
        QaidaLesson(number: 20, english: "Tashdeed after madd", arabic: "التشديد بعد المد", page: 30),
        QaidaLesson(number: 21, english: "Huroof muqattaat", arabic: "الحروف المقطعة", page: 30),
        QaidaLesson(number: 22, english: "Meem sakin", arabic: "الميم الساكنة", page: 31),
        QaidaLesson(number: 23, english: "Iqlab", arabic: "الإقلاب", page: 32),
        QaidaLesson(number: 24, english: "Idgham", arabic: "الإدغام", page: 33),
        QaidaLesson(number: 25, english: "Rasm ul khatt", arabic: "رسم الخط", page: 35),
        QaidaLesson(number: 26, english: "Signs of waqf", arabic: "علامات الوقف", page: 37),
        QaidaLesson(number: 27, english: "Applying all the rules", arabic: "تطبيق الأحكام", page: 38),
    ]

    private var pageMarks: [QaidaMark] { marks.filter { $0.page == page } }
    private var lesson: QaidaLesson? { lessons.last { $0.page <= page } }
    private var sessionActive: Bool { player.playing || player.waiting || gap != nil || awaitingRecite }
    // The player calls back from a closure made when the screen opens, so read the latest settings here.
    private var currentSpeed: Double {
        let stored = UserDefaults.standard.double(forKey: "qaida-speed")
        return stored == 0 ? 1 : stored
    }
    private var currentDelay: Double { Self.snapDelay(UserDefaults.standard.double(forKey: "qaida-letter-delay")) }

    private static func snapDelay(_ value: Double) -> Double {
        [0.0, 1.0, 2.5, 5.0].min { abs($0 - value) < abs($1 - value) } ?? 0
    }
    private var reciteAlongOn: Bool { UserDefaults.standard.bool(forKey: "qaida-recite-along") }
    private var voiceInstructionsOn: Bool { UserDefaults.standard.bool(forKey: "qaida-voice-instructions") }

    var body: some View {
        VStack(spacing: 0) {
            if !pageMarks.isEmpty {
                HStack(spacing: 12) {
                    Text(awaitingRecite ? "Your turn — recite this letter" : (active?.label ?? "Tap a letter to hear it"))
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(Palette.ink)
                        .lineLimit(1)
                    Spacer()
                    Button {
                        if sessionActive { stop() } else { playPage() }
                    } label: {
                        Image(systemName: sessionActive ? "stop.fill" : "play.fill")
                            .font(.body.weight(.semibold))
                            .foregroundStyle(.white)
                            .frame(width: 36, height: 36)
                            .background(Palette.gold)
                            .clipShape(Circle())
                    }
                    .accessibilityLabel(sessionActive ? "Stop" : "Play page")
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
                    .id(page)
                    .transition(.asymmetric(
                        insertion: .move(edge: forward ? .leading : .trailing).combined(with: .opacity),
                        removal: .move(edge: forward ? .trailing : .leading).combined(with: .opacity)
                    ))
                } else {
                    ContentUnavailableView("Page missing", systemImage: "photo")
                }
            }
            .clipped()
            .simultaneousGesture(pageSwipe)

            HStack(spacing: 16) {
                pageButton("chevron.left", label: "Next page", enabled: page < 39) {
                    setPage(page + 1)
                }
                Spacer()
                VStack(spacing: 2) {
                    Text(page == 0 ? "الغلاف" : (lesson?.arabic ?? "القاعدة"))
                        .font(.custom("Geeza Pro", size: 20))
                        .foregroundStyle(Palette.ink)
                        .environment(\.layoutDirection, .rightToLeft)
                    Text(page == 0 ? "Cover" : (lesson?.english ?? "Qaida"))
                        .font(.caption)
                        .foregroundStyle(Palette.muted)
                    Text("Page \(page) of 39")
                        .font(.caption2)
                        .foregroundStyle(Palette.muted)
                }
                Spacer()
                pageButton("chevron.right", label: "Previous page", enabled: page > 0) {
                    setPage(page - 1)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(Palette.card)
        }
        .navigationTitle("Noorani Qaida")
        .navigationBarTitleDisplayMode(.inline)
        .background(QaidaSwipeBackDisabler())
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { showLessons = true } label: {
                    Image(systemName: "list.bullet")
                }
                .accessibilityLabel("Lessons")
            }
            ToolbarItem(placement: .topBarTrailing) {
                Button { showPlayback = true } label: {
                    Image(systemName: "slider.horizontal.3")
                }
                .accessibilityLabel("Playback")
            }
        }
        .sheet(isPresented: $showLessons) {
            QaidaLessonsSheet(lessons: lessons, page: page) { chosen in
                setPage(chosen)
                showLessons = false
            }
        }
        .sheet(isPresented: $showPlayback) {
            QaidaPlaybackSheet(
                speed: $speed,
                letterDelay: $letterDelay,
                reciteAlong: $reciteAlong,
                voiceInstructions: $voiceInstructions
            )
                .presentationDetents([.large])
        }
        .onAppear {
            if speed < 0.75 { speed = 0.75 }
            letterDelay = Self.snapDelay(letterDelay)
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
        .onChange(of: speed) { _, value in
            player.setRate(value)
        }
        .overlay {
            if awaitingRecite, let active {
                QaidaListeningPopup(
                    letter: active.label,
                    pageImage: pageImage(active.page),
                    boxes: active.boxes,
                    prompt: listenPrompt,
                    heard: heardRecitation,
                    onClose: closeListening
                )
            }
        }
        .onDisappear {
            gap?.cancel()
            listenTimeout?.cancel()
            coach.stop()
            listener.stop()
            player.close()
        }
    }

    private func pageButton(_ symbol: String, label: String, enabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.title3.weight(.semibold))
                .foregroundStyle(enabled ? Palette.goldDeep : Palette.muted)
                .frame(width: 48, height: 48)
                .background(Palette.gold.opacity(enabled ? 0.16 : 0.06))
                .clipShape(Circle())
        }
        .disabled(!enabled)
        .accessibilityLabel(label)
    }

    /// Arabic books turn forward when the page is dragged to the right.
    private var pageSwipe: some Gesture {
        DragGesture(minimumDistance: 40)
            .onEnded { value in
                let dx = value.translation.width
                let dy = value.translation.height
                guard abs(dx) > abs(dy) * 1.2, abs(dx) > 50 else { return }
                if dx > 0 {
                    setPage(page + 1)
                } else {
                    setPage(page - 1)
                }
            }
    }

    private func setPage(_ value: Int) {
        let next = min(39, max(0, value))
        guard next != page else { return }
        forward = next > page
        stop()
        withAnimation(.easeInOut(duration: 0.32)) {
            page = next
        }
        model.rememberQaida(page)
    }

    private func play(_ mark: QaidaMark) {
        error = nil
        gap?.cancel()
        gap = nil
        coach.stop()
        listener.stop()
        listenTimeout?.cancel()
        listenTimeout = nil
        awaitingRecite = false
        heardRecitation = false
        recitationStarted = false
        listenPrompt = "Listening…"
        active = mark
        player.play(video: mark.video, start: mark.start, rate: currentSpeed, followPage: true)
    }

    private func playPage() {
        guard let first = pageMarks.first else { return }
        play(first)
    }

    private func closeListening() {
        guard awaitingRecite, let current = active else { return }
        gap?.cancel()
        coach.stop()
        listener.stop()
        listenTimeout?.cancel()
        listenTimeout = nil
        awaitingRecite = false
        heardRecitation = false
        recitationStarted = false
        listenPrompt = "Listening…"
        player.followPage = true
        active = current
        gap = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            guard !Task.isCancelled, player.followPage else { return }
            gap = nil
            guard let index = pageMarks.firstIndex(of: current),
                  pageMarks.indices.contains(index + 1) else {
                stop()
                return
            }
            play(pageMarks[index + 1])
        }
    }

    private func stop() {
        gap?.cancel()
        gap = nil
        coach.stop()
        listener.stop()
        listenTimeout?.cancel()
        listenTimeout = nil
        awaitingRecite = false
        heardRecitation = false
        recitationStarted = false
        listenPrompt = "Listening…"
        active = nil
        player.followPage = false
        player.pause()
    }

    private func tick(_ time: Double) {
        guard let current = active, time.isFinite, gap == nil, !awaitingRecite else { return }
        // Right after a tap the player can still report the previous position.
        if player.seeking {
            if time < current.start - 0.35 || time >= current.end { return }
            player.seeking = false
        }
        if reciteAlongOn {
            if time + 0.05 < current.end { return }
            beginListen(after: current)
            return
        }
        if player.followPage, currentDelay <= 0 {
            var current = current
            while let index = pageMarks.firstIndex(of: current), pageMarks.indices.contains(index + 1) {
                let next = pageMarks[index + 1]
                if next.video != current.video {
                    if time + 0.05 < current.end { return }
                    active = next
                    player.play(video: next.video, start: next.start, rate: currentSpeed, followPage: true)
                    return
                }
                if time + 0.05 < next.start { return }
                active = next
                current = next
            }
            if time + 0.05 < current.end { return }
            stop()
            return
        }
        if time + 0.05 < current.end { return }
        guard player.followPage,
              let index = pageMarks.firstIndex(of: current),
              pageMarks.indices.contains(index + 1) else {
            stop()
            return
        }
        waitThenPlay(pageMarks[index + 1], after: current)
    }

    private func beginListen(after current: QaidaMark) {
        player.pause()
        player.followPage = true
        active = current
        awaitingRecite = true
        heardRecitation = false
        recitationStarted = false
        listenPrompt = "Listening…"
        gap?.cancel()
        listenTimeout?.cancel()
        listenTimeout = nil
        gap = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard !Task.isCancelled, awaitingRecite else { return }
            if voiceInstructionsOn {
                listenPrompt = "Now you try"
                await coach.speak("Now you try.")
                guard !Task.isCancelled, awaitingRecite else { return }
                listenPrompt = "Listening…"
            }
            await startListening(for: current)
        }
    }

    private func startListening(for current: QaidaMark) async {
        let allowed = await listener.request()
        guard !Task.isCancelled, awaitingRecite else { return }
        guard allowed else {
            error = "Allow the microphone and speech recognition to recite along."
            stop()
            return
        }
        listener.start(onSpeech: {
            guard awaitingRecite else { return }
            recitationStarted = true
            listenTimeout?.cancel()
            // If the room never goes quiet, still finish and keep the lesson playing.
            listenTimeout = Task { @MainActor in
                try? await Task.sleep(nanoseconds: 7_000_000_000)
                guard !Task.isCancelled, awaitingRecite else { return }
                finishListen(after: current)
            }
        }, onHeard: { _ in
            guard awaitingRecite else { return }
            finishListen(after: current)
        }, onError: { message in
            error = message
            stop()
        })
        gap = nil
        listenTimeout?.cancel()
        listenTimeout = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            guard !Task.isCancelled, awaitingRecite, !recitationStarted else { return }
            continueAfterSilence(after: current)
        }
    }

    private func continueAfterSilence(after current: QaidaMark) {
        listener.stop()
        listenTimeout?.cancel()
        listenTimeout = nil
        awaitingRecite = false
        heardRecitation = false
        recitationStarted = false
        listenPrompt = "Listening…"
        guard player.followPage,
              let index = pageMarks.firstIndex(of: current),
              pageMarks.indices.contains(index + 1) else {
            stop()
            return
        }
        play(pageMarks[index + 1])
    }

    private func finishListen(after current: QaidaMark) {
        listener.stop()
        listenTimeout?.cancel()
        listenTimeout = nil
        gap?.cancel()
        gap = Task { @MainActor in
            heardRecitation = true
            listenPrompt = "Good"
            try? await Task.sleep(nanoseconds: 900_000_000)
            guard !Task.isCancelled else { return }
            player.followPage = true
            awaitingRecite = false
            heardRecitation = false
            recitationStarted = false
            listenPrompt = "Listening…"
            if voiceInstructionsOn {
                let praise = praiseIndex.isMultiple(of: 2) ? "Very nice." : "You are doing good."
                praiseIndex += 1
                await coach.speak(praise)
                guard !Task.isCancelled else { return }
                await coach.speak("Next.")
                guard !Task.isCancelled else { return }
            }
            guard let index = pageMarks.firstIndex(of: current),
                  pageMarks.indices.contains(index + 1) else {
                stop()
                return
            }
            play(pageMarks[index + 1])
        }
    }

    private func waitThenPlay(_ next: QaidaMark, after current: QaidaMark) {
        player.pause()
        player.followPage = true
        active = current
        gap?.cancel()
        gap = Task { @MainActor in
            let nanos = UInt64(max(0, currentDelay) * 1_000_000_000)
            if nanos > 0 { try? await Task.sleep(nanoseconds: nanos) }
            guard !Task.isCancelled, player.followPage else { return }
            gap = nil
            active = next
            player.play(video: next.video, start: next.start, rate: currentSpeed, followPage: true)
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

private struct QaidaLessonsSheet: View {
    let lessons: [QaidaLesson]
    let page: Int
    var onChoose: (Int) -> Void

    var body: some View {
        NavigationStack {
            List {
                Button { onChoose(0) } label: {
                    lessonRow(arabic: "الغلاف", english: "Cover", selected: page == 0)
                }
                ForEach(lessons) { lesson in
                    Button { onChoose(lesson.page) } label: {
                        lessonRow(
                            arabic: "\(lesson.arabic)",
                            english: "\(lesson.number). \(lesson.english)",
                            selected: lessons.last { $0.page <= page }?.number == lesson.number
                        )
                    }
                }
            }
            .navigationTitle("Lessons")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { onChoose(page) }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    private func lessonRow(arabic: String, english: String, selected: Bool) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(arabic)
                    .font(.custom("Geeza Pro", size: 22))
                    .foregroundStyle(Palette.ink)
                    .environment(\.layoutDirection, .rightToLeft)
                    .frame(maxWidth: .infinity, alignment: .trailing)
                Text(english)
                    .font(.caption)
                    .foregroundStyle(Palette.muted)
            }
            if selected {
                Image(systemName: "checkmark")
                    .foregroundStyle(Palette.gold)
            }
        }
    }
}

private struct QaidaListeningPopup: View {
    let letter: String
    var pageImage: UIImage?
    var boxes: [[Double]]
    var prompt: String
    var heard: Bool
    var onClose: () -> Void
    @State private var pulse = false

    /// Pages 1–2 name each letter in Arabic. Later pages only store "lesson N, part M", so the popup shows the highlighted crop instead.
    private var showsArabicLabel: Bool {
        letter.unicodeScalars.contains { (0x0600...0x06FF).contains($0.value) }
    }

    private var glyphs: [UIImage] {
        guard let pageImage else { return [] }
        return boxes.compactMap { QaidaGlyph.crop(pageImage, box: $0) }
    }

    var body: some View {
        ZStack {
            Color.black.opacity(0.45)
                .ignoresSafeArea()
            VStack(spacing: 22) {
                if showsArabicLabel {
                    Text(letter)
                        .font(.custom("Geeza Pro", size: letter.count > 12 ? 32 : (letter.count > 4 ? 48 : 96)))
                        .foregroundStyle(Palette.ink)
                        .multilineTextAlignment(.center)
                        .minimumScaleFactor(0.5)
                        .environment(\.layoutDirection, .rightToLeft)
                        .frame(maxWidth: .infinity)
                } else if !glyphs.isEmpty {
                    VStack(spacing: 8) {
                        ForEach(Array(glyphs.enumerated()), id: \.offset) { _, glyph in
                            Image(uiImage: glyph)
                                .resizable()
                                .scaledToFit()
                                .frame(maxWidth: .infinity, maxHeight: glyphs.count > 1 ? 72 : 132)
                        }
                    }
                    .environment(\.layoutDirection, .rightToLeft)
                    .accessibilityLabel("Highlighted letter")
                } else {
                    Text(letter)
                        .font(.headline)
                        .foregroundStyle(Palette.ink)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: .infinity)
                }
                ZStack {
                    if heard {
                        Image(systemName: "hand.thumbsup.fill")
                            .font(.system(size: 64, weight: .semibold))
                            .foregroundStyle(Color.green)
                            .accessibilityLabel("Heard")
                    } else {
                        ForEach(0..<3, id: \.self) { ring in
                            Circle()
                                .stroke(Palette.gold.opacity(0.55), lineWidth: 3)
                                .frame(width: 92, height: 92)
                                .scaleEffect(pulse ? 1.85 : 0.85)
                                .opacity(pulse ? 0 : 0.7)
                                .animation(
                                    .easeOut(duration: 1.5)
                                        .repeatForever(autoreverses: false)
                                        .delay(Double(ring) * 0.4),
                                    value: pulse
                                )
                        }
                        Image(systemName: "mic.fill")
                            .font(.system(size: 34, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 84, height: 84)
                            .background(Palette.gold)
                            .clipShape(Circle())
                            .scaleEffect(pulse ? 1.06 : 0.96)
                            .animation(.easeInOut(duration: 0.7).repeatForever(autoreverses: true), value: pulse)
                    }
                }
                .frame(height: 170)
                Text(prompt)
                    .font(.headline)
                    .foregroundStyle(Palette.ink)
                Button("Close", action: onClose)
                    .font(.body.weight(.semibold))
            }
            .padding(.horizontal, 28)
            .padding(.vertical, 32)
            .frame(maxWidth: 320)
            .background(Palette.card)
            .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
            .shadow(color: .black.opacity(0.18), radius: 24, y: 8)
            .padding(24)
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(showsArabicLabel ? "Listening for \(letter)" : "Listening for the highlighted letter")
        .onAppear { pulse = true }
    }
}

private enum QaidaGlyph {
    /// Mark boxes are measured on the 1200×1738 page image.
    static func crop(_ image: UIImage, box: [Double]) -> UIImage? {
        guard box.count == 4, let cg = image.cgImage else { return nil }
        let scaleX = CGFloat(cg.width) / 1200
        let scaleY = CGFloat(cg.height) / 1738
        var rect = CGRect(
            x: box[0] * scaleX,
            y: box[1] * scaleY,
            width: (box[2] - box[0]) * scaleX,
            height: (box[3] - box[1]) * scaleY
        ).integral
        rect = rect.intersection(CGRect(x: 0, y: 0, width: CGFloat(cg.width), height: CGFloat(cg.height)))
        guard rect.width > 1, rect.height > 1, let cut = cg.cropping(to: rect) else { return nil }
        return UIImage(cgImage: cut, scale: image.scale, orientation: image.imageOrientation)
    }
}

private struct QaidaPlaybackSheet: View {
    @Binding var speed: Double
    @Binding var letterDelay: Double
    @Binding var reciteAlong: Bool
    @Binding var voiceInstructions: Bool

    var body: some View {
        NavigationStack {
            Form {
                Section("Speed") {
                    Picker("Speed", selection: $speed) {
                        Text("Normal").tag(1.0)
                        Text("Slower").tag(0.75)
                    }
                    .pickerStyle(.segmented)
                }
                Section {
                    Toggle("Recite along", isOn: $reciteAlong)
                } footer: {
                    Text("After each letter plays, Daura listens for your recitation, then plays the next letter.")
                }
                if reciteAlong {
                    Section {
                        Toggle("Voice Instructions", isOn: $voiceInstructions)
                    } footer: {
                        Text("Voice Instructions speaks prompts such as “Now you try”, “Very nice”, “You are doing good”, and “Next”.")
                    }
                }
                if !reciteAlong {
                    Section("Pause between letters") {
                        Picker("Pause between letters", selection: $letterDelay) {
                            Text("None - no pause").tag(0.0)
                            Text("Small - 1 sec").tag(1.0)
                            Text("Medium - 2.5 sec").tag(2.5)
                            Text("Long - 5 sec").tag(5.0)
                        }
                        .pickerStyle(.inline)
                        .labelsHidden()
                    }
                }
            }
            .navigationTitle("Playback")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }

    @Environment(\.dismiss) private var dismiss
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
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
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

/// Speaks short coaching lines for Recite along.
final class QaidaVoiceCoach: NSObject {
    private let synthesizer = AVSpeechSynthesizer()
    private let engine = AVAudioEngine()
    private let player = AVAudioPlayerNode()
    private let eq = AVAudioUnitEQ(numberOfBands: 3)
    private var continuation: CheckedContinuation<Void, Never>?
    private var speakID = 0
    private var graphFormat: AVAudioFormat?

    override init() {
        super.init()
        engine.attach(player)
        engine.attach(eq)
        let highPass = eq.bands[0]
        highPass.filterType = .highPass
        highPass.frequency = 240
        highPass.bypass = false
        let bass = eq.bands[1]
        bass.filterType = .lowShelf
        bass.frequency = 180
        bass.gain = -18
        bass.bypass = false
        let presence = eq.bands[2]
        presence.filterType = .parametric
        presence.frequency = 3400
        presence.bandwidth = 1.1
        presence.gain = 4
        presence.bypass = false
    }

    /// Male Indian English voice for the spoken coaching lines.
    private static func maleAsianVoice() -> AVSpeechSynthesisVoice? {
        let voices = AVSpeechSynthesisVoice.speechVoices()
        let preferredNames = ["Rishi", "Aman"]
        for name in preferredNames {
            let matches = voices.filter {
                $0.name == name && $0.gender == .male && !$0.identifier.contains("super-compact")
            }
            if let best = matches.max(by: { voiceScore($0) < voiceScore($1) }) {
                return best
            }
        }
        let maleIndian = voices.filter {
            $0.language.lowercased().hasPrefix("en-in")
                && $0.gender == .male
                && !$0.identifier.contains("super-compact")
        }
        return maleIndian.max(by: { voiceScore($0) < voiceScore($1) })
            ?? AVSpeechSynthesisVoice(identifier: "com.apple.voice.compact.en-IN.Rishi")
            ?? AVSpeechSynthesisVoice(language: "en-IN")
    }

    private static func voiceScore(_ voice: AVSpeechSynthesisVoice) -> Int {
        var score = voice.quality.rawValue * 10
        if voice.identifier.contains("premium") { score += 3 }
        else if voice.identifier.contains("enhanced") { score += 2 }
        else if voice.identifier.contains("compact") { score += 1 }
        return score
    }

    func speak(_ phrase: String) async {
        speakID += 1
        let id = speakID
        haltPlayback()
        finish()
        let session = AVAudioSession.sharedInstance()
        try? session.setActive(false, options: .notifyOthersOnDeactivation)
        try? session.setCategory(.playback, mode: .default, options: [])
        try? session.setActive(true)
        try? await Task.sleep(nanoseconds: 80_000_000)
        guard speakID == id else { return }
        let buffers = await render(phrase)
        guard speakID == id, let first = buffers.first else { return }
        await withCheckedContinuation { continuation in
            self.continuation = continuation
            play(buffers, format: first.format, id: id)
        }
    }

    func stop() {
        speakID += 1
        haltPlayback()
        finish()
    }

    private func render(_ phrase: String) async -> [AVAudioPCMBuffer] {
        await withCheckedContinuation { continuation in
            var frames: [AVAudioPCMBuffer] = []
            let utterance = AVSpeechUtterance(string: phrase)
            utterance.voice = Self.maleAsianVoice()
            utterance.rate = 0.55
            utterance.pitchMultiplier = 1.18
            utterance.volume = 1.0
            synthesizer.write(utterance) { buffer in
                guard let pcm = buffer as? AVAudioPCMBuffer else { return }
                if pcm.frameLength == 0 {
                    continuation.resume(returning: frames)
                    return
                }
                if let copy = Self.copy(pcm) {
                    frames.append(copy)
                }
            }
        }
    }

    private func play(_ buffers: [AVAudioPCMBuffer], format: AVAudioFormat, id: Int) {
        do {
            if graphFormat != format {
                engine.stop()
                engine.disconnectNodeOutput(player)
                engine.disconnectNodeOutput(eq)
                engine.connect(player, to: eq, format: format)
                engine.connect(eq, to: engine.mainMixerNode, format: format)
                graphFormat = format
            }
            if !engine.isRunning {
                try engine.start()
            }
            player.stop()
            for (index, buffer) in buffers.enumerated() {
                let last = index == buffers.count - 1
                player.scheduleBuffer(buffer) { [weak self] in
                    guard last else { return }
                    DispatchQueue.main.async {
                        guard let self, self.speakID == id else { return }
                        self.player.stop()
                        self.engine.stop()
                        self.finish()
                    }
                }
            }
            player.play()
        } catch {
            finish()
        }
    }

    private func haltPlayback() {
        if synthesizer.isSpeaking {
            synthesizer.stopSpeaking(at: .immediate)
        }
        player.stop()
        if engine.isRunning {
            engine.stop()
        }
    }

    private func finish() {
        continuation?.resume()
        continuation = nil
    }

    private static func copy(_ buffer: AVAudioPCMBuffer) -> AVAudioPCMBuffer? {
        guard let copy = AVAudioPCMBuffer(pcmFormat: buffer.format, frameCapacity: buffer.frameLength) else { return nil }
        copy.frameLength = buffer.frameLength
        let channels = Int(buffer.format.channelCount)
        if let source = buffer.floatChannelData, let destination = copy.floatChannelData {
            for channel in 0..<channels {
                destination[channel].update(from: source[channel], count: Int(buffer.frameLength))
            }
        } else if let source = buffer.int16ChannelData, let destination = copy.int16ChannelData {
            for channel in 0..<channels {
                destination[channel].update(from: source[channel], count: Int(buffer.frameLength))
            }
        } else {
            return nil
        }
        return copy
    }
}

/// Listens for the learner to recite the current letter, then calls back once.
final class QaidaReciteListener {
    private let engine = AVAudioEngine()
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?
    private var heardSpeech = false
    private var speechStarted: Date?
    private var quietSince: Date?
    private var finished = false
    private var transcript = ""
    private var onHeard: ((String) -> Void)?
    private var onSpeech: (() -> Void)?

    func request() async -> Bool {
        let speech = await withCheckedContinuation { continuation in
            SFSpeechRecognizer.requestAuthorization { continuation.resume(returning: $0 == .authorized) }
        }
        let mic = await AVAudioApplication.requestRecordPermission()
        return speech && mic
    }

    func start(onSpeech: @escaping () -> Void, onHeard: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
        stop()
        self.onSpeech = onSpeech
        self.onHeard = onHeard
        heardSpeech = false
        speechStarted = nil
        quietSince = nil
        finished = false
        transcript = ""

        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker, .allowBluetooth])
            try session.setActive(true, options: .notifyOthersOnDeactivation)
        } catch {
            onError("The microphone could not start.")
            return
        }

        let input = engine.inputNode
        let format = input.outputFormat(forBus: 0)
        guard format.sampleRate > 0, format.channelCount > 0 else {
            onError("The microphone could not start.")
            return
        }

        let request = SFSpeechAudioBufferRecognitionRequest()
        request.shouldReportPartialResults = true
        self.request = request
        input.installTap(onBus: 0, bufferSize: 1024, format: format) { [weak self] buffer, _ in
            request.append(buffer)
            self?.noteLevel(buffer)
        }
        engine.prepare()
        do {
            try engine.start()
        } catch {
            onError("The microphone could not start.")
            return
        }

        let recognizer = SFSpeechRecognizer(locale: Locale(identifier: "ar-SA"))
            ?? SFSpeechRecognizer(locale: Locale(identifier: "ar"))
        guard let recognizer, recognizer.isAvailable else {
            onError("Speech recognition is not available right now.")
            return
        }
        task = recognizer.recognitionTask(with: request) { [weak self] result, _ in
            guard let result else { return }
            let text = result.bestTranscription.formattedString
            guard !text.isEmpty else { return }
            DispatchQueue.main.async { self?.markSpeech(text) }
        }
    }

    func stop() {
        finished = true
        onHeard = nil
        onSpeech = nil
        if engine.isRunning {
            engine.inputNode.removeTap(onBus: 0)
            engine.stop()
        }
        request?.endAudio()
        task?.cancel()
        request = nil
        task = nil
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    private func noteLevel(_ buffer: AVAudioPCMBuffer) {
        guard let channel = buffer.floatChannelData?[0] else { return }
        let count = Int(buffer.frameLength)
        guard count > 0 else { return }
        var sum: Float = 0
        for index in 0..<count {
            let sample = channel[index]
            sum += sample * sample
        }
        let rms = sqrt(sum / Float(count))
        DispatchQueue.main.async { [weak self] in
            self?.consider(level: rms)
        }
    }

    private func markSpeech(_ text: String? = nil) {
        guard !finished else { return }
        let first = !heardSpeech
        heardSpeech = true
        if let text, !text.isEmpty { transcript = text }
        if speechStarted == nil { speechStarted = Date() }
        quietSince = nil
        if first { onSpeech?() }
    }

    private func consider(level: Float) {
        guard !finished else { return }
        if level > 0.06 {
            markSpeech()
            return
        }
        guard level <= 0.05, heardSpeech, let speechStarted, Date().timeIntervalSince(speechStarted) > 0.35 else { return }
        if quietSince == nil { quietSince = Date() }
        if let quietSince, Date().timeIntervalSince(quietSince) > 0.7 {
            finished = true
            let callback = onHeard
            let heard = transcript
            onHeard = nil
            callback?(heard)
        }
    }
}

/// Lets a rightward page swipe turn the Arabic page instead of leaving the screen.
/// iOS 26 and later also pops from a horizontal pan anywhere in the content, not only from the edge.
private struct QaidaSwipeBackDisabler: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> Controller { Controller() }
    func updateUIViewController(_ controller: Controller, context: Context) {
        controller.setPopEnabled(false)
    }

    final class Controller: UIViewController {
        override func viewDidAppear(_ animated: Bool) {
            super.viewDidAppear(animated)
            setPopEnabled(false)
        }

        override func viewDidLayoutSubviews() {
            super.viewDidLayoutSubviews()
            setPopEnabled(false)
        }

        override func viewWillDisappear(_ animated: Bool) {
            super.viewWillDisappear(animated)
            setPopEnabled(true)
        }

        func setPopEnabled(_ enabled: Bool) {
            guard let nav = findNavigationController() else { return }
            nav.interactivePopGestureRecognizer?.isEnabled = enabled
            if #available(iOS 26.0, *) {
                nav.interactiveContentPopGestureRecognizer?.isEnabled = enabled
            }
        }

        private func findNavigationController() -> UINavigationController? {
            var current: UIViewController? = self
            while let vc = current {
                if let nav = vc as? UINavigationController { return nav }
                if let nav = vc.navigationController { return nav }
                current = vc.parent
            }
            return nil
        }
    }
}
