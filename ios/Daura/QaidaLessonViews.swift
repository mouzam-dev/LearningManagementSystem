import Combine
import SwiftUI
import UIKit

// MARK: - Making a lesson

struct QaidaLessonEditor: View {
    var onSave: (QaidaLessonPlan) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var lesson: QaidaLessonPlan
    @State private var addingChild: Child?
    private let isNew: Bool

    init(lesson: QaidaLessonPlan?, quiz: Bool = false, onSave: @escaping (QaidaLessonPlan) -> Void) {
        self.onSave = onSave
        isNew = lesson == nil
        if let lesson {
            _lesson = State(initialValue: lesson)
        } else if quiz {
            _lesson = State(initialValue: Self.quiz(for: ChildStore.shared.child))
        } else {
            var made = Self.next(for: ChildStore.shared.child)
            made.own = false
            made.setup = QaidaLessonStore.shared.defaults
            _lesson = State(initialValue: made)
        }
    }

    /// A quiz on everything the child has had lessons on, or else on the book lesson they are in.
    private static func quiz(for child: Child?) -> QaidaLessonPlan {
        let store = QaidaLessonStore.shared, all = QaidaBook.all
        let place = min(store.position(of: child?.id), all.count - 1)
        let start = store.track(of: child?.id).start.flatMap { QaidaBook.place(of: $0) } ?? 0
        var from = min(start, place), to = max(0, place - 1)
        if to <= from {
            // Nothing learnt yet: the book lesson they are in.
            let number = QaidaBook.number(of: all[place])
            from = all.firstIndex { QaidaBook.number(of: $0) == number } ?? place
            to = all.lastIndex { QaidaBook.number(of: $0) == number } ?? place
        }
        var made = QaidaLessonPlan(child: child?.name ?? "", childID: child?.id, from: all[from].id, to: all[to].id)
        made.own = true
        made.tries = 1
        made.repeats = 1
        made.quiz = QaidaQuiz(ask: min(10, max(1, made.items.count)))
        return made
    }

    @ViewBuilder
    private var quizFields: some View {
        let quiz = Binding { lesson.quiz ?? QaidaQuiz() } set: { lesson.quiz = $0 }
        Section {
            Stepper(value: quiz.ask, in: 1...max(1, count)) {
                LabeledContent("Ask at least") { Text("\(min(quiz.wrappedValue.ask, max(1, count)))").monospacedDigit().foregroundStyle(Palette.goldDeep) }
            }
            Stepper(value: Binding { Int((lesson.minimum * 100).rounded()) } set: { lesson.minimum = Double($0) / 100 }, in: 40...100, step: 5) {
                LabeledContent("Passing marks") { Text(QaidaLessonReport.percent(lesson.minimum)).monospacedDigit().foregroundStyle(Palette.goldDeep) }
            }
            VStack(alignment: .leading, spacing: 8) {
                Text("Allowed retries")
                Picker("Allowed retries", selection: quiz.retries) {
                    ForEach(1...3, id: \.self) { Text("\($0)").tag($0) }
                }
                .pickerStyle(.segmented)
                Text("How many more times the quiz may be taken if it is not passed. The best one counts.").font(.caption).foregroundStyle(Palette.muted)
            }
            .padding(.vertical, 4)
            Toggle(isOn: quiz.camera) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Require camera")
                    Text("Your child is filmed on the front camera while answering. The quiz does not start without it.").font(.caption).foregroundStyle(Palette.muted)
                }
            }
            .tint(Palette.green)
        } header: {
            Text("Quiz")
        } footer: {
            Text("Letters and words are picked at random from the range and asked once each, without the teacher reciting first.")
        }
        .disabled(rangeLocked)
    }

    /// The next lesson for a child, from where they are.
    private static func next(for child: Child?) -> QaidaLessonPlan {
        let store = QaidaLessonStore.shared, start = store.position(of: child?.id)
        let amount = store.track(of: child?.id).amount ?? QaidaPace.suggested(for: child).amount
        let end = QaidaPlanner.end(from: start, amount: amount, weights: QaidaBook.weights, groups: QaidaBook.numbers)
        return QaidaLessonPlan(child: child?.name ?? "", childID: child?.id, from: QaidaBook.all[start].id, to: QaidaBook.all[end - 1].id)
    }

    private func choose(_ child: Child?) {
        let next = Self.next(for: child)
        lesson.child = next.child
        lesson.childID = next.childID
        if isNew {
            lesson.from = next.from
            lesson.to = next.to
        }
    }

    private var childRow: some View {
        Section {
            Menu {
                Button { choose(nil) } label: { Label("Myself", systemImage: "person.fill") }
                ForEach(ChildStore.shared.children(in: .qaida)) { child in
                    Button { choose(child) } label: { Label(child.name, systemImage: child.relation?.symbol ?? "person.fill") }
                }
                Divider()
                Button { addingChild = Child(name: "") } label: { Label("Add Child", systemImage: "plus") }
            } label: {
                let child = ChildStore.shared.children.first { $0.id == lesson.childID }
                HStack(spacing: 12) {
                    ChildIcon(child: child ?? Child(name: ""))
                    Text(child?.name ?? (lesson.child.isEmpty ? "Myself" : lesson.child)).foregroundStyle(Palette.ink)
                    Spacer()
                    Image(systemName: "chevron.up.chevron.down").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                }
                .contentShape(Rectangle())
            }
            .accessibilityHint("Chooses who the lesson is for")
        }
        .sheet(item: $addingChild) { new in
            ChildEditor(child: new) { saved in
                ChildStore.shared.save(saved)
                choose(saved)
            }
        }
    }

    /// The range cannot change once practised: the history would no longer match it.
    private var rangeLocked: Bool { !lesson.attempts.isEmpty || lesson.unfinished != nil }
    private var count: Int { lesson.items.count }

    var body: some View {
        NavigationStack {
            Form {
                childRow
                Section {
                    QaidaMarkChooser(title: "From", selection: $lesson.from)
                    QaidaMarkChooser(title: "To", selection: $lesson.to, atEnd: true)
                } header: {
                    Text("Letters and words")
                } footer: {
                    Text(lesson.isQuiz ? "The quiz asks from these: \(QaidaBook.describe(lesson.items))."
                         : rangeLocked ? "\(QaidaBook.describe(lesson.items)). This cannot change once the lesson has been practised."
                         : "\(QaidaBook.describe(lesson.items)) · about \(QaidaBook.minutes(lesson.items, repeats: lesson.repeats)) min")
                }
                .disabled(rangeLocked)
                Section {
                    Toggle(lesson.isQuiz ? "Due date" : "For a certain day", isOn: Binding { lesson.due != nil } set: { lesson.due = $0 ? QaidaLessonStore.noon(.now) : nil })
                        .tint(Palette.green)
                    if let due = lesson.due {
                        DatePicker("Day", selection: Binding { due } set: { lesson.due = QaidaLessonStore.noon($0) }, displayedComponents: .date)
                    }
                }
                if lesson.isQuiz {
                    quizFields
                } else {
                    QaidaSetupPanel(own: Binding {
                        lesson.own == false ? nil : lesson.setup
                    } set: { own in
                        lesson.own = own != nil
                        lesson.setup = own ?? QaidaLessonStore.shared.defaults
                    })
                }
            }
            .navigationTitle(lesson.isQuiz ? (isNew ? "New Quiz" : "Edit Quiz") : isNew ? "New Lesson" : "Edit Lesson")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(isNew ? "Make" : "Save") {
                        if var quiz = lesson.quiz {
                            quiz.ask = min(quiz.ask, max(1, count))
                            lesson.quiz = quiz
                            // Asked for now, with a parent at hand, and not when the child starts.
                            if quiz.camera { Task { _ = await QaidaCamera.request() } }
                        }
                        onSave(lesson)
                        dismiss()
                    }
                    .disabled(count == 0)
                }
            }
        }
        .presentationDetents([.large])
    }
}

