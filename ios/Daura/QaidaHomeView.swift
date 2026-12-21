import SwiftUI

/// Where the Noorani Qaida opens: quick play, progress, the child's lessons, and the book's own 27 lessons.
struct QaidaHomeView: View {
    @Environment(AppModel.self) private var model
    @State private var store = QaidaLessonStore.shared
    @State private var filter: QaidaLessonPlan.Status?
    @State private var practising: Practice?
    @State private var reading: Reading?
    @State private var opened: UUID?
    @State private var making = false
    @State private var planning = false
    @State private var placing = false
    @State private var showingSetup = false
    @State private var showingTrack = false
    @State private var width: CGFloat = 0

    struct Practice: Identifiable {
        let id = UUID()
        var lesson: QaidaLessonPlan
        var kind = QaidaAttempt.Kind.full
    }

    struct Reading: Hashable {
        var page: Int
        var autoplay = false
    }

    /// The page to go on with; the cover has nothing to play.
    private var page: Int { min(39, max(1, model.qaidaPage)) }

    var body: some View {
        let progress = store.progress
        ScrollView {
            VStack(spacing: 16) {
                if !ChildStore.shared.children.isEmpty { childPicker }
                if simple {
                    VStack(spacing: 24) {
                        if case .nothing = store.today(for: nil) {
                            continueCard(progress)
                        } else {
                            // One main card at a time: today's lesson, once there is one.
                            todayCard
                            schedule
                            quickPlay(progress)
                        }
                        QaidaFamily(wide: width >= 720) { show($0.id) } start: { practising = Practice(lesson: $0) } plan: {
                            show($0.id)
                            planning = true
                        }
                        lessons
                    }
                    .frame(maxWidth: 960)
                } else if width >= 860 {
                    HStack(alignment: .top, spacing: 24) {
                        VStack(spacing: 24) {
                            todayCard
                            schedule
                            if child == nil { quickPlay(progress) } // a child follows the lessons
                            progressCard(progress)
                            lessons
                        }
                        track(progress)
                    }
                } else {
                    VStack(spacing: 24) {
                        todayCard
                        schedule
                        if child == nil { quickPlay(progress) } // a child follows the lessons
                        progressCard(progress)
                        lessons
                        track(progress)
                    }
                    .frame(maxWidth: 680)
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 8)
            .padding(.bottom, 32)
            .frame(maxWidth: .infinity)
        }
        .onGeometryChange(for: CGFloat.self) {
            // The sidebar counts as a safe area even when the screen sits beside it (see ReadableWidth).
            $0.size.width - max(0, $0.safeAreaInsets.leading - $0.frame(in: .global).minX) - $0.safeAreaInsets.trailing
        } action: { width = $0 }
        .dauraScreen(readable: false)
        .navigationTitle("Noorani Qaida")
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(item: $reading) { QaidaView(startPage: $0.page, autoplay: $0.autoplay) }
        .navigationDestination(item: $opened) { QaidaLessonDetailView(id: $0) }
        .navigationDestination(isPresented: $showingTrack) {
            QaidaTrackView { track($0, $1, store.progress) }
        }
        .fullScreenCover(item: $practising) { QaidaPracticeView(lesson: $0.lesson, kind: $0.kind) }
        .navigationDestination(isPresented: $showingSetup) { QaidaDefaultsView() }
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    Button { planning = true } label: { Label("Plan Lessons", systemImage: "calendar.badge.plus") }
                    Button { making = true } label: { Label("Make One Lesson", systemImage: "plus") }
                    Button { placing = true } label: { Label(child.map { "Where \($0.firstName) Is" } ?? "Where I Am", systemImage: "mappin") }
                    if simple {
                        Button { showingTrack = true } label: { Label("My Progress", systemImage: "chart.bar.fill") }
                    }
                    Divider()
                    Button { showingSetup = true } label: { Label("Lesson Setup", systemImage: "slider.horizontal.3") }
                } label: {
                    Image(systemName: "ellipsis.circle")
                }
                .accessibilityLabel("Qaida options")
            }
        }
        .sheet(isPresented: $planning) { QaidaPlanView(child: child) }
        .sheet(isPresented: $placing) {
            QaidaStartSheet(child: child) {
                placing = false
                model.rememberQaida(store.track.page ?? 1)
            }
        }
        .sheet(isPresented: $making) {
            QaidaLessonEditor(lesson: nil) { made in
                store.save(made)
                show(made.childID)
                filter = nil
                opened = made.id
            }
        }
    }

    // MARK: Today and the days ahead

    private var child: Child? { ChildStore.shared.child }

    /// For a parent, "Myself" is quick play and how the children are doing, with lessons only once some are made.
    /// Someone learning alone keeps their own progress and track.
    private var simple: Bool { child == nil && !ChildStore.shared.children.isEmpty }

    private func continueCard(_ progress: QaidaProgress) -> some View {
        let next = progress.next(from: page), weak = Array(progress.weak.prefix(10))
        return QaidaContinueCard(page: page, weak: weak.count, canPractise: !next.isEmpty,
                                 open: { reading = Reading(page: page) },
                                 listen: { reading = Reading(page: page, autoplay: true) },
                                 practise: { practise("Quick practice", next) },
                                 improve: { practise("Letters to improve", weak) })
    }

    private var todayCard: some View {
        QaidaTodayCard(child: child, today: store.today(for: child?.id),
                       // Only a child is asked for a place; for yourself it is in the menu.
                       placed: child == nil || store.track.start != nil || store.lessons.contains { $0.childID == child?.id && $0.quick == nil },
                       start: { practising = Practice(lesson: $0) }, open: { opened = $0.id },
                       plan: { planning = true }, setStart: { placing = true })
    }

    @ViewBuilder
    private var schedule: some View {
        let planned = store.planned(for: child?.id)
        if !planned.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .firstTextBaseline) {
                    SectionTitle(title: "Coming up")
                    Button { planning = true } label: { Label("Plan More", systemImage: "calendar.badge.plus").font(.subheadline.weight(.semibold)) }
                        .tint(Palette.goldDeep)
                }
                QaidaScheduleCard(child: child, planned: planned, shownAbove: {
                    if case .lesson(let lesson, _) = store.today(for: child?.id) { lesson.id } else { nil }
                }()) { opened = $0.id }
            }
        }
    }

    private func progressCard(_ progress: QaidaProgress) -> some View {
        Button { showingTrack = true } label: { QaidaProgressCard(progress: progress) }
            .buttonStyle(.plain)
            .accessibilityHint("Shows the whole track")
    }

    // MARK: Quick play

    private func quickPlay(_ progress: QaidaProgress) -> some View {
        let lesson = QaidaBook.lessons.last { $0.page <= page }
        let next = progress.next(from: page), weak = Array(progress.weak.prefix(10))
        return VStack(alignment: .leading, spacing: 12) {
            SectionTitle(title: "Quick play")
            VStack(spacing: 14) {
                Button { reading = Reading(page: page) } label: {
                    HStack(spacing: 14) {
                        QaidaThumbnail(page: page).accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 3) {
                            Text(lesson?.english ?? "Noorani Qaida").font(.headline).foregroundStyle(Palette.ink)
                            if let lesson { Text(lesson.arabic).arabicFont(size: 19).foregroundStyle(Palette.goldDeep).lineLimit(1).minimumScaleFactor(0.7) }
                            Text("Page \(page) of 39").font(.subheadline.monospacedDigit()).foregroundStyle(Palette.muted)
                        }
                        Spacer(minLength: 0)
                        Chevron()
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityHint("Opens the page")
                HStack(spacing: 8) {
                    quickButton("Listen", symbol: "speaker.wave.2.fill") { reading = Reading(page: page, autoplay: true) }
                    quickButton("Practise", symbol: "mic.fill") { practise("Quick practice", next) }
                        .disabled(next.isEmpty)
                        .accessibilityHint("\(next.count) items, checked")
                    if !weak.isEmpty {
                        quickButton("Improve \(weak.count)", symbol: "target") { practise("Letters to improve", weak) }
                            .accessibilityLabel("Practise \(weak.count) letters to improve")
                    }
                }
            }
            .card(padding: 14)
        }
    }

    private func quickButton(_ title: String, symbol: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 6) { Image(systemName: symbol); Text(title) }
                .font(.subheadline.weight(.semibold))
                .lineLimit(1)
                .minimumScaleFactor(0.8)
                .foregroundStyle(Palette.green)
                .frame(maxWidth: .infinity, minHeight: 44)
                .background(Palette.green.opacity(0.12), in: Capsule())
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    private func practise(_ title: String, _ marks: [QaidaMark]) {
        guard let lesson = store.quick(title, marks) else { return }
        practising = Practice(lesson: lesson)
    }

    // MARK: Lessons

    /// Lessons passed, tried or without a day; those ahead are under "Coming up". "Myself" keeps no history: only
    /// lessons still to do, with those of a child no longer on the list.
    @ViewBuilder
    private var lessons: some View {
        let history = child != nil
        let made = store.made.filter {
            history ? $0.due == nil || !$0.attempts.isEmpty || $0.unfinished != nil : !$0.passed && ($0.due == nil || $0.childID != nil)
        }
        let shown = made.filter { filter == nil || $0.status == filter }.sorted { a, b in
            // What to do next first, and what is passed last.
            let order: [QaidaLessonPlan.Status: Int] = [.inProgress: 0, .toDo: 1, .passed: 2]
            let x = order[a.status] ?? 0, y = order[b.status] ?? 0
            return x == y ? (a.attempts.last?.date ?? a.created) > (b.attempts.last?.date ?? b.created) : x < y
        }
        if !made.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .firstTextBaseline) {
                    SectionTitle(title: history ? "Lesson history" : "My lessons")
                    Button { making = true } label: { Label("New", systemImage: "plus").font(.subheadline.weight(.semibold)) }
                        .tint(Palette.goldDeep)
                        .accessibilityLabel("Make a lesson")
                }
                if history {
                    Picker("Show", selection: $filter) {
                        Text("All \(made.count)").tag(QaidaLessonPlan.Status?.none)
                        ForEach(QaidaLessonPlan.Status.allCases, id: \.self) { status in
                            Text(status == .inProgress ? "Started" : status.title).tag(Optional(status))
                        }
                    }
                    .pickerStyle(.segmented)
                }
                if shown.isEmpty {
                    Text("No lessons here.")
                        .font(.subheadline)
                        .foregroundStyle(Palette.muted)
                        .frame(maxWidth: .infinity)
                        .card()
                } else {
                    VStack(spacing: 0) {
                        ForEach(shown) { lesson in
                            if lesson.id != shown.first?.id { Divider().padding(.leading, 62) }
                            QaidaLessonRow(lesson: lesson) { opened = lesson.id } play: { practising = Practice(lesson: lesson) }
                        }
                    }
                    .card(padding: 12)
                }
            }
        }
    }

    // MARK: The track

    private func track(_ progress: QaidaProgress) -> some View {
        let all = QaidaBook.lessons
        // Where the child is, with one before it and a few after. The full track has its own screen.
        let current = (progress.current?.number ?? all.count) - 1
        let start = min(max(0, current - 1), all.count - 5)
        let wide = width >= 860
        return VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .firstTextBaseline) {
                SectionTitle(title: ChildStore.shared.child.map { "\($0.firstName)’s track" } ?? "My track")
                Button("See All 27") { showingTrack = true }
                    .font(.subheadline.weight(.semibold))
                    .tint(Palette.goldDeep)
            }
            QaidaTrackList(lessons: wide ? all : Array(all[start..<(start + 5)]), progress: progress) { action, lesson in
                track(action, lesson, progress)
            }
        }
    }

    private func track(_ action: QaidaTrackList.Action, _ lesson: QaidaLesson, _ progress: QaidaProgress) {
        switch action {
        case .open: reading = Reading(page: lesson.page)
        case .practise: practise(lesson.english, progress.next(in: lesson))
        case .mark(let complete): store.mark(lesson.number, complete: complete)
        }
    }

    // MARK: Children

    /// Switches between the children. They are added and changed in Settings.
    private var childPicker: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                chip("Myself", symbol: "person.fill", chosen: ChildStore.shared.child == nil) { show(nil) }
                ForEach(ChildStore.shared.children) { child in
                    chip(child.firstName, symbol: child.relation?.symbol, chosen: ChildStore.shared.child?.id == child.id) { show(child.id) }
                }
            }
        }
        .scrollClipDisabled()
    }

    private func chip(_ name: String, symbol: String? = nil, chosen: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let symbol { Image(systemName: symbol).accessibilityHidden(true) }
                Text(name)
            }
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(chosen ? Palette.card : Palette.ink)
                .padding(.horizontal, 16)
                .frame(height: 44)
                .background(chosen ? Palette.green : Palette.card, in: Capsule())
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(chosen ? .isSelected : [])
    }

    /// Everything on the screen follows the child, the page included.
    private func show(_ id: UUID?) {
        guard id != ChildStore.shared.child?.id else { return }
        withAnimation(.snappy) {
            ChildStore.shared.select(id)
            filter = nil
            model.rememberQaida(store.track.page ?? 1)
        }
    }
}

