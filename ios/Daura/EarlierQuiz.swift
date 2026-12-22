import SwiftUI

// A child who does not start at the beginning is taken to know everything before their place. When a parent sets that
// place, a quiz on all of it is offered, so that it is checked and not only assumed.

/// What comes before a child's place in one track, as a quiz can cover it.
struct EarlierContent: Identifiable, Hashable {
    enum Range: Hashable {
        case qaida(from: String, to: String)
        /// The first and last ayah by their place in the Qur'an, and in Hifz the part learnt of the surah they are in.
        case quran(QuranPractice, from: Int, to: Int, also: [Int]?)
    }

    let stage: Child.Stage
    let range: Range
    /// Such as "Al-Fatihah – Al-Baqarah, to ayah 20".
    let name: String
    /// Such as "27 ayat".
    let amount: String
    /// How many letters, words or ayat there are to pick from.
    let count: Int
    let ask: Int
    /// How many ayat in a row are recited before another place is picked.
    var carry = 1

    var id: Child.Stage { stage }

    /// Everything before a place in the Qaida; nil at its very beginning.
    static func qaida(before mark: String) -> EarlierContent? {
        guard let place = QaidaBook.place(of: mark), place > 0 else { return nil }
        let known = Array(QaidaBook.all[..<place]), last = known[place - 1]
        return EarlierContent(stage: .qaida, range: .qaida(from: known[0].id, to: last.id),
                              name: last.page == known[0].page ? "Page \(last.page)" : "Pages \(known[0].page)–\(last.page)",
                              amount: QaidaBook.describe(known), count: place, ask: min(10, place))
    }

    /// Everything before a place in the Qur'an: back to Al-Fatihah in Nazra, and in Hifz, which goes the other way,
    /// back to An-Nas. nil at the very beginning. `lines` are in the order of the Qur'an.
    static func quran(_ practice: QuranPractice, surah: Int, ayah: Int, lines: QuranLines, chapters: [MushafChapter]) -> EarlierContent? {
        func name(_ surah: Int) -> String { chapters.first { $0.id == surah }?.name ?? "Surah \(surah)" }
        let here = lines.place(surah: surah, ayah: ayah), top = lines.place(surah: surah, ayah: 1)
        let part = here > top ? [top, here - 1] : nil // learnt of the surah they are in
        let first = practice == .hifz ? 114 : 1, isFirst = surah == first
        let whole: [Int]? = isFirst ? nil : practice == .hifz ? [lines.place(surah: surah + 1, ayah: 1), lines.count - 1] : [0, top - 1]
        guard let main = whole ?? part else { return nil }

        let from = main[0], to = practice == .nazra ? here - 1 : main[1]
        let also = practice == .hifz && whole != nil ? part : nil
        let count = to - from + 1 + (also.map { $0[1] - $0[0] + 1 } ?? 0)
        // In Hifz one ayah is recited to the child, who needs another to go on to.
        guard count >= (practice == .hifz ? 2 : 1) else { return nil }

        let last = practice == .hifz ? surah + 1 : surah - 1 // the last whole surah
        let title = if isFirst { count == 1 ? "\(name(surah)) · Ayah 1" : "\(name(surah)) · Ayat 1–\(count)" }
            else if part != nil { "\(name(first)) – \(name(surah)), to ayah \(ayah - 1)" }
            else { last == first ? name(first) : "\(name(first)) – \(name(last))" }

        // As long in a row as a usual surah of these allows: with more, only the longest could ever be picked.
        var lengths: [Int: Int] = [:]
        for range in [[from, to], also].compactMap({ $0 }) { for place in range[0]...range[1] { lengths[lines.surahs[place], default: 0] += 1 } }
        let usual = lengths.values.sorted()[lengths.count / 2]
        let hifz = practice == .hifz
        return EarlierContent(stage: hifz ? .hifz : .nazra, range: .quran(practice, from: from, to: to, also: also), name: title,
                              amount: "\(count) \(count == 1 ? "ayah" : "ayat")", count: count, ask: min(hifz ? 10 : 5, count),
                              carry: max(1, min(hifz ? 10 : 3, hifz ? usual - 1 : usual)))
    }

    /// Whether the child has a quiz on just this already.
    @MainActor
    func isAsked(of child: UUID) -> Bool {
        switch range {
        case .qaida(let from, let to):
            QaidaLessonStore.shared.lessons.contains { $0.isQuiz && $0.childID == child && $0.from == from && $0.to == to }
        case .quran(let practice, let from, let to, let also):
            QuranLessonStore.shared.quizzes(practice, of: child).contains { $0.from == from && $0.to == to && $0.also == also }
        }
    }
}