/// A page and one of its letters or lines. Opens the pages as in the Qaida itself, then the page to tap on.
struct QaidaMarkChooser: View {
    let title: String
    @Binding var selection: String
    /// Offers the end of a page rather than its start.
    var atEnd = false
    @State private var choosing = false

    private var mark: QaidaMark? { QaidaBook.mark(selection) }
    private var lesson: QaidaLesson? {
        let number = mark.map(QaidaBook.number)
        return QaidaBook.lessons.first { $0.number == number }
    }

    var body: some View {
        Button { choosing = true } label: {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).foregroundStyle(Palette.ink)
                    if let mark, let lesson {
                        Text("Page \(mark.page) · \(lesson.english)").font(.caption).foregroundStyle(Palette.muted).lineLimit(1)
                    }
                }
                Spacer()
                if let mark {
                    QaidaItemTile(mark: mark, size: 40)
                } else {
                    Text("Choose").foregroundStyle(Palette.muted)
                }
                Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
            }
            .contentShape(Rectangle())
        }
        .accessibilityElement(children: .combine)
        .sheet(isPresented: $choosing) {
            QaidaMarkSheet(title: title, selection: $selection, atEnd: atEnd) { choosing = false }
        }
    }
}

/// The pages by lesson, then the page to tap a letter or word on.
struct QaidaMarkSheet: View {
    let title: String
    @Binding var selection: String
    let atEnd: Bool
    var close: () -> Void

    var body: some View {
        QaidaPagesSheet(lessons: QaidaBook.lessons, page: QaidaBook.mark(selection)?.page ?? 1, title: title, only: Set(QaidaBook.pages), next: { page in
            AnyView(QaidaMarkPage(page: page, atEnd: atEnd, selection: $selection, done: close))
        }, onChoose: { _ in })
    }
}

/// A page of the Qaida to tap a letter or line on.
private struct QaidaMarkPage: View {
    let page: Int
    let atEnd: Bool
    @Binding var selection: String
    var done: () -> Void

    var body: some View {
        let marks = QaidaBook.practisable(onPage: page)
        ScrollView {
            if let image = qaidaPageImage(page) {
                QaidaPageCanvas(image: image, marks: marks, active: marks.first { $0.id == selection }) { choose($0) }
                    .padding(8)
                    .readableBar(760)
            }
        }
        .safeAreaInset(edge: .bottom) {
            // The usual choices: the page from its start, or up to its end.
            if let edge = atEnd ? marks.last : marks.first {
                Button { choose(edge) } label: {
                    Text(atEnd ? "End of This Page" : "Start of This Page")
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent)
                .tint(Palette.gold)
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .readableBar(480)
                .background(.bar)
            }
        }
        .navigationTitle("Page \(page)")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .principal) {
                VStack(spacing: 0) {
                    Text("Page \(page)").font(.headline)
                    Text("Tap a letter or word").font(.caption).foregroundStyle(Palette.muted)
                }
            }
        }
    }

    private func choose(_ mark: QaidaMark) {
        selection = mark.id
        done()
    }
}

// MARK: - A lesson

struct QaidaLessonDetailView: View {
    /// How a lesson is started: going on with an unfinished one, or afresh.
    private enum Practice: Identifiable {
        case onward, full, missed
        var id: Self { self }
    }

