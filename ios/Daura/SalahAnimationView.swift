import SwiftUI

// The 2D Animation lessons of Learn Salah: one step at a time, with a figure that moves from posture to posture.
// The steps follow the Hanafi school and are adapted from Islam Basics (see the credits).

enum SalahLanguage: String, CaseIterable, Identifiable {
    case english = "en", urdu = "ur", roman = "ro"

    static let storageKey = "salah.language"
    var id: String { rawValue }

    var name: String {
        switch self {
        case .english: "English"
        case .urdu: "اردو"
        case .roman: "Roman Urdu"
        }
    }
}

enum SalahLearner: String, CaseIterable, Identifiable {
    case man, woman, boy, girl

    static let storageKey = "salah.person"
    var id: String { rawValue }
    var title: String { rawValue.capitalized }
    var isFemale: Bool { self == .woman || self == .girl }
    var person: SalahPerson { SalahPerson(woman: isFemale, child: self == .boy || self == .girl) }
}

struct SalahText: Decodable, Hashable {
    var en: String
    var ur: String
    var ro: String
    /// The Urdu as it sounds, for the voice (see `SalahVoice`).
    var spoken: String?

    subscript(language: SalahLanguage) -> String {
        switch language {
        case .english: en
        case .urdu: ur
        case .roman: ro
        }
    }
}

struct SalahStep: Decodable, Hashable {
    /// Something to check on the body, shown on the figure.
    struct Point: Decodable, Hashable {
        var at: String
        var en: String
        var ur: String
        var ro: String
        var men: Bool?

        var text: SalahText { SalahText(en: en, ur: ur, ro: ro) }
    }

    enum Tag: String, Decodable {
        case fard, wajib, sunnah, condition

        var text: SalahText {
            switch self {
            case .fard: SalahText(en: "Fard", ur: "فرض", ro: "Farz")
            case .wajib: SalahText(en: "Wajib", ur: "واجب", ro: "Wajib")
            case .sunnah: SalahText(en: "Sunnah", ur: "سنت", ro: "Sunnat")
            case .condition: SalahText(en: "Condition", ur: "شرط", ro: "Shart")
            }
        }

        var tint: Color {
            switch self {
            case .fard, .condition: Palette.green
            case .wajib: Palette.goldDeep
            case .sunnah: Palette.muted
            }
        }
    }

    var id: String
    var pose: String
    var title: SalahText
    var text: SalahText
    var women: SalahText?
    var tag: Tag?
    var times: Int?
    var say: [String]
    var points: [Point]
    var mistake: SalahText?
}

struct SalahSteps: Decodable {
    struct Recitation: Decodable {
        var title: String
        var ar: String
        var translit: String
        var en: String
        var ur: String
        var source: String
    }

    var recitations: [String: Recitation]
    var wudu: [SalahStep]
    var prayer: [SalahStep]

    static let shared: SalahSteps = Bundle.main.decode("salah-steps.json")
}

enum SalahLesson: Hashable, CaseIterable {
    case wudu, two, three, four

    var title: String {
        switch self {
        case .wudu: "Wudu"
        case .two: "2 Rak'ahs"
        case .three: "3 Rak'ahs"
        case .four: "4 Rak'ahs"
        }
    }

    var subtitle: String {
        switch self {
        case .wudu: "Getting ready for prayer"
        case .two: "Fard of Fajr"
        case .three: "Fard of Maghrib"
        case .four: "Fard of Dhuhr, Asr and Isha"
        }
    }

    var symbol: String { self == .wudu ? "drop.fill" : "figure.stand" }

    struct Stop: Identifiable {
        var id: Int
        var step: SalahStep
        /// Which rak'ah it belongs to, in a prayer.
        var rakah: Int?
    }

    var stops: [Stop] {
        let all = SalahSteps.shared
        guard self != .wudu else {
            return all.wudu.enumerated().map { Stop(id: $0.offset, step: $0.element) }
        }
        let rakahs = self == .two ? 2 : self == .three ? 3 : 4
        let steps = Dictionary(uniqueKeysWithValues: all.prayer.map { ($0.id, $0) })
        var order: [(String, Int)] = []
        for rakah in 1...rakahs {
            order += (rakah == 1 ? ["stand", "niyyah", "takbeer", "sana", "taawwuz"] : ["rise"]).map { ($0, rakah) }
            // In a fard prayer only the first two rak'ahs have a surah after Al-Fatihah.
            order += (rakah <= 2 ? ["fatiha", "surah"] : ["fatiha"]).map { ($0, rakah) }
            order += ["ruku", "qauma", "sajdah1", "jalsa", "sajdah2"].map { ($0, rakah) }
            if rakah == 2, rakahs > 2 { order.append(("tashahhud_first", rakah)) }
        }
        order += ["tashahhud_last", "durood", "dua", "salam_right", "salam_left", "after"].map { ($0, rakahs) }
        return order.enumerated().compactMap { index, item in
            steps[item.0].map { Stop(id: index, step: $0, rakah: item.1) }
        }
    }
}