/// Offers quizzes on what comes before the child's place, one for each track it was just set in. Shown inside the
/// sheet that set it.
struct EarlierQuizOffer: View {
    let child: Child
    let earlier: [EarlierContent]
    /// Closes the sheet, with or without quizzes.
    var done: () -> Void
    @State private var chosen: Set<Child.Stage>
    @State private var asks: [Child.Stage: Int]
    @State private var minimum = 0.7
    @State private var retries = 2
    @State private var camera = true
    @State private var due: Date?

    init(child: Child, earlier: [EarlierContent], done: @escaping () -> Void) {
        self.child = child
        self.earlier = earlier
        self.done = done
        _chosen = State(initialValue: Set(earlier.map(\.stage)))
        _asks = State(initialValue: Dictionary(uniqueKeysWithValues: earlier.map { ($0.stage, $0.ask) }))
    }

    var body: some View {
        Form {
            Section {
                VStack(alignment: .leading, spacing: 8) {
                    Image(systemName: "checklist").font(.title.weight(.semibold)).foregroundStyle(Palette.goldDeep).accessibilityHidden(true)
                    Text("Check what \(child.firstName) already knows").font(.title3.weight(.bold)).foregroundStyle(Palette.ink)
                    Text("\(child.firstName) does not start at the beginning. A quiz picks at random from everything before, back to the start.")
                        .font(.subheadline).foregroundStyle(Palette.muted)
                }
                .padding(.vertical, 4)
            }
            ForEach(earlier) { content in
                Section {
                    Toggle(isOn: Binding { chosen.contains(content.stage) } set: { on in
                        withAnimation { if on { chosen.insert(content.stage) } else { chosen.remove(content.stage) } }
                    }) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(content.name).foregroundStyle(Palette.ink)
                            Text(content.amount).font(.caption).foregroundStyle(Palette.muted)
                        }
                    }
                    .tint(Palette.green)
                    if chosen.contains(content.stage) {
                        Stepper(value: Binding { asks[content.stage] ?? content.ask } set: { asks[content.stage] = $0 }, in: 1...min(50, content.count)) {
                            LabeledContent("Ask at least") {
                                Text("\(asks[content.stage] ?? content.ask)").monospacedDigit().foregroundStyle(Palette.goldDeep)
                            }
                        }
                    }
                } header: {
                    Text(content.stage.title)
                }
            }
            if !chosen.isEmpty {
                Section {
                    Stepper(value: Binding { Int((minimum * 100).rounded()) } set: { minimum = Double($0) / 100 }, in: 40...100, step: 5) {
                        LabeledContent("Passing marks") { Text(QaidaLessonReport.percent(minimum)).monospacedDigit().foregroundStyle(Palette.goldDeep) }
                    }
                    Picker("Allowed retries", selection: $retries) { ForEach(1...3, id: \.self) { Text("\($0)").tag($0) } }
                    Toggle("Require camera", isOn: $camera).tint(Palette.green)
                    Toggle("Due date", isOn: Binding { due != nil } set: { due = $0 ? QaidaLessonStore.noon(.now) : nil }).tint(Palette.green)
                    if let day = due {
                        DatePicker("Day", selection: Binding { day } set: { due = QaidaLessonStore.noon($0) }, in: Date()..., displayedComponents: .date)
                    }
                } header: {
                    Text(chosen.count == 1 ? "Quiz" : "Every quiz")
                }
            }
        }
        .navigationTitle("Quiz")
        .navigationBarTitleDisplayMode(.inline)
        .navigationBarBackButtonHidden() // the place is saved already
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Not Now", action: done) }
            ToolbarItem(placement: .confirmationAction) {
                Button(chosen.count > 1 ? "Make \(chosen.count) Quizzes" : "Make Quiz") {
                    make()
                    done()
                }
                .disabled(chosen.isEmpty)
            }
        }
    }

    private func make() {
        for content in earlier where chosen.contains(content.stage) {
            let ask = asks[content.stage] ?? content.ask
            switch content.range {
            case .qaida(let from, let to):
                var quiz = QaidaLessonPlan(child: child.name, childID: child.id, from: from, to: to)
                (quiz.own, quiz.tries, quiz.repeats, quiz.minimum, quiz.due) = (true, 1, 1, minimum, due)
                quiz.quiz = QaidaQuiz(ask: ask, retries: retries, camera: camera)
                QaidaLessonStore.shared.save(quiz)
            case .quran(let practice, let from, let to, let also):
                var quiz = QuranQuiz(practice: practice, child: child.name, childID: child.id, scope: .surahs, from: from, to: to, name: content.name)
                (quiz.also, quiz.ask, quiz.minimum, quiz.retries) = (also, ask, minimum, retries)
                (quiz.camera, quiz.due, quiz.carry) = (camera, due, content.carry)
                QuranLessonStore.shared.save(quiz)
            }
        }
        // Asked for now, with a parent at hand, and not when the child starts.
        if camera { Task { _ = await QaidaCamera.request() } }
    }
}
