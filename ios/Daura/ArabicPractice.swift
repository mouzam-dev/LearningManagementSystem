import AVFoundation
import ReciteEngine
import SwiftUI

// Learn Arabic (issue #62): practising a dialogue out loud, alone or with a partner. The microphone notices when someone has
// said their line. If the speech checker is on the device, the words are then coloured by how they were said, and practice
// goes on whatever they were. The learner's voice is held in memory for the report at the end, until the practice is closed:
// nothing is sent, and a file is only made when they share it.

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
    /// Whether the words are coloured: unless that was turned off, and once the model has been downloaded.
    static var isOn: Bool { UserDefaults.standard.object(forKey: key) as? Bool ?? true && ReciteModel.saved != nil }
    private var ear: Ear?

    /// Loads the model, so that the first line does not wait for it.
    func prepare() { _ = loaded() }

    private func loaded() -> Ear? {
        if ear == nil, let url = ReciteModel.saved { ear = try? Ear(model: url) }
        return ear
    }

    /// What was said in 16 kHz mono sound; nil without a model.
    func listen(_ sound: [Float]) -> Listening? { try? loaded()?.listen(sound) }

    /// How each word was said, or nil if it could not be checked.
    func judge(_ sound: [Float], words: [String]) -> [SaidWord?]? {
        guard sound.count > 3200, let heard = listen(sound), !heard.isEmpty else { return nil }
        return heard.judge(words)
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

private struct WordToSay: TextAttribute {}

/// Draws one box behind the word to say. A background colour would give each piece of the word a box of its own height.
private struct WordToSayRenderer: TextRenderer {
    var color: Color
    func draw(layout: Text.Layout, in context: inout GraphicsContext) {
        for line in layout {
            let boxes = line.filter { $0[WordToSay.self] != nil }.map(\.typographicBounds.rect)
            if let first = boxes.first {
                let box = boxes.dropFirst().reduce(first) { $0.union($1) }.insetBy(dx: -4, dy: 0)
                context.fill(Path(roundedRect: box, cornerRadius: 9, style: .continuous), with: .color(color))
            }
            context.draw(line)
        }
    }
}

/// A line with its words in the colour of how they were said.
private struct ArabicSaidText: View {
    var words: [String]
    var marks: [SaidWord?]?
    /// The word to say now.
    var word: Int?
    @ScaledMetric private var size: CGFloat
    @AppStorage(ArabicFont.storageKey) private var choice = ArabicFont.standard.rawValue

    init(_ line: ArabicLine, marks: [SaidWord?]?, word: Int? = nil, size: CGFloat) {
        (words, self.marks, self.word) = (line.spokenWords, marks, word)
        _size = ScaledMetric(wrappedValue: size, relativeTo: .title)
    }

    var body: some View {
        let face = ArabicFont.resolve(choice)
        var text = Text(verbatim: "")
        for (index, word) in words.enumerated() {
            if index > 0 { text = text + Text(face.styled(" ", size: size)) }
            var piece = face.styled(word, size: size)
            if let marks, marks.indices.contains(index), let mark = marks[index] { piece.foregroundColor = mark.color }
            text = text + (index == self.word ? Text(piece).customAttribute(WordToSay()) : Text(piece))
        }
        return text
            .textRenderer(WordToSayRenderer(color: Palette.goldDeep.opacity(0.2)))
            .lineSpacing(size * face.lineSpacing)
            .multilineTextAlignment(.leading)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            .environment(\.layoutDirection, .rightToLeft)
            .accessibilityValue(summary)
    }

    private var summary: String {
        let missed = zip(words, marks ?? []).filter { $0.1 != nil && $0.1 != .right }.map(\.0)
        return marks == nil || word != nil ? "" : missed.isEmpty ? "All words right" : "Try again: \(missed.joined(separator: ", "))"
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
    /// Sound is coming in. A microphone takes a moment to start, and what is said before that is lost.
    private(set) var isHearing = false
    /// How the words of a line were said, by its place in the dialogue.
    private(set) var said: [Int: [SaidWord?]] = [:]
    /// The learner's own voice in each line, for the report. Only until this screen is closed, unless they share it.
    private(set) var voices: [Int: ArabicPracticeReport.Voice] = [:]
    private(set) var seconds = 0.0
    @ObservationIgnored private var began = Date()
    /// How far the learner is with this line.
    private var progress = LineProgress()
    /// The word they are saying, or say next. Nothing without a model to follow them.
    var word: Int? { state == .listening && hasModel ? progress.said : nil }
    /// The words of this line that were said: as they come, and checked once more when it is over.
    var marks: [SaidWord?]? { said[index] ?? (ArabicLineChecker.isOn && progress.said > 0 ? progress.marks : nil) }

    @ObservationIgnored private let microphone = Microphone()
    @ObservationIgnored private var task: Task<Void, Never>?
    @ObservationIgnored private var turn = LineTurn(words: [])
    /// How loud the room was in the last turn.
    @ObservationIgnored private var room: Float?
    /// When the turn began, and when sound last came in, in seconds of the device's clock.
    @ObservationIgnored private var from = 0.0
    @ObservationIgnored private var lastSound = 0.0
    /// The model helps to hear when a line is said, also when the words are not coloured.
    @ObservationIgnored private var hasModel = false
    @ObservationIgnored private var isChecking = false
    @ObservationIgnored private var watch: Task<Void, Never>?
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
        began = Date()
        hasModel = ReciteModel.saved != nil
        if hasModel { Task { await ArabicLineChecker.shared.prepare() } }
        go(to: 0)
    }

    func close() {
        isOpen = false
        halt()
        closeMicrophone()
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
        closeMicrophone()
        state = .paused
    }

    func resume() { if state == .paused { go(to: index) } }
    func again() {
        (said, voices, began) = ([:], [:], Date())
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
            listen(afterApp: true)
        }
    }

    private func halt() {
        task?.cancel()
        task = nil
        ArabicPlayer.shared.stop()
        stopListening()
    }

    private func go(to index: Int, afterApp: Bool = false) {
        halt()
        guard isOpen else { return }
        guard items.indices.contains(index) else {
            state = .finished
            seconds = Date().timeIntervalSince(began)
            closeMicrophone()
            return
        }
        self.index = index
        progress = LineProgress()
        prepareSound()
        if speaker != nil {
            if UserDefaults.standard.bool(forKey: Self.playFirstKey) { hearLine() } else { listen(afterApp: afterApp) }
            return
        }
        task = Task {
            await say()
            guard !Task.isCancelled else { return }
            // Whoever answers may do so at once.
            let isAnswered = next.map { way.roles.speaker($0) != nil } ?? false
            if !isAnswered { try? await Task.sleep(for: .milliseconds(250)) }
            guard !Task.isCancelled else { return }
            go(to: index + 1, afterApp: true)
        }
    }

    private func say() async {
        state = .speaking
        prepareSound()
        await ArabicPlayer.shared.playToEnd(items[index])
    }

    // MARK: The microphone

    /// One set-up for playing and listening, and the microphone stays on from line to line: starting it takes a moment, and
    /// people answer the moment a line ends. What it hears while the app speaks is thrown away.
    private func prepareSound() {
        guard hasMicrophone else {
            ArabicPlayer.shared.leavesSession = false
            return
        }
        #if targetEnvironment(simulator)
        let isOn = isHearing
        #else
        let isOn = microphone.isRunning
        #endif
        guard !isOn else { return }
        isHearing = false
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker, .allowBluetoothA2DP])
            try session.setActive(true)
            ArabicPlayer.shared.leavesSession = true
            #if targetEnvironment(simulator)
            isHearing = true
            #else
            var converter: AVAudioConverter?
            // A small piece at a time, so that the end of a line is noticed soon.
            try microphone.start(bufferSize: 1024) { [weak self] buffer, time in
                if converter?.inputFormat != buffer.format { converter = AVAudioConverter(from: buffer.format, to: QaidaSound.output) }
                guard let piece = QaidaSound.resample(buffer, using: converter) else { return }
                let start = time.isHostTimeValid ? AVAudioTime.seconds(forHostTime: time.hostTime) : Self.now
                Task { @MainActor in self?.hear(piece, from: start) }
            }
            #endif
        } catch {
            // Tried again while listening.
        }
    }

    private func closeMicrophone() {
        microphone.stop()
        isHearing = false
    }

    private nonisolated static var now: Double { AVAudioTime.seconds(forHostTime: mach_absolute_time()) }

    private func listen(afterApp: Bool = false) {
        if hasMicrophone, chooseMicrophone() { closeMicrophone() }
        prepareSound()
        turnNumber += 1
        turn = LineTurn(words: line.spokenWords, room: room)
        isChecking = false
        // The app's voice is still in the air for a moment.
        from = Self.now + (afterApp ? AVAudioSession.sharedInstance().outputLatency + 0.05 : 0)
        (levels, hasStarted, state) = ([], false, .listening)
        (said[index], voices[index]) = (nil, nil)
        progress = LineProgress()
        guard hasMicrophone else { return }
        #if targetEnvironment(simulator)
        pretend(turnNumber)
        #else
        keepListening(turnNumber)
        #endif
    }

    /// A microphone can fail to start, or go silent when headphones are connected. Then it is started again.
    private func keepListening(_ number: Int) {
        lastSound = Self.now
        watch = Task {
            var failures = 0
            while number == turnNumber, !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(500))
                guard number == turnNumber, !Task.isCancelled, Self.now - lastSound > 1 else { continue }
                failures += 1
                if failures > 4 {
                    closeMicrophone()
                    hasMicrophone = false // the learner taps instead
                    return
                }
                closeMicrophone()
                prepareSound()
                lastSound = Self.now
            }
        }
    }

    private func stopListening() {
        turnNumber += 1
        watch?.cancel()
        watch = nil
        if state == .listening { room = turn.room }
        (levels, hasStarted) = ([], false)
    }

    /// Takes in what the microphone heard, whoever's turn it is.
    private func hear(_ piece: [Float], from start: Double) {
        lastSound = Self.now
        // It gives pure silence while it starts.
        if !isHearing {
            guard piece.contains(where: { abs($0) > 0.00001 }) else { return }
            isHearing = true
        }
        guard state == .listening else { return }
        let early = Int((from - start) * QaidaSound.output.sampleRate)
        guard early < piece.count else { return }
        let isOver = turn.add(early > 0 ? Array(piece[early...]) : piece)
        levels = levels.suffix(7) + [turn.level]
        if turn.hasStarted != hasStarted { hasStarted = turn.hasStarted }
        guard hasModel else {
            if isOver { done() }
            return
        }
        guard turn.isDue, !isChecking else { return }
        isChecking = true
        turn.willCheck()
        let sound = turn.sound, number = turnNumber
        Task {
            let heard = await ArabicLineChecker.shared.listen(sound)
            guard number == turnNumber, state == .listening else { return }
            isChecking = false
            guard let heard else {
                hasModel = false
                return
            }
            let isOver = turn.check(heard, count: sound.count)
            if turn.progress != progress { progress = turn.progress }
            if isOver { done() }
        }
    }

    /// Colours the line's words once they are checked, while practice goes on.
    private func check() {
        voices[index] = .init(sound: turn.sound, ends: turn.ends, said: turn.voice)
        guard ArabicLineChecker.isOn else { return }
        let sound = turn.sound, index = index, words = line.spokenWords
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
    /// Whether it is another one than before.
    private func chooseMicrophone() -> Bool {
        guard way == .faceToFace else { return false }
        let session = AVAudioSession.sharedInstance()
        guard let port = session.availableInputs?.first(where: { $0.portType == .builtInMic }) else { return false }
        try? session.setPreferredInput(port)
        let wanted: AVAudioSession.Orientation = speaker == far ? .front : .bottom
        guard let source = port.dataSources?.first(where: { $0.orientation == wanted }),
              port.preferredDataSource?.dataSourceID != source.dataSourceID else { return false }
        // The top microphone can favour what is in front of it.
        if source.supportedPolarPatterns?.contains(.cardioid) == true { try? source.setPreferredPolarPattern(.cardioid) }
        try? port.setPreferredDataSource(source)
        return true
    }

    /// The part of the partner at the top of the phone.
    var far = ArabicLine.Part.female

    #if targetEnvironment(simulator)
    /// The simulator would listen to the Mac's room. This is the line's own clip next to a fan instead, or every third time
    /// that of another line, for the other colours.
    private func pretend(_ number: Int) {
        let line = index % 3 == 2 ? items[(index + 2) % items.count].line : line
        Task {
            var file: URL?
            if let name = line.audio { file = try? await ArabicClips.shared.fetch(name) }
            let voice = file.flatMap { QaidaSound.read($0, from: 0, to: 25) } ?? []
            var place = -16000, hum: Float = 0
            while number == turnNumber {
                try? await Task.sleep(for: .milliseconds(100))
                let piece = (0..<1600).map { i -> Float in
                    hum = hum * 0.98 + Float.random(in: -0.002...0.002)
                    return hum + (voice.indices.contains(place + i) ? voice[place + i] * 0.5 : 0)
                }
                place += 1600
                hear(piece, from: Self.now)
            }
        }
    }
    #endif
}

