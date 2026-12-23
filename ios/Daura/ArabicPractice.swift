import AVFoundation
import ReciteEngine
import SwiftUI

// Learn Arabic (issue #62): practising a dialogue out loud, alone or with a partner. The microphone notices when someone has
// said their line. If the speech checker is on the device, the words are then coloured by how they were said, and practice
// goes on whatever they were. A line's sound is only held until it is checked: nothing is kept or sent.

/// How a dialogue is practised.
enum ArabicPracticeWay: Hashable, Identifiable {
    case myself
    case part(ArabicLine.Part)
    /// Next to each other, with one microphone for both.
    case sideBySide
    /// Opposite each other: each has half of the screen, turned to them, and the microphone nearest to them.
    case faceToFace

    var id: Self { self }
    var roles: ArabicRoles {
        switch self {
        case .myself: .myself
        case .part(let part): .part(part)
        case .sideBySide, .faceToFace: .partners
        }
    }
}

extension ArabicLine.Part {
    var title: String { self == .male ? "Male" : self == .female ? "Female" : "Everyone" }
    var symbol: String { self == .male ? "figure.stand" : self == .female ? "figure.stand.dress" : "person.fill" }
    var tint: Color { self == .female ? Palette.goldDeep : Palette.green }
    var other: Self { self == .male ? .female : .male }
}

// MARK: - Checking

/// Checks a line on the device, with the speech model that also checks recitations.
actor ArabicLineChecker {
    static let shared = ArabicLineChecker()
    static let key = "arabic.practice.check"
    /// On, unless it was turned off, and the model has been downloaded.
    static var isOn: Bool { UserDefaults.standard.object(forKey: key) as? Bool ?? true && ReciteModel.saved != nil }
    private var ear: Ear?

    /// Loads the model, so that the first line does not wait for it.
    func prepare() { _ = loaded() }

    private func loaded() -> Ear? {
        if ear == nil, let url = ReciteModel.saved { ear = try? Ear(model: url) }
        return ear
    }

    /// How each word was said, or nil if it could not be checked.
    func judge(_ sound: ArabicVoice, words: [String]) -> [SaidWord?]? {
        // The model takes in 30 s at most.
        guard sound.seconds < 28, let audio = sound.resampled, audio.count > 3200, let heard = try? loaded()?.listen(audio), !heard.isEmpty else { return nil }
        return heard.judge(words)
    }
}

/// What the microphone heard in one turn.
struct ArabicVoice: Sendable {
    var samples: [Float] = []
    var rate = 48000.0
    var seconds: Double { Double(samples.count) / rate }

    /// 16 kHz, as the model takes it.
    var resampled: [Float]? {
        guard let format = AVAudioFormat(commonFormat: .pcmFormatFloat32, sampleRate: rate, channels: 1, interleaved: false),
              let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(max(1, samples.count))) else { return nil }
        buffer.frameLength = AVAudioFrameCount(samples.count)
        samples.withUnsafeBufferPointer { buffer.floatChannelData![0].update(from: $0.baseAddress!, count: samples.count) }
        return QaidaSound.resample(buffer)
    }
}

extension SaidWord {
    var color: Color { self == .right ? Palette.green : self == .doubtful ? Palette.goldDeep : .red }
    var label: String { self == .right ? "Right" : self == .doubtful ? "Not sure" : "Different" }
}

extension ArabicLine {
    /// As they are checked and coloured.
    var spokenWords: [String] { ar.split(separator: " ").map(String.init) }
}

/// A line with its words in the colour of how they were said.
private struct ArabicSaidText: View {
    var words: [String]
    var marks: [SaidWord?]?
    @ScaledMetric private var size: CGFloat
    @AppStorage(ArabicFont.storageKey) private var choice = ArabicFont.standard.rawValue

    init(_ line: ArabicLine, marks: [SaidWord?]?, size: CGFloat) {
        (words, self.marks) = (line.spokenWords, marks)
        _size = ScaledMetric(wrappedValue: size, relativeTo: .title)
    }

    var body: some View {
        let face = ArabicFont.resolve(choice)
        var text = AttributedString()
        for (index, word) in words.enumerated() {
            var piece = face.styled(index == 0 ? word : " " + word, size: size)
            if let marks, marks.indices.contains(index), let mark = marks[index] { piece.foregroundColor = mark.color }
            text += piece
        }
        return Text(text)
            .lineSpacing(size * face.lineSpacing)
            .multilineTextAlignment(.leading)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            .environment(\.layoutDirection, .rightToLeft)
            .accessibilityValue(summary)
    }