    let id: UUID
    @State private var store = QaidaLessonStore.shared
    @State private var practising: Practice?
    @State private var reviewing = false
    @State private var confirmDeleteRecordings = false
    @State private var confirmStartAgain = false
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        if let lesson = store.lesson(id) {
            content(lesson)
        } else {
            ContentUnavailableView("Lesson deleted", systemImage: "trash")
        }
    }

    private func content(_ lesson: QaidaLessonPlan) -> some View {
        List {
            Section {
                summary(lesson)
                // A passed lesson can be watched again: its best attempt, the latest of them if several are as good.
                if lesson.passed, let best = lesson.attempts.max(by: { lesson.complete($0).score <= lesson.complete($1).score }), lesson.complete(best).hasRecordings {
                    Button { reviewing = true } label: {
                        Label("Review the Recitation", systemImage: "play.rectangle.fill").foregroundStyle(.white)
                            .font(.headline)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(Palette.green)
                    .listRowSeparator(.hidden)
                    .accessibilityHint("Plays the best attempt over the whole screen")
                    .fullScreenCover(isPresented: $reviewing) { QaidaReviewView(report: QaidaLessonReport(lesson: lesson, attempt: best)) }
                }
                let unfinished = lesson.unfinished
                Button {
                    practising = unfinished == nil ? .full : .onward
                } label: {
                    Label(unfinished.map { "Continue · \($0.progress)" } ?? (lesson.isQuiz ? (lesson.attempts.isEmpty ? "Start Quiz" : "Take the Quiz Again") : lesson.attempts.isEmpty ? "Start Lesson" : "Practise Again"), systemImage: "play.fill")
                        .font(.headline)
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent)
                .tint(Palette.gold)
                .listRowSeparator(.hidden)
                .disabled(!lesson.canStart)
                if let quiz = lesson.quiz, unfinished == nil {
                    Text(lesson.passed ? "Passed. The quiz is over."
                         : lesson.quizLeft == 0 ? "Not passed, and no retries are left."
                         : lesson.attempts.isEmpty ? "It can be taken \(1 + quiz.retries) times in all."
                         : "\(lesson.quizLeft) \(lesson.quizLeft == 1 ? "retry" : "retries") left.")
                        .font(.footnote)
                        .foregroundStyle(Palette.muted)
                        .frame(maxWidth: .infinity)
                        .multilineTextAlignment(.center)
                        .listRowSeparator(.hidden)
                }
                if let unfinished {
                    Text("\(lesson.isQuiz ? "Quiz" : unfinished.kind == .missed ? "Missed ones" : "Lesson") not finished. Kept until \(unfinished.expires.formatted(.dateTime.weekday(.wide).day().month(.abbreviated))).")
                        .font(.footnote)
                        .foregroundStyle(Palette.muted)
                        .frame(maxWidth: .infinity)
                        .multilineTextAlignment(.center)
                        .listRowSeparator(.hidden)
                    Button {
                        confirmStartAgain = true
                    } label: {
                        Label("Start Again", systemImage: "arrow.counterclockwise")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 4)
                    }
                    .buttonStyle(.bordered)
                    .tint(Palette.goldDeep)
                    .listRowSeparator(.hidden)
                }
                let missed = lesson.missed
                if !missed.isEmpty, unfinished?.kind != .missed, !lesson.isQuiz {
                    Button {
                        practising = .missed
                    } label: {
                        Label("Practise the Missed Ones (\(missed.count))", systemImage: "target")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 4)
                    }
                    .buttonStyle(.bordered)
                    .tint(Palette.goldDeep)
                }
            }

            let weakest = lesson.weakest
            if !weakest.isEmpty, !lesson.isQuiz {
                Section {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(weakest, id: \.id) { mark in QaidaItemTile(mark: mark, size: 46) }
                        }
                        .padding(.vertical, 4)
                    }
                    .environment(\.layoutDirection, .rightToLeft)
                } header: {
                    Text("Work on next")
                } footer: {
                    Text("The letters with the lowest scores over every attempt.")
                }
            }

            if lesson.attempts.count == 1 {
                // One attempt is shown as it is, without a list to open it from.
                Section {
                    QaidaAttemptContent(lesson: lesson, attempt: lesson.attempts[0], review: !lesson.passed)
                        .listRowInsets(EdgeInsets())
                        .listRowBackground(Color.clear)
                }
            } else {
            Section {
                ForEach(lesson.attempts.reversed()) { attempt in
                    NavigationLink {
                        QaidaAttemptView(lessonID: lesson.id, attemptID: attempt.id)
                    } label: {
                        QaidaAttemptRow(lesson: lesson, attempt: attempt)
                    }
                }
                if lesson.attempts.isEmpty {
                    Text("Every attempt is kept here, with its score and how each item went.")
                        .font(.subheadline)
                        .foregroundStyle(Palette.muted)
                }
            } header: {
                Text("History")
            }
            }

            let size = store.recordingSize(lesson)
            // With one attempt on this screen, its Delete Attempt is enough: the same recordings are not offered twice.
            if size > 0, lesson.attempts.count != 1 || lesson.unfinished != nil {
                Section {
                    Button("Delete All Recordings", role: .destructive) { confirmDeleteRecordings = true }
                } header: {
                    Text("Recordings")
                } footer: {
                    Text(FamilySession.shared.recordingsOn
                        ? "The best try at each item is kept on this device (\(ByteCountFormatter.string(fromByteCount: size, countStyle: .file))). Your family has \(FamilySession.shared.videosOn ? "Sync Voice and Video Recording turned on, so the parents can listen and watch too" : "Sync Voice Recording turned on, so the parents can listen too")."
                        + " Scores stay when recordings are deleted."
                        : "Your child’s best try at each item is kept on this device only (\(ByteCountFormatter.string(fromByteCount: size, countStyle: .file))), and leaves it only when you tap Share. Scores stay when recordings are deleted.")
                }
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle(lesson.name)
        .navigationBarTitleDisplayMode(.inline)
        .fullScreenCover(item: $practising) { practice in
            QaidaPracticeView(lesson: lesson, kind: practice == .missed ? .missed : .full, fresh: practice != .onward)
        }
        .alert("Delete all recordings of this lesson?", isPresented: $confirmDeleteRecordings) {
            Button("Delete Recordings", role: .destructive) { store.deleteRecordings(in: lesson.id) }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text(lesson.unfinished == nil ? "The scores and history stay." : "The scores and history stay. The unfinished lesson is removed.")
        }
        .alert("Start the lesson again?", isPresented: $confirmStartAgain) {
            Button("Start Again", role: .destructive) {
                if let unfinished = lesson.unfinished { store.discard(unfinished.id, in: lesson.id) }
                practising = .full
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("What is done so far is removed, with its recordings.")
        }
    }

    private func summary(_ lesson: QaidaLessonPlan) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .firstTextBaseline) {
                Text(lesson.due.map { "\(lesson.status.title) · \(QaidaPlanDate.name($0))" } ?? lesson.status.title)
                    .font(.caption.weight(.bold))
                    .textCase(.uppercase)
                    .foregroundStyle(lesson.passed ? Palette.green : Palette.goldDeep)
                Spacer()
                if lesson.passed { QaidaStars(score: lesson.best?.score ?? 0) }
            }
            HStack(alignment: .firstTextBaseline) {
                Text(lesson.topic).font(.title3.weight(.bold)).foregroundStyle(Palette.ink)
                Spacer(minLength: 12)
                if let arabic = lesson.arabic {
                    Text(arabic).arabicFont(size: 22).foregroundStyle(Palette.goldDeep).lineLimit(1).minimumScaleFactor(0.7)
                }
            }
            Text(lesson.range).font(.subheadline).foregroundStyle(Palette.ink)
            Text(lesson.quizSummary)
                .font(.subheadline)
                .foregroundStyle(Palette.muted)
            if let best = lesson.best {
                Text("Best \(QaidaLessonReport.percent(best.score))")
                    .foregroundStyle(PracticeSummaryCard.color(best.score))
                    .font(.subheadline.weight(.semibold).monospacedDigit())
            }
        }
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
    }
}

