import AVKit
import SwiftUI

// Quizzes in the Qur'an, for Nazra and Hifz: a parent sets what is covered, the app picks from it at random, and
// the child answers without help. Each question is kept as a lesson of its own, with its result and recording.

struct QuranQuiz: Codable, Hashable, Identifiable {
    /// How what it covers was chosen.
    enum Scope: String, Codable, CaseIterable {
        case surah, surahs, parah
        var title: String { self == .surah ? "Ayat" : self == .surahs ? "Surahs" : "Parah" }
    }

    /// One question: the lesson that holds it, and its words.
    struct Part: Codable, Hashable {
        var lesson: UUID
        var words: Int
    }

    /// The quiz taken once, to its end.
    struct Take: Codable, Hashable, Identifiable {
        var id = UUID()
        var date = Date()
        var seconds = 0.0
        var parts: [Part]
    }

    var id = UUID()
    var created = Date()
    var practice = QuranPractice.nazra
    /// The child's name, kept with the quiz so it stays readable if the child is removed from the list.
    var child = ""
    var childID: UUID?
    var scope = Scope.surah
    /// What it covers: the first and last ayah, by their place in the Qur'an from 0.
    var from: Int
    var to: Int
    /// A second stretch it covers, first and last ayah: in Hifz the learnt part of a surah whose rest is not learnt yet.
    var also: [Int]?
    /// What it covers in words, such as "Al-Mulk · Ayat 1–10" or "Parah 30".
    var name: String
    /// How many ayat are asked at least.
    var ask = 5
    /// The score that passes, 0...1.
    var minimum = 0.7
    /// How many more times it may be taken after a quiz that did not pass, 1...3.
    var retries = 2
    /// Whether the child has to be filmed on the front camera.
    var camera = true
    /// The day it is due, at noon.
    var due: Date?
    var tajweed = false
    var reciter = 12
    /// In Hifz, how many ayat the child goes on for after the one recited to them.
    var carry = 3
    var takes: [Take] = []

    /// Such as "Asks 5 ayat at random · pass at 70% · 2 retries · camera".
    var summary: String {
        "Asks \(ask) \(ask == 1 ? "ayah" : "ayat") at random · pass at \(QaidaLessonReport.percent(minimum)) · \(retries) \(retries == 1 ? "retry" : "retries")\(camera ? " · camera" : "")"
    }
}

// MARK: - The list

/// A child's quizzes in Nazra or Hifz, under their lessons.
struct QuranQuizSection: View {
    let practice: QuranPractice
    let child: Child?
    @State private var store = QuranLessonStore.shared
    /// Also set by the screen's menu.
    @Binding var making: Bool
    @State private var opened: UUID?
    @State private var taking: QuranQuiz?

