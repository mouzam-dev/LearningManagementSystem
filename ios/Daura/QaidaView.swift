import AVFoundation
import Speech
import SwiftUI
import UIKit
import Vision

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
    @AppStorage("qaida-validate-recitation") private var validateRecitation = false
    @State private var page = 0
    @State private var active: QaidaMark?
    @State private var player = QaidaPlayer()
    @State private var listener = QaidaReciteListener()
    @State private var coach = QaidaVoiceCoach()
    @State private var awaitingRecite = false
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
    private var validateRecitationOn: Bool { UserDefaults.standard.bool(forKey: "qaida-validate-recitation") }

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
                        insertion: .move(edge: forward ? .trailing : .leading).combined(with: .opacity),
                        removal: .move(edge: forward ? .leading : .trailing).combined(with: .opacity)
                    ))
                } else {
                    ContentUnavailableView("Page missing", systemImage: "photo")
                }
            }
            .clipped()

            HStack(spacing: 16) {
                pageButton("chevron.backward", label: "Previous page", enabled: page > 0) {
                    setPage(page - 1)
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
                pageButton("chevron.forward", label: "Next page", enabled: page < 39) {
                    setPage(page + 1)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(Palette.card)
        }
        .navigationTitle("Noorani Qaida")
        .navigationBarTitleDisplayMode(.inline)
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
                voiceInstructions: $voiceInstructions,
                validateRecitation: $validateRecitation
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
                QaidaListeningPopup(letter: active.label, prompt: listenPrompt, onClose: closeListening)
            }
        }
        .onDisappear {
            gap?.cancel()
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
        awaitingRecite = false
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
        gap = nil
        coach.stop()
        listener.stop()
        awaitingRecite = false
        listenPrompt = "Listening…"
        player.followPage = true
        guard let index = pageMarks.firstIndex(of: current),
              pageMarks.indices.contains(index + 1) else {
            stop()
            return
        }
        play(pageMarks[index + 1])
    }

    private func stop() {
        gap?.cancel()
        gap = nil
        coach.stop()
        listener.stop()
        awaitingRecite = false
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
        listenPrompt = "Listening…"
        gap?.cancel()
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
        listener.start { transcript in
            guard awaitingRecite else { return }
            finishListen(after: current, transcript: transcript)
        } onError: { message in
            error = message
            stop()
        }
        gap = nil
    }

    private func finishListen(after current: QaidaMark, transcript: String) {
        listener.stop()
        gap?.cancel()
        gap = Task { @MainActor in
            if validateRecitationOn, QaidaRecitationCheck.shouldCheck(current.label) {
                let expected = await expectedRecitation(for: current)
                guard !Task.isCancelled, awaitingRecite else { return }
                if !QaidaRecitationCheck.matches(transcript, expected: expected) {
                    listenPrompt = "Try again"
                    if voiceInstructionsOn {
                        await coach.speak("Try again.")
                        guard !Task.isCancelled, awaitingRecite else { return }
                    } else {
                        try? await Task.sleep(nanoseconds: 700_000_000)
                        guard !Task.isCancelled, awaitingRecite else { return }
                    }
                    listenPrompt = "Listening…"
                    await startListening(for: current)
                    return
                }
            }
            awaitingRecite = false
            listenPrompt = "Listening…"
            if voiceInstructionsOn {
                let praise = praiseIndex.isMultiple(of: 2) ? "Very nice." : "You are doing good."
                praiseIndex += 1
                await coach.speak(praise)
                guard !Task.isCancelled, player.followPage else { return }
                await coach.speak("Next.")
                guard !Task.isCancelled, player.followPage else { return }
            }
            guard player.followPage,
                  let index = pageMarks.firstIndex(of: current),
                  pageMarks.indices.contains(index + 1) else {
                stop()
                return
            }
            play(pageMarks[index + 1])
        }
    }

    private func expectedRecitation(for mark: QaidaMark) async -> String {
        if let known = QaidaRecitationCheck.knownText(for: mark.label) { return known }
        guard let image = pageImage(mark.page) else { return mark.label }
        return await Task.detached(priority: .userInitiated) {
            QaidaRecitationCheck.recognize(image: image, boxes: mark.boxes) ?? mark.label
        }.value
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
    var prompt: String
    var onClose: () -> Void
    @State private var pulse = false

    private var displayLetter: String {
        letter.lowercased().hasPrefix("lesson ") ? "Recite" : letter
    }

    var body: some View {
        ZStack {
            Color.black.opacity(0.45)
                .ignoresSafeArea()
            VStack(spacing: 22) {
                Text(displayLetter)
                    .font(.custom("Geeza Pro", size: displayLetter.count > 12 ? 32 : (displayLetter.count > 4 ? 48 : 96)))
                    .foregroundStyle(Palette.ink)
                    .multilineTextAlignment(.center)
                    .minimumScaleFactor(0.5)
                    .environment(\.layoutDirection, .rightToLeft)
                    .frame(maxWidth: .infinity)
                ZStack {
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
        .accessibilityLabel("Listening for \(displayLetter)")
        .onAppear { pulse = true }
    }
}

private struct QaidaPlaybackSheet: View {
    @Binding var speed: Double
    @Binding var letterDelay: Double
    @Binding var reciteAlong: Bool
    @Binding var voiceInstructions: Bool
    @Binding var validateRecitation: Bool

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
                        Toggle("Validate", isOn: $validateRecitation)
                    } footer: {
                        Text("Voice Instructions speaks prompts such as “Now you try”, “Very nice”, “You are doing good”, and “Next”. Validate checks your recitation against the letter, allowing a close match, before the next letter plays.")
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
final class QaidaVoiceCoach: NSObject, AVSpeechSynthesizerDelegate {
    private let synthesizer = AVSpeechSynthesizer()
    private var continuation: CheckedContinuation<Void, Never>?

    override init() {
        super.init()
        synthesizer.delegate = self
    }

    private var speakID = 0

    /// Male Indian English voice for the spoken coaching lines.
    private static func maleAsianVoice() -> AVSpeechSynthesisVoice? {
        let voices = AVSpeechSynthesisVoice.speechVoices()
        let preferredNames = ["Rishi", "Aman"]
        for name in preferredNames {
            let matches = voices.filter { $0.name == name && $0.gender == .male }
            if let best = matches.max(by: { $0.quality.rawValue < $1.quality.rawValue }) {
                return best
            }
        }
        let maleIndian = voices.filter { $0.language.lowercased().hasPrefix("en-in") && $0.gender == .male }
        return maleIndian.max(by: { $0.quality.rawValue < $1.quality.rawValue })
            ?? AVSpeechSynthesisVoice(language: "en-IN")
    }

    func speak(_ phrase: String) async {
        speakID += 1
        let id = speakID
        if synthesizer.isSpeaking {
            synthesizer.stopSpeaking(at: .immediate)
        }
        finish()
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
        await withCheckedContinuation { continuation in
            self.continuation = continuation
            let utterance = AVSpeechUtterance(string: phrase)
            utterance.voice = Self.maleAsianVoice()
            utterance.rate = AVSpeechUtteranceDefaultSpeechRate
            synthesizer.speak(utterance)
        }
        if speakID != id { return }
    }

    func stop() {
        speakID += 1
        if synthesizer.isSpeaking {
            synthesizer.stopSpeaking(at: .immediate)
        }
        finish()
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        finish()
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {
        finish()
    }

    private func finish() {
        continuation?.resume()
        continuation = nil
    }
}

enum QaidaRecitationCheck {
    private static let letterNames: [String: [String]] = [
        "ا": ["ا", "أ", "إ", "آ", "الف", "ألف", "alif", "alef", "elif"],
        "ب": ["ب", "باء", "با", "ba", "baa"],
        "ت": ["ت", "تاء", "تا", "ta", "taa"],
        "ث": ["ث", "ثاء", "ثا", "tha", "thaa"],
        "ج": ["ج", "جيم", "jeem", "jim"],
        "ح": ["ح", "حاء", "حا", "ha", "haa"],
        "خ": ["خ", "خاء", "خا", "kha", "khaa"],
        "د": ["د", "دال", "dal"],
        "ذ": ["ذ", "ذال", "dhal", "thal"],
        "ر": ["ر", "راء", "را", "ra", "raa"],
        "ز": ["ز", "زاي", "زاى", "zay", "zai"],
        "س": ["س", "سين", "seen", "sin"],
        "ش": ["ش", "شين", "sheen", "shin"],
        "ص": ["ص", "صاد", "sad", "saad"],
        "ض": ["ض", "ضاد", "dad", "daad"],
        "ط": ["ط", "طاء", "طا", "tah", "taa"],
        "ظ": ["ظ", "ظاء", "ظا", "zah", "dhaa"],
        "ع": ["ع", "عين", "ain", "ayn"],
        "غ": ["غ", "غين", "ghain", "ghayn"],
        "ف": ["ف", "فاء", "فا", "fa", "faa"],
        "ق": ["ق", "قاف", "qaf"],
        "ك": ["ك", "ک", "كاف", "kaf"],
        "ل": ["ل", "لام", "lam"],
        "م": ["م", "ميم", "meem", "mim"],
        "ن": ["ن", "نون", "noon", "nun"],
        "ه": ["ه", "ة", "هاء", "ha", "haa"],
        "و": ["و", "واو", "waw", "wow"],
        "ء": ["ء", "أ", "إ", "ؤ", "ئ", "همزه", "همزة", "hamza"],
        "ی": ["ی", "ي", "ى", "ياء", "یا", "ya", "yaa"],
        "ي": ["ي", "ی", "ى", "ياء", "یا", "ya", "yaa"],
        "ے": ["ے", "ي", "ی", "ياء", "baree", "bari"],
    ]

    static func shouldCheck(_ label: String) -> Bool {
        let trimmed = label.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.lowercased().hasPrefix("lesson ") { return false }
        if trimmed == "Imtihan (test)" || trimmed == "Shapes of joined letters" { return false }
        return true
    }

    static func knownText(for label: String) -> String? {
        let trimmed = label.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed == "Bismillah" { return "بسم الله الرحمن الرحيم" }
        if trimmed == "Opening dua" { return "رب يسر ولا تعسر وتمم بالخير" }
        if trimmed.lowercased().hasPrefix("joined shapes of ") {
            return String(trimmed.dropFirst("joined shapes of ".count))
        }
        if trimmed.unicodeScalars.contains(where: { (0x0600...0x06FF).contains($0.value) }) {
            return trimmed
        }
        return nil
    }

    static func matches(_ heard: String, expected: String) -> Bool {
        let spoken = normalize(heard)
        let target = normalize(expected)
        guard !spoken.isEmpty else { return false }
        // Titles and notes are not a single letter to check.
        if target.isEmpty || expected.lowercased().hasPrefix("lesson") || expected == "Imtihan (test)" || expected == "Shapes of joined letters" {
            return true
        }
        if spoken == target || spoken.contains(target) || target.contains(spoken) && spoken.count >= max(1, target.count - 1) {
            return true
        }
        if target.count == 1, let names = letterNames[target] ?? letterNames[expected] {
            let tokens = spoken.split(separator: " ").map(String.init)
            if names.contains(where: { spoken.contains(normalize($0)) || tokens.contains(normalize($0)) }) {
                return true
            }
        }
        // Marginal match: allow a small difference for longer phrases.
        if target.count >= 3 {
            let distance = editDistance(spoken, target)
            let allowed = max(1, target.count / 5)
            if distance <= allowed { return true }
        }
        return false
    }

    static func recognize(image: UIImage, boxes: [[Double]]) -> String? {
        guard let cgImage = image.cgImage else { return nil }
        var pieces: [String] = []
        for box in boxes where box.count == 4 {
            let pad = 8.0
            let rect = CGRect(
                x: max(0, box[0] - pad),
                y: max(0, box[1] - pad),
                width: min(Double(cgImage.width), box[2] + pad) - max(0, box[0] - pad),
                height: min(Double(cgImage.height), box[3] + pad) - max(0, box[1] - pad)
            )
            guard let crop = cgImage.cropping(to: rect), let text = ocr(crop), !text.isEmpty else { continue }
            pieces.append(text)
        }
        let joined = pieces.joined(separator: " ")
        return joined.isEmpty ? nil : joined
    }

    private static func ocr(_ image: CGImage) -> String? {
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.recognitionLanguages = ["ar-SA", "ar"]
        request.usesLanguageCorrection = false
        let handler = VNImageRequestHandler(cgImage: image, options: [:])
        try? handler.perform([request])
        let text = (request.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(separator: " ")
        return text.isEmpty ? nil : text
    }

    private static func normalize(_ text: String) -> String {
        let stripped = text.unicodeScalars.filter { scalar in
            if (0x064B...0x065F).contains(scalar.value) || scalar.value == 0x0670 || scalar.value == 0x0640 { return false }
            return true
        }
        let folded = String(String.UnicodeScalarView(stripped))
            .replacingOccurrences(of: "أ", with: "ا")
            .replacingOccurrences(of: "إ", with: "ا")
            .replacingOccurrences(of: "آ", with: "ا")
            .replacingOccurrences(of: "ة", with: "ه")
            .replacingOccurrences(of: "ى", with: "ی")
            .replacingOccurrences(of: "ي", with: "ی")
            .replacingOccurrences(of: "ک", with: "ك")
            .lowercased()
        let kept = folded.unicodeScalars.filter { scalar in
            CharacterSet.alphanumerics.contains(scalar) || (0x0600...0x06FF).contains(scalar.value) || scalar == " "
        }
        return String(String.UnicodeScalarView(kept))
            .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func editDistance(_ a: String, _ b: String) -> Int {
        let left = Array(a)
        let right = Array(b)
        if left.isEmpty { return right.count }
        if right.isEmpty { return left.count }
        var previous = Array(0...right.count)
        for i in 1...left.count {
            var current = [i]
            for j in 1...right.count {
                let cost = left[i - 1] == right[j - 1] ? 0 : 1
                current.append(min(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost))
            }
            previous = current
        }
        return previous[right.count]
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

    func request() async -> Bool {
        let speech = await withCheckedContinuation { continuation in
            SFSpeechRecognizer.requestAuthorization { continuation.resume(returning: $0 == .authorized) }
        }
        let mic = await AVAudioApplication.requestRecordPermission()
        return speech && mic
    }

    func start(onHeard: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
        stop()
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
        if engine.isRunning {
            engine.inputNode.removeTap(onBus: 0)
            engine.stop()
        }
        request?.endAudio()
        task?.cancel()
        request = nil
        task = nil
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
        heardSpeech = true
        if let text, !text.isEmpty { transcript = text }
        if speechStarted == nil { speechStarted = Date() }
        quietSince = nil
    }

    private func consider(level: Float) {
        guard !finished else { return }
        if level > 0.045 {
            markSpeech()
            return
        }
        guard heardSpeech, let speechStarted, Date().timeIntervalSince(speechStarted) > 0.35 else { return }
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