private struct QaidaAttemptRow: View {
    let lesson: QaidaLessonPlan
    let attempt: QaidaAttempt

    var body: some View {
        let report = QaidaLessonReport(lesson: lesson, attempt: attempt), whole = report.attempt
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(report.attemptTitle)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Palette.ink)
                Spacer()
                Text(QaidaLessonReport.percent(whole.score))
                    .font(.subheadline.weight(.bold).monospacedDigit())
                    .foregroundStyle(PracticeSummaryCard.color(whole.score))
            }
            HStack(spacing: 6) {
                Text(attempt.date.formatted(date: .omitted, time: .shortened))
                Text("·")
                Text(QaidaLessonReport.duration(attempt.seconds))
                if let score = report.missedScore {
                    Text("·")
                    Text("Missed ones \(QaidaLessonReport.percent(score))")
                }
                if attempt.hasRecordings {
                    Image(systemName: "waveform").accessibilityLabel("Has recordings")
                }
            }
            .font(.caption)
            .foregroundStyle(Palette.muted)
            QaidaResultStrip(items: whole.items)
        }
        .padding(.vertical, 2)
        .accessibilityElement(children: .combine)
    }
}

/// A row of dots, one per item, in the colour of its result.
private struct QaidaResultStrip: View {
    let items: [QaidaItemOutcome]

    var body: some View {
        GeometryReader { geo in
            let gap: CGFloat = 2
            let width = max(2, min(10, (geo.size.width - gap * CGFloat(max(0, items.count - 1))) / CGFloat(max(1, items.count))))
            HStack(spacing: gap) {
                ForEach(items) { item in
                    RoundedRectangle(cornerRadius: 2).fill(item.result.color).frame(width: width, height: 8)
                }
            }
            .environment(\.layoutDirection, .rightToLeft)
            .frame(maxWidth: .infinity, alignment: .trailing)
        }
        .frame(height: 8)
        .accessibilityHidden(true)
    }
}

// MARK: - One attempt

struct QaidaAttemptView: View {
    let lessonID: UUID
    let attemptID: UUID
    @State private var store = QaidaLessonStore.shared
    @State private var deleted = false
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        if let lesson = store.lesson(lessonID), let attempt = lesson.attempts.first(where: { $0.id == attemptID }) {
            ScrollView {
                QaidaAttemptContent(lesson: lesson, attempt: attempt) {
                    deleted = true
                    dismiss()
                }
                .padding()
                .readableWidth()
            }
            .dauraScreen()
            .navigationTitle(lesson.title(of: attempt))
            .navigationBarTitleDisplayMode(.inline)
        } else if deleted {
            Color.clear.dauraScreen() // on its way back to the lesson
        } else {
            ContentUnavailableView("Attempt not found", systemImage: "questionmark")
        }
    }
}

/// How an attempt went, with sharing and deleting it: on its own screen, or on the lesson's when it is the only one.
struct QaidaAttemptContent: View {
    let lesson: QaidaLessonPlan
    let attempt: QaidaAttempt
    /// Before it is deleted, to leave its screen.
    var leaving: () -> Void = {}
    /// Whether it has its own button to play it back; not where the screen around it has one.
    var review = true
    @State private var confirmDelete = false

