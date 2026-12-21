import Combine
import SwiftUI
import UIKit

// MARK: - Lessons

/// The lessons a parent has made, inside the Qaida: to do, in progress and passed.
struct QaidaLessonsView: View {
    /// The Qaida page open when the list was shown, where a new lesson starts.
    var startPage: Int
    @Environment(\.dismiss) private var dismiss
    @State private var store = QaidaLessonStore.shared
    @State private var editing = false
    @State private var path: [UUID] = []

    var body: some View {
        NavigationStack(path: $path) {
            List {
                if store.lessons.isEmpty {
                    ContentUnavailableView {
                        Label("No Lessons Yet", systemImage: "checklist")
                    } description: {
                        Text("Make a lesson from one letter or line to another. Your child listens, recites each item, and Daura checks it on this device.")
                    } actions: {
                        Button("Make a Lesson") { editing = true }
                            .buttonStyle(.borderedProminent)
                            .tint(Palette.gold)
                    }
                    .listRowBackground(Color.clear)
                }
                ForEach(QaidaLessonPlan.Status.allCases, id: \.self) { status in
                    let lessons = store.lessons.filter { $0.status == status }.sorted { $0.created > $1.created }
                    if !lessons.isEmpty {
                        Section(status.title) {
                            ForEach(lessons) { lesson in
                                NavigationLink(value: lesson.id) { QaidaLessonRow(lesson: lesson) }
                            }
                        }
                    }
                }
            }
            .listStyle(.insetGrouped)
            .navigationTitle("Lessons")
            .navigationBarTitleDisplayMode(.inline)
            .navigationDestination(for: UUID.self) { id in QaidaLessonDetailView(id: id) }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done") { dismiss() }
                }
                ToolbarItem(placement: .primaryAction) {
                    Button { editing = true } label: { Image(systemName: "plus") }
                        .accessibilityLabel("Make a lesson")
                }
            }
            .sheet(isPresented: $editing) {
                QaidaLessonEditor(lesson: nil, startPage: startPage) { made in
                    store.save(made)
                    path = [made.id]
                }
            }
        }
    }
}

private struct QaidaLessonRow: View {
    let lesson: QaidaLessonPlan

    var body: some View {
        HStack(spacing: 14) {
            ZStack {
                Circle().fill(statusColor.opacity(0.14))
                if lesson.passed {
                    Image(systemName: "checkmark").font(.headline.weight(.bold)).foregroundStyle(statusColor)
                } else if let best = lesson.best {
                    Text(QaidaLessonReport.percent(best.score)).font(.caption.weight(.bold).monospacedDigit()).foregroundStyle(statusColor)
                } else {
                    Image(systemName: "book.closed.fill").foregroundStyle(statusColor)
                }
            }
            .frame(width: 46, height: 46)
            VStack(alignment: .leading, spacing: 3) {
                Text(lesson.name).font(.headline).foregroundStyle(Palette.ink)
                Text(lesson.range).font(.subheadline).foregroundStyle(Palette.muted).lineLimit(1)
                Text(detail).font(.caption).foregroundStyle(Palette.muted)
            }
            Spacer(minLength: 0)
            if lesson.passed { QaidaStars(count: lesson.stars, size: 12) }
        }
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
    }

    private var statusColor: Color {
        switch lesson.status {
        case .toDo: Palette.goldDeep
        case .inProgress: PracticeSummaryCard.color(lesson.best?.score ?? 0)
        case .passed: Palette.green
        }
    }

    private var detail: String {
        let items = "\(lesson.items.count) items"
        let attempts = lesson.fullAttempts.count
        guard attempts > 0 else { return "\(items) · minimum \(QaidaLessonReport.percent(lesson.minimum))" }
        return "\(items) · \(attempts) \(attempts == 1 ? "attempt" : "attempts") · best \(QaidaLessonReport.percent(lesson.best?.score ?? 0))"
    }
}

// MARK: - Making a lesson