    private var summary: String {
        let missed = zip(words, marks ?? []).filter { $0.1 != nil && $0.1 != .right }.map(\.0)
        return marks == nil ? "" : missed.isEmpty ? "All words right" : "Try again: \(missed.joined(separator: ", "))"
    }
}

// MARK: - Choosing

struct ArabicPracticeChoice: View {
    var lines: [ArabicLine]
    var choose: (ArabicPracticeWay) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var height: CGFloat = 420
    @AppStorage(ArabicPractice.playFirstKey) private var playFirst = false
    @AppStorage(ArabicLineChecker.key) private var checks = true
    private var speech: ReciteModel { .shared }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    VStack(spacing: 12) {
                        option($playFirst, "Play My Line First", "The app says each of your lines once, then listens to you.")
                        Divider()
                        option($checks, "Check My Words", "Shows your words in green, brown or red, and goes on without stopping.")
                        if checks, !speech.ready { SpeechDownload() }
                    }
                    .card(padding: 14, radius: 18)
                    .padding(.bottom, 10)
                    Text("On My Own").font(.headline).accessibilityAddTraits(.isHeader)
                    if ArabicRoles.canShare(lines) {
                        row(.part(.male), "Male", names(.male), "The app says the female part.", "figure.stand", Palette.green)
                        row(.part(.female), "Female", names(.female), "The app says the male part.", "figure.stand.dress", Palette.goldDeep)
                        Text("With a Partner").font(.headline).padding(.top, 10).accessibilityAddTraits(.isHeader)
                        row(.sideBySide, "Side by Side", nil, "Sit together. One microphone hears you both.", "person.2.fill", .indigo)
                        row(.faceToFace, "Face to Face", nil, "Lay the \(Device.name) between you. Each of you gets half of the screen\(Device.isPad ? "." : " and the nearest microphone.")",
                            "person.line.dotted.person.fill", .teal)
                    } else {
                        row(.myself, "Myself", nil, "Say every line. The app follows and moves on.", "person.wave.2.fill", Palette.green)
                    }
                }
                .padding(16)
                .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
            }
            .background(Palette.canvas)
            .navigationTitle("Practice")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
        .presentationDetents([.height(height + 80), .large])
    }

    private func option(_ isOn: Binding<Bool>, _ title: String, _ detail: String) -> some View {
        Toggle(isOn: isOn) {
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(.headline).foregroundStyle(Palette.ink)
                Text(detail).font(.subheadline).foregroundStyle(Palette.muted).fixedSize(horizontal: false, vertical: true)
            }
        }
        .tint(Palette.green)
    }

    private func names(_ part: ArabicLine.Part) -> String {
        var names: [String] = []
        for line in lines where line.part == part { if let who = line.who, !names.contains(who) { names.append(who) } }
        return names.joined(separator: "، ")
    }

    private func row(_ way: ArabicPracticeWay, _ title: String, _ names: String?, _ detail: String, _ symbol: String, _ tint: Color) -> some View {
        Button {
            choose(way)
            dismiss()
        } label: {
            HStack(spacing: 14) {
                Image(systemName: symbol).font(.title2.weight(.semibold)).foregroundStyle(.white)
                    .frame(width: 50, height: 50)
                    .background(tint.gradient, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 8) {
                        Text(title).font(.headline).foregroundStyle(Palette.ink)
                        if let names { ArabicLabel(names, size: 17).foregroundStyle(tint).lineLimit(1) }
                    }
                    Text(detail).font(.subheadline).foregroundStyle(Palette.muted).fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Palette.muted).accessibilityHidden(true)
            }
            .multilineTextAlignment(.leading)
            .card(padding: 14, radius: 18)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
    }
}

// MARK: - Going through a dialogue

@MainActor @Observable
final class ArabicPractice {
    enum State: Equatable {
        case ready
        /// The app says the line: its own, or one it was asked to say first.
        case speaking
        case listening
        /// The line has just been said.
        case heard
        case paused
        case finished
    }

    /// The app says each of the learner's lines once before it listens.
    static let playFirstKey = "arabic.practice.playFirst"

    let way: ArabicPracticeWay
    let items: [ArabicPlayer.Item]
    private(set) var state = State.ready
    private(set) var index = 0
    /// How loud the voice was over the last moments, from 0 to 1.
    private(set) var levels: [Double] = []
    private(set) var hasStarted = false
    /// Without it the learner taps when a line is said.
    private(set) var hasMicrophone = true
    /// How the words of a line were said, by its place in the dialogue.
    private(set) var said: [Int: [SaidWord?]] = [:]