    var body: some View {
        VStack(spacing: 16) {
            QaidaAttemptSummary(lesson: lesson, attempt: attempt, review: review)
            FamilyCommentsSection(attempt: attempt.id, child: lesson.childID)
            Button(role: .destructive) { confirmDelete = true } label: {
                Label("Delete Attempt", systemImage: "trash").font(.body.weight(.semibold)).foregroundStyle(.red)
                    .frame(maxWidth: .infinity).padding(.vertical, 4)
            }
            .buttonStyle(.bordered)
            .tint(.red)
            .parentOnly() // only a parent deletes results
        }
        .alert("Delete this attempt?", isPresented: $confirmDelete) {
            Button("Delete", role: .destructive) {
                leaving()
                QaidaLessonStore.shared.deleteAttempt(attempt.id, in: lesson.id)
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text(deleteNote(lesson, attempt))
        }
    }

    private func deleteNote(_ lesson: QaidaLessonPlan, _ attempt: QaidaAttempt) -> String {
        if attempt.kind == .missed { return "This round of missed ones is deleted, with its recordings. The attempt it completed stays. This cannot be undone." }
        return lesson.rounds(after: attempt).isEmpty
            ? "Its score, results and recordings are deleted. This cannot be undone."
            : "Its score, results and recordings are deleted, with the missed ones practised after it. This cannot be undone."
    }
}

/// How an attempt went: the score against the minimum, every item in its colour, and sharing.
struct QaidaAttemptSummary: View {
    let lesson: QaidaLessonPlan
    private let report: QaidaLessonReport
    @State private var clips = QaidaClipPlayer()
    @State private var sharing: [URL] = []
    @State private var preparing: String?
    @State private var failed = false
    @State private var openShares: Set<String> = []
    @State private var reviewing = false
    @State private var showChild = true
    private let review: Bool
    /// How much of a video is made, 0...1.
    @State private var made = 0.0

    init(lesson: QaidaLessonPlan, attempt: QaidaAttempt, review: Bool = true) {
        self.lesson = lesson
        self.review = review
        report = QaidaLessonReport(lesson: lesson, attempt: attempt)
    }