    var body: some View {
        let quizzes = store.quizzes(practice, of: child?.id).sorted { $0.created > $1.created }
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .firstTextBaseline) {
                SectionTitle(title: "Quizzes")
                Button { making = true } label: { Label("New", systemImage: "plus").font(.subheadline.weight(.semibold)) }
                    .tint(Palette.goldDeep)
                    .accessibilityLabel("Make a quiz")
                    .parentOnly()
            }
            if quizzes.isEmpty {
                Text(practice == .hifz ? "A quiz recites an ayah picked at random, and \(child?.firstName ?? "the student") goes on from there by heart for some ayat, before another place is picked."
                     : "A quiz picks a place at random, for \(child?.firstName ?? "the student") to read some ayat in a row without the reciter, before another place is picked.")
                    .font(.subheadline)
                    .foregroundStyle(Palette.muted)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .card()
            } else {
                VStack(spacing: 0) {
                    ForEach(quizzes) { quiz in
                        if quiz.id != quizzes.first?.id { Divider().padding(.leading, 62) }
                        row(quiz)
                    }
                }
                .card(padding: 12)
            }
        }
        .navigationDestination(item: $opened) { QuranQuizDetailView(id: $0) }
        .fullScreenCover(item: $taking) { QuranQuizPractice(quiz: $0) }
        .sheet(isPresented: $making) {
            QuranQuizEditor(practice: practice, child: child) { made in
                store.save(made)
                opened = made.id
            }
        }
    }

    private func row(_ quiz: QuranQuiz) -> some View {
        let best = store.best(quiz), passed = store.passed(quiz), left = store.left(quiz)
        let late = !passed && (quiz.due.map { Calendar.current.startOfDay(for: $0) < Calendar.current.startOfDay(for: .now) } ?? false)
        let color = passed ? Palette.green : best == nil ? Palette.goldDeep : PracticeSummaryCard.color(best ?? 0)
        return HStack(spacing: 12) {
            Button { opened = quiz.id } label: {
                HStack(spacing: 14) {
                    ZStack {
                        Circle().stroke(color.opacity(0.16), lineWidth: 5)
                        Circle().trim(from: 0, to: best ?? 0).stroke(color, style: StrokeStyle(lineWidth: 5, lineCap: .round)).rotationEffect(.degrees(-90))
                        if let best {
                            Text(QaidaLessonReport.percent(best)).font(.caption2.weight(.bold).monospacedDigit()).foregroundStyle(color)
                        } else {
                            Image(systemName: "checklist").font(.subheadline.weight(.semibold)).foregroundStyle(color)
                        }
                    }
                    .frame(width: 48, height: 48)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(quiz.name).font(.headline).foregroundStyle(Palette.ink).lineLimit(2)
                        Text(passed ? "Passed" : left == 0 ? "Not passed · no retries left"
                             : quiz.takes.isEmpty ? "Not started · pass at \(QaidaLessonReport.percent(quiz.minimum))" : "\(left) \(left == 1 ? "retry" : "retries") left")
                            .font(.subheadline).foregroundStyle(passed ? Palette.green : Palette.muted).lineLimit(1)
                        if let due = quiz.due, !passed {
                            Text("\(late ? "Was due" : "Due") \(due.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated)))")
                                .font(.caption.weight(late ? .semibold : .regular)).foregroundStyle(late ? .red : Palette.muted)
                        }
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityElement(children: .combine)
            Button { if left > 0 { taking = quiz } else { opened = quiz.id } } label: {
                Image(systemName: left > 0 ? "play.fill" : "chevron.right")
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(left > 0 ? .white : Palette.goldDeep)
                    .frame(width: 44, height: 44)
                    .background(left > 0 ? Palette.gold : Palette.gold.opacity(0.15), in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(left > 0 ? "Take the quiz on \(quiz.name)" : "Open the quiz on \(quiz.name)")
        }
        .padding(.vertical, 10)
    }
}

// MARK: - Setting one up

struct QuranQuizEditor: View {
    let practice: QuranPractice
    let child: Child?
    var onSave: (QuranQuiz) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var store = QuranLessonStore.shared
    @State private var scope = QuranQuiz.Scope.surah
    @State private var surah = 1
    @State private var fromAyah = 1
    @State private var toAyah = 7
    @State private var fromSurah = 78
    @State private var toSurah = 114
    @State private var fromParah = 30
    @State private var toParah = 30
    @State private var ask = 5
    @State private var minimum = 0.7
    @State private var retries = 2
    @State private var camera = true
    @State private var due: Date?
    @State private var tajweed = false
    @State private var carry = 3
    @State private var placed = false

    private var text: MushafText? { MushafModel.shared.text }
    private var chapters: [MushafChapter] { text?.chapters ?? [] }
    private func count(_ surah: Int) -> Int { chapters.first { $0.id == surah }?.ayahs ?? 1 }
    private func name(_ surah: Int) -> String { chapters.first { $0.id == surah }?.name ?? "Surah \(surah)" }

    /// What it covers: the first and last ayah by their place in the Qur'an, and what to call it.
    private var covered: (from: Int, to: Int, name: String)? {
        guard let text, let lines = store.lines(.nazra) else { return nil }
        switch scope {
        case .surah:
            let a = min(fromAyah, toAyah), b = min(max(fromAyah, toAyah), count(surah))
            return (lines.place(surah: surah, ayah: a), lines.place(surah: surah, ayah: b),
                    a == 1 && b == count(surah) ? name(surah) : "\(name(surah)) · \(a == b ? "Ayah \(a)" : "Ayat \(a)–\(b)")")
        case .surahs:
            let a = min(fromSurah, toSurah), b = max(fromSurah, toSurah)
            return (lines.place(surah: a, ayah: 1), lines.place(surah: b, ayah: count(b)), a == b ? name(a) : "\(name(a)) – \(name(b))")
        case .parah:
            let a = min(fromParah, toParah), b = max(fromParah, toParah)
            func start(_ parah: Int) -> Int? { text.juz.first { $0.juz == parah }.map { lines.place(surah: $0.surah, ayah: $0.ayah) } }
            guard let first = start(a) else { return nil }
            let last = b >= 30 ? lines.count - 1 : (start(b + 1) ?? lines.count) - 1
            return (first, last, a == b ? "Parah \(a)" : "Parah \(a)–\(b)")
        }
    }

    private var size: Int { covered.map { $0.to - $0.from + 1 } ?? 0 }

    var body: some View {
        NavigationStack {
            Form {
                if let child {
                    Section {
                        HStack(spacing: 12) {
                            ChildIcon(child: child)
                            Text(child.name).foregroundStyle(Palette.ink)
                        }
                    }
                }
                Section {
                    Picker("Covers", selection: $scope) {
                        ForEach(QuranQuiz.Scope.allCases, id: \.self) { Text($0.title).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    switch scope {
                    case .surah:
                        Picker("Surah", selection: $surah) {
                            ForEach(chapters) { Text("\($0.id). \($0.name)").tag($0.id) }
                        }
                        Stepper(value: $fromAyah, in: 1...max(1, count(surah))) { LabeledContent("From ayah") { Text("\(fromAyah)").monospacedDigit() } }
                        Stepper(value: $toAyah, in: 1...max(1, count(surah))) { LabeledContent("To ayah") { Text("\(toAyah)").monospacedDigit() } }
                    case .surahs:
                        Picker("From", selection: $fromSurah) { ForEach(chapters) { Text("\($0.id). \($0.name)").tag($0.id) } }
                        Picker("To", selection: $toSurah) { ForEach(chapters) { Text("\($0.id). \($0.name)").tag($0.id) } }
                    case .parah:
                        Picker("From", selection: $fromParah) { ForEach(1...30, id: \.self) { Text("Parah \($0)").tag($0) } }
                        Picker("To", selection: $toParah) { ForEach(1...30, id: \.self) { Text("Parah \($0)").tag($0) } }
                    }
                } header: {
                    Text("What it covers")
                } footer: {
                    Text(covered.map { "\($0.name): \(size) \(size == 1 ? "ayah" : "ayat") to pick from." } ?? "Loading the Qur’an…")
                }
                Section {
                    Stepper(value: $ask, in: 1...max(1, min(50, size))) {
                        LabeledContent("Ask at least") { Text("\(min(ask, max(1, size))) \(ask == 1 ? "ayah" : "ayat")").monospacedDigit().foregroundStyle(Palette.goldDeep) }
                    }
                    Stepper(value: $carry, in: 1...30) {
                        LabeledContent("In a row") { Text("\(carry) \(carry == 1 ? "ayah" : "ayat")").monospacedDigit().foregroundStyle(Palette.goldDeep) }
                    }
                    Stepper(value: Binding { Int((minimum * 100).rounded()) } set: { minimum = Double($0) / 100 }, in: 40...100, step: 5) {
                        LabeledContent("Passing marks") { Text(QaidaLessonReport.percent(minimum)).monospacedDigit().foregroundStyle(Palette.goldDeep) }
                    }
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Allowed retries")
                        Picker("Allowed retries", selection: $retries) { ForEach(1...3, id: \.self) { Text("\($0)").tag($0) } }
                            .pickerStyle(.segmented)
                        Text("How many more times the quiz may be taken if it is not passed. The best one counts.").font(.caption).foregroundStyle(Palette.muted)
                    }
                    .padding(.vertical, 4)
                    Picker("Checking", selection: $tajweed) {
                        Text("Basic").tag(false)
                        Text("Tajweed").tag(true)
                    }
                    Toggle(isOn: $camera) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("Require camera")
                            Text("\(child?.firstName ?? "The student") is filmed on the front camera while answering. The quiz does not start without it.")
                                .font(.caption).foregroundStyle(Palette.muted)
                        }
                    }
                    .tint(Palette.green)
                } header: {
                    Text("Quiz")
                } footer: {
                    Text(practice == .hifz
                         ? "A place is picked at random: its ayah is shown and recited, and \(child?.firstName ?? "the student") goes on from memory for that many ayat in a row. Then another place is picked, until enough ayat have been asked."
                         : "A place is picked at random, and that many ayat in a row are read from the page without the reciter. Then another place is picked, until enough ayat have been asked.")
                }
                Section {
                    Toggle("Due date", isOn: Binding { due != nil } set: { due = $0 ? QaidaLessonStore.noon(.now) : nil }).tint(Palette.green)
                    if let day = due {
                        DatePicker("Day", selection: Binding { day } set: { due = QaidaLessonStore.noon($0) }, in: Date()..., displayedComponents: .date)
                    }
                }
            }
            .navigationTitle("New Quiz")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Make") {
                        guard let covered else { return }
                        var quiz = QuranQuiz(practice: practice, child: child?.name ?? "", childID: child?.id, scope: scope,
                                             from: covered.from, to: covered.to, name: covered.name)
                        (quiz.ask, quiz.minimum, quiz.retries, quiz.camera) = (min(ask, max(1, size)), minimum, retries, camera)
                        (quiz.due, quiz.tajweed, quiz.carry) = (due, tajweed, carry)
                        // Asked for now, with a parent at hand, and not when the child starts.
                        if camera { Task { _ = await QaidaCamera.request() } }
                        onSave(quiz)
                        dismiss()
                    }
                    // In Hifz there has to be an ayah to go on to.
                    .disabled(covered == nil || size < (practice == .hifz ? 2 : 1))
                }
            }
            .task {
                await store.prepare()
                guard !placed, let lines = store.lines(practice) else { return }
                placed = true
                // Hifz is listened to for longer before the place changes.
                if practice == .hifz { (carry, ask) = (10, 10) }
                // Where the child is: the surah they are in, as far as they have come.
                let place = store.position(practice, of: child?.id)
                surah = lines.surahs[min(place, lines.count - 1)]
                fromAyah = 1
                toAyah = max(1, practice == .hifz ? count(surah) : min(count(surah), lines.ayahs[min(place, lines.count - 1)]))
                if toAyah < 2 { toAyah = count(surah) }
                fromSurah = surah
                toSurah = practice == .hifz ? 114 : surah
                ask = min(ask, max(1, size))
            }
            .onChange(of: surah) {
                fromAyah = 1
                toAyah = count(surah)
            }
        }
        .presentationDetents([.large])
    }
}