struct QaidaLessonEditor: View {
    var onSave: (QaidaLessonPlan) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var lesson: QaidaLessonPlan
    private let isNew: Bool

    init(lesson: QaidaLessonPlan?, startPage: Int, onSave: @escaping (QaidaLessonPlan) -> Void) {
        self.onSave = onSave
        isNew = lesson == nil
        if let lesson {
            _lesson = State(initialValue: lesson)
        } else {
            let page = QaidaBook.pages.first { $0 >= startPage } ?? QaidaBook.pages.first ?? 1
            let marks = QaidaBook.practisable(onPage: page)
            _lesson = State(initialValue: QaidaLessonPlan(from: marks.first?.id ?? "", to: marks.last?.id ?? ""))
        }
    }

    /// The range cannot change once practised: the history would no longer match it.
    private var rangeLocked: Bool { !lesson.attempts.isEmpty }
    private var count: Int { lesson.items.count }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Child’s name (optional)", text: $lesson.child)
                        .textContentType(.givenName)
                        .submitLabel(.done)
                }
                Section {
                    QaidaMarkChooser(title: "From", selection: $lesson.from)
                    QaidaMarkChooser(title: "To", selection: $lesson.to)
                } header: {
                    Text("Letters and lines")
                } footer: {
                    if rangeLocked {
                        Text("\(count) items. The range cannot change once the lesson has been practised.")
                    } else {
                        Text("\(count) \(count == 1 ? "item" : "items"). Titles and the long lines of the last lessons are left out: they are too long to check.")
                    }
                }
                .disabled(rangeLocked)

                Section {
                    Picker("Repeat", selection: $lesson.repeats) {
                        Text("1 time").tag(1)
                        Text("2 times").tag(2)
                        Text("3 times").tag(3)
                    }
                    .pickerStyle(.segmented)
                } header: {
                    Text("Repeat")
                } footer: {
                    Text("How many times each item plays before your child recites it.")
                }
                Section {
                    Picker("Tries per item", selection: $lesson.tries) {
                        Text("1").tag(1)
                        Text("2").tag(2)
                        Text("3").tag(3)
                    }
                    .pickerStyle(.segmented)
                } header: {
                    Text("Tries per item")
                } footer: {
                    Text("After a try that is not right, the item plays once more and your child tries again. The best try counts.")
                }
                Section {
                    Stepper(value: $lesson.minimum, in: 0.4...1, step: 0.05) {
                        HStack {
                            Text("Minimum score")
                            Spacer()
                            Text(QaidaLessonReport.percent(lesson.minimum)).monospacedDigit().foregroundStyle(Palette.goldDeep)
                        }
                    }
                    Picker("Speed", selection: $lesson.speed) {
                        ForEach(QaidaLessonPlan.Speed.allCases, id: \.self) { Text($0.title).tag($0) }
                    }
                } header: {
                    Text("Passing")
                } footer: {
                    Text("A green tick scores 1, a brown thumbs-up ½, and a red ear or a skipped item 0. The lesson’s score is the average. Checking was tested on adult voices, so with a child start with a minimum of 60–70%.")
                }
            }
            .navigationTitle(isNew ? "New Lesson" : "Edit Lesson")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(isNew ? "Make" : "Save") {
                        lesson.child = lesson.child.trimmingCharacters(in: .whitespacesAndNewlines)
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

/// A page and one of its letters or lines.
private struct QaidaMarkChooser: View {
    let title: String
    @Binding var selection: String

    private var mark: QaidaMark? { QaidaBook.mark(selection) }

    var body: some View {
        NavigationLink {
            QaidaMarkList(title: title, selection: $selection)
        } label: {
            HStack {
                Text(title)
                Spacer()
                if let mark {
                    Text("Page \(mark.page)").foregroundStyle(Palette.muted)
                    QaidaItemTile(mark: mark, size: 34)
                } else {
                    Text("Choose").foregroundStyle(Palette.muted)
                }
            }
        }
    }
}

private struct QaidaMarkList: View {
    let title: String
    @Binding var selection: String
    @Environment(\.dismiss) private var dismiss
    @State private var page: Int

    init(title: String, selection: Binding<String>) {
        self.title = title
        _selection = selection
        _page = State(initialValue: QaidaBook.mark(selection.wrappedValue)?.page ?? QaidaBook.pages.first ?? 1)
    }

    var body: some View {
        List {
            Section {
                Picker("Page", selection: $page) {
                    ForEach(QaidaBook.pages, id: \.self) { Text("Page \($0)").tag($0) }
                }
            }
            Section("Page \(page)") {
                ForEach(QaidaBook.practisable(onPage: page), id: \.id) { mark in
                    Button {
                        selection = mark.id
                        dismiss()
                    } label: {
                        HStack(spacing: 14) {
                            QaidaItemTile(mark: mark, size: 44)
                            Text(QaidaBook.title(mark)).foregroundStyle(Palette.ink)
                            Spacer()
                            if mark.id == selection {
                                Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(Palette.gold)
                            }
                        }
                    }
                }
            }
        }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
    }
}

// MARK: - A lesson

struct QaidaLessonDetailView: View {
    let id: UUID
    @State private var store = QaidaLessonStore.shared
    @State private var practising: QaidaAttempt.Kind?
    @State private var editing = false
    @State private var confirmDelete = false
    @State private var confirmDeleteRecordings = false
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
                Button {
                    practising = .full
                } label: {
                    Label(lesson.attempts.isEmpty ? "Start Lesson" : "Practise Again", systemImage: "play.fill")
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent)
                .tint(Palette.gold)
                .listRowSeparator(.hidden)
                let missed = lesson.missed
                if !missed.isEmpty {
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
            if !weakest.isEmpty {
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

            let size = store.recordingSize(lesson)
            if size > 0 {
                Section {
                    Button("Delete All Recordings", role: .destructive) { confirmDeleteRecordings = true }
                } header: {
                    Text("Recordings")
                } footer: {
                    Text("Your child’s best try at each item is kept on this device only (\(ByteCountFormatter.string(fromByteCount: size, countStyle: .file))), and leaves it only when you tap Share. Scores stay when recordings are deleted.")
                }
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle(lesson.name)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    Button { editing = true } label: { Label("Edit Lesson", systemImage: "pencil") }
                    Button(role: .destructive) { confirmDelete = true } label: { Label("Delete Lesson", systemImage: "trash") }
                } label: {
                    Image(systemName: "ellipsis.circle")
                }
                .accessibilityLabel("Lesson options")
            }
        }
        .sheet(isPresented: $editing) {
            QaidaLessonEditor(lesson: lesson, startPage: 1) { store.save($0) }
        }
        .fullScreenCover(item: $practising) { kind in
            QaidaPracticeView(lesson: lesson, kind: kind)
        }
        .confirmationDialog("Delete this lesson?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete Lesson", role: .destructive) {
                dismiss()
                store.delete(lesson.id)
            }
        } message: {
            Text("Its history and recordings are deleted too.")
        }
        .confirmationDialog("Delete all recordings of this lesson?", isPresented: $confirmDeleteRecordings, titleVisibility: .visible) {
            Button("Delete Recordings", role: .destructive) { store.deleteRecordings(in: lesson.id) }
        } message: {
            Text("The scores and history stay.")
        }
    }

    private func summary(_ lesson: QaidaLessonPlan) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .firstTextBaseline) {
                Text(lesson.status.title)
                    .font(.caption.weight(.bold))
                    .textCase(.uppercase)
                    .foregroundStyle(lesson.passed ? Palette.green : Palette.goldDeep)
                Spacer()
                if lesson.passed { QaidaStars(count: lesson.stars) }
            }
            Text(lesson.range).font(.headline).foregroundStyle(Palette.ink)
            Text("\(lesson.items.count) items · plays \(lesson.repeats)× · \(lesson.tries) \(lesson.tries == 1 ? "try" : "tries") · \(lesson.speed.title.lowercased()) speed")
                .font(.subheadline)
                .foregroundStyle(Palette.muted)
            HStack {
                Text("Minimum \(QaidaLessonReport.percent(lesson.minimum))")
                if let best = lesson.best {
                    Text("·")
                    Text("Best \(QaidaLessonReport.percent(best.score))").foregroundStyle(PracticeSummaryCard.color(best.score))
                }
            }
            .font(.subheadline.weight(.semibold).monospacedDigit())
        }
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
    }
}