    /// The whole lesson, also after practising only the missed ones.
    private var attempt: QaidaAttempt { report.attempt }

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            header
            VStack(alignment: .leading, spacing: 8) {
                Text("Every item").font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink)
                WordFlow(spacing: 6, lineSpacing: 6) {
                    ForEach(attempt.items) { item in
                        if let mark = QaidaBook.mark(item.mark) {
                            Button { play(item) } label: {
                                QaidaItemTile(mark: mark, result: item.result, size: 46)
                                    .overlay(alignment: .bottomTrailing) {
                                        if clips.playing == item.id {
                                            Image(systemName: "speaker.wave.2.fill")
                                                .font(.caption2)
                                                .foregroundStyle(.white)
                                                .padding(3)
                                                .background(Palette.gold, in: Circle())
                                                .offset(x: 4, y: 4)
                                        }
                                    }
                            }
                            .buttonStyle(.plain)
                            .disabled(QaidaLessonStore.recordingURL(item, attempt: attempt.id) == nil)
                        }
                    }
                }
                .environment(\.layoutDirection, .rightToLeft)
                Text(attempt.hasRecordings ? "Tap an item to hear your child’s best try." : "No recordings are kept for this attempt.")
                    .font(.caption)
                    .foregroundStyle(Palette.muted)
            }
            if attempt.hasRecordings, review {
                Button { reviewing = true } label: {
                Label("Review the Recitation", systemImage: "play.rectangle.fill").foregroundStyle(.white).font(.body.weight(.semibold))
                    .frame(maxWidth: .infinity).padding(.vertical, 6)
            }
            .buttonStyle(.borderedProminent)
            .tint(Palette.green)
            .accessibilityHint("Plays the recording over the whole screen, with each item as it was recited")
                .fullScreenCover(isPresented: $reviewing) { QaidaReviewView(report: report) }
            }
            shareOptions
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(padding: 18)
        .sheet(isPresented: Binding(get: { !sharing.isEmpty }, set: { if !$0 { sharing = [] } })) {
            ShareSheet(items: sharing).ignoresSafeArea()
        }
        .alert("Could not prepare it", isPresented: $failed) { Button("OK", role: .cancel) {} } message: {
            Text("Please try again, and keep the app open. The teacher’s voice may need the internet the first time.")
        }
        .onDisappear { clips.stop() }
    }

    private var header: some View {
        HStack(spacing: 18) {
            let color = PracticeSummaryCard.color(attempt.score)
            ZStack {
                Circle().stroke(color.opacity(0.15), lineWidth: 9)
                Circle().trim(from: 0, to: attempt.score)
                    .stroke(color, style: StrokeStyle(lineWidth: 9, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                Text(QaidaLessonReport.percent(attempt.score)).font(.title3.weight(.bold).monospacedDigit()).foregroundStyle(Palette.ink)
            }
            .frame(width: 88, height: 88)
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 8) {
                    Text(report.passed ? "Passed" : "Not yet")
                        .font(.title3.weight(.bold))
                        .foregroundStyle(Palette.ink)
                    if report.passed { QaidaStars(score: attempt.score) }
                }
                Text("Minimum \(QaidaLessonReport.percent(lesson.minimum)) · \(QaidaLessonReport.duration(attempt.seconds))")
                    .font(.subheadline)
                    .foregroundStyle(Palette.muted)
                if let score = report.missedScore {
                    Text("Missed ones this time: \(QaidaLessonReport.percent(score))")
                        .font(.caption)
                        .foregroundStyle(Palette.muted)
                }
                HStack(spacing: 12) {
                    ForEach([QaidaItemResult.right, .close, .missed, .skipped], id: \.self) { result in
                        let count = attempt.count(result)
                        if count > 0 {
                            HStack(spacing: 4) {
                                Circle().fill(result.color).frame(width: 8, height: 8)
                                Text("\(count)").fontWeight(.semibold)
                            }
                            .accessibilityElement(children: .ignore)
                            .accessibilityLabel("\(count) \(result.label)")
                        }
                    }
                }
                .font(.caption.monospacedDigit())
            }
            Spacer(minLength: 0)
        }
        .accessibilityElement(children: .combine)
    }

    private var shareOptions: some View {
        let recorded = attempt.items.filter { QaidaLessonStore.recordingURL($0, attempt: attempt.id) != nil }.compactMap { QaidaBook.mark($0.mark) }
        let mine = lesson.childID == nil && lesson.child.isEmpty
        return VStack(alignment: .leading, spacing: 12) {
            shareGroup("Share the report", "Picture or PDF", symbol: "doc.text.image") {
                shareRow("Picture", "Best for WhatsApp and other chats", symbol: "photo", id: "picture") {
                    try await QaidaLessonExporter.reportFile(report, as: .picture)
                }
                Divider().padding(.leading, 66)
                shareRow("PDF", "Best for printing, or email to a teacher", symbol: "doc.richtext", id: "pdf") {
                    try await QaidaLessonExporter.reportFile(report, as: .pdf)
                }
            }
            if !recorded.isEmpty {
                shareGroup("Share the recording", mine ? "Your voice, or with the teacher" : "Child’s voice, or with the teacher", symbol: "waveform", note: recorded.count < attempt.items.count
                           ? "One sound file with the \(recorded.count) of \(attempt.items.count) items that have a recording."
                           : "One sound file with the whole lesson: \(QaidaBook.describe(recorded)).") {
                    shareRow(mine ? "Your voice" : "Child’s voice", "Only the best try at each item", symbol: "person.wave.2", id: "voice") {
                        try await QaidaLessonExporter.audioFile(report, teacherFirst: false)
                    }
                    Divider().padding(.leading, 66)
                    shareRow(mine ? "Teacher, then you" : "Teacher, then child", "Each item twice, to compare the two", symbol: "person.2.wave.2", id: "both") {
                        try await QaidaLessonExporter.audioFile(report, teacherFirst: true)
                    }
                }
                shareGroup("Share the video", "Each item on screen, with the voice", symbol: "video", note: "Made on this device, with the full report at the end. Keep the app open while it is made.") {
                    if report.attempt.items.contains(where: { QaidaLessonStore.clipURL($0, attempt: report.attempt.id) != nil }) { // a clip may not be on this device
                        Toggle(isOn: $showChild) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(mine ? "Show me" : "Show my child").font(.body.weight(.semibold)).foregroundStyle(Palette.ink)
                                Text("From the camera, in a corner of the video").font(.caption).foregroundStyle(Palette.muted)
                            }
                        }
                        .tint(Palette.green)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        Divider().padding(.leading, 14)
                    }
                    shareRow(mine ? "Your voice" : "Child’s voice", "Shorter, best for family chats", symbol: "person.wave.2", id: "video") {
                        try await QaidaVideoExporter.file(report, teacherFirst: false, child: showChild) { made = $0 }
                    }
                    Divider().padding(.leading, 66)
                    shareRow(mine ? "Teacher, then you" : "Teacher, then child", "Longer, best for a teacher", symbol: "person.2.wave.2", id: "videoBoth") {
                        try await QaidaVideoExporter.file(report, teacherFirst: true, child: showChild) { made = $0 }
                    }
                }
            }
        }
    }

    /// Closed until its title is tapped, to keep the results in view.
    private func shareGroup(_ title: String, _ detail: String, symbol: String, note: String? = nil, @ViewBuilder rows: () -> some View) -> some View {
        let open = openShares.contains(title)
        return VStack(alignment: .leading, spacing: 8) {
            VStack(spacing: 0) {
                Button {
                    withAnimation(.snappy) { if open { openShares.remove(title) } else { openShares.insert(title) } }
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: symbol).font(.body.weight(.semibold)).foregroundStyle(Palette.green).frame(width: 40)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(title).font(.body.weight(.semibold)).foregroundStyle(Palette.ink)
                            Text(detail).font(.caption).foregroundStyle(Palette.muted)
                        }
                        .multilineTextAlignment(.leading)
                        Spacer(minLength: 8)
                        Image(systemName: "chevron.down")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Palette.muted)
                            .rotationEffect(.degrees(open ? 180 : 0))
                            .frame(width: 24)
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityValue(open ? "Open" : "Closed")
                if open {
                    Divider()
                    rows()
                }
            }
            .background(Palette.green.opacity(0.07), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            if open, let note { Text(note).font(.caption).foregroundStyle(Palette.muted) }
        }
    }

    private func shareRow(_ title: String, _ detail: String, symbol: String, id: String, make: @escaping () async throws -> URL) -> some View {
        Button { share(id, make) } label: {
            HStack(spacing: 12) {
                Image(systemName: symbol)
                    .font(.body.weight(.semibold))
                    .foregroundStyle(Palette.green)
                    .frame(width: 40, height: 40)
                    .background(Palette.green.opacity(0.12), in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.body.weight(.semibold)).foregroundStyle(Palette.ink)
                    Text(preparing == id ? (made > 0 ? "Making the video… \(QaidaLessonReport.percent(made))" : "Getting it ready…") : detail).font(.caption).foregroundStyle(Palette.muted)
                }
                .multilineTextAlignment(.leading)
                Spacer(minLength: 8)
                Group {
                    if preparing == id { ProgressView().controlSize(.small) } else { Image(systemName: "square.and.arrow.up") }
                }
                .font(.body.weight(.semibold))
                .foregroundStyle(Palette.goldDeep)
                .frame(width: 24)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(preparing != nil)
        .accessibilityHint("Opens the share sheet")
    }

    private func share(_ id: String, _ make: @escaping () async throws -> URL) {
        clips.stop()
        preparing = id
        made = 0
        Task {
            defer { preparing = nil }
            do {
                sharing = [try await make()]
            } catch {
                failed = true
            }
        }
    }

    private func play(_ item: QaidaItemOutcome) {
        if clips.playing == item.id {
            clips.stop()
        } else if let url = QaidaLessonStore.recordingURL(item, attempt: attempt.id) {
            clips.play(url, id: item.id)
        }
    }
}

