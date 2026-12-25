import SwiftUI

// Reading Mode: the Qur'an over the whole screen, moving up by itself, with only its speed to set.
// A tap on the page stops it, and shows the way out. Both readers have it in their ••• menu.
// With "Highlight with mic", it follows the user's own reading instead. Without it, a long press marks words to come back to.

/// How fast the page moves. The steps are lines of the printed mushaf in a minute, so one step reads
/// at the same pace in a mushaf and ayah by ayah, on a phone and on an iPad.
enum ReadingSpeed {
    static let key = "quran.readingSpeed"
    static let standard = 3
    private static let lines: [CGFloat] = [4, 6, 8, 11, 14, 18, 23, 29, 36, 45]
    static let steps = 1...lines.count

    static func linesPerSecond(_ step: Int) -> CGFloat {
        lines[min(max(step, steps.lowerBound), steps.upperBound) - 1] / 60
    }

    /// How much of the page one printed line's words take ayah by ayah, where the text has a size of its own.
    static func lineHeight(_ line: CGFloat, size: CGFloat, width: CGFloat, translated: Bool) -> CGFloat {
        let wordsInLine = max(1, width / (size * 2.4))
        return line * 9 / wordsInLine * (translated ? 1.5 : 1)
    }
}

/// Moves a scroll view up a little with every frame.
@MainActor private final class PageRoller: NSObject, UIGestureRecognizerDelegate {
    weak var view: UIScrollView? { didSet { if view !== oldValue { watchHolds() } } }
    /// A finger was held on a place of the page.
    var onHold: (CGPoint) -> Void = { _ in }
    /// The finger that was held is still down, or was a moment ago: its end is no tap.
    private(set) var isHolding = false
    /// Points in a second; 0 stands still.
    var speed: CGFloat = 0 { didSet { update() } }
    /// Keeps the word being read in the upper part of the screen, in place of a speed.
    var ear: ReadingEar? { didSet { update() } }
    /// The finger moved the page, which has not come to rest since.
    var wasTouched = false
    /// The word being read is left where it is, after the finger moved the page, until the next one.
    var isHeld = false
    var reachedEnd: () -> Void = {}
    private var link: CADisplayLink?
    /// Where the page is, with the fraction of a pixel that a scroll view drops.
    private var y: CGFloat?