struct SalahLessonView: View {
    let lesson: SalahLesson
    private let stops: [SalahLesson.Stop]

    @AppStorage(SalahLanguage.storageKey) private var language = SalahLanguage.english
    @AppStorage(SalahLearner.storageKey) private var learner = SalahLearner.man
    @AppStorage("salah.aloud") private var aloud = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var voice = SalahVoice()

    /// The step being read, and where the figure is on the way to it.
    @State private var index = 0
    @State private var position = 0.0
    @State private var playing = false
    @State private var sliding = false
    @State private var picked: Int?
    @State private var wide = false

    init(lesson: SalahLesson) {
        self.lesson = lesson
        stops = lesson.stops
    }

    private var stop: SalahLesson.Stop { stops[index] }
    private var poses: [SalahPose] { stops.map { .named($0.step.pose, woman: learner.isFemale) } }
    private var points: [SalahStep.Point] { stop.step.points.filter { !(learner.isFemale && $0.men == true) } }

    var body: some View {
        Group {
            if wide {
                HStack(alignment: .top, spacing: 20) {
                    VStack(spacing: 16) {
                        stage
                        controls.card()
                    }
                    .frame(maxWidth: .infinity)
                    ScrollView { reading.padding(.bottom, 20) }
                        .scrollIndicators(.hidden)
                        .id(index)
                        .frame(maxWidth: .infinity)
                }
                .padding(.horizontal, 20)
                .padding(.top, 8)
            } else {
                VStack(spacing: 0) {
                    stage
                        .padding(.horizontal, 16)
                        .padding(.vertical, 8)
                    ScrollView { reading.padding(.horizontal, 16).padding(.bottom, 20) }
                        .id(index)
                }
                .safeAreaInset(edge: .bottom, spacing: 0) { controls.practiceBar() }
            }
        }
        .practiceWidth($wide)
        .dauraScreen(readable: !wide)
        .navigationTitle(lesson.title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            Menu {
                Picker("Person", selection: $learner) {
                    ForEach(SalahLearner.allCases) { Text($0.title).tag($0) }
                }
            } label: {
                Label("Person: \(learner.title)", systemImage: "person.crop.circle")
            }
        }
        .onChange(of: learner) { picked = nil }
        .task(id: playing) {
            // Long enough to see the move and read the title, and to hear the whole step.
            UIApplication.shared.isIdleTimerDisabled = playing
            while playing {
                try? await Task.sleep(for: .seconds(3))
                while aloud, !voice.finished, playing, !Task.isCancelled { try? await Task.sleep(for: .seconds(0.2)) }
                guard playing, !Task.isCancelled else { return }
                if index + 1 < stops.count { go(to: index + 1) }
                if index + 1 == stops.count { playing = false }
            }
        }
        .task(id: Reading(index: index, language: language, learner: learner, on: aloud && !sliding)) {
            guard aloud, !sliding else { return voice.stop() }
            voice.expect()
            // Passing quickly over steps does not start a sentence for each.
            try? await Task.sleep(for: .seconds(0.5))
            guard !Task.isCancelled else { return }
            readAloud()
            // The next step's clips, so that it starts without a wait.
            if language != .english, index + 1 < stops.count {
                _ = try? await SalahClips.shared.fetch(lines(for: stops[index + 1].step).map(\.clip))
            }
        }
        .onDisappear {
            playing = false
            voice.stop()
            UIApplication.shared.isIdleTimerDisabled = false
        }
        .sensoryFeedback(.selection, trigger: index)
    }

    /// What decides which words are read.
    private struct Reading: Equatable {
        var index: Int
        var language: SalahLanguage
        var learner: SalahLearner
        var on: Bool
    }

    private var instruction: SalahText { learner.isFemale ? stop.step.women ?? stop.step.text : stop.step.text }

    private static let mistakeTitle = SalahText(en: "Common mistake", ur: "عام غلطی", ro: "Aam ghalti", spoken: "आम ग़लती")