// MARK: - Progress

/// How much is learnt, the days in a row, and the last seven days.
private struct QaidaProgressCard: View {
    let progress: QaidaProgress

    private static let total = QaidaBook.items.values.reduce(0) { $0 + $1.count }
    private var minutes: Int { Int((progress.week.reduce(0) { $0 + $1.seconds } / 60).rounded(.up)) }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            QaidaTrackBar(progress: progress)
            HStack(spacing: 0) {
                stat("\(progress.learnt(in: QaidaBook.all))", "of \(Self.total) learnt", "checkmark.seal.fill", Palette.green)
                stat("\(progress.streak)", progress.streak == 1 ? "day in a row" : "days in a row", "flame.fill", .orange)
                stat("\(minutes)", "min this week", "clock.fill", Palette.gold)
            }
            HStack(spacing: 0) {
                ForEach(progress.week, id: \.day) { day in
                    let practised = day.seconds > 0
                    let today = Calendar.current.isDateInToday(day.day)
                    VStack(spacing: 6) {
                        ZStack {
                            Circle().fill(practised ? Palette.green : Palette.line.opacity(0.5))
                            if practised { Image(systemName: "checkmark").font(.caption.weight(.bold)).foregroundStyle(Palette.card) }
                            if today, !practised { Circle().strokeBorder(Palette.gold, lineWidth: 2) }
                        }
                        .frame(width: 28, height: 28)
                        Text(day.day.formatted(.dateTime.weekday(.narrow)))
                            .font(.caption2.weight(today ? .bold : .regular))
                            .foregroundStyle(today ? Palette.ink : Palette.muted)
                    }
                    .frame(maxWidth: .infinity)
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("\(day.day.formatted(.dateTime.weekday(.wide))), \(practised ? "practised" : "no practice")")
                }
            }
        }
        .card()
    }

    private func stat(_ value: String, _ label: String, _ symbol: String, _ color: Color) -> some View {
        VStack(spacing: 3) {
            HStack(spacing: 5) {
                Image(systemName: symbol).font(.subheadline).foregroundStyle(color)
                Text(value).font(.title2.weight(.bold).monospacedDigit()).foregroundStyle(Palette.ink)
            }
            Text(label).font(.caption).foregroundStyle(Palette.muted).lineLimit(1).minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }
}