    @ObservationIgnored private var voice = ArabicVoice()
    @ObservationIgnored private let microphone = Microphone()
    @ObservationIgnored private var task: Task<Void, Never>?
    @ObservationIgnored private var turn = ArabicTurnTaking(line: "")
    /// Sound still on its way from an earlier turn is left out.
    @ObservationIgnored private var turnNumber = 0
    @ObservationIgnored private var isOpen = false

    init(way: ArabicPracticeWay, items: [ArabicPlayer.Item]) { (self.way, self.items) = (way, items) }

    var line: ArabicLine { items[index].line }
    var next: ArabicLine? { index + 1 < items.count ? items[index + 1].line : nil }
    /// Whose turn it is; nil for the app.
    var speaker: ArabicLine.Part? { way.roles.speaker(line) }

    /// The line a seat says now, or else its next one, or its last. For its character's name.
    func line(of part: ArabicLine.Part?) -> ArabicLine? {
        let isTheirs = { [way] (item: ArabicPlayer.Item) in
            let speaker = way.roles.speaker(item.line)
            return speaker == part || (part != nil && speaker == .everyone)
        }
        return (items[index...].first(where: isTheirs) ?? items[..<index].last(where: isTheirs))?.line
    }

    func begin() async {
        guard !isOpen else { return }
        isOpen = true
        MushafAudio.shared.pause()
        hasMicrophone = await AVAudioApplication.requestRecordPermission()
        guard isOpen else { return } // closed while the question was on the screen
        if ArabicLineChecker.isOn { Task { await ArabicLineChecker.shared.prepare() } }
        go(to: 0)
    }

    func close() {
        isOpen = false
        halt()
        microphone.stop()
        guard ArabicPlayer.shared.leavesSession else { return }
        ArabicPlayer.shared.leavesSession = false
        let session = AVAudioSession.sharedInstance()
        if way == .faceToFace { // the rest of the app listens as before
            try? session.availableInputs?.first { $0.portType == .builtInMic }?.setPreferredDataSource(nil)
            try? session.setPreferredInput(nil)
        }
        try? session.setActive(false, options: .notifyOthersOnDeactivation)
    }

    func pause() {
        guard ![.paused, .finished, .ready].contains(state) else { return }
        halt()
        state = .paused
    }

    func resume() { if state == .paused { go(to: index) } }
    func again() {
        said = [:]
        go(to: 0)
    }
    func back() { if index > 0 { go(to: index - 1) } }
    /// The learner says the line is done, or the app's line is skipped.
    func skip() {
        guard state != .finished else { return }
        if state == .listening, hasStarted { check() }
        go(to: index + 1)
    }

    /// The app says the learner's line, and then it is their turn again.
    func hearLine() {
        halt()
        task = Task {
            await say()
            guard !Task.isCancelled else { return }
            listen()
        }
    }

    private func halt() {
        task?.cancel()
        task = nil
        ArabicPlayer.shared.stop()
        stopListening()
    }

    private func go(to index: Int) {
        halt()
        guard isOpen else { return }
        guard items.indices.contains(index) else {
            state = .finished
            microphone.stop()
            return
        }
        self.index = index
        prepareSound()
        if speaker != nil {
            if UserDefaults.standard.bool(forKey: Self.playFirstKey) { hearLine() } else { listen() }
            return
        }
        task = Task {
            await say()
            guard !Task.isCancelled else { return }
            try? await Task.sleep(for: .milliseconds(250))
            guard !Task.isCancelled else { return }
            go(to: index + 1)
        }
    }

    private func say() async {
        state = .speaking
        prepareSound()
        await ArabicPlayer.shared.playToEnd(items[index])
    }

    // MARK: The microphone