    private func lines(for step: SalahStep) -> [SalahVoice.Line] {
        let women = learner.isFemale && step.women != nil
        var lines = [SalahVoice.Line(text: step.title, clip: "\(step.id)-title"),
                     SalahVoice.Line(text: women ? step.women! : step.text, clip: "\(step.id)-\(women ? "women" : "text")")]
        if let mistake = step.mistake {
            lines += [SalahVoice.Line(text: Self.mistakeTitle, clip: "mistake-title"),
                      SalahVoice.Line(text: mistake, clip: "\(step.id)-mistake")]
        }
        return lines
    }

    private func readAloud() {
        // The Arabic is left to a reciter: a computer voice would get it wrong.
        voice.read(lines(for: stop.step), in: language)
    }

    private func go(to next: Int) {
        guard stops.indices.contains(next) else { return }
        // A jump of several steps goes straight there, from the step before it.
        if abs(Double(next) - position) > 1.01 { position = Double(next > index ? next - 1 : min(next + 1, stops.count - 1)) }
        picked = nil
        index = next
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 1.1)) { position = Double(next) }
    }

    // MARK: The figure

    private var stage: some View {
        SalahFigure(poses: poses, position: position, person: learner.person, onMat: lesson != .wudu,
                    others: stops.compactMap { SalahPose.wudu($0.step.pose)?.1 })
            .aspectRatio(wide ? 1 : 1.35, contentMode: .fit)
            .overlay { GeometryReader { markers(in: $0.size) } }
            .overlay(alignment: .topLeading) {
                if let rakah = stop.rakah {
                    Text("Rak'ah \(rakah)")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(Palette.green)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(Palette.green.opacity(0.12), in: Capsule())
                }
            }
            .overlay(alignment: .bottom) {
                if let picked, points.indices.contains(picked) {
                    line(points[picked].text, style: .subheadline)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .background(Palette.canvas, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .transition(.opacity)
                }
            }
            .card(padding: 12)
            .accessibilityElement(children: .contain)
            .accessibilityLabel("Figure showing: \(stop.step.title.en)")
    }

    @ViewBuilder
    private func markers(in size: CGSize) -> some View {
        let side = min(size.width, size.height)
        if !sliding, !playing {
            ForEach(Array(points.enumerated()), id: \.offset) { number, point in
                if let joint = SalahPose.Joint(rawValue: point.at) {
                    let place = poses[index].point(joint).applying(learner.person.placing(washing: lesson == .wudu))
                    Button {
                        withAnimation(.easeOut(duration: 0.2)) { picked = picked == number ? nil : number }
                    } label: {
                        Text("\(number + 1)")
                            .font(.caption.weight(.bold))
                            .foregroundStyle(.white)
                            .frame(width: 24, height: 24)
                            .background(picked == number ? Palette.goldDeep : Palette.gold, in: Circle())
                            .overlay(Circle().stroke(Palette.card, lineWidth: 2))
                            .frame(width: 44, height: 44)
                            .contentShape(Circle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(point.text[language])
                    // Beside the joint, so it is not covered. Under the elbow, away from the other hand.
                    .position(x: (size.width - side) / 2 + (place.x + (joint == .elbow ? 0 : 0.095)) * side,
                              y: (size.height - side) / 2 + (place.y + (joint == .elbow ? 0.085 : -0.055)) * side)
                }
            }
            .transition(.opacity)
        }
    }

    // MARK: Moving between steps

    private var controls: some View {
        VStack(spacing: 8) {
            Slider(value: Binding { position } set: { value in
                position = value
                let near = Int(value.rounded())
                if near != index { index = near; picked = nil }
            }, in: 0...Double(stops.count - 1)) { editing in
                sliding = editing
                if editing { playing = false } else { go(to: index) }
            }
            .tint(Palette.green)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("Step")
            .accessibilityValue("\(index + 1) of \(stops.count), \(stop.step.title[language])")
            .accessibilityAdjustableAction { go(to: $0 == .increment ? index + 1 : index - 1) }
            HStack {
                button("Previous step", "chevron.left", disabled: index == 0) { playing = false; go(to: index - 1) }
                Spacer()
                Text("\(index + 1) of \(stops.count)")
                    .font(.subheadline.monospacedDigit())
                    .foregroundStyle(Palette.muted)
                Spacer()
                Button {
                    if !playing, index == stops.count - 1 { go(to: 0) }
                    playing.toggle()
                } label: {
                    Image(systemName: playing ? "pause.fill" : "play.fill")
                        .font(.title3)
                        .foregroundStyle(.white)
                        .frame(width: 52, height: 52)
                        .background(Palette.green, in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(playing ? "Pause" : "Play all steps")
                Spacer()
                // As wide as the count on the other side, which keeps play in the middle.
                Text("\(index + 1) of \(stops.count)").font(.subheadline.monospacedDigit()).hidden()
                    .overlay {
                        Button { aloud.toggle() } label: {
                            Image(systemName: aloud ? "speaker.wave.2.fill" : "speaker.slash.fill")
                                .font(.title3)
                                .foregroundStyle(aloud ? Palette.green : Palette.muted)
                                .symbolEffect(.variableColor.iterative, isActive: voice.speaking && !reduceMotion)
                                .frame(width: 48, height: 48)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Read aloud")
                        .accessibilityValue(aloud ? "On" : "Off")
                    }
                Spacer()
                button("Next step", "chevron.right", disabled: index == stops.count - 1) { playing = false; go(to: index + 1) }
            }
        }
    }

    private func button(_ label: String, _ symbol: String, disabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.title3.weight(.semibold))
                .foregroundStyle(Palette.green)
                .frame(width: 48, height: 48)
                .background(Palette.green.opacity(0.12), in: Circle())
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .opacity(disabled ? 0.35 : 1)
        .accessibilityLabel(label)
    }

    // MARK: What to do and say

    private var side: HorizontalAlignment { language == .urdu ? .trailing : .leading }

    private var reading: some View {
        VStack(spacing: 14) {
            Picker("Language", selection: $language) {
                ForEach(SalahLanguage.allCases) { Text($0.name).tag($0) }
            }
            .pickerStyle(.segmented)

            VStack(alignment: side, spacing: 10) {
                line(stop.step.title, style: .title3, bold: true)
                HStack(spacing: 8) {
                    if let tag = stop.step.tag { chip(tag.text, tag.tint) }
                    if lesson == .wudu, let times = stop.step.times { chip(timesText(times), Palette.muted) }
                }
                .environment(\.layoutDirection, language == .urdu ? .rightToLeft : .leftToRight)
                line(instruction, style: .body)
                if let mistake = stop.step.mistake {
                    Divider()
                    line(Self.mistakeTitle, style: .subheadline, bold: true)
                        .foregroundStyle(Palette.goldDeep)
                    line(mistake, style: .subheadline)
                }
            }
            .frame(maxWidth: .infinity, alignment: Alignment(horizontal: side, vertical: .center))
            .card()

            ForEach(stop.step.say, id: \.self) { id in
                if let words = SalahSteps.shared.recitations[id] {
                    // In a prayer the number is for the tasbeeh.
                    recitation(words, times: lesson != .wudu && id.hasSuffix("tasbeeh") ? stop.step.times : nil)
                }
            }
        }
    }

    private func recitation(_ words: SalahSteps.Recitation, times: Int?) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(words.title).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.green)
                Spacer()
                if let times { chip(timesText(times), Palette.muted) }
            }
            ArabicVerseText(words.ar, size: 26)
            Text(words.translit).font(.subheadline).italic().foregroundStyle(Palette.muted)
            if language == .urdu {
                Text(words.ur).font(.body).urdu()
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .environment(\.layoutDirection, .rightToLeft)
            } else {
                Text(words.en).font(.body)
            }
            Text(words.source.replacingOccurrences(of: "رضی اللہ عنہ", with: "RA"))
                .font(.caption).foregroundStyle(Palette.muted)
        }
        .textSelection(.enabled)
        .card()
    }

    private func timesText(_ times: Int) -> SalahText {
        if times == 1 { return SalahText(en: "Once", ur: "ایک بار", ro: "Ek baar") }
        // Washing once is the fard; three times is the sunnah.
        return lesson == .wudu && stop.step.tag == .fard ? SalahText(en: "3 times is sunnah", ur: "تین بار سنت ہے", ro: "Teen baar sunnat hai")
            : SalahText(en: "3 times", ur: "تین بار", ro: "Teen baar")
    }

    private func chip(_ text: SalahText, _ tint: Color) -> some View {
        line(text, style: .caption, bold: true)
            .foregroundStyle(tint)
            .padding(.horizontal, 10)
            .padding(.vertical, 4)
            .background(tint.opacity(0.13), in: Capsule())
    }

    @ViewBuilder
    private func line(_ text: SalahText, style: Font.TextStyle, bold: Bool = false) -> some View {
        let shown = Text(text[language]).font(.system(style).weight(bold ? .semibold : .regular))
        if language == .urdu {
            shown.urdu()
                .multilineTextAlignment(.leading)
                .fixedSize(horizontal: false, vertical: true)
                .environment(\.layoutDirection, .rightToLeft)
        } else {
            shown.fixedSize(horizontal: false, vertical: true)
        }
    }
}