// MARK: - One quiz

struct QuranQuizDetailView: View {
    let id: UUID
    @State private var store = QuranLessonStore.shared
    @State private var taking: QuranQuiz?
    @State private var confirmDelete = false
    /// The result asked to be deleted.
    @State private var deleting: UUID?
    @State private var watching: Watched?
    @Environment(\.dismiss) private var dismiss

    /// An answer played back over the whole screen.
    private struct Reviewed: Identifiable {
        let lesson: UUID
        let attempt: UUID
        let number: Int
        var id: UUID { attempt }
    }
    @State private var reviewing: Reviewed?

    private struct Watched: Identifiable {
        let url: URL
        var id: URL { url }
    }

    var body: some View {
        if let quiz = store.quiz(id) {
            content(quiz)
        } else {
            ContentUnavailableView("Quiz deleted", systemImage: "trash")
        }
    }

    private func content(_ quiz: QuranQuiz) -> some View {
        let best = store.best(quiz), passed = store.passed(quiz), left = store.left(quiz)
        return List {
            Section {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(alignment: .firstTextBaseline) {
                        Text(passed ? "Passed" : quiz.takes.isEmpty ? "To do" : left == 0 ? "Not passed" : "In progress")
                            .font(.caption.weight(.bold)).textCase(.uppercase).foregroundStyle(passed ? Palette.green : Palette.goldDeep)
                        Spacer()
                        if passed { QaidaStars(score: best ?? 0) }
                    }
                    Text(quiz.name).font(.title3.weight(.bold)).foregroundStyle(Palette.ink)
                    Text("\(quiz.practice == .hifz ? "Hifz" : "Nazra") quiz · \(quiz.tajweed ? "Tajweed" : "Basic") checking · \(quiz.carry) in a row")
                        .font(.subheadline).foregroundStyle(Palette.ink)
                    Text(quiz.summary).font(.subheadline).foregroundStyle(Palette.muted)
                    if let due = quiz.due {
                        Text("Due \(due.formatted(.dateTime.weekday(.wide).day().month(.abbreviated)))").font(.subheadline).foregroundStyle(Palette.muted)
                    }
                    if let best {
                        Text("Best \(QaidaLessonReport.percent(best))")
                            .font(.subheadline.weight(.semibold).monospacedDigit()).foregroundStyle(PracticeSummaryCard.color(best))
                    }
                }
                .padding(.vertical, 4)
                .accessibilityElement(children: .combine)
                // The best result, the latest of equals, played back: above taking it again.
                let shown = quiz.takes.enumerated().max { (store.score($0.element), $0.offset) < (store.score($1.element), $1.offset) }?.element
                let answers: [Reviewed] = (shown?.parts ?? []).enumerated().compactMap { index, part in
                    guard let answer = store.lesson(part.lesson)?.attempts.last, answer.hasRecordings else { return nil }
                    return Reviewed(lesson: part.lesson, attempt: answer.id, number: index + 1)
                }
                ForEach(answers) { answer in
                    Button { reviewing = answer } label: {
                        Label((shown?.parts.count ?? 1) > 1 ? "Review Question \(answer.number)" : "Review the Recitation", systemImage: "play.rectangle.fill").foregroundStyle(.white)
                            .font(.headline).frame(maxWidth: .infinity).padding(.vertical, 6)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(Palette.green)
                    .listRowSeparator(.hidden)
                    .accessibilityHint("Plays the recording over the whole screen, with the words in their colours")
                }
                Button { taking = quiz } label: {
                    Label(quiz.takes.isEmpty ? "Start Quiz" : "Take the Quiz Again", systemImage: "play.fill")
                        .font(.headline).foregroundStyle(.white).frame(maxWidth: .infinity).padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent)
                .tint(Palette.gold)
                .listRowSeparator(.hidden)
                .disabled(left == 0)
                Text(passed ? "Passed. The quiz is over." : left == 0 ? "Not passed, and no retries are left."
                     : quiz.takes.isEmpty ? "It can be taken \(1 + quiz.retries) times in all." : "\(left) \(left == 1 ? "retry" : "retries") left.")
                    .font(.footnote).foregroundStyle(Palette.muted).frame(maxWidth: .infinity).multilineTextAlignment(.center).listRowSeparator(.hidden)
            }
            ForEach(Array(quiz.takes.enumerated().reversed()), id: \.element.id) { number, take in
                Section {
                    // The only result is shown here whole, and not behind a row for each question.
                    ForEach(Array(take.parts.enumerated()), id: \.offset) { index, part in question(index + 1, part, open: quiz.takes.count == 1) }
                    if !Family.canPlan {
                        EmptyView() // only a parent deletes results
                    } else if quiz.takes.count == 1 {
                        // As the button that deletes an attempt of a lesson, which this stands for.
                        Button(role: .destructive) { deleting = take.id } label: {
                            Label("Delete Quiz Result", systemImage: "trash").font(.body.weight(.semibold)).foregroundStyle(.red)
                                .frame(maxWidth: .infinity).padding(.vertical, 4)
                        }
                        .buttonStyle(.bordered)
                        .tint(.red)
                        .listRowInsets(EdgeInsets(top: 8, leading: 0, bottom: 8, trailing: 0))
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                    } else {
                        Button("Delete This Quiz Result", role: .destructive) { deleting = take.id }
                            .font(.subheadline)
                    }
                } header: {
                    let score = store.score(take)
                    HStack {
                        Text("Quiz \(number + 1) · \(take.date.formatted(.dateTime.day().month(.abbreviated).hour().minute()))")
                        Spacer()
                        Text("\(QaidaLessonReport.percent(score)) · \(score >= quiz.minimum - 0.0001 ? "passed" : "not passed")")
                            .foregroundStyle(score >= quiz.minimum - 0.0001 ? Palette.green : .red)
                    }
                }
            }
            // With one result its own button is enough: once that is gone, the quiz can be deleted.
            if quiz.takes.count != 1, Family.canPlan { Section {
                Button("Delete Quiz", role: .destructive) { confirmDelete = true }
            } footer: {
                Text("Answers and camera recordings are kept on this \(Device.name) only, are left out of backups, and are deleted with the quiz.")
            } }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle(quiz.child.isEmpty ? "Quiz" : quiz.child)
        .navigationBarTitleDisplayMode(.inline)
        .fullScreenCover(item: $taking) { QuranQuizPractice(quiz: $0) }
        .fullScreenCover(item: $reviewing) { QuranAttemptContent(lessonID: $0.lesson, attemptID: $0.attempt, reviewOnly: true) }
        .sheet(item: $watching) { clip in
            VideoPlayer(player: AVPlayer(url: clip.url)).ignoresSafeArea().presentationDetents([.medium, .large])
        }
        .alert("Delete this quiz result?", isPresented: Binding { deleting != nil } set: { if !$0 { deleting = nil } }) {
            Button("Delete Result", role: .destructive) {
                if let deleting { store.deleteTake(deleting, in: quiz.id) }
                deleting = nil
            }
            Button("Cancel", role: .cancel) { deleting = nil }
        } message: {
            Text("Its score, recordings and camera recordings are deleted. The quiz can then be taken again.")
        }
        .alert("Delete this quiz?", isPresented: $confirmDelete) {
            Button("Delete Quiz", role: .destructive) {
                store.deleteQuiz(quiz.id)
                dismiss()
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Its results, recordings and camera recordings are deleted too.")
        }
    }

    @ViewBuilder
    private func question(_ number: Int, _ part: QuranQuiz.Part, open: Bool) -> some View {
        if let lesson = store.lesson(part.lesson) {
            let attempt = lesson.attempts.last
            let right = attempt?.ayat.reduce(0) { $0 + $1.correct } ?? 0
            let clip = attempt.map { QuranQuizPractice.clip(for: $0.id) }.flatMap { FileManager.default.fileExists(atPath: $0.path) ? $0 : nil }
            // The only result is shown whole underneath, which says all of this.
            if attempt == nil || !open { HStack(spacing: 10) {
                if let attempt {
                    NavigationLink {
                        QuranAttemptView(lessonID: lesson.id, attemptID: attempt.id)
                    } label: {
                        label(number, lesson, "\(right) of \(part.words) words right", PracticeSummaryCard.color(Double(right) / Double(max(1, part.words))))
                    }
                } else {
                    label(number, lesson, "Not answered", .red)
                }
                if let clip {
                    Button { watching = Watched(url: clip) } label: {
                        Image(systemName: "video.fill").foregroundStyle(Palette.green).frame(width: 36, height: 36)
                            .background(Palette.green.opacity(0.12), in: Circle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Watch the camera recording of question \(number)")
                }
            } }
            if let attempt, open {
                QuranAttemptContent(lessonID: lesson.id, attemptID: attempt.id, review: false)
                    .listRowInsets(EdgeInsets(top: 8, leading: 0, bottom: 8, trailing: 0))
                    .listRowBackground(Color.clear)
                    .listRowSeparator(.hidden)
            }
        }
    }

    private func label(_ number: Int, _ lesson: QuranLessonPlan, _ result: String, _ color: Color) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text("\(number). \(lesson.surahName) · \(lesson.lead.map { "after ayah \($0)" } ?? lesson.range)")
                .font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink)
            Text(result).font(.caption.weight(.semibold)).foregroundStyle(color)
        }
    }
}

// MARK: - Taking it

/// A quiz over the whole screen: its questions one after the other, filmed when the quiz asks for it.
struct QuranQuizPractice: View {
    let quiz: QuranQuiz
    @State private var store = QuranLessonStore.shared
    @State private var parts: [(lesson: QuranLessonPlan, words: Int)] = []
    @State private var index = 0
    @State private var take: QuranQuiz.Take?
    @State private var problem: String?
    @State private var camera: QaidaCamera?
    @State private var ready = false
    @State private var began = Date()
    /// While the camera recording of the question just answered is being put away.
    @State private var moving = false
    @State private var closed = false
    @Environment(\.dismiss) private var dismiss