    /// One set-up for playing and listening, so that turns follow each other without a gap.
    private func prepareSound() {
        guard hasMicrophone else {
            ArabicPlayer.shared.leavesSession = false
            return
        }
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker, .allowBluetoothA2DP])
            try session.setActive(true)
            ArabicPlayer.shared.leavesSession = true
        } catch {
            hasMicrophone = false
            ArabicPlayer.shared.leavesSession = false
        }
    }

    private func listen() {
        turnNumber += 1
        turn = ArabicTurnTaking(line: line.ar, room: turn.room)
        (levels, hasStarted, state) = ([], false, .listening)
        voice = ArabicVoice()
        said[index] = nil
        guard hasMicrophone else { return }
        #if targetEnvironment(simulator)
        pretend(turnNumber)
        #else
        chooseMicrophone()
        let number = turnNumber
        do {
            try microphone.start(bufferSize: 1024) { [weak self] buffer, _ in
                let sound = Self.loudness(buffer), rate = buffer.format.sampleRate
                let samples = buffer.floatChannelData.map { Array(UnsafeBufferPointer(start: $0[0], count: Int(buffer.frameLength))) } ?? []
                Task { @MainActor in
                    self?.keep(samples, rate: rate, turn: number)
                    self?.heard(sound, turn: number)
                }
            }
        } catch {
            hasMicrophone = false
        }
        #endif
    }

    private func stopListening() {
        turnNumber += 1
        microphone.stop()
        (levels, hasStarted) = ([], false)
    }

    private func heard(_ sound: [(decibels: Double, seconds: Double)], turn number: Int) {
        for bit in sound {
            guard number == turnNumber, state == .listening else { return }
            let isDone = turn.hear(bit.decibels, for: bit.seconds)
            levels = levels.suffix(23) + [turn.level]
            if turn.hasStarted != hasStarted { hasStarted = turn.hasStarted }
            if isDone { return done() }
        }
    }

    /// The voice of this turn, with a second before it began.
    private func keep(_ samples: [Float], rate: Double, turn number: Int) {
        guard number == turnNumber, state == .listening, ArabicLineChecker.isOn, voice.seconds < 30 else { return }
        voice.rate = rate
        voice.samples += samples
        if !hasStarted, voice.seconds > 1.5 { voice.samples.removeFirst(voice.samples.count - Int(rate)) }
    }

    /// Colours the line's words once they are checked, while practice goes on.
    private func check() {
        guard ArabicLineChecker.isOn else { return }
        let sound = voice, index = index, words = line.spokenWords
        voice = ArabicVoice()
        Task {
            guard let marks = await ArabicLineChecker.shared.judge(sound, words: words), isOpen else { return }
            withAnimation { said[index] = marks }
        }
    }

    private func done() {
        stopListening()
        state = .heard
        check()
        // Long enough to see the colours.
        let pause = ArabicLineChecker.isOn ? 1300 : 450
        task = Task {
            try? await Task.sleep(for: .milliseconds(pause))
            guard !Task.isCancelled else { return }
            go(to: index + 1)
        }
    }

    /// For Face to Face: the microphone at the end of the phone where the speaker sits. Devices without a choice use the one they have.
    private func chooseMicrophone() {
        guard way == .faceToFace else { return }
        let session = AVAudioSession.sharedInstance()
        guard let port = session.availableInputs?.first(where: { $0.portType == .builtInMic }) else { return }
        try? session.setPreferredInput(port)
        let wanted: AVAudioSession.Orientation = speaker == far ? .front : .bottom
        guard let source = port.dataSources?.first(where: { $0.orientation == wanted }) else { return }
        // The top microphone can favour what is in front of it.
        if source.supportedPolarPatterns?.contains(.cardioid) == true { try? source.setPreferredPolarPattern(.cardioid) }
        try? port.setPreferredDataSource(source)
    }

    /// The part of the partner at the top of the phone.
    var far = ArabicLine.Part.female

    /// How loud each 1/30 s of the sound is.
    nonisolated private static func loudness(_ buffer: AVAudioPCMBuffer) -> [(decibels: Double, seconds: Double)] {
        guard let samples = buffer.floatChannelData?[0] else { return [] }
        let rate = buffer.format.sampleRate, count = Int(buffer.frameLength), size = max(1, Int(rate / 30))
        return stride(from: 0, to: count, by: size).map { start in
            let end = min(count, start + size)
            var sum = 0.0
            for i in start..<end { sum += Double(samples[i]) * Double(samples[i]) }
            return (10 * log10(sum / Double(end - start) + 1e-10), Double(end - start) / rate)
        }
    }

    #if targetEnvironment(simulator)
    /// The simulator would listen to the Mac's room. This is a made-up voice instead, to see the screens at work.
    private func pretend(_ number: Int) {
        let talk = turn.expected + 1.2
        // What is checked is the line's own clip, or every third time that of another line, for the other colours.
        let line = index % 3 == 2 ? items[(index + 2) % items.count].line : line
        if let name = line.audio, let url = ArabicClips.shared.local(name), let sound = QaidaSound.read(url, from: 0, to: 28) {
            voice = ArabicVoice(samples: sound, rate: 16000)
        }
        Task {
            var time = 0.0
            while number == turnNumber {
                try? await Task.sleep(for: .milliseconds(33))
                time += 0.033
                let isVoice = time > 1.2 && time < talk
                heard([(isVoice ? -24 + 9 * sin(time * 11) : -58, 0.033)], turn: number)
            }
        }
    }
    #endif
}