// MARK: - The screen

struct ArabicPracticeView: View {
    let way: ArabicPracticeWay
    let title: String
    /// Such as "Book 1 · Unit 1 · Lesson 1", and what the lesson is about.
    let position: String
    let topic: ArabicWords?
    @State private var practice: ArabicPractice
    @State private var player = ReviewPlayer()
    @State private var playing: Int?
    /// The word to work on that is opened, and each word of the learner's lines by itself.
    @State private var chosen: Int?
    @State private var wordPlayer = WordPlayer()
    @State private var ownWords: [Int: [Data?]] = [:]
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.openURL) private var openURL

    init(way: ArabicPracticeWay, items: [ArabicPlayer.Item], title: String, position: String, topic: ArabicWords?) {
        (self.way, self.title, self.position, self.topic) = (way, title, position, topic)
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
            player.stop()
            wordPlayer.stop()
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
            ArabicPracticeLine(line: practice.line, tint: practice.speaker?.tint ?? .indigo, marks: practice.marks, word: practice.word)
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
        let line = ArabicPracticeLine(line: practice.line, tint: practice.speaker?.tint ?? .indigo, marks: practice.marks, word: practice.word, isCompact: true)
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

    private var report: ArabicPracticeReport {
        ArabicPracticeReport(title: title, position: position, topic: topic, seconds: practice.seconds, isTogether: way.roles == .partners,
                             lines: practice.items.enumerated().map { index, item in
            .init(id: index, line: item.line, speaker: way.roles.speaker(item.line), marks: practice.said[index], voice: practice.voices[index])
        })
    }

    private var finished: some View {
        let report = report, focus = Array(report.focus.prefix(16))
        return ScrollView {
            VStack(spacing: 16) {
                ArabicReportCard(report: report, focus: focus, chosen: $chosen)
                if report.said > 0 {
                    SharePanel(audioDetail: "The whole dialogue, with your voice", hasRecording: true,
                               pdf: { try ArabicReportExporter.pdf(report) },
                               audio: { try await ArabicReportExporter.audio(report) },
                               video: { try await ArabicReportExporter.video(report, progress: $0) })
                        .simultaneousGesture(TapGesture().onEnded { stopVoice() })
                }
                VStack(spacing: 12) {
                    Button { stopVoice(); chosen = nil; practice.again() } label: { Label("Practise Again", systemImage: "arrow.counterclockwise").frame(maxWidth: .infinity) }.primaryActionStyle()
                    if way.roles == .partners {
                        Button {
                            stopVoice()
                            chosen = nil
                            practice.far = practice.far.other
                            practice.again()
                        } label: { Label("Swap Places", systemImage: "arrow.left.arrow.right").frame(maxWidth: .infinity) }.secondaryActionStyle()
                    }
                    Button("Done") { dismiss() }.padding(.top, 4)
                }
                .frame(maxWidth: 340)
                .padding(.vertical, 6)
                if !practice.voices.isEmpty { spokenLines(report) }
            }
            .padding(16)
            .frame(maxWidth: 680)
            .frame(maxWidth: .infinity)
        }
        .task { await cutWords() }
        .sheet(isPresented: Binding(get: { chosen != nil }, set: { if !$0 { chosen = nil; wordPlayer.stop() } })) { wordPanel(focus) }
    }

    /// The app's word and the learner's, as in Nazra.
    private func wordPanel(_ focus: [ArabicPracticeReport.Word]) -> some View {
        WordPanel(words: focus.map(\.text), colors: focus.enumerated().reduce(into: [:]) { $0[$1.offset] = ($1.element.mark.label, $1.element.mark.color) },
                  chosen: $chosen, player: wordPlayer,
                  play: { index, clear, own in
                      guard focus.indices.contains(index) else { return }
                      stopVoice()
                      let word = focus[index], line = practice.items[word.line].line, said = own ? ownWord(word) : nil
                      guard clear else { return wordPlayer.play(nil, own: said) }
                      if let recited = ArabicWordSound.recited(word.place, of: line, text: MushafModel.shared.text) {
                          wordPlayer.play(recited, own: said)
                      } else if line.quran == nil, line.audio != nil {
                          wordPlayer.play(clear: { await ArabicWordSound.clear(word.place, of: line) }, own: said)
                      } else {
                          wordPlayer.noRecording()
                      }
                  },
                  hasOwn: { focus.indices.contains($0) && ownWord(focus[$0]) != nil },
                  clearTitle: "Correct")
    }

    private func ownWord(_ word: ArabicPracticeReport.Word) -> Data? {
        ownWords[word.line].flatMap { $0.indices.contains(word.place) ? $0[word.place] : nil }
    }

    private func cutWords() async {
        ownWords = [:]
        if practice.items.contains(where: { $0.line.quran != nil }) { await MushafModel.shared.loadText() }
        for (index, voice) in practice.voices.sorted(by: { $0.key < $1.key }) where !Task.isCancelled {
            let words = await ArabicWordSound.words(voice.sound, of: practice.items[index].line)
            guard !Task.isCancelled else { return }
            ownWords[index] = words
        }
    }

    private func stopVoice() {
        wordPlayer.stop()
        player.stop()
        playing = nil
    }

    /// Every line that was said, with its colours, to hear again.
    private func spokenLines(_ report: ArabicPracticeReport) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Your lines").font(.headline).foregroundStyle(Palette.ink)
            ForEach(report.lines.filter { $0.voice != nil }) { line in
                Divider()
                HStack(spacing: 12) {
                    let isOn = playing == line.id && player.playing
                    Button {
                        if isOn { return stopVoice() }
                        wordPlayer.stop()
                        player.load(line.voice?.cut.sound ?? [])
                        player.play()
                        playing = line.id
                    } label: {
                        Image(systemName: isOn ? "stop.circle.fill" : "play.circle.fill").font(.title).foregroundStyle(Palette.green)
                            .frame(width: 44, height: 44).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(isOn ? "Stop" : "Hear yourself")
                    ArabicSaidText(line.line, marks: line.marks, size: 23)
                }
            }
            Text("Your voice is kept only until you close this practice, unless you share it.").font(.caption).foregroundStyle(Palette.muted)
        }
        .card()
    }
}

