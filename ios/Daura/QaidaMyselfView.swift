import SwiftUI

// The "Myself" tab of the Qaida: where the reader is in the book, and a card for each child.

/// Quick play as the main thing on the screen: the page to go on with, and how far through the book it is.
struct QaidaContinueCard: View {
    let page: Int
    /// How many items need another try; 0 hides the button.
    let weak: Int
    let canPractise: Bool
    var open: () -> Void
    var listen: () -> Void
    var practise: () -> Void
    var improve: () -> Void

    var body: some View {
        let lesson = QaidaBook.lessons.last { $0.page <= page }
        VStack(alignment: .leading, spacing: 18) {
            Button(action: open) {
                HStack(spacing: 16) {
                    QaidaThumbnail(page: page)
                        .scaleEffect(1.3)
                        .frame(width: 58, height: 82)
                        .shadow(color: .black.opacity(0.25), radius: 8, y: 4)
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Quick play").font(.caption.weight(.bold)).textCase(.uppercase).foregroundStyle(.white.opacity(0.75))
                        Text(lesson?.english ?? "Noorani Qaida").font(.title2.weight(.bold)).lineLimit(2)
                        if let lesson { Text(lesson.arabic).arabicFont(size: 22).lineLimit(1).minimumScaleFactor(0.7).foregroundStyle(.white.opacity(0.9)) }
                    }
                    .multilineTextAlignment(.leading)
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.white.opacity(0.6))
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityElement(children: .combine)
            .accessibilityHint("Opens the page")
            HStack(spacing: 12) {
                ProgressView(value: Double(page), total: 39).tint(.white)
                Text("Page \(page) of 39").font(.caption.weight(.medium).monospacedDigit()).foregroundStyle(.white.opacity(0.85))
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("Page \(page) of 39")
            HStack(spacing: 10) {
                button("Listen", symbol: "speaker.wave.2.fill", filled: true, action: listen)
                button("Practise", symbol: "mic.fill", filled: false, action: practise).disabled(!canPractise)
                if weak > 0 {
                    button("Improve \(weak)", symbol: "target", filled: false, action: improve)
                        .accessibilityLabel("Practise \(weak) letters to improve")
                }
            }
        }
        .foregroundStyle(.white)
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            RoundedRectangle(cornerRadius: 26, style: .continuous)
                .fill(LinearGradient(colors: [Color(red: 0.122, green: 0.392, blue: 0.220), Palette.greenDeep], startPoint: .topLeading, endPoint: .bottomTrailing))
                .overlay(alignment: .topTrailing) {
                    GeometricPattern().stroke(.white.opacity(0.09), lineWidth: 1).frame(width: 240, height: 240).offset(x: 60, y: -50)
                }
                .clipShape(RoundedRectangle(cornerRadius: 26, style: .continuous))
        }
    }

    private func button(_ title: String, symbol: String, filled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 6) { Image(systemName: symbol); Text(title) }
                .font(.subheadline.weight(.semibold))
                .lineLimit(1)
                .minimumScaleFactor(0.75)
                .padding(.horizontal, 8)
                .foregroundStyle(filled ? Palette.greenDeep : .white)
                .frame(maxWidth: .infinity, minHeight: 48)
                .background(filled ? AnyShapeStyle(.white) : AnyShapeStyle(.white.opacity(0.16)), in: Capsule())
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}

/// How the children are doing: a card each, two beside each other where there is room.
struct QaidaFamily: View {
    let wide: Bool
    var open: (Child) -> Void
    var start: (QaidaLessonPlan) -> Void
    var plan: (Child) -> Void

    var body: some View {
        let store = QaidaLessonStore.shared
        let all = ChildStore.shared.children(in: .qaida).map { ($0, store.progress(of: $0)) }
        let practised = all.count { ($0.1.week.last?.seconds ?? 0) > 0 }
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .firstTextBaseline) {
                SectionTitle(title: "Children")
                Text("\(practised) of \(all.count) practised today")
                    .font(.subheadline.monospacedDigit())
                    .foregroundStyle(practised == all.count ? Palette.green : Palette.muted)
                    .layoutPriority(1)
            }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 14, alignment: .top), count: wide && all.count > 1 ? 2 : 1), spacing: 14) {
                ForEach(all, id: \.0.id) { child, progress in
                    QaidaChildCard(child: child, progress: progress, today: store.today(for: child.id),
                                   open: { open(child) }, start: start, plan: { plan(child) })
                }
            }
        }
    }
}