// MARK: - The screen

struct ArabicPracticeView: View {
    let way: ArabicPracticeWay
    let title: String
    @State private var practice: ArabicPractice
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.openURL) private var openURL

    init(way: ArabicPracticeWay, items: [ArabicPlayer.Item], title: String) {
        (self.way, self.title) = (way, title)
        let practice = ArabicPractice(way: way, items: items)
        // Whoever speaks first holds the near end of the phone.
        if let first = items.first(where: { $0.line.part == .male || $0.line.part == .female })?.line.part { practice.far = first.other }
        _practice = State(initialValue: practice)
    }

    var body: some View {
        Group {
            if practice.state == .finished { finished } else if way == .faceToFace { faceToFace } else { together }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Palette.canvas)
        .task { await practice.begin() }
        .onAppear { UIApplication.shared.isIdleTimerDisabled = true } // nobody touches the screen while speaking
        .onDisappear {
            UIApplication.shared.isIdleTimerDisabled = false
            practice.close()
        }
        .onChange(of: scenePhase) { if scenePhase == .background { practice.pause() } }
        .onReceive(MicrophoneTrouble.publisher) { practice.pause() }
        .arabicSound()
        .sensoryFeedback(.success, trigger: practice.state) { $1 == .heard }
        .onChange(of: practice.index, initial: true) { announce() }
        .animation(.snappy, value: practice.state)
    }

    /// VoiceOver says whose turn it is.
    private func announce() {
        guard practice.state != .ready || practice.index > 0 else { return }
        AccessibilityNotification.Announcement(practice.speaker == nil ? "The app speaks" : way.roles == .partners ? "\(practice.speaker!.title), your turn" : "Your turn").post()
    }

    // MARK: On one's own, and Side by Side

    private var together: some View {
        VStack(spacing: 0) {
            bar
            ViewThatFits(in: .vertical) {
                lines.padding(16)
                ScrollView { lines.padding(16) }
            }
            .frame(maxHeight: .infinity)
            VStack(spacing: 14) {
                HStack(alignment: .top, spacing: 0) { ForEach(seats, id: \.self) { ArabicSeat(practice: practice, part: $0, isAlone: seats.count == 1).frame(maxWidth: .infinity) } }
                ArabicTurnLabel(practice: practice)
                controls
                if !practice.hasMicrophone { withoutMicrophone }
            }
            .padding(16)
            .frame(maxWidth: 620)
        }
    }

    /// Who sits where: the learner and the app, two partners, or one person.
    private var seats: [ArabicLine.Part?] {
        switch way {
        case .myself: [.everyone]
        case .part(let mine): [mine, nil]
        case .sideBySide, .faceToFace: [practice.far.other, practice.far]
        }
    }

    private var lines: some View {
        VStack(spacing: 14) {
            // The last line that was said stays in sight with its colours.
            if let last = practice.said.keys.filter({ $0 < practice.index }).max() {
                ArabicSaidText(practice.items[last].line, marks: practice.said[last], size: 21).padding(.horizontal, 16)
            }
            ArabicPracticeLine(line: practice.line, tint: practice.speaker?.tint ?? .indigo, marks: practice.said[practice.index])
                .id(practice.index)
                .transition(.asymmetric(insertion: .move(edge: .bottom).combined(with: .opacity), removal: .opacity))
            if let next = practice.next {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Next").font(.caption.weight(.semibold)).foregroundStyle(Palette.muted)
                    ArabicVerseText(next.ar, size: 19).foregroundStyle(Palette.muted).lineLimit(1)
                }
                .padding(.horizontal, 16)
                .accessibilityHidden(true)
            }
        }
        .frame(maxWidth: 620)
        .animation(.snappy, value: practice.index)
    }

    private var bar: some View {
        HStack(spacing: 14) {
            Button { dismiss() } label: { Image(systemName: "xmark").font(.headline).frame(width: 30, height: 30) }
                .secondaryActionStyle()
                .accessibilityLabel("Close")
            progress
            if way == .sideBySide { swap }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
    }

    private var progress: some View {
        VStack(alignment: .leading, spacing: 5) {
            Text("\(title) · Line \(practice.index + 1) of \(practice.items.count)").font(.footnote.weight(.semibold)).foregroundStyle(Palette.muted)
            ProgressView(value: Double(practice.index), total: Double(practice.items.count)).tint(Palette.gold)
        }
        .accessibilityElement(children: .combine)
    }

    /// The partners sit the other way round.
    private var swap: some View {
        Button {
            withAnimation(.snappy) { practice.far = practice.far.other }
            if practice.state == .listening { practice.pause(); practice.resume() } // the other microphone
        } label: { Image(systemName: way == .faceToFace ? "arrow.up.arrow.down" : "arrow.left.arrow.right").font(.headline).frame(width: 30, height: 30) }
            .secondaryActionStyle()
            .accessibilityLabel("Swap places")
    }

    private var controls: some View {
        HStack(spacing: 14) {
            control("Back", "backward.fill") { practice.back() }.disabled(practice.index == 0)
            playLine(.title3)
            control(practice.state == .paused ? "Continue" : "Pause", practice.state == .paused ? "play.fill" : "pause.fill") {
                practice.state == .paused ? practice.resume() : practice.pause()
            }
            control("Next Line", "forward.fill") { practice.skip() }
        }
    }

    /// For someone who cannot read their line: the app says it, and then the microphone is theirs again.
    private func playLine(_ font: Font) -> some View {
        Button { practice.hearLine() } label: {
            Label("Play", systemImage: "speaker.wave.2.fill").font(font.weight(.semibold)).lineLimit(1).fixedSize().frame(minHeight: 34)
        }
        .buttonStyle(.borderedProminent)
        .buttonBorderShape(.capsule)
        .tint(practice.speaker?.tint ?? .indigo)
        .disabled(practice.speaker == nil || practice.state == .speaking || practice.state == .heard)
        .accessibilityHint("The app says your line, then listens to you again")
    }

    private func control(_ title: String, _ symbol: String, action: @escaping () -> Void) -> some View {
        Button(action: action) { Image(systemName: symbol).font(.title3).frame(width: 38, height: 38).contentTransition(.symbolEffect(.replace)) }
            .secondaryActionStyle()
            .accessibilityLabel(title)
    }

    private var withoutMicrophone: some View {
        VStack(spacing: 6) {
            Text("Without the microphone, tap Next Line when you have said yours.").multilineTextAlignment(.center)
            Button("Open Settings") { if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) } }
        }
        .font(.footnote)
        .foregroundStyle(Palette.muted)
    }

    // MARK: Face to Face

    private var faceToFace: some View {
        VStack(spacing: 0) {
            half(practice.far).rotationEffect(.degrees(180))
            HStack(spacing: 12) {
                Button { dismiss() } label: { Image(systemName: "xmark").font(.headline).frame(width: 30, height: 30) }
                    .secondaryActionStyle()
                    .accessibilityLabel("Close")
                Spacer(minLength: 0)
                control(practice.state == .paused ? "Continue" : "Pause", practice.state == .paused ? "play.fill" : "pause.fill") {
                    practice.state == .paused ? practice.resume() : practice.pause()
                }
                control("Next Line", "forward.fill") { practice.skip() }
                Spacer(minLength: 0)
                swap
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .background(Palette.card)
            half(practice.far.other)
        }
    }

    /// What one partner sees: the line, bright when it is theirs.
    private func half(_ part: ArabicLine.Part) -> some View {
        let isMine = practice.speaker == part || practice.speaker == .everyone
        let line = ArabicPracticeLine(line: practice.line, tint: practice.speaker?.tint ?? .indigo, marks: practice.said[practice.index], isCompact: true)
        return VStack(spacing: 8) {
            ViewThatFits(in: .vertical) {
                line
                ScrollView { line }
            }
            .frame(maxHeight: .infinity)
            .opacity(isMine ? 1 : 0.45)
            HStack(spacing: 10) {
                ArabicSeat(practice: practice, part: part, isAlone: false, size: 46, isNamed: false)
                VStack(alignment: .leading, spacing: 0) {
                    if let who = practice.line(of: part)?.who { ArabicLabel(who, size: 19).foregroundStyle(part.tint).lineLimit(1) }
                    ArabicTurnLabel(practice: practice, part: part)
                }
                Spacer(minLength: 0)
                if isMine { playLine(.subheadline) }
            }
        }
        .padding(12)
        .frame(maxWidth: 620, maxHeight: .infinity)
        .frame(maxWidth: .infinity)
        .background(part.tint.opacity(isMine ? 0.12 : 0))
        .animation(.snappy, value: practice.index)
    }

    // MARK: The end

    private var finished: some View {
        ScrollView {
            VStack(spacing: 18) {
                Image(systemName: "checkmark.seal.fill").font(.system(size: 64)).foregroundStyle(Palette.gold)
                    .symbolEffect(.bounce, value: practice.state)
                Text("Well done!").font(.title.weight(.bold)).foregroundStyle(Palette.ink)
                Text(way.roles == .partners ? "You went through the whole dialogue together." : "You went through the whole dialogue.")
                    .foregroundStyle(Palette.muted).multilineTextAlignment(.center)
                VStack(spacing: 12) {
                    Button { practice.again() } label: { Label("Practise Again", systemImage: "arrow.counterclockwise").frame(maxWidth: .infinity) }.primaryActionStyle()
                    if way.roles == .partners {
                        Button {
                            practice.far = practice.far.other
                            practice.again()
                        } label: { Label("Swap Places", systemImage: "arrow.left.arrow.right").frame(maxWidth: .infinity) }.secondaryActionStyle()
                    }
                    Button("Done") { dismiss() }.padding(.top, 4)
                }
                .frame(maxWidth: 340)
                if !practice.said.isEmpty { spokenLines }
            }
            .padding(24)
            .frame(maxWidth: 620)
            .frame(maxWidth: .infinity)
        }
        .defaultScrollAnchor(practice.said.isEmpty ? .center : .top, for: .alignment)
    }

    /// Every line that was checked, with its colours.
    private var spokenLines: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 14) {
                Text("Your words").font(.headline).foregroundStyle(Palette.ink)
                Spacer(minLength: 0)
                ForEach([SaidWord.right, .doubtful, .wrong], id: \.self) { mark in
                    HStack(spacing: 5) {
                        Circle().fill(mark.color).frame(width: 9, height: 9)
                        Text(mark.label).font(.caption).foregroundStyle(Palette.muted)
                    }
                }
            }
            ForEach(practice.said.keys.sorted(), id: \.self) { index in
                Divider()
                ArabicSaidText(practice.items[index].line, marks: practice.said[index], size: 23)
            }
        }
        .card()
    }
}