/// The line to say or to hear.
private struct ArabicPracticeLine: View {
    var line: ArabicLine
    var tint: Color
    var marks: [SaidWord?]?
    var word: Int?
    /// Without the speaker's name, for half of the screen.
    var isCompact = false
    @AppStorage(pronunciationKey) private var pronunciation = true

    var body: some View {
        VStack(alignment: .leading, spacing: isCompact ? 4 : 10) {
            if !isCompact, let who = line.who { ArabicLabel(who, size: 19).foregroundStyle(tint).frame(maxWidth: .infinity, alignment: .trailing) }
            ArabicSaidText(line, marks: marks, word: word, size: isCompact ? 26 : 31).foregroundStyle(Palette.ink)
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
            if practice.hasMicrophone, !practice.isHearing { return "One moment…" }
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

    private var isListening: Bool { practice.state == .listening && (practice.isHearing || !practice.hasMicrophone) && part != nil && (practice.speaker == part || practice.speaker == .everyone) }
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
                let value = isListening ? (levels.count > bar ? levels[levels.count - 1 - bar] : 0)
                    : isSpeaking ? (reduceMotion ? 0.4 : (sin(now * 9 - Double(bar) * 1.1) + 1) / 2 * (0.9 - Double(bar) * 0.13)) : 0
                Capsule().fill(tint.opacity(0.85 - Double(bar) * 0.13)).frame(width: 4, height: 5 + size * 0.55 * value)
            }
        }
        .frame(height: size)
        .opacity(isListening || isSpeaking ? 1 : 0)
    }
}