    /// Where the camera recording of a question is kept: with the recordings of its answer.
    nonisolated static func clip(for attempt: UUID) -> URL { QuranLessonStore.folder(for: attempt).appendingPathComponent("camera.mp4") }
    nonisolated static func clipStart(for attempt: UUID) -> URL { QuranLessonStore.folder(for: attempt).appendingPathComponent("camera.txt") }

    var body: some View {
        Group {
            if let take {
                result(take)
            } else if let problem {
                blocked(problem)
            } else if ready, parts.indices.contains(index) {
                QuranLessonPractice(run: question(index))
                    .id(index)
                    .overlay(alignment: .topTrailing) { if let camera { lens(camera) } }
            } else {
                ProgressView("Getting the quiz ready…")
            }
        }
        .task { await prepare() }
        .onDisappear {
            closed = true
            if !moving { camera?.stop() }
            // A quiz closed before its end is not kept, and does not use up a turn.
            if take == nil { store.deleteQuestions(parts.map(\.lesson.id)) }
        }
        .interactiveDismissDisabled()
    }

    private func question(_ index: Int) -> NazraLessonRun {
        var run = NazraLessonRun(parts[index].lesson)
        run.quiz = .init(number: index + 1, of: parts.count) { next() }
        return run
    }

    private func prepare() async {
        guard !ready else { return }
        await store.prepare()
        if quiz.camera {
            let lens = QaidaCamera()
            guard await QaidaCamera.request(), await lens.start() else {
                problem = QaidaCamera.front == nil ? "This quiz has to be filmed, and there is no front camera here."
                    : "This quiz has to be filmed. Allow the camera for Daura in Settings, then start again."
                return
            }
            camera = lens
        }
        let made = store.questions(for: quiz)
        guard !made.isEmpty else {
            problem = "The quiz could not be made. Check what it covers."
            return
        }
        for part in made { store.save(part.lesson) }
        parts = made
        began = Date()
        ready = true
        camera?.begin()
    }