    func start() {
        guard link == nil else { return }
        let link = CADisplayLink(target: self, selector: #selector(tick))
        link.add(to: .main, forMode: .common)
        self.link = link
        update()
    }

    private func watchHolds() {
        guard let view else { return }
        let hold = UILongPressGestureRecognizer(target: self, action: #selector(held))
        hold.cancelsTouchesInView = false
        hold.delegate = self
        view.addGestureRecognizer(hold)
    }

    func gestureRecognizer(_ one: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }

    @objc private func held(_ hold: UILongPressGestureRecognizer) {
        switch hold.state {
        case .began:
            isHolding = true
            onHold(hold.location(in: view))
        case .ended, .cancelled, .failed:
            Task {
                try? await Task.sleep(for: .milliseconds(250))
                isHolding = false
            }
        default: break
        }
    }

    /// The link keeps this object alive until it is stopped.
    func stop() {
        link?.invalidate()
        link = nil
    }

    private func update() { link?.isPaused = speed == 0 && ear == nil }

    /// Whether the word being read is on the screen, or where it is above or below it. Nil if its row is not there.
    func place(of mark: UIView?) -> CGFloat? {
        guard let view, let mark, mark.window != nil else { return nil }
        return (mark.convert(CGPoint(x: 0, y: mark.bounds.midY), to: view).y - view.bounds.minY) / max(1, view.bounds.height)
    }

    /// Where the word being read stands, from the top of the screen: just above the middle.
    static let wordAt: CGFloat = 0.4

    /// How far to go in this frame to bring the word being read to its place: fast when it is far, then ever slower,
    /// so that the page glides at the reader's own pace rather than jump from line to line.
    private func step(_ time: CGFloat) -> CGFloat {
        guard let ear else { return speed * time }
        guard !isHeld, let view, let place = place(of: ear.mark) else { return 0 }
        let wanted = Self.wordAt
        // A repeat a few lines up needs no move.
        guard place > wanted || place < 0.08 else { return 0 }
        return (place - wanted) * view.bounds.height * min(1, time * 1.4)
    }

    @objc private func tick(_ link: CADisplayLink) {
        guard let view, speed > 0 || ear != nil else { return }
        // A finger on the page goes first.
        if view.isTracking || view.isDragging || view.isDecelerating { y = nil; return }
        let now = view.contentOffset.y
        // The layout may have moved the page, to keep its place.
        let from = y.flatMap { abs($0 - now) < 2 ? $0 : nil } ?? now
        let end = view.contentSize.height + view.adjustedContentInset.bottom - view.bounds.height
        let step = step(min(link.targetTimestamp - link.timestamp, 0.1))
        guard step != 0, step < 0 || from < end else { y = nil; if ear == nil { reachedEnd() }; return }
        let next = max(-view.adjustedContentInset.top, min(end, from + step))
        y = next
        view.contentOffset.y = next
    }
}

/// The rows that are on the screen, to tell where the page is when Reading Mode closes.
@MainActor final class ReadingRows {
    fileprivate let marks = NSHashTable<ReadingRowMark.Mark>.weakObjects()
    let texts = NSHashTable<ReadTextMark.Mark>.weakObjects()

    /// The word at a point of the text in a row, and the others in its line, by their places in the ayah.
    fileprivate func word(at point: CGPoint, row: CGRect, in view: UIScrollView) -> (word: Int, line: [Int])? {
        for text in texts.allObjects where text.window != nil {
            let frame = text.convert(text.bounds, to: view)
            if row.contains(CGPoint(x: frame.midX, y: frame.midY)) { return text.word(at: CGPoint(x: point.x - frame.minX, y: point.y - frame.minY)) }
        }
        return nil
    }

    /// The row at a height of the scroll view's content, and how far into it that is.
    fileprivate func row(at y: CGFloat, in view: UIScrollView) -> (id: Int, into: CGFloat, height: CGFloat, frame: CGRect)? {
        for mark in marks.allObjects where mark.window != nil {
            let frame = mark.convert(mark.bounds, to: view)
            if frame.minY <= y, y < frame.maxY { return (mark.id, y - frame.minY, frame.height, frame) }
        }
        return nil
    }
}

/// Lies behind a row, as large as it is.
private struct ReadingRowMark: UIViewRepresentable {
    let id: Int
    let rows: ReadingRows

    final class Mark: UIView { var id = 0 }

    func makeUIView(context: Context) -> Mark {
        let view = Mark()
        view.isUserInteractionEnabled = false
        view.isAccessibilityElement = false
        view.id = id
        rows.marks.add(view)
        return view
    }

    func updateUIView(_ view: Mark, context: Context) { view.id = id }
}

/// Where the page was when Reading Mode closed: the rows by their ids.
struct ReadingLeft {
    /// The row at the top of the screen, how much of it is above that, and its height, in points.
    let top: Int, into: CGFloat, height: CGFloat
    /// The row in the middle.
    let middle: Int
    /// The word being read with the microphone, if it is on the screen.
    let word: Int?
}

/// Finds the scroll view it is in.
struct ScrollFinder: UIViewRepresentable {
    let found: (UIScrollView) -> Void

    final class Finder: UIView {
        var found: (UIScrollView) -> Void = { _ in }
        override func didMoveToWindow() {
            super.didMoveToWindow()
            guard window != nil else { return }
            var view = superview
            while let now = view, !(now is UIScrollView) { view = now.superview }
            if let scroll = view as? UIScrollView { found(scroll) }
        }
    }

    func makeUIView(context: Context) -> Finder {
        let view = Finder()
        view.isUserInteractionEnabled = false
        view.found = found
        return view
    }

    func updateUIView(_ view: Finder, context: Context) { view.found = found }
}

/// The moving page itself. The rows have whole numbers as ids, which grow down the page.
private struct ReadingRoll<Rows: View>: View {
    let start: Int
    /// The word to mark at first, until it is.
    @Binding var begin: Int?
    /// The rows are there.
    let isReady: Bool
    /// Nothing comes after the rows there are.
    let isWhole: Bool
    /// The height of one printed line's words, for the width of the screen.
    let lineHeight: (CGFloat) -> CGFloat
    let text: MushafText
    let ear: ReadingEar
    /// The first word of a row, and the row of a word.
    let firstWord: (Int) -> Int
    let row: (Int) -> Int?
    /// The words to mark at a point of a row of that size, with the word of its text there and those in the same line.
    let words: (Int, CGPoint, CGSize, (word: Int, line: [Int])?) -> Range<Int>?
    /// Called with every row that comes to the top.
    let onTop: (Int) -> Void
    let marks: ReadingRows
    /// Called when it closes.
    let onLeave: (ReadingLeft) -> Void
    @ViewBuilder let rows: Rows

    @AppStorage(ReadingSpeed.key) private var step = ReadingSpeed.standard
    @AppStorage(ReadingEar.key) private var withMic = false
    /// Grows with every mark, for its tick; 0 for none.
    @State private var ticks = 0
    @State private var showsTick = false
    @State private var roller = PageRoller()
    @State private var isMoving = false
    @State private var isPlaced = false
    /// 0 while the marked words are not shown: the place is still known.
    @State private var glow = 1.0
    @State private var blinking: Task<Void, Never>?
    /// The app went away while it listened, and listens again when it comes back.
    @State private var isAway = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var top: Int?
    @State private var hint: String?
    @State private var width: CGFloat = 0
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityVoiceOverEnabled) private var voiceOver
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        ScrollViewReader { proxy in
            page(proxy)
                .onScrollPhaseChange { _, phase in
                    if phase == .interacting { roller.wasTouched = true }
                    if phase == .idle, roller.wasTouched { roller.wasTouched = false; settled() }
                }
                .onChange(of: ear.word) { _, word in
                    // The finger goes first.
                    guard withMic, !roller.wasTouched else { return }
                    roller.isHeld = false
                    // They read on somewhere that is not on the screen yet.
                    guard let word, let row = row(word) else { return }
                    Task {
                        try? await Task.sleep(for: .milliseconds(150))
                        guard ear.word == word, isMoving, !roller.wasTouched, roller.place(of: ear.mark) == nil else { return }
                        withAnimation { proxy.scrollTo(row, anchor: UnitPoint(x: 0.5, y: 0.2)) }
                    }
                }
        }
        .environment(\.isReadingAloud, true)
        .environment(\.readingSpan, ear.span)
        .environment(\.readingGlow, glow)
        .environment(\.readingRows, marks)
        .sensoryFeedback(.success, trigger: ticks)
        .overlay { if showsTick { RingTick().id(ticks) } }
        .task(id: ticks) {
            guard ticks > 0 else { return }
            try? await Task.sleep(for: .seconds(1.8))
            if !Task.isCancelled { showsTick = false }
        }
        .onChange(of: ear.problem) { if ear.problem != nil { move(false); hint = nil } }
        .onChange(of: ear.isOpen) { if withMic, isMoving, !ear.isOpen, ear.problem == nil { move(false) } } // the end of the Qur'an
        .onReceive(MicrophoneTrouble.publisher) { if withMic, isMoving { move(false) } }
        .onChange(of: scenePhase) {
            if scenePhase == .background, withMic, isMoving { move(false); isAway = true }
            if scenePhase == .active, isAway {
                isAway = false
                guard withMic, !isMoving else { return }
                move(true)
                blink()
            }
        }
        .overlay {
            if withMic, let problem = ear.problem {
                ReadingEarHelp(problem: problem, retry: { move(true) }, turnOff: { useMic(false) })
            }
        }
    }