/// The line to say or to hear.
private struct ArabicPracticeLine: View {
    var line: ArabicLine
    var tint: Color
    var marks: [SaidWord?]?
    /// Without the speaker's name, for half of the screen.
    var isCompact = false
    @AppStorage(pronunciationKey) private var pronunciation = true

    var body: some View {
        VStack(alignment: .leading, spacing: isCompact ? 4 : 10) {
            if !isCompact, let who = line.who { ArabicLabel(who, size: 19).foregroundStyle(tint).frame(maxWidth: .infinity, alignment: .trailing) }
            ArabicSaidText(line, marks: marks, size: isCompact ? 26 : 31).foregroundStyle(Palette.ink)
            if pronunciation, let tr = line.tr { Text(tr).font(isCompact ? .subheadline.italic() : .body.italic()).foregroundStyle(Palette.goldDeep) }
            MeaningText(line.meaning).font(isCompact ? .subheadline : .body).foregroundStyle(Palette.ink)
        }
        .card(padding: isCompact ? 12 : 16)
        .overlay { RoundedRectangle(cornerRadius: 22, style: .continuous).strokeBorder(tint.opacity(0.6), lineWidth: 2) }
        .accessibilityElement(children: .combine)
    }
}

/// Whose turn it is, in words.
private struct ArabicTurnLabel: View {
    let practice: ArabicPractice
    /// Said to this partner only.
    var part: ArabicLine.Part?