    /// The question is answered: its camera recording goes with its answer, and the next one comes.
    private func next() {
        // Once for each question, however often it is asked for.
        guard !moving, take == nil, parts.indices.contains(index) else { return }
        moving = true
        let done = parts[index].lesson.id, last = index + 1 >= parts.count, lens = camera
        // The quiz is kept, or goes on, at once: the camera is not waited for.
        if last {
            let made = QuranQuiz.Take(seconds: Date().timeIntervalSince(began), parts: parts.map { .init(lesson: $0.lesson.id, words: $0.words) })
            store.add(made, to: quiz.id)
            take = made
        } else {
            index += 1
        }
        Task {
            if let clip = await lens?.end() {
                if let attempt = store.lesson(done)?.attempts.last {
                    let place = Self.clip(for: attempt.id)
                    try? FileManager.default.createDirectory(at: place.deletingLastPathComponent(), withIntermediateDirectories: true)
                    try? FileManager.default.removeItem(at: place)
                    try? FileManager.default.moveItem(at: clip.url, to: place)
                    // When its first picture was taken, by the clock, to match the answer's recordings with it.
                    let began = Date().timeIntervalSinceReferenceDate - (CACurrentMediaTime() - clip.start)
                    try? Data(String(began).utf8).write(to: Self.clipStart(for: attempt.id))
                } else {
                    try? FileManager.default.removeItem(at: clip.url)
                }
            }
            if last || closed {
                lens?.stop()
                camera = nil
            } else {
                lens?.begin()
            }
            moving = false
        }
    }