    private func page(_ proxy: ScrollViewProxy) -> some View {
        ScrollView {
            LazyVStack(spacing: 0) { rows }
                .scrollTargetLayout()
                .padding(.bottom, 90) // the last row stops above the speed
                .background { ScrollFinder { roller.view = $0 } }
                .allowsHitTesting(false) // a tap anywhere is for the page
        }
        // A page of the mushaf counts until a quarter of it is left.
        // Not `scrollPosition(id:)`: it takes the page back to a row it was at before.
        .onScrollTargetVisibilityChange(idType: Int.self, threshold: isWhole ? 0.25 : 0.01) { shown in
            guard isPlaced, let first = shown.min(), first != top else { return }
            top = first
            onTop(first)
        }
        .scrollIndicators(.hidden)
        .contentShape(Rectangle())
        .onTapGesture { if isPlaced, !roller.isHolding, ear.problem == nil { move(!isMoving) } }
        .opacity(isPlaced ? 1 : 0)
        .overlay { if !isPlaced { ProgressView() } }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Palette.canvas.ignoresSafeArea())
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { new in
            let turned = isPlaced && width > 0 && new != width
            width = new
            setSpeed()
            // The rows have other heights now.
            if turned, let top { Task { proxy.scrollTo(top, anchor: .top) } }
        }
        .overlay(alignment: .bottom) { foot }
        .animation(.snappy, value: isMoving)
        .animation(.snappy, value: hint)
        .statusBarHidden()
        .persistentSystemOverlays(.hidden)
        .accessibilityAction(.escape) { leave() }
        .task(id: isReady) {
            guard isReady, !isPlaced else { return }
            // A new page opens at its first row; it is taken to its place once it is laid out.
            // More than once: at first, the heights of the rows above it are guesses, and may still change under it.
            var right = 0
            for _ in 1...15 where right < 2 {
                try? await Task.sleep(for: .milliseconds(60))
                guard !Task.isCancelled else { return }
                if isAtStart { right += 1 } else { right = 0; proxy.scrollTo(start, anchor: .top) }
            }
            guard !Task.isCancelled else { return }
            top = start
            if let word = begin {
                begin = nil
                if !withMic, let words = ReadingAyah.markedWords(in: text), words.lowerBound == word { ear.show(words) } else { ear.begin(at: word, text: text) }
                // Just above the middle, with what comes before it in view; a surah begins at the top.
                await bringIn(to: text.verseAyah[text.verseIndex(forWord: word)] == 1 ? nil : PageRoller.wordAt)
                blink()
            }
            isPlaced = true
            roller.start()
            roller.onHold = mark
            // A page that moves by itself would run away from VoiceOver.
            guard !voiceOver else { return }
            hint = withMic ? "Read aloud. The page follows you" : "Tap the page to stop"
            try? await Task.sleep(for: .seconds(1))
            guard !Task.isCancelled else { return }
            move(true, keepingHint: true)
            try? await Task.sleep(for: .seconds(3))
            if isMoving { hint = nil }
        }
        .onChange(of: step) { setSpeed() }
        .onChange(of: isWhole, initial: true) {
            roller.reachedEnd = { if isWhole { move(false); hint = nil } }
        }
        .onDisappear {
            roller.stop()
            blinking?.cancel()
            ear.forget()
            UIApplication.shared.isIdleTimerDisabled = false
        }
    }

    /// Twice, to show where to go on. Without the microphone the mark then goes away.
    private func blink() {
        blinking?.cancel()
        blinking = Task {
            try? await Task.sleep(for: .milliseconds(350)) // the mark comes up first
            for next in [0, 1, 0, 1.0] {
                guard !Task.isCancelled else { return }
                if !reduceMotion { glow = next }
                try? await Task.sleep(for: .seconds(ReadGloss.blink + 0.04))
            }
            guard !withMic else { return }
            try? await Task.sleep(for: .milliseconds(300))
            if !Task.isCancelled { glow = 0 }
        }
    }

    private func showGloss() {
        blinking?.cancel()
        glow = 1
    }

    private var isAtStart: Bool {
        guard let view = roller.view, let row = marks.row(at: view.contentOffset.y + view.adjustedContentInset.top + 1, in: view) else { return false }
        return row.id == start && row.into < 3
    }

    /// The word to begin with may be far down a page of the mushaf, which comes a moment later with its letters.
    /// `goal`: how far down the screen it is to stand; nil to leave it where it can be seen.
    private func bringIn(to goal: CGFloat?) async {
        for _ in 1...12 {
            try? await Task.sleep(for: .milliseconds(50))
            guard !Task.isCancelled, let view = roller.view, !view.isTracking else { return }
            guard let place = roller.place(of: ear.mark) else { continue }
            guard let goal else {
                if place > 0.6 { view.contentOffset.y += (place - PageRoller.wordAt) * view.bounds.height }
                return
            }
            // More than once: the rows that come in above it may be higher than was guessed.
            if abs(place - goal) < 0.01 { return }
            let end = view.contentSize.height + view.adjustedContentInset.bottom - view.bounds.height
            view.contentOffset.y = max(-view.adjustedContentInset.top, min(end, view.contentOffset.y + (place - goal) * view.bounds.height))
        }
    }

    /// Marks the words under a finger that was held, or takes their mark away, and waits there.
    private func mark(_ point: CGPoint) {
        guard !withMic, ear.problem == nil, let view = roller.view, let row = marks.row(at: point.y, in: view),
              let words = words(row.id, CGPoint(x: point.x - row.frame.minX, y: row.into), row.frame.size, marks.word(at: point, row: row.frame, in: view)) else { return }
        move(false)
        ReadingAyah.kept = nil
        // Either of the marked words takes the mark away, if it is to be seen.
        let isNew = ear.word == nil || glow == 0 || ReadingAyah.markedWords(in: text)?.contains(words.lowerBound) != true
        showGloss()
        ReadingAyah.mark(isNew ? words : nil, in: text)
        if isNew { ear.show(words); ticks += 1 } else { ear.forget() }
        showsTick = isNew
        hint = isNew ? "Marked. You will go on from here" : "Mark removed"
        UIAccessibility.post(notification: .announcement, argument: isNew ? "Marked in \(text.reference(text.verseIndex(forWord: words.lowerBound)))" : "Mark removed")
    }

    private func move(_ on: Bool, keepingHint: Bool = false) {
        isMoving = on
        if on, !withMic { ReadingAyah.kept = nil }
        if !keepingHint { hint = on ? nil : "Tap the page to go on" }
        UIApplication.shared.isIdleTimerDisabled = on
        setSpeed()
        guard withMic else { return }
        if on { listen() } else { ear.close() }
    }

    /// Goes on from the word they were at, or from the top of the screen once the page was moved away from it.
    private func listen() {
        if let word = ear.word, let place = roller.place(of: ear.mark), (0...1).contains(place) {
            ear.start(at: word, text: text)
        } else {
            ear.start(at: firstWord(top ?? start), text: text)
        }
    }

    /// The finger has moved the page: to another place, or only to look at something near.
    private func settled() {
        guard withMic, isMoving else { return }
        roller.isHeld = true
        if let place = roller.place(of: ear.mark), (0...1).contains(place) { return }
        listen()
    }

    private func leave() {
        if isPlaced, let view = roller.view, let top = marks.row(at: view.contentOffset.y + view.adjustedContentInset.top, in: view) {
            let isSeen = withMic && roller.place(of: ear.mark).map((0...1).contains) == true
            if !isSeen { ReadingAyah.kept = nil }
            onLeave(ReadingLeft(top: top.id, into: top.into, height: top.height, middle: marks.row(at: view.bounds.midY, in: view)?.id ?? top.id, word: isSeen ? ear.word : nil))
        }
        dismiss()
    }

    private func useMic(_ on: Bool) {
        if on { ear.close() } else { ear.forget() }
        showGloss()
        withMic = on
        move(true)
        if on { hint = "Read aloud. The page follows you" }
    }

    private func setSpeed() {
        roller.ear = isMoving && withMic ? ear : nil
        roller.speed = isMoving && !withMic ? ReadingSpeed.linesPerSecond(step) * lineHeight(width) : 0
    }

    private var close: some View {
        Button { leave() } label: {
            Image(systemName: "xmark").font(.body.weight(.semibold)).frame(width: 48, height: 48)
        }
        .foregroundStyle(Palette.ink)
        .glassBackground(in: Circle(), interactive: true)
        .accessibilityLabel("Close Reading Mode")
    }

    private var foot: some View {
        VStack(spacing: 10) {
            if let hint {
                Text(hint)
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(Palette.ink)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .glassBackground(in: Capsule())
                    .allowsHitTesting(false)
                    .transition(.opacity)
            }
            // The microphone's whole name, where there is room for it.
            ViewThatFits(in: .horizontal) {
                buttons(mic: "Highlight with mic")
                buttons(mic: "Highlight")
                buttons(mic: nil)
            }
            .padding(.horizontal, 12)
            .animation(.snappy, value: withMic)
            .sensoryFeedback(.selection, trigger: step)
        }
        .padding(.bottom, 8)
    }

    private func buttons(mic name: String?) -> some View {
        HStack(spacing: 10) {
            if !isMoving { close.transition(.opacity) }
            micButton(name)
            // The reader sets the pace themselves with the microphone.
            if !withMic {
                HStack(spacing: 2) {
                    speedButton("minus", "Slower", by: -1)
                    Text("\(step)")
                        .font(.headline.monospacedDigit())
                        .foregroundStyle(Palette.ink)
                        .frame(minWidth: 28)
                        .accessibilityLabel("Speed \(step) of \(ReadingSpeed.steps.upperBound)")
                    speedButton("plus", "Faster", by: 1)
                }
                .glassBackground(in: Capsule())
                .transition(.opacity)
            }
        }
    }

    /// Its name shows while the page stands still. Brown while it is on, as the open microphone is everywhere in the app.
    private func micButton(_ name: String?) -> some View {
        Button { useMic(!withMic) } label: {
            HStack(spacing: 8) {
                Image(systemName: withMic ? "mic.fill" : "mic")
                    .symbolEffect(.pulse, isActive: ear.isOpen)
                if !isMoving, let name { Text(name).font(.subheadline.weight(.semibold)).lineLimit(1).fixedSize() }
            }
            .font(.body.weight(.semibold))
            .padding(.horizontal, isMoving || name == nil ? 0 : 16)
            .frame(minWidth: 48, minHeight: 48)
            .foregroundStyle(withMic ? .white : Palette.green)
            .background { if withMic { Capsule().fill(Palette.gold) } }
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .glassBackground(in: Capsule())
        .sensoryFeedback(.selection, trigger: withMic)
        .accessibilityLabel("Highlight with mic")
        .accessibilityValue(withMic ? "On" : "Off")
    }

    private func speedButton(_ symbol: String, _ label: String, by change: Int) -> some View {
        Button { step = min(max(step + change, ReadingSpeed.steps.lowerBound), ReadingSpeed.steps.upperBound) } label: {
            Image(systemName: symbol).font(.body.weight(.semibold)).frame(width: 52, height: 48).contentShape(Rectangle())
        }
        .foregroundStyle(Palette.green)
        .opacity(ReadingSpeed.steps.contains(step + change) ? 1 : 0.35)
        .disabled(!ReadingSpeed.steps.contains(step + change))
        .accessibilityLabel(label)
    }
}