// MARK: - Rows

/// A lesson a parent made. The row opens it; the button starts it at once.
private struct QaidaLessonRow: View {
    let lesson: QaidaLessonPlan
    var open: () -> Void
    var play: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Button(action: open) {
                HStack(spacing: 14) {
                    ring
                    VStack(alignment: .leading, spacing: 3) {
                        HStack(spacing: 8) {
                            Text(title).font(.headline).foregroundStyle(Palette.ink).lineLimit(1)
                            if lesson.passed { QaidaStars(score: lesson.best?.score ?? 0, size: 11) }
                        }
                        if let arabic = lesson.arabic {
                            Text(arabic).arabicFont(size: 18).foregroundStyle(Palette.goldDeep).lineLimit(1).minimumScaleFactor(0.7)
                        }
                        Text(lesson.range).font(.subheadline).foregroundStyle(Palette.muted).lineLimit(1)
                        Text(detail).font(.caption).foregroundStyle(Palette.muted).lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityElement(children: .combine)
            Button(action: play) {
                Image(systemName: again ? "arrow.counterclockwise" : "play.fill")
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(again ? Palette.goldDeep : .white)
                    .frame(width: 44, height: 44)
                    .background(again ? Palette.gold.opacity(0.15) : Palette.gold, in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(lesson.unfinished != nil ? "Continue \(title)" : again ? "Practise \(title) again" : "Start \(title)")
        }
        .padding(.vertical, 10)
    }

    /// Passed, with nothing to go on with.
    private var again: Bool { lesson.passed && lesson.unfinished == nil }

    /// What it is about; the child is chosen above, unless they are no longer on the list.
    private var title: String {
        ChildStore.shared.children.contains { $0.id == lesson.childID } ? lesson.topic : lesson.name
    }

    /// The best score so far.
    private var ring: some View {
        let score = lesson.best?.score ?? 0
        let color = lesson.passed ? Palette.green : lesson.best == nil ? Palette.goldDeep : PracticeSummaryCard.color(score)
        return ZStack {
            Circle().stroke(color.opacity(0.16), lineWidth: 5)
            Circle().trim(from: 0, to: score)
                .stroke(color, style: StrokeStyle(lineWidth: 5, lineCap: .round))
                .rotationEffect(.degrees(-90))
            if lesson.best == nil {
                Image(systemName: "book.closed.fill").font(.subheadline).foregroundStyle(color)
            } else {
                Text(QaidaLessonReport.percent(score)).font(.caption2.weight(.bold).monospacedDigit()).foregroundStyle(Palette.ink)
            }
        }
        .frame(width: 48, height: 48)
    }

    private var detail: String {
        if let unfinished = lesson.unfinished {
            return "\(unfinished.kind == .missed ? "Missed ones: " : "")\(unfinished.progress) · continue by \(unfinished.expires.formatted(.dateTime.day().month(.abbreviated)))"
        }
        guard let last = lesson.attempts.last else {
            return "Not started · pass at \(QaidaLessonReport.percent(lesson.minimum))"
        }
        let count = lesson.fullAttempts.count
        let day = Calendar.current.isDateInToday(last.date) ? "today" : last.date.formatted(.dateTime.day().month(.abbreviated))
        return "\(count) \(count == 1 ? "attempt" : "attempts") · last \(day) · pass at \(QaidaLessonReport.percent(lesson.minimum))"
    }
}