    private func lens(_ camera: QaidaCamera) -> some View {
        QaidaCameraPreview(camera: camera)
            .frame(width: 72, height: 72)
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay { RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(Color.red, lineWidth: 2) }
            .overlay(alignment: .bottomLeading) {
                HStack(spacing: 4) {
                    Circle().fill(Color.red).frame(width: 7, height: 7)
                    Text("REC").font(.system(size: 9, weight: .bold)).foregroundStyle(.white)
                }
                .padding(.horizontal, 5)
                .padding(.vertical, 2)
                .background(.black.opacity(0.55), in: Capsule())
                .padding(4)
            }
            .padding(.trailing, 12)
            .padding(.top, 56)
            .allowsHitTesting(false)
            .accessibilityLabel("Recording video")
    }

    private func blocked(_ reason: String) -> some View {
        VStack(spacing: 16) {
            Image(systemName: "video.slash.fill").font(.system(size: 44)).foregroundStyle(Palette.goldDeep)
            Text(reason).font(.headline).foregroundStyle(Palette.ink).multilineTextAlignment(.center)
            if QaidaCamera.front != nil, quiz.camera, let settings = URL(string: UIApplication.openSettingsURLString) {
                Button("Open Settings") { UIApplication.shared.open(settings) }.buttonStyle(.bordered).tint(Palette.goldDeep)
            }
            Button("Close") { dismiss() }.buttonStyle(.borderedProminent).tint(Palette.green)
        }
        .padding(32)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .dauraScreen()
    }