/// Opens Reading Mode over a reader that opens for it: once that is there, and without coming up from below.
@MainActor func openReading(_ open: () -> Void) async {
    try? await Task.sleep(for: .milliseconds(400))
    guard !Task.isCancelled else { return }
    var still = Transaction()
    still.disablesAnimations = true
    withTransaction(still, open)
}

extension View {
    /// Reading Mode's button on an iPhone, right above a reader's play button. It floats: the page keeps its room.
    @ViewBuilder func readingButton(_ action: @escaping () -> Void) -> some View {
        if Device.isPad { self } else {
            overlay(alignment: .topLeading) {
                ReadingButton(width: 46, height: 40, action: action)
                    .padding(.leading, 24) // over the play button's middle
                    .offset(y: -46)
            }
        }
    }

    /// On an iPad it is to the right of the bar of the reciter and the translation, which this is.
    @ViewBuilder func besideReadingButton(_ action: @escaping () -> Void) -> some View {
        if Device.isPad {
            HStack(spacing: 10) {
                self
                ReadingButton(width: 56, height: 56, action: action)
            }
        } else { self }
    }
}

private struct ReadingButton: View {
    let width: CGFloat, height: CGFloat
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: "arrow.up.and.down.text.horizontal").font(.body.weight(.semibold)).frame(width: width, height: height)
        }
        .foregroundStyle(Palette.green)
        .glassBackground(in: Capsule(), interactive: true)
        .accessibilityLabel("Reading Mode")
    }
}