extension QaidaAttempt.Kind: Identifiable {
    var id: String { rawValue }
}

private struct QaidaAttemptRow: View {
    let lesson: QaidaLessonPlan
    let attempt: QaidaAttempt

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(attempt.kind == .full ? "Attempt \(lesson.number(of: attempt))" : "Missed ones")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Palette.ink)
                Spacer()
                Text(QaidaLessonReport.percent(attempt.score))
                    .font(.subheadline.weight(.bold).monospacedDigit())
                    .foregroundStyle(PracticeSummaryCard.color(attempt.score))
            }
            HStack(spacing: 6) {
                Text(attempt.date.formatted(date: .abbreviated, time: .shortened))
                Text("·")
                Text(QaidaLessonReport.duration(attempt.seconds))
                if attempt.hasRecordings {
                    Image(systemName: "waveform").accessibilityLabel("Has recordings")
                }
            }
            .font(.caption)
            .foregroundStyle(Palette.muted)
            QaidaResultStrip(items: attempt.items)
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
    @State private var confirmDelete = false

    var body: some View {
        if let lesson = store.lesson(lessonID), let attempt = lesson.attempts.first(where: { $0.id == attemptID }) {
            ScrollView {
                QaidaAttemptSummary(lesson: lesson, attempt: attempt)
                    .padding()
                    .readableWidth()
                if attempt.hasRecordings {
                    Button("Delete Recordings of This Attempt", role: .destructive) { confirmDelete = true }
                        .font(.subheadline)
                        .padding(.bottom, 24)
                }
            }
            .dauraScreen()
            .navigationTitle(attempt.kind == .full ? "Attempt \(lesson.number(of: attempt))" : "Missed ones")
            .navigationBarTitleDisplayMode(.inline)
            .confirmationDialog("Delete these recordings?", isPresented: $confirmDelete, titleVisibility: .visible) {
                Button("Delete Recordings", role: .destructive) { store.deleteRecordings(of: attemptID, in: lessonID) }
            } message: {
                Text("The score and results stay.")
            }
        } else {
            ContentUnavailableView("Attempt not found", systemImage: "questionmark")
        }
    }
}