    private func result(_ take: QuranQuiz.Take) -> some View {
        let score = store.score(take), passed = score >= quiz.minimum - 0.0001
        let left = store.quiz(quiz.id).map(store.left) ?? 0
        return VStack(spacing: 14) {
            Image(systemName: passed ? "checkmark.seal.fill" : "arrow.counterclockwise.circle.fill")
                .font(.system(size: 64)).foregroundStyle(passed ? Palette.green : Palette.goldDeep)
            Text(QaidaLessonReport.percent(score)).font(.system(size: 54, weight: .bold, design: .rounded)).monospacedDigit().foregroundStyle(PracticeSummaryCard.color(score))
            Text("Quiz complete").font(.caption.weight(.bold)).textCase(.uppercase).foregroundStyle(Palette.muted)
            Text(passed ? "Quiz passed. Masha’Allah!" : "Not passed yet").font(.title3.weight(.bold)).foregroundStyle(Palette.ink)
            Text(passed ? "\(QaidaLessonReport.percent(quiz.minimum)) was needed."
                 : "\(QaidaLessonReport.percent(quiz.minimum)) passes. \(left == 0 ? "No retries are left." : "\(left) \(left == 1 ? "retry" : "retries") left.")")
                .font(.subheadline).foregroundStyle(Palette.muted).multilineTextAlignment(.center)
            Button { dismiss() } label: { Text("Done").font(.headline).frame(maxWidth: 280).padding(.vertical, 6) }
                .buttonStyle(.borderedProminent).tint(Palette.green).padding(.top, 8)
        }
        .padding(32)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .dauraScreen()
    }
}