/// A mushaf's pages under one another.
struct MushafReadingView: View {
    let kind: MushafKind
    let text: MushafText
    let layout: MushafLayout
    let start: Int
    /// The word to mark at first.
    @State var begin: Int?
    /// Called with every page that comes to the top, and at the end with the one being read.
    let onPlace: (Int) -> Void

    /// A page's height for its width: the same for every page, so that the page does not jump when its letters arrive.
    private static let shape: CGFloat = 1.55
    /// Wider than this the lines are too long to follow.
    private static let widest: CGFloat = 900
    @State private var ear = ReadingEar()
    @State private var marks = ReadingRows()

    var body: some View {
        ReadingRoll(start: start, begin: $begin, isReady: true, isWhole: true,
                    lineHeight: { min($0, Self.widest) * Self.shape / CGFloat(layout.linesPerPage) }, text: text, ear: ear,
                    firstWord: { layout.firstWord(onPage: $0) }, row: { layout.page(forWord: $0) },
                    words: { page, point, row, _ in
                        let size = CGSize(width: row.height / Self.shape, height: row.height)
                        return MushafModel.shared.marked(kind, page: page, at: CGPoint(x: point.x - (row.width - size.width) / 2, y: point.y), in: size)
                    }, onTop: onPlace,
                    marks: marks, onLeave: { left in onPlace(left.word.map { layout.page(forWord: $0) } ?? left.middle) }) {
            ForEach(1...layout.pages, id: \.self) { page in
                MushafPageView(kind: kind, page: page, text: text, layout: layout, highlight: nil, activeWord: ear.word.flatMap { layout.page(forWord: $0) == page ? $0 : nil }, ear: ear, onTapWord: { _ in })
                    .aspectRatio(1 / Self.shape, contentMode: .fit)
                    .frame(maxWidth: Self.widest)
                    .frame(maxWidth: .infinity)
                    .background { ReadingRowMark(id: page, rows: marks) }
                    .id(page)
            }
        }
    }
}