/// One child: how much of the book is done, the last seven days, and what to do next.
private struct QaidaChildCard: View {
    let child: Child
    let progress: QaidaProgress
    let today: QaidaToday
    var open: () -> Void
    var start: (QaidaLessonPlan) -> Void
    var plan: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Button(action: open) {
                HStack(spacing: 14) {
                    ring
                    VStack(alignment: .leading, spacing: 3) {
                        HStack(spacing: 8) {
                            Text(child.firstName).font(.headline).foregroundStyle(Palette.ink).lineLimit(1)
                            if progress.streak > 1 {
                                HStack(spacing: 2) { Image(systemName: "flame.fill"); Text("\(progress.streak)") }
                                    .font(.caption.weight(.bold).monospacedDigit())
                                    .foregroundStyle(.orange)
                                    .accessibilityElement(children: .ignore)
                                    .accessibilityLabel("\(progress.streak) days in a row")
                            }
                        }
                        Text(progress.current.map { "Lesson \($0.number) of 27 · \($0.english)" } ?? "Qaida complete!")
                            .font(.subheadline)
                            .foregroundStyle(Palette.muted)
                            .lineLimit(1)
                    }
                    Spacer(minLength: 0)
                    Chevron()
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityElement(children: .combine)
            .accessibilityHint("Opens \(child.firstName)’s Qaida")
            Divider()
            HStack(spacing: 10) {
                week
                Spacer(minLength: 0)
                next
            }
            .frame(minHeight: 44)
        }
        .card()
    }

    private var ring: some View {
        let done = Double(progress.doneCount) / Double(QaidaBook.lessons.count)
        return ZStack {
            Circle().stroke(Palette.line, lineWidth: 4)
            Circle().trim(from: 0, to: done)
                .stroke(Palette.green, style: StrokeStyle(lineWidth: 4, lineCap: .round))
                .rotationEffect(.degrees(-90))
            ChildIcon(child: child, size: 42)
        }
        .frame(width: 56, height: 56)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(progress.doneCount) of 27 lessons completed")
    }

    /// The last seven days, today last.
    private var week: some View {
        HStack(spacing: 5) {
            ForEach(progress.week, id: \.day) { day in
                let isToday = Calendar.current.isDateInToday(day.day)
                VStack(spacing: 4) {
                    Circle().fill(day.seconds > 0 ? Palette.green : Palette.line)
                        .overlay { if isToday, day.seconds == 0 { Circle().strokeBorder(Palette.gold, lineWidth: 1.5) } }
                        .frame(width: 11, height: 11)
                    Text(day.day.formatted(.dateTime.weekday(.narrow)))
                        .font(.system(size: 10, weight: isToday ? .bold : .regular))
                        .foregroundStyle(isToday ? Palette.ink : Palette.muted)
                }
                .frame(width: 15)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Practised on \(progress.week.count { $0.seconds > 0 }) of the last 7 days")
    }

    @ViewBuilder
    private var next: some View {
        switch today {
        case .lesson(let lesson, let late):
            button(lesson.unfinished != nil ? "Continue" : late > 0 ? "Catch up" : "Start today’s", symbol: "play.fill", filled: true) { start(lesson) }
        case .done:
            Label("Done today", systemImage: "checkmark.circle.fill").font(.subheadline.weight(.semibold)).foregroundStyle(Palette.green).lineLimit(1)
        case .free(let next):
            Text("Next \(QaidaPlanDate.name(next.due))").font(.subheadline).foregroundStyle(Palette.muted).lineLimit(1)
        case .nothing:
            button("Plan", symbol: "calendar.badge.plus", filled: false, action: plan)
        }
    }

    private func button(_ title: String, symbol: String, filled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 5) { Image(systemName: symbol); Text(title) }
                .font(.subheadline.weight(.semibold))
                .lineLimit(1)
                .minimumScaleFactor(0.8)
                .foregroundStyle(filled ? .white : Palette.goldDeep)
                .padding(.horizontal, 14)
                .frame(minHeight: 36)
                .background(filled ? Color(red: 0.122, green: 0.392, blue: 0.220) : Palette.gold.opacity(0.15), in: Capsule())
                .padding(.vertical, 4)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(filled ? "Start \(child.firstName)’s lesson" : "Plan lessons for \(child.firstName)")
    }
}