// MARK: - Practising

/// The child practises a lesson, one item at a time.
struct QaidaPracticeView: View {
    let lesson: QaidaLessonPlan
    @State private var runner: QaidaLessonRunner
    @State private var speech = ReciteModel.shared
    @State private var confirmStop = false
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase

    init(lesson: QaidaLessonPlan, kind: QaidaAttempt.Kind, fresh: Bool = false) {
        self.lesson = lesson
        _runner = State(initialValue: QaidaLessonRunner(lesson: lesson, kind: kind, fresh: fresh))
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 22) {
                    if runner.phase == .finished, let attempt = runner.attempt {
                        finished(attempt)
                    } else if !speech.ready {
                        checkerNeeded
                    } else {
                        practice
                    }
                }
                .padding(20)
                .readableWidth(560)
            }
            .dauraScreen()
            .navigationTitle(lesson.name)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(runner.phase == .finished ? "Done" : "Close") {
                        // Nothing done since it was opened: there is nothing to ask about.
                        if runner.phase == .finished || !runner.hasNew {
                            close()
                        } else {
                            runner.pause()
                            confirmStop = true
                        }
                    }
                }
            }
            .alert("Stop the lesson?", isPresented: $confirmStop) {
                if runner.canContinueLater { Button("Continue Later") { close() } }
                Button("Stop Without Saving", role: .destructive) {
                    runner.discard()
                    dismiss()
                }
                Button("Keep Practising", role: .cancel) {}
            } message: {
                Text(runner.canContinueLater
                     ? "\(runner.results.count) of \(runner.items.count) done. Continue from here within 7 days."
                     : "This practice is only saved once every item has been practised.")
            }
        }
        .interactiveDismissDisabled()
        .onAppear { UIApplication.shared.isIdleTimerDisabled = true }
        .onDisappear {
            UIApplication.shared.isIdleTimerDisabled = false
            runner.stop()
        }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active { runner.pause() }
        }
        .onReceive(MicrophoneTrouble.publisher) { _ in runner.pause() }
    }

    private func close() {
        runner.stop()
        dismiss()
    }

    private var checkerNeeded: some View {
        VStack(spacing: 16) {
            Image(systemName: "waveform.badge.magnifyingglass")
                .font(.system(size: 48))
                .foregroundStyle(Palette.gold)
            Text("Download the speech checker")
                .font(.title3.weight(.bold))
                .foregroundStyle(Palette.ink)
            Text("Lessons check each try on this device, with Daura’s speech checker. It is downloaded once (41 MB).")
                .font(.subheadline)
                .foregroundStyle(Palette.muted)
                .multilineTextAlignment(.center)
            if let progress = speech.progress {
                ProgressView(value: progress).tint(Palette.gold)
            } else {
                Button("Download") { speech.download() }
                    .buttonStyle(.borderedProminent)
                    .tint(Palette.gold)
            }
            if let problem = speech.error {
                Text(problem).font(.footnote).foregroundStyle(.red).multilineTextAlignment(.center)
            }
        }
        .padding(.vertical, 40)
    }

    /// The child as the camera sees them, with a red dot while a try is filmed and a button to stop filming.
    private func cameraCorner(_ camera: QaidaCamera) -> some View {
        let filming = runner.phase == .listening
        return QaidaCameraPreview(camera: camera)
            .frame(width: 78, height: 78)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay { RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(filming ? Color.red : Color.black.opacity(0.15), lineWidth: filming ? 2.5 : 1) }
            .overlay(alignment: .bottomLeading) {
                HStack(spacing: 4) {
                    Circle().fill(filming ? Color.red : Color.white.opacity(0.7)).frame(width: 8, height: 8)
                    Text(filming ? "REC" : "Camera").font(.system(size: 9, weight: .bold)).foregroundStyle(.white)
                }
                .padding(.horizontal, 5)
                .padding(.vertical, 2)
                .background(.black.opacity(0.55), in: Capsule())
                .padding(4)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(filming ? "Recording video" : "Camera on")
            }
            .overlay(alignment: .topTrailing) {
                if !runner.cameraRequired { Button { runner.turnCameraOff() } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 22))
                        .symbolRenderingMode(.palette)
                        .foregroundStyle(.white, .black.opacity(0.6))
                        .frame(width: 44, height: 44, alignment: .topTrailing)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .offset(x: 8, y: -8)
                .accessibilityLabel("Turn the camera off") }
            }
            .padding(10)
    }

    @ViewBuilder
    private var practice: some View {
        let total = runner.items.count
        VStack(spacing: 6) {
            ProgressView(value: Double(min(runner.index, total)), total: Double(max(total, 1))).tint(Palette.gold)
            HStack {
                Text("\(min(runner.index + 1, total)) of \(total)")
                Spacer()
                if runner.kind == .missed { Text("Missed ones") }
                if runner.lesson.isQuiz { Text("Quiz") }
                if runner.lesson.tries > 1, runner.running { Text("Try \(min(runner.tryNumber + 1, runner.lesson.tries)) of \(runner.lesson.tries)") }
            }
            .font(.caption.monospacedDigit())
            .foregroundStyle(Palette.muted)
        }

        ZStack {
            RoundedRectangle(cornerRadius: 24, style: .continuous).fill(.white)
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .strokeBorder(borderColor, lineWidth: runner.running ? 3 : 1.5)
            if let mark = runner.current {
                QaidaLetterView(letter: mark.label, pageImage: qaidaPageImage(mark.page), boxes: mark.boxes, large: true, onWhite: true)
                    .padding(20)
                    .id(mark.id)
                    .transition(.asymmetric(
                        insertion: .move(edge: .leading).combined(with: .opacity),
                        removal: .move(edge: .trailing).combined(with: .opacity)
                    ))
            }
        }
        .frame(height: 280)
        .clipped()
        .animation(.easeInOut(duration: 0.25), value: runner.current?.id)
        .overlay(alignment: .topTrailing) { if let camera = runner.camera { cameraCorner(camera) } }

        status

        if let problem = runner.problem {
            Label(problem, systemImage: "exclamationmark.triangle.fill")
                .font(.footnote)
                .foregroundStyle(.red)
                .multilineTextAlignment(.center)
        } else if let loading = runner.loading {
            QaidaAudioLoader(progress: loading)
        }

        controls
    }

    private var borderColor: Color {
        switch runner.phase {
        case .listening: Palette.green
        case .verdict(let result): result.color
        case .playing, .checking: Palette.gold.opacity(0.7)
        default: Palette.gold.opacity(0.3)
        }
    }

    private var status: some View {
        VStack(spacing: 10) {
            ZStack {
                switch runner.phase {
                case .listening:
                    QaidaListeningIndicator(verdict: nil, size: 64)
                case .verdict(let result):
                    Image(systemName: result.symbol)
                        .font(.system(size: 54, weight: .semibold))
                        .foregroundStyle(result.color)
                        .transition(.scale.combined(with: .opacity))
                case .checking:
                    ProgressView().controlSize(.large)
                case .playing:
                    Image(systemName: "speaker.wave.2.fill")
                        .font(.system(size: 40, weight: .semibold))
                        .foregroundStyle(Palette.gold)
                        .symbolEffect(.variableColor.iterative, options: .repeating)
                default:
                    Image(systemName: "book.fill")
                        .font(.system(size: 40, weight: .semibold))
                        .foregroundStyle(Palette.gold.opacity(0.6))
                }
            }
            .frame(height: 96)
            .animation(.spring(duration: 0.35), value: runner.phase)
            Text(prompt)
                .font(.headline)
                .foregroundStyle(Palette.ink)
                .multilineTextAlignment(.center)
                .contentTransition(.opacity)
        }
        .accessibilityElement(children: .combine)
    }

    private var prompt: String {
        switch runner.phase {
        case .ready: runner.items.isEmpty ? "Nothing to practise" : runner.isContinued ? "Press Start to go on." : runner.lesson.isQuiz ? "Press Start, then recite each one." : "Press Start. Listen, then recite."
        case .playing: "Listen…"
        case .listening: runner.lesson.isQuiz ? "Recite it" : "Now you try"
        case .checking: "Checking…"
        case .verdict(let result):
            switch result {
            case .right: "Well done"
            case .close: runner.tryNumber < runner.lesson.tries ? "Nearly! Listen once more" : "Nearly!"
            case .missed: runner.tryNumber < runner.lesson.tries ? "Listen again, then try" : "Let’s go on, and come back to it later"
            case .skipped: runner.tryNumber < runner.lesson.tries ? "I didn’t hear anything. Listen, then try" : "Let’s go on"
            }
        case .paused: "Paused"
        case .finished: "Done"
        }
    }

    private var controls: some View {
        HStack(spacing: 28) {
            Button {
                runner.skip()
            } label: {
                Image(systemName: "forward.end.fill")
                    .font(.title2.weight(.semibold))
                    .frame(width: 56, height: 56)
                    .background(Palette.gold.opacity(0.16), in: Circle())
            }
            .disabled(!(runner.phase == .playing || runner.phase == .listening))
            .accessibilityLabel("Skip this item")

            Button {
                if runner.running { runner.pause() } else { runner.start() }
            } label: {
                Image(systemName: runner.running ? "pause.fill" : "play.fill")
                    .font(.system(size: 30, weight: .semibold))
                    .foregroundStyle(.white)
                    .contentTransition(.symbolEffect(.replace))
                    .frame(width: 80, height: 80)
                    .background(Palette.gold.gradient, in: Circle())
                    .shadow(color: Palette.gold.opacity(0.4), radius: 10, y: 4)
            }
            .disabled(runner.items.isEmpty)
            .accessibilityLabel(runner.running ? "Pause" : runner.phase == .paused ? "Resume" : "Start")
        }
        .foregroundStyle(Palette.goldDeep)
        .sensoryFeedback(.selection, trigger: runner.index)
    }

    @ViewBuilder
    private func finished(_ attempt: QaidaAttempt) -> some View {
        let saved = QaidaLessonStore.shared.lesson(lesson.id) ?? lesson
        let report = QaidaLessonReport(lesson: saved, attempt: attempt)
        if report.passed {
            VStack(spacing: 8) {
                QaidaStars(score: report.attempt.score, size: 34)
                Text(saved.quick == nil ? "Lesson passed!" : "Well done!").font(.title2.weight(.bold)).foregroundStyle(Palette.green)
            }
            .padding(.top, 8)
        }
        QaidaAttemptSummary(lesson: saved, attempt: attempt)
        if saved.isQuiz {
            Text(saved.passed ? "Quiz passed. Masha’Allah!"
                 : saved.quizLeft == 0 ? "Not passed, and no retries are left."
                 : "Not passed yet. \(saved.quizLeft) \(saved.quizLeft == 1 ? "retry" : "retries") left.")
                .font(.headline)
                .foregroundStyle(saved.passed ? Palette.green : Palette.goldDeep)
                .multilineTextAlignment(.center)
        } else if !saved.missed.isEmpty {
            Button {
                runner = QaidaLessonRunner(lesson: saved, kind: .missed, fresh: true)
            } label: {
                Label("Practise the Missed Ones (\(saved.missed.count))", systemImage: "target")
                    .font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
            }
            .buttonStyle(.borderedProminent)
            .tint(Palette.gold)
        }
        Button("Done") { close() }
            .font(.headline)
            .tint(Palette.goldDeep)
    }
}