/// Ayah by ayah, one surah after the other.
struct FlowingReadingView: View {
    let text: MushafText
    let surah: Int
    let ayah: Int
    /// The word to mark at first.
    @State var begin: Int?
    let translation: Int
    let showTranslation: Bool
    /// Called when it closes.
    let onLeave: (Place) -> Void

    /// Where reading stopped, for the reader to go on at the same place.
    struct Place {
        /// The ayah at the top of the screen, or 0 for the surah's card.
        let surah: Int, ayah: Int
        /// The first word of the running text's line there.
        var word: Int?
        /// How much of that row is above the top of the screen, and its height.
        var into: CGFloat = 0, height: CGFloat = 0
    }

    /// A surah's card, or one of its ayat.
    private struct Row: Identifiable {
        /// Twice the ayah's place in the Qur'an, from 1, and one less than the first ayah for a surah's card.
        /// In the running text, the same with the place of a line's first word.
        let id: Int
        let surah: Int
        var verse: FlowingVerse?
        var line: FlowingLine?
    }

    @AppStorage("quran.arabicSize") private var arabicSize = 28.0
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue
    @AppStorage(TajweedColour.onKey) private var tajweed = false
    @AppStorage(FlowingLook.numbersKey) private var numbers = false
    @AppStorage(FlowingLook.lineHeightKey) private var lineHeight = FlowingLook.standard
    @AppStorage(FlowingLook.continuousKey) private var continuous = false
    @State private var width: CGFloat = 0
    @State private var rows: [Row] = []
    @State private var at: (surah: Int, ayah: Int)?
    @State private var isLoading = false
    @State private var ear = ReadingEar()
    @State private var marks = ReadingRows()