    var body: some View {
        Text(text).font(.headline).foregroundStyle(practice.state == .heard ? Palette.green : Palette.ink)
            .contentTransition(.opacity)
            .lineLimit(2).minimumScaleFactor(0.7)
            .multilineTextAlignment(part == nil ? .center : .leading)
    }

    private var text: String {
        switch practice.state {
        case .ready, .finished: return " "
        case .paused: return "Paused"
        case .speaking: return practice.speaker == nil ? "Listen" : "Listen, then say it"
        case .heard: return "Heard you!"
        case .listening:
            guard let speaker = practice.speaker else { return " " }
            if let part, speaker != part, speaker != .everyone { return "Listen to your partner" }
            if practice.hasStarted { return "Listening…" }
            if speaker == .everyone { return practice.way == .myself ? "Your turn: say it out loud" : "Say it together" }
            return practice.way == .sideBySide ? "\(speaker.title): say it out loud" : "Your turn: say it out loud"
        }
    }
}

/// Someone in the dialogue. Rings follow their voice while the microphone is open; waves go out while the app speaks.
private struct ArabicSeat: View {
    let practice: ArabicPractice
    /// nil for the app.
    var part: ArabicLine.Part?
    var isAlone: Bool
    var size: CGFloat = 66
    var isNamed = true
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var isListening: Bool { practice.state == .listening && part != nil && (practice.speaker == part || practice.speaker == .everyone) }
    /// The app says this one's line, for them to hear first, or its own.
    private var isSpeaking: Bool { practice.state == .speaking && practice.speaker == part }
    private var isHeard: Bool { practice.state == .heard && (practice.speaker == part || practice.speaker == .everyone) && part != nil }
    private var isActive: Bool { isListening || isSpeaking || isHeard }
    private var tint: Color { part?.tint ?? .indigo }