/// How an attempt went: the score against the minimum, every item in its colour, and sharing.
struct QaidaAttemptSummary: View {
    let lesson: QaidaLessonPlan
    let attempt: QaidaAttempt
    @State private var clips = QaidaClipPlayer()
    @State private var sharing: [URL] = []
    @State private var preparing: String?
    @State private var failed = false

    private var report: QaidaLessonReport { QaidaLessonReport(lesson: lesson, attempt: attempt) }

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
            shareButtons
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(padding: 18)
        .sheet(isPresented: Binding(get: { !sharing.isEmpty }, set: { if !$0 { sharing = [] } })) {
            ShareSheet(items: sharing).ignoresSafeArea()
        }
        .alert("Could not prepare it", isPresented: $failed) { Button("OK", role: .cancel) {} }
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
                    Text(attempt.kind == .missed ? "Missed ones done" : report.passed ? "Passed" : "Not yet")
                        .font(.title3.weight(.bold))
                        .foregroundStyle(Palette.ink)
                    if report.stars > 0 { QaidaStars(count: report.stars) }
                }
                Text("Minimum \(QaidaLessonReport.percent(lesson.minimum)) · \(QaidaLessonReport.duration(attempt.seconds))")
                    .font(.subheadline)
                    .foregroundStyle(Palette.muted)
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

    private var shareButtons: some View {
        HStack(spacing: 14) {
            shareButton("Share Report", symbol: "square.and.arrow.up", id: "report") {
                try await QaidaLessonExporter.reportFile(report)
            }
            if attempt.hasRecordings {
                Menu {
                    Button("Child’s Tries") { share("audio") { try await QaidaLessonExporter.audioFile(report, teacherFirst: false) } }
                    Button("Teacher, Then Child") { share("audio") { try await QaidaLessonExporter.audioFile(report, teacherFirst: true) } }
                } label: {
                    circle(symbol: "waveform", busy: preparing == "audio")
                }
                .disabled(preparing != nil)
                .accessibilityLabel("Share audio")
            }
        }
        .frame(maxWidth: .infinity)
    }

    private func shareButton(_ title: String, symbol: String, id: String, make: @escaping () async throws -> URL) -> some View {
        Button { share(id, make) } label: { circle(symbol: symbol, busy: preparing == id) }
            .buttonStyle(.plain)
            .disabled(preparing != nil)
            .accessibilityLabel(title)
    }

    private func circle(symbol: String, busy: Bool) -> some View {
        Group {
            if busy { ProgressView().controlSize(.small) } else { Image(systemName: symbol) }
        }
        .font(.title3.weight(.semibold))
        .foregroundStyle(Palette.green)
        .frame(width: 52, height: 52)
        .background(Palette.green.opacity(0.12), in: Circle())
    }

    private func share(_ id: String, _ make: @escaping () async throws -> URL) {
        clips.stop()
        preparing = id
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

    init(lesson: QaidaLessonPlan, kind: QaidaAttempt.Kind) {
        self.lesson = lesson
        _runner = State(initialValue: QaidaLessonRunner(lesson: lesson, kind: kind))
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
                        if runner.phase == .finished || runner.results.isEmpty && !runner.running {
                            close()
                        } else {
                            runner.pause()
                            confirmStop = true
                        }
                    }
                }
            }
            .confirmationDialog("Stop the lesson?", isPresented: $confirmStop, titleVisibility: .visible) {
                Button("Stop Without Saving", role: .destructive) { close() }
                Button("Keep Practising", role: .cancel) {}
            } message: {
                Text("This attempt is only saved once every item has been practised.")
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

    @ViewBuilder
    private var practice: some View {
        let total = runner.items.count
        VStack(spacing: 6) {
            ProgressView(value: Double(min(runner.index, total)), total: Double(max(total, 1))).tint(Palette.gold)
            HStack {
                Text("\(min(runner.index + 1, total)) of \(total)")
                Spacer()
                if runner.kind == .missed { Text("Missed ones") }
                if lesson.tries > 1, runner.running { Text("Try \(min(runner.tryNumber + 1, lesson.tries)) of \(lesson.tries)") }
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
        case .ready: runner.items.isEmpty ? "Nothing to practise" : "Press Start. Listen, then recite."
        case .playing: "Listen…"
        case .listening: "Now you try"
        case .checking: "Checking…"
        case .verdict(let result):
            switch result {
            case .right: "Well done"
            case .close: runner.tryNumber < lesson.tries ? "Nearly! Listen once more" : "Nearly!"
            case .missed: runner.tryNumber < lesson.tries ? "Listen again, then try" : "Let’s go on, and come back to it later"
            case .skipped: runner.tryNumber < lesson.tries ? "I didn’t hear anything. Listen, then try" : "Let’s go on"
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
        if attempt.kind == .full, QaidaLessonReport(lesson: saved, attempt: attempt).passed {
            VStack(spacing: 8) {
                QaidaStars(count: QaidaLessonPlan.stars(attempt.score, minimum: saved.minimum), size: 34)
                Text("Lesson passed!").font(.title2.weight(.bold)).foregroundStyle(Palette.green)
            }
            .padding(.top, 8)
        }
        QaidaAttemptSummary(lesson: saved, attempt: attempt)
        if !saved.missed.isEmpty {
            Button {
                runner = QaidaLessonRunner(lesson: saved, kind: .missed)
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