    /// The word being read, by its place in its ayah.
    private var reading: (surah: Int, ayah: Int, position: Int)? {
        guard let word = ear.word else { return nil }
        let verse = text.verseIndex(forWord: word)
        return (text.verseSurah[verse], text.verseAyah[verse], word - text.verseFirst[verse] + 1)
    }

    private func isReading(_ line: FlowingLine) -> Bool {
        guard let reading else { return false }
        return line.parts.contains { $0.ayah == reading.ayah && $0.words.contains { $0.position == reading.position } }
    }

    private func id(_ surah: Int, _ ayah: Int) -> Int { ((text.verseIndex(surah: surah, ayah: ayah) ?? 0) + 1) * 2 }

    private var start: Int {
        let (surah, ayah) = at ?? (surah, ayah)
        guard continuous else { return ayah > 1 ? id(surah, ayah) : id(surah, 1) - 1 }
        // The marked words may be some lines into their ayah.
        if at == nil, ayah > 1, let begin, let line = rows.first(where: { $0.line?.parts.contains { $0.words.contains { $0.id == begin } } == true }) { return line.id }
        guard ayah > 1, let line = rows.first(where: { row in row.surah == surah && row.line?.parts.contains { $0.ayah == ayah && $0.words[0].position == 1 } == true }) else { return cardID(surah) }
        return line.id
    }

    private func cardID(_ surah: Int) -> Int {
        guard continuous else { return id(surah, 1) - 1 }
        return text.wordRange(text.verseIndex(surah: surah, ayah: 1) ?? 0).lowerBound * 2 - 1
    }

    private var face: ArabicFont { .resolve(arabicFont) }
    private var setting: FlowingSetting {
        FlowingSetting(isContinuous: true, face: face, size: arabicSize, width: width, colouring: tajweed && TajweedLetters.covers(face) && TajweedLetters.shared.isLoaded)
    }
    private var height: CGFloat { FlowingLook.lineHeight(lineHeight, face: face, size: arabicSize) }

    var body: some View {
        ReadingRoll(start: start, begin: $begin, isReady: !rows.isEmpty, isWhole: rows.last?.surah == 114,
                    lineHeight: { ReadingSpeed.lineHeight(height, size: arabicSize, width: $0 - 32, translated: showTranslation && !continuous) }, text: text, ear: ear,
                    firstWord: { text.verseFirst[verse(at: $0)] },
                    row: { word in
                        let verse = text.verseIndex(forWord: word)
                        let (surah, ayah, position) = (text.verseSurah[verse], text.verseAyah[verse], word - text.verseFirst[verse] + 1)
                        guard continuous else { return id(surah, ayah) }
                        return rows.first { $0.surah == surah && $0.line?.parts.contains { $0.ayah == ayah && $0.words.contains { $0.position == position } } == true }?.id
                    },
                    words: { id, point, size, found in
                        guard let row = rows.first(where: { $0.id == id }) else { return nil }
                        if let line = row.line {
                            return markedPair(line.word(at: size.width - inset / 2 - point.x).id, line: line.parts.flatMap { $0.words.map(\.id) }, text: text)
                        }
                        guard let found, let verse = row.verse.flatMap({ text.verseIndex(surah: row.surah, ayah: $0.ayah) }) else { return nil }
                        let first = text.verseFirst[verse]
                        return markedPair(min(first + found.word, text.wordRange(verse).upperBound - 1), line: found.line.map { first + $0 }, text: text)
                    }, onTop: reached, marks: marks, onLeave: leave) {
            ForEach(rows) { row in
                Group {
                if let verse = row.verse {
                    ayahRow(verse, surah: row.surah)
                } else if let line = row.line {
                    FlowingLineView(line: line, setting: setting, height: height,
                                    current: reading.flatMap { $0.surah == row.surah ? ($0.ayah, $0.position) : nil }) { _ in }
                        .background { if reading?.surah == row.surah, isReading(line) { ReadingMark(ear: ear) } }
                        .padding(.horizontal, Device.isPad ? 32 : 16)
                } else {
                    FlowingHeader(surah: row.surah, text: text)
                        .padding(.horizontal, Device.isPad ? 32 : 16)
                        .padding(.vertical, 12)
                }
                }
                .background { ReadingRowMark(id: row.id, rows: marks) }
            }
        }
        // Lines are set for one width, so another one starts again at the same ayah.
        .id(continuous ? width : 0)
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { new in
            guard new != width + inset else { return }
            width = new - inset
            if continuous { rows = [] }
        }
        .task(id: continuous ? width : 0) {
            while isLoading, !Task.isCancelled { try? await Task.sleep(for: .milliseconds(20)) }
            await extend()
        }
    }