    var body: some View {
        VStack(spacing: 6) {
            TimelineView(.animation(minimumInterval: 1 / 30, paused: !(isListening || isSpeaking))) { time in
                let now = time.date.timeIntervalSinceReferenceDate
                HStack(spacing: 10) {
                    bars(now).scaleEffect(x: -1)
                    ZStack {
                        rings(now)
                        Circle().fill(isActive ? tint.gradient : Color(uiColor: .systemGray3).gradient)
                        Image(systemName: isHeard ? "checkmark" : isListening ? "mic.fill" : isSpeaking ? "speaker.wave.3.fill" : (part ?? character?.part)?.symbol ?? "text.quote")
                            .font(.system(size: size * 0.42, weight: .semibold)).foregroundStyle(.white)
                            .contentTransition(.symbolEffect(.replace))
                            .symbolEffect(.variableColor.iterative, isActive: isSpeaking && !reduceMotion)
                    }
                    .frame(width: size, height: size)
                    bars(now)
                }
            }
            if isNamed { VStack(spacing: 1) {
                if practice.way != .myself, let who = character?.who { ArabicLabel(who, size: 21).lineLimit(1).minimumScaleFactor(0.6) }
                if let role { Text(role).font(.caption.weight(.semibold)) }
            }
            .foregroundStyle(isActive ? tint : Palette.muted) }
        }
        .scaleEffect(isActive || isAlone ? 1 : 0.88)
        .animation(.snappy, value: isActive)
        .accessibilityHidden(true) // the words under it say the same
    }

    private var character: ArabicLine? { practice.line(of: part) }

    private var role: String? {
        switch practice.way {
        case .myself: "Me"
        case .part: part == nil ? nil : "Me"
        case .sideBySide, .faceToFace: part?.title
        }
    }

    @ViewBuilder private func rings(_ now: TimeInterval) -> some View {
        if isListening {
            // Breathes in silence, to show that it is listening, and grows with the voice.
            let level = practice.levels.last ?? 0, breath = reduceMotion ? 0 : (sin(now * 3) + 1) / 2 * 0.1
            Circle().fill(tint.opacity(0.14)).scaleEffect(1.12 + breath + level * 0.45)
            Circle().fill(tint.opacity(0.24)).scaleEffect(1.05 + breath / 2 + level * 0.22)
        } else if isSpeaking, !reduceMotion {
            ForEach(0..<2, id: \.self) { ring in
                let step = (now / 1.5 + Double(ring) / 2).truncatingRemainder(dividingBy: 1)
                Circle().stroke(tint.opacity(0.5 * (1 - step)), lineWidth: 3).scaleEffect(1 + step * 0.55)
            }
        }
    }

    /// Next to the circle: the last moments of the voice, or the app's voice as moving bars.
    private func bars(_ now: TimeInterval) -> some View {
        let levels = practice.levels
        return HStack(spacing: 3) {
            ForEach(0..<5, id: \.self) { bar in
                let value = isListening ? (levels.count > bar * 3 ? levels[levels.count - 1 - bar * 3] : 0)
                    : isSpeaking ? (reduceMotion ? 0.4 : (sin(now * 9 - Double(bar) * 1.1) + 1) / 2 * (0.9 - Double(bar) * 0.13)) : 0
                Capsule().fill(tint.opacity(0.85 - Double(bar) * 0.13)).frame(width: 4, height: 5 + size * 0.55 * value)
            }
        }
        .frame(height: size)
        .opacity(isListening || isSpeaking ? 1 : 0)
    }
}
