import SwiftUI

/// A child's way through the whole Qaida, from the first lesson to the last.
struct QaidaTrackView: View {
    var act: (QaidaTrackList.Action, QaidaLesson) -> Void
    @State private var store = QaidaLessonStore.shared

    var body: some View {
        let progress = store.progress
        ScrollViewReader { proxy in
            ScrollView {
                VStack(spacing: 24) {
                    header(progress)
                    QaidaTrackList(lessons: QaidaBook.lessons, progress: progress, act: act)
                    Text("A lesson is complete once \(Int(QaidaProgress.enough * 100))% of it has been recited right. A few lessons have lines too long to check: mark those complete from the ••• menu.")
                        .font(.footnote)
                        .foregroundStyle(Palette.muted)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(16)
            }
            .onAppear {
                // Far along, open where the child is.
                if let current = progress.current, current.number > 5 { proxy.scrollTo(current.number, anchor: .center) }
            }
        }
        .dauraScreen()
        .navigationTitle(ChildStore.shared.child.map { "\($0.firstName)’s Track" } ?? "My Track")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func header(_ progress: QaidaProgress) -> some View {
        let done = progress.doneCount, total = QaidaBook.lessons.count
        let share = Double(done) / Double(total)
        return VStack(spacing: 18) {
            HStack(spacing: 18) {
                ZStack {
                    Circle().stroke(Palette.green.opacity(0.15), lineWidth: 9)
                    Circle().trim(from: 0, to: share)
                        .stroke(Palette.green, style: StrokeStyle(lineWidth: 9, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                    if done == total {
                        Image(systemName: "star.fill").font(.title).foregroundStyle(Palette.gold)
                    } else {
                        Text(QaidaLessonReport.percent(share)).font(.title3.weight(.bold).monospacedDigit()).foregroundStyle(Palette.ink)
                    }
                }
                .frame(width: 88, height: 88)
                VStack(alignment: .leading, spacing: 4) {
                    if let current = progress.current {
                        Text("Lesson \(current.number) of \(total)").font(.title3.weight(.bold)).foregroundStyle(Palette.ink)
                        Text(current.english).font(.subheadline).foregroundStyle(Palette.muted)
                        Text(current.arabic).arabicFont(size: 20).foregroundStyle(Palette.goldDeep)
                    } else {
                        Text("Qaida complete!").font(.title3.weight(.bold)).foregroundStyle(Palette.green)
                        Text("Every lesson, from start to end.").font(.subheadline).foregroundStyle(Palette.muted)
                    }
                }
                Spacer(minLength: 0)
            }
            Divider()
            HStack(alignment: .top, spacing: 0) {
                fact("\(done)", "completed")
                fact("\(progress.days)", progress.days == 1 ? "day practised" : "days practised")
                fact(QaidaLessonReport.duration(progress.seconds), "in all")
                fact(progress.started?.formatted(.dateTime.day().month(.abbreviated)) ?? "–", "started")
            }
        }
        .card(padding: 18)
    }

    private func fact(_ value: String, _ label: String) -> some View {
        VStack(spacing: 3) {
            Text(value).font(.subheadline.weight(.bold).monospacedDigit()).foregroundStyle(Palette.ink)
            Text(label).font(.caption).foregroundStyle(Palette.muted)
        }
        .lineLimit(1)
        .minimumScaleFactor(0.7)
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }
}

/// Book lessons along a line: completed, the one being learnt, and those to come.
struct QaidaTrackList: View {
    enum Action {
        case open, practise
        case mark(Bool)
    }

    let lessons: [QaidaLesson]
    let progress: QaidaProgress
    var act: (Action, QaidaLesson) -> Void

    var body: some View {
        VStack(spacing: 0) {
            ForEach(lessons) { lesson in
                row(lesson).id(lesson.number)
            }
        }
        .card(padding: 14)
    }

    private func row(_ lesson: QaidaLesson) -> some View {
        let date = progress.completed[lesson.number]
        let done = progress.isDone(lesson.number)
        let current = progress.current?.number == lesson.number
        let items = QaidaBook.items[lesson.number] ?? []
        let learnt = progress.learnt(in: items)
        return HStack(alignment: .top, spacing: 14) {
            VStack(spacing: 0) {
                ZStack {
                    Circle().fill(done ? Palette.green : current ? Palette.gold : Palette.card)
                    if !done, !current { Circle().strokeBorder(Palette.line, lineWidth: 2) }
                    if done {
                        Image(systemName: "checkmark").font(.subheadline.weight(.bold)).foregroundStyle(Palette.card)
                    } else {
                        Text("\(lesson.number)")
                            .font(.subheadline.weight(.bold).monospacedDigit())
                            .foregroundStyle(current ? Palette.card : Palette.muted)
                    }
                }
                .frame(width: 38, height: 38)
                if lesson.id != lessons.last?.id {
                    Rectangle().fill(done ? Palette.green : Palette.line).frame(width: 3).frame(maxHeight: .infinity)
                }
            }
            Button { act(.open, lesson) } label: {
                VStack(alignment: .leading, spacing: 5) {
                    HStack(alignment: .firstTextBaseline) {
                        Text(lesson.english).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink)
                        Spacer(minLength: 8)
                        Text(lesson.arabic).arabicFont(size: 16).foregroundStyle(Palette.goldDeep).lineLimit(1)
                    }
                    if learnt > 0, !done {
                        ProgressView(value: Double(learnt), total: Double(items.count)).tint(current ? Palette.gold : Palette.green)
                    }
                    Text(detail(lesson, done: done, date: date, learnt: learnt, of: items.count))
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(done ? Palette.green : Palette.muted)
                }
                .padding(.top, 6)
                .padding(.bottom, 18)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityElement(children: .combine)
            Menu {
                Button { act(.open, lesson) } label: { Label("Open Page \(lesson.page)", systemImage: "book") }
                if !items.isEmpty { Button { act(.practise, lesson) } label: { Label("Practise", systemImage: "mic") } }
                if !Family.canPlan {
                    // Marking by hand is a parent's.
                } else if !done {
                    Button { act(.mark(true), lesson) } label: { Label("Mark as Complete", systemImage: "checkmark.circle") }
                } else if QaidaLessonStore.shared.track.marked[lesson.number] != nil {
                    Button { act(.mark(false), lesson) } label: { Label("Undo Mark as Complete", systemImage: "arrow.uturn.backward") }
                }
            } label: {
                Image(systemName: "ellipsis")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Palette.muted)
                    .frame(width: 32, height: 40)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("Options for \(lesson.english)")
        }
        .fixedSize(horizontal: false, vertical: true)
    }

    private func detail(_ lesson: QaidaLesson, done: Bool, date: Date?, learnt: Int, of count: Int) -> String {
        if let date { return "Completed \(date.formatted(.dateTime.day().month(.abbreviated).year()))" }
        if done { return "Known before" }
        if learnt > 0 { return "Page \(lesson.page) · \(learnt) of \(count) learnt" }
        return "Page \(lesson.page)"
    }
}

/// The 27 lessons as one bar: green when completed, gold for the one being learnt.
struct QaidaTrackBar: View {
    let progress: QaidaProgress

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline) {
                Text(progress.current.map { "Lesson \($0.number) of 27" } ?? "Qaida complete!")
                    .font(.headline)
                    .foregroundStyle(Palette.ink)
                Spacer()
                Text("\(progress.doneCount) completed").font(.subheadline).foregroundStyle(Palette.muted)
                Image(systemName: "chevron.right").font(.caption.weight(.bold)).foregroundStyle(Palette.muted)
            }
            HStack(spacing: 2) {
                ForEach(QaidaBook.lessons) { lesson in
                    Capsule()
                        .fill(progress.isDone(lesson.number) ? Palette.green
                            : progress.current?.number == lesson.number ? Palette.gold : Palette.line)
                        .frame(height: 8)
                }
            }
            .accessibilityHidden(true)
        }
    }
}