    private var inset: CGFloat { Device.isPad ? 64 : 32 }

    /// The ayah a row begins with, or whose end it has.
    private func verse(at id: Int) -> Int {
        if !continuous {
            (id + 1) / 2 - 1
        } else if let line = rows.first(where: { $0.id == id })?.line, let first = line.parts.first {
            text.verseIndex(forWord: line.id) + line.place - first.ayah
        } else {
            text.verseIndex(forWord: (id + 1) / 2)
        }
    }

    private func reached(_ id: Int) {
        let verse = verse(at: id)
        at = (text.verseSurah[verse], text.verseAyah[verse])
        // Also for an app that is closed from here.
        UserDefaults.standard.set(text.verseSurah[verse], forKey: "flowing.surah")
        UserDefaults.standard.set(text.verseAyah[verse], forKey: "flowing.ayah")
        Task { await extend() }
    }

    private func leave(_ left: ReadingLeft) {
        guard let top = rows.first(where: { $0.id == left.top }) else { return }
        // The reader has one surah at a time: the one being read, which may have begun further down the screen.
        let surah = left.word.map { text.verseSurah[text.verseIndex(forWord: $0)] } ?? rows.first { $0.id == left.middle }?.surah ?? top.surah
        guard surah == top.surah else { return onLeave(Place(surah: surah, ayah: 0)) }
        let isCard = top.verse == nil && top.line == nil
        onLeave(Place(surah: surah, ayah: isCard ? 0 : text.verseAyah[verse(at: top.id)], word: top.line?.id, into: left.into, height: left.height))
    }

    private func ayahRow(_ verse: FlowingVerse, surah: Int) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top, spacing: 8) {
                if numbers { AyahNumber(number: verse.ayah) }
                let position = reading.flatMap { $0.surah == surah && $0.ayah == verse.ayah ? $0.position : nil }
                FlowingArabic(verse: verse, surah: surah, current: position)
                    .background {
                        // As far down as the word is through the ayah.
                        if let position {
                            GeometryReader { space in
                                ReadingMark(ear: ear)
                                    .frame(height: 2)
                                    .position(x: space.size.width / 2, y: space.size.height * (CGFloat(position) - 0.5) / CGFloat(max(position, verse.words.count)))
                            }
                        }
                    }
            }
            if showTranslation && !verse.translation.isEmpty {
                let chosen = QuranTranslation.find(translation)
                Text(verse.translation)
                    .foregroundStyle(chosen?.rightToLeft == true ? Palette.ink : .secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .multilineTextAlignment(.leading)
                    .translationText(chosen, font: .body)
            }
        }
        .padding(.vertical, 16)
        .padding(.horizontal, Device.isPad ? 32 : 16)
        .background { if verse.ayah.isMultiple(of: 2) { Palette.stripe } }
    }

    /// Keeps enough ayat below the one at the top to fill the screen. A surah is added whole, with its translation:
    /// text that came later would move the page.
    private func extend() async {
        guard !isLoading, !continuous || width > 0 else { return }
        isLoading = true
        defer { isLoading = false }
        while !Task.isCancelled {
            let here = at?.surah ?? surah
            let next = (rows.last?.surah ?? here - 1) + 1
            guard next <= 114, rows.isEmpty || rows.count(where: { $0.surah > here }) < 25 else { return }
            let verses = await FlowingStore.forReading(next, translation: translation)
            guard !verses.isEmpty else { return }
            guard continuous else {
                rows += [Row(id: cardID(next), surah: next)] + verses.map { Row(id: id(next, $0.ayah), surah: next, verse: $0) }
                continue
            }
            let setting = setting
            let lines = await setting.lines(verses, surah: next, text: text)
            // The screen was turned meanwhile.
            guard setting == self.setting else { continue }
            rows += [Row(id: cardID(next), surah: next)] + lines.map { Row(id: $0.id * 2, surah: next, line: $0) }
        }
    }
}
