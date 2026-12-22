import ReciteEngine
import SwiftUI

// MARK: - Shared by every practice with lessons

/// Switches between "Myself" and the children learning here. A child can learn in several places, chosen
/// in Settings, where children are added and changed.
struct ChildChips: View {
    let stage: Child.Stage
    var select: (UUID?) -> Void

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                chip("Myself", symbol: "person.fill", chosen: ChildStore.shared.child == nil) { select(nil) }
                ForEach(ChildStore.shared.children(in: stage)) { child in
                    chip(child.firstName, symbol: child.relation?.symbol, chosen: ChildStore.shared.child?.id == child.id) { select(child.id) }
                }
            }
        }
        .scrollClipDisabled()
        .parentOnly() // a child's own device has one child and nobody to switch to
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
}

/// The last seven days as circles, ticked where there was practice.
struct PracticeWeekRow: View {
    let week: [(day: Date, seconds: Double)]

    var body: some View {
        HStack(spacing: 0) {
            ForEach(week, id: \.day) { day in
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
}

/// A number with what it counts under it.
struct PracticeStat: View {
    let value: String
    let label: String
    let symbol: String
    let color: Color

    var body: some View {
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

// MARK: - The lessons of a child

/// The Lessons tab of a practice: today's lesson, the days ahead, how it is going, and every lesson so far.
struct QuranLessonsView: View {
    let practice: QuranPractice
    @State private var store = QuranLessonStore.shared
    @State private var planning = false
    @State private var placing = false
    @State private var making = false
    @State private var makingQuiz = false
    @State private var opened: UUID?
    @State private var running: NazraLessonRun?
    @State private var revising = false
    @State private var filter = LessonHistoryTab.toDo

    private var child: Child? { ChildStore.shared.child }

    var body: some View {
        ScrollView {
            VStack(spacing: 24) {
                todayCard
                if practice == .hifz { revision }
                schedule
                progressCard
                history
                QuranQuizSection(practice: practice, child: child, making: $makingQuiz)
            }
            .frame(maxWidth: 680)
            .padding(.horizontal, 16)
            .padding(.top, 8)
            .padding(.bottom, 32)
            .frame(maxWidth: .infinity)
        }
        .dauraScreen(readable: false)
        .task { await store.prepare() }
        .onChange(of: child?.id) { filter = .toDo }
        .navigationDestination(item: $opened) { QuranLessonDetailView(id: $0) }
        .fullScreenCover(item: $running) { QuranLessonPractice(run: $0) }
        .sheet(isPresented: $planning) { QuranPlanView(practice: practice, child: child) }
        .sheet(isPresented: $placing) { QuranStartSheet(practice: practice, child: child) }
        .sheet(isPresented: $making) {
            QuranLessonEditor(practice: practice, child: child, lesson: nil) { made in
                store.save(made)
                opened = made.id
            }
        }
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    Button { planning = true } label: { Label("Plan Lessons", systemImage: "calendar.badge.plus") }
                    Button { making = true } label: { Label("Make One Lesson", systemImage: "plus") }
                    Button { makingQuiz = true } label: { Label("New Quiz", systemImage: "checklist") }
                    Button { placing = true } label: { Label(child.map { "Where \($0.firstName) Is" } ?? "Where I Am", systemImage: "mappin") }
                } label: {
                    Image(systemName: "ellipsis.circle")
                }
                .accessibilityLabel("Lesson options")
                .parentOnly() // planning is a parent's
            }
        }
    }

    /// Hifz only: what was learnt before is gone over every day, or it is forgotten.
    @ViewBuilder
    private var revision: some View {
        let parts = store.revision(for: child?.id)
        if !parts.recent.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(title: "Revise today")
                VStack(spacing: 0) {
                    ForEach(parts.recent) { lesson in
                        revisionRow(lesson, "Sabqi", "learnt lately")
                        if lesson.id != parts.recent.last?.id || parts.older != nil { Divider().padding(.leading, 52) }
                    }
                    if let older = parts.older { revisionRow(older, "Manzil", "learnt earlier") }
                }
                .card(padding: 14)
                Text("Sabqi is the last few lessons. Manzil is one older lesson, another each day, so that everything learnt comes round again.")
                    .font(.caption)
                    .foregroundStyle(Palette.muted)
            }
        }
    }

    private func revisionRow(_ lesson: QuranLessonPlan, _ kind: String, _ note: String) -> some View {
        let today = lesson.attempts.last { Calendar.current.isDateInToday($0.date) }
        return HStack(spacing: 12) {
            Image(systemName: today == nil ? "circle" : "checkmark.circle.fill")
                .font(.title2)
                .foregroundStyle(today == nil ? Color(uiColor: .tertiaryLabel) : Palette.green)
                .frame(width: 40)
                .accessibilityLabel(today == nil ? "Not revised yet today" : "Revised today")
            Button { opened = lesson.id } label: {
                VStack(alignment: .leading, spacing: 3) {
                    Text(lesson.title).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink)
                    Text(today.map { "\(kind) · \(QaidaLessonReport.percent(lesson.complete($0).score)) today" } ?? "\(kind) · \(note)")
                        .font(.caption).foregroundStyle(Palette.muted)
                }
                .lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            Button { running = NazraLessonRun(lesson) } label: {
                Image(systemName: today == nil ? "play.fill" : "arrow.counterclockwise")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Palette.goldDeep)
                    .frame(width: 40, height: 40)
                    .background(Palette.gold.opacity(0.14), in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Revise \(lesson.title)")
        }
        .padding(.vertical, 8)
    }

    private var todayCard: some View {
        QuranTodayCard(practice: practice, child: child, today: store.today(practice, for: child?.id),
                       placed: store.isPlaced(practice, child?.id), next: store.planned(practice, for: child?.id).first,
                       start: { running = NazraLessonRun($0) }, open: { opened = $0.id },
                       plan: { planning = true }, setStart: { placing = true })
    }

    @ViewBuilder
    private var schedule: some View {
        let planned = store.planned(practice, for: child?.id)
        if !planned.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .firstTextBaseline) {
                    SectionTitle(title: "Coming up")
                    Button { planning = true } label: { Label("Plan More", systemImage: "calendar.badge.plus").font(.subheadline.weight(.semibold)) }.parentOnly()
                        .tint(Palette.goldDeep)
                }
                QuranScheduleCard(practice: practice, child: child, planned: planned, shownAbove: {
                    if case .lesson(let lesson, _) = store.today(practice, for: child?.id) { lesson.id } else { nil }
                }()) { opened = $0.id }
            }
        }
    }

    @ViewBuilder
    private var progressCard: some View {
        let lessons = store.lessons(practice, of: child?.id)
        if !lessons.isEmpty {
            let progress = store.progress(practice, of: child?.id)
            let minutes = Int((progress.week.reduce(0) { $0 + $1.seconds } / 60).rounded(.up))
            VStack(alignment: .leading, spacing: 16) {
                HStack(spacing: 0) {
                    PracticeStat(value: "\(progress.ayat)", label: progress.ayat == 1 ? "ayah passed" : "ayat passed", symbol: "checkmark.seal.fill", color: Palette.green)
                    PracticeStat(value: "\(progress.streak)", label: progress.streak == 1 ? "day in a row" : "days in a row", symbol: "flame.fill", color: .orange)
                    PracticeStat(value: "\(minutes)", label: "min this week", symbol: "clock.fill", color: Palette.gold)
                }
                PracticeWeekRow(week: progress.week)
            }
            .card()
        }
    }

    private func tab(_ lesson: QuranLessonPlan) -> LessonHistoryTab { LessonHistoryTab(passed: lesson.passed, due: lesson.due) }

    /// Lessons passed, tried, without a day, or whose day has come; those ahead are under "Coming up".
    @ViewBuilder
    private var history: some View {
        let made = store.lessons(practice, of: child?.id).filter { LessonHistoryTab.reached($0.due) || !$0.attempts.isEmpty }
        let shown = made.filter { tab($0) == filter }.sorted { a, b in
            let order: [LessonHistoryTab: Int] = [.toDo: 0, .due: 1, .passed: 2]
            let x = order[tab(a)] ?? 0, y = order[tab(b)] ?? 0
            return x == y ? (a.attempts.last?.date ?? a.due ?? a.created) > (b.attempts.last?.date ?? b.due ?? b.created) : x < y
        }
        if !made.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(title: "Lesson history")
                Picker("Show", selection: $filter) {
                    ForEach(LessonHistoryTab.allCases, id: \.self) { Text($0.title).tag($0) }
                }
                .pickerStyle(.segmented)
                if shown.isEmpty {
                    Text("No lessons here.").font(.subheadline).foregroundStyle(Palette.muted).frame(maxWidth: .infinity).card()
                } else {
                    VStack(spacing: 0) {
                        ForEach(shown) { lesson in
                            if lesson.id != shown.first?.id { Divider().padding(.leading, 62) }
                            QuranLessonRow(lesson: lesson) { opened = lesson.id } play: { running = NazraLessonRun(lesson) }
                        }
                    }
                    .card(padding: 12)
                }
            }
        }
    }
}

/// What the child does today: the lesson, or what comes next.
private struct QuranTodayCard: View {
    let practice: QuranPractice
    let child: Child?
    let today: QuranToday
    let placed: Bool
    let next: QuranLessonPlan?
    var start: (QuranLessonPlan) -> Void
    var open: (QuranLessonPlan) -> Void
    var plan: () -> Void
    var setStart: () -> Void

    private var store: QuranLessonStore { .shared }
    private var name: String { child?.firstName ?? "you" }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            switch today {
            case .lesson(let lesson, let late): lessonContent(lesson, late: late)
            case .done(let lesson):
                Button { open(lesson) } label: {
                    HStack(spacing: 10) {
                        heading("Today", "Done for today!", "\(lesson.title) · \(QaidaLessonReport.percent(lesson.best?.score ?? 0))", symbol: "checkmark.seal.fill")
                        Image(systemName: "chevron.right").font(.subheadline.weight(.semibold)).foregroundStyle(.white.opacity(0.75)).accessibilityHidden(true)
                    }
                    .multilineTextAlignment(.leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityHint("Opens the lesson")
                if let next {
                    main("Do the Next One Early", symbol: "play.fill") { start(next) }
                } else if Family.canPlan {
                    main("Plan the Next Lessons", symbol: "calendar.badge.plus", action: plan)
                }
            case .free(let next):
                heading("Today", "Day off", "Next: \(QaidaPlanDate.name(next.due)) · \(next.title)", symbol: "moon.zzz.fill")
                main("Practise It Today", symbol: "play.fill") { start(next) }
            case .nothing:
                if Family.isChildDevice {
                    // A child's own device: the parent plans.
                    heading("Today", "No lesson today", "Lessons a parent plans appear here.", symbol: "calendar")
                } else if placed {
                    heading("Today", "No lessons planned", "Assign the next days in one go.", symbol: "calendar")
                    main("Plan Lessons", symbol: "calendar.badge.plus", action: plan)
                } else {
                    heading("First step", child == nil ? "Where are you today?" : "Where is \(name) today?",
                            practice == .hifz ? "Choose the surah and ayah to memorise next. Lessons go on from there, towards Al-Fatihah." : "Choose the surah and ayah to read next. Lessons go on from there.", symbol: "mappin.and.ellipse")
                    main("Set Where \(child == nil ? "I Am" : "\(name) Is")", symbol: "mappin", action: setStart)
                    Button(practice == .hifz ? "Start from An-Nas" : "Start from Al-Fatihah") { plan() }
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity, minHeight: 36)
                }
            }
        }
        .foregroundStyle(.white)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(18)
        .background(
            LinearGradient(colors: [Color(red: 0.122, green: 0.392, blue: 0.220), Palette.greenDeep], startPoint: .topLeading, endPoint: .bottomTrailing),
            in: RoundedRectangle(cornerRadius: 26, style: .continuous)
        )
    }

    @ViewBuilder
    private func lessonContent(_ lesson: QuranLessonPlan, late: Int) -> some View {
        HStack(alignment: .top) {
            Button { open(lesson) } label: {
                VStack(alignment: .leading, spacing: 5) {
                    caption(late > 0 ? "From \(QaidaPlanDate.name(lesson.due))" : "Today’s lesson")
                    Text(lesson.surahName).font(.title2.weight(.bold))
                    Text(lesson.range).font(.title3.weight(.semibold))
                    Text(QuranLessonRow.length(lesson)).font(.subheadline).foregroundStyle(.white.opacity(0.85))
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityHint("Opens the lesson")
            Menu {
                Button { withAnimation { store.takeOff(.now, practice, for: child?.id) } } label: { Label("Day Off Today", systemImage: "moon.zzz") }.parentOnly()
                Button { open(lesson) } label: { Label("Lesson Details", systemImage: "info.circle") }
            } label: {
                Image(systemName: "ellipsis").font(.body.weight(.semibold)).frame(width: 40, height: 40).background(.white.opacity(0.14), in: Circle())
            }
            .accessibilityLabel("Options for today’s lesson")
        }
        main(lesson.attempts.isEmpty ? "Start Lesson" : "Try Again · best \(QaidaLessonReport.percent(lesson.best?.score ?? 0))", symbol: "play.fill") { start(lesson) }
        if late > 0, Family.canPlan {
            Button { withAnimation { store.catchUp(practice, for: child?.id) } } label: {
                Label(late == 1 ? "1 lesson behind. Move the plan to today" : "\(late) lessons behind. Move the plan to today", systemImage: "arrow.right.to.line")
                    .font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity, minHeight: 36)
            }
            .buttonStyle(.plain)
        }
    }

    private func caption(_ text: String) -> some View {
        Text(text).font(.caption.weight(.bold)).textCase(.uppercase).foregroundStyle(.white.opacity(0.75))
    }

    private func heading(_ top: String, _ title: String, _ detail: String, symbol: String) -> some View {
        HStack(spacing: 14) {
            VStack(alignment: .leading, spacing: 5) {
                caption(top)
                Text(title).font(.title2.weight(.bold))
                Text(detail).font(.subheadline).foregroundStyle(.white.opacity(0.85))
            }
            Spacer(minLength: 0)
            Image(systemName: symbol).font(.system(size: 34)).foregroundStyle(.white.opacity(0.85)).accessibilityHidden(true)
        }
        .accessibilityElement(children: .combine)
    }

    private func main(_ title: String, symbol: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: symbol)
                .font(.headline)
                .foregroundStyle(Palette.greenDeep)
                .frame(maxWidth: .infinity, minHeight: 50)
                .background(.white, in: Capsule())
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}

/// The days ahead: each with its lesson, or free.
private struct QuranScheduleCard: View {
    let practice: QuranPractice
    let child: Child?
    let planned: [QuranLessonPlan]
    /// The lesson already on the card above.
    let shownAbove: UUID?
    var open: (QuranLessonPlan) -> Void
    @State private var all = false

    private struct Row: Identifiable {
        var date: Date
        var lesson: QuranLessonPlan?
        var id: String { lesson?.id.uuidString ?? "\(date.timeIntervalSince1970)" }
    }

    private var rows: [Row] {
        let calendar = Calendar.current
        var rows: [Row] = [], day = calendar.startOfDay(for: .now)
        for lesson in planned where calendar.startOfDay(for: lesson.due!) >= calendar.startOfDay(for: .now) {
            let due = calendar.startOfDay(for: lesson.due!)
            while day < due, rows.count < 60 {
                if !calendar.isDateInToday(day) { rows.append(Row(date: day)) } // today without a lesson shows on the card above
                day = QaidaPlanner.following(day)
            }
            if lesson.id != shownAbove { rows.append(Row(date: due, lesson: lesson)) }
            if day == due { day = QaidaPlanner.following(day) }
        }
        return rows
    }

    var body: some View {
        let rows = rows, shown = all ? rows : Array(rows.prefix(5))
        VStack(spacing: 0) {
            ForEach(shown) { row in
                HStack(spacing: 12) {
                    QaidaDateBlock(date: row.date, faded: row.lesson == nil)
                    if let lesson = row.lesson { content(lesson) } else {
                        Text("Day off").font(.subheadline).foregroundStyle(Palette.muted)
                        Spacer()
                    }
                }
                .padding(.vertical, 7)
                if row.id != shown.last?.id { Divider().padding(.leading, 54) }
            }
            if rows.isEmpty {
                Text("Nothing planned after today").font(.subheadline).foregroundStyle(Palette.muted).frame(maxWidth: .infinity, minHeight: 36)
            }
            if rows.count > 5 {
                Button(all ? "Show Less" : "Show All \(rows.count) Days") { withAnimation(.snappy) { all.toggle() } }
                    .font(.subheadline.weight(.semibold))
                    .tint(Palette.goldDeep)
                    .frame(maxWidth: .infinity, minHeight: 44)
            }
        }
        .card(padding: 14)
    }

    @ViewBuilder
    private func content(_ lesson: QuranLessonPlan) -> some View {
        Button { open(lesson) } label: {
            VStack(alignment: .leading, spacing: 3) {
                Text(lesson.title).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink)
                Text(QuranLessonRow.length(lesson)).font(.caption).foregroundStyle(Palette.muted)
            }
            .lineLimit(1)
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        Menu {
            Button { open(lesson) } label: { Label("Open Lesson", systemImage: "book") }
            Button { withAnimation { QuranLessonStore.shared.takeOff(lesson.due!, practice, for: child?.id) } } label: { Label("Make It a Day Off", systemImage: "moon.zzz") }.parentOnly()
            // One with history is deleted from its own screen, which asks first.
            if lesson.attempts.isEmpty, Family.canPlan {
                Button(role: .destructive) { withAnimation { QuranLessonStore.shared.delete(lesson.id) } } label: { Label("Delete Lesson", systemImage: "trash") }
            }
        } label: {
            Image(systemName: "ellipsis").font(.subheadline.weight(.semibold)).foregroundStyle(Palette.muted).frame(width: 30, height: 40).contentShape(Rectangle())
        }
        .accessibilityLabel("Options for \(QaidaPlanDate.name(lesson.due))")
    }
}

/// A lesson in the history. The row opens it; the button starts it at once.
private struct QuranLessonRow: View {
    let lesson: QuranLessonPlan
    var open: () -> Void
    var play: () -> Void

    /// Such as "5 lines · 1 time each ayah".
    static func length(_ lesson: QuranLessonPlan) -> String {
        let count = lesson.ayat.count
        let size = lesson.lines.map(QuranLines.describe) ?? "\(count) \(count == 1 ? "ayah" : "ayat")"
        if lesson.practice == .hifz { return "\(size) · from memory" }
        return "\(size) · \(lesson.repeats == 1 ? "1 time" : "\(lesson.repeats) times") each ayah"
    }

    var body: some View {
        HStack(spacing: 12) {
            Button(action: open) {
                HStack(spacing: 14) {
                    ring
                    VStack(alignment: .leading, spacing: 3) {
                        HStack(spacing: 8) {
                            Text(lesson.surahName).font(.headline).foregroundStyle(Palette.ink).lineLimit(1)
                            if lesson.passed { QaidaStars(score: lesson.best?.score ?? 0, size: 11) }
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
                Image(systemName: lesson.passed ? "arrow.counterclockwise" : "play.fill")
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(lesson.passed ? Palette.goldDeep : .white)
                    .frame(width: 44, height: 44)
                    .background(lesson.passed ? Palette.gold.opacity(0.15) : Palette.gold, in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(lesson.passed ? "Practise \(lesson.title) again" : "Start \(lesson.title)")
        }
        .padding(.vertical, 10)
    }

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
        guard let last = lesson.attempts.last else { return "Not started · pass at \(QaidaLessonReport.percent(lesson.minimum))" }
        let count = lesson.fullAttempts.count
        let day = Calendar.current.isDateInToday(last.date) ? "today" : last.date.formatted(.dateTime.day().month(.abbreviated))
        return "\(count) \(count == 1 ? "attempt" : "attempts") · last \(day) · pass at \(QaidaLessonReport.percent(lesson.minimum))"
    }
}

// MARK: - Where the child is

/// A surah and one of its ayat, as two rows of a form.
struct QuranPlaceRows: View {
    let title: String
    @Binding var surah: Int
    @Binding var ayah: Int
    @State private var choosing = false

    private var chapters: [MushafChapter] { MushafModel.shared.text?.chapters ?? [] }
    private var count: Int { chapters.first { $0.id == surah }?.ayahs ?? 1 }

    var body: some View {
        Button { choosing = true } label: {
            LabeledContent(title) {
                HStack(spacing: 6) {
                    Text(chapters.first { $0.id == surah }?.name ?? "Surah \(surah)").foregroundStyle(Palette.goldDeep)
                    Image(systemName: "chevron.up.chevron.down").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                }
            }
            .foregroundStyle(Palette.ink)
            .contentShape(Rectangle())
        }
        .sheet(isPresented: $choosing) { SurahPicker(chapters: chapters, selection: $surah) }
        .onChange(of: surah) { ayah = 1 }
        Stepper(value: $ayah, in: 1...max(1, count)) {
            LabeledContent("From ayah") { Text("\(ayah) of \(count)").monospacedDigit().foregroundStyle(Palette.goldDeep) }
        }
    }
}

/// Sets where the child is today, on its own sheet.
struct QuranStartSheet: View {
    let practice: QuranPractice
    let child: Child?
    @Environment(\.dismiss) private var dismiss
    @State private var surah = 1
    @State private var ayah = 1
    @State private var ready = false
    /// The place as the sheet opened.
    @State private var before: [Int] = []
    /// What comes before the place just set, to offer a quiz on.
    @State private var earlier: [EarlierContent] = []

    var body: some View {
        NavigationStack {
            Form {
                if ready {
                    Section {
                        QuranPlaceRows(title: "Surah", surah: $surah, ayah: $ayah)
                    } footer: {
                        Text("The first ayah not read yet. New lessons go on from there.")
                    }
                } else {
                    ProgressView().frame(maxWidth: .infinity)
                }
            }
            .navigationTitle(child.map { "Where Is \($0.firstName)?" } ?? "Where Are You?")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        QuranLessonStore.shared.setStart(practice, surah: surah, ayah: ayah, for: child?.id)
                        if let child, before != [surah, ayah], let lines = QuranLessonStore.shared.lines(.nazra),
                           let content = EarlierContent.quran(practice, surah: surah, ayah: ayah, lines: lines, chapters: MushafModel.shared.text?.chapters ?? []),
                           !content.isAsked(of: child.id) {
                            earlier = [content]
                        } else {
                            dismiss()
                        }
                    }
                    .disabled(!ready)
                }
            }
            .task {
                let store = QuranLessonStore.shared
                await store.prepare()
                guard !ready, let lines = store.lines(practice) else { return }
                let place = store.position(practice, of: child?.id)
                surah = lines.surahs[place]
                // After the surah, as changing it goes back to its first ayah.
                Task { ayah = lines.ayahs[place]; before = [surah, ayah]; ready = true }
            }
            .navigationDestination(isPresented: Binding { !earlier.isEmpty } set: { if !$0 { earlier = [] } }) {
                if let child { EarlierQuizOffer(child: child, earlier: earlier) { dismiss() } }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

/// A lesson to practise, over the whole screen: read with a reciter in Nazra, recited from memory in Hifz.
struct QuranLessonPractice: View {
    let run: NazraLessonRun

    var body: some View {
        if run.lesson.practice == .hifz { HifzLessonPractice(run: run) } else { NazraLessonPractice(run: run) }
    }
}

// MARK: - Planning lessons

/// Repeat and the score to pass.
private struct QuranSetupRows: View {
    var practice = QuranPractice.nazra
    @Binding var setup: QuranLessonSetup
    @State private var showReciters = false

    var body: some View {
        if practice == .hifz { memorising } else { reading }
    }

    /// Hifz is recited once from memory, so it has no reciter, speed or repeat.
    @ViewBuilder
    private var memorising: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Words")
            Picker("Words", selection: $setup.shown) {
                Text("Hidden").tag(0)
                Text("First Word").tag(1)
                Text("Shown").tag(2)
            }
            .pickerStyle(.segmented)
            Text(setup.shown == 0 ? "Each word appears when it is recited." : setup.shown == 1 ? "Each ayah's first word is shown. The rest appears when it is recited."
                 : "All the words are shown, to warm up before hiding them.").font(.caption).foregroundStyle(Palette.muted)
        }
        .padding(.vertical, 4)
        mode
        pass
    }

    private var mode: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Mode")
            Picker("Mode", selection: $setup.tajweed) {
                Text(CheckMode.basic.title).tag(false)
                Text(CheckMode.tajweed.title).tag(true)
            }
            .pickerStyle(.segmented)
            Text((setup.tajweed ? CheckMode.tajweed : .basic).about).font(.caption).foregroundStyle(Palette.muted)
        }
        .padding(.vertical, 4)
    }

    private var pass: some View {
        Stepper(value: Binding { Int((setup.minimum * 100).rounded()) } set: { setup.minimum = Double($0) / 100 }, in: 40...100, step: 5) {
            LabeledContent("Score to pass") {
                Text(QaidaLessonReport.percent(setup.minimum)).monospacedDigit().foregroundStyle(Palette.goldDeep)
            }
        }
    }

    @ViewBuilder
    private var reading: some View {
        let reciter = MushafReciter.find(setup.reciter)
        Button { showReciters = true } label: {
            HStack(spacing: 12) {
                ReciterAvatar(reciter: reciter, size: 40)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Reciter · \(reciter.style)").font(.caption).foregroundStyle(Palette.muted)
                    Text(reciter.name).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink).lineLimit(1)
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.up.chevron.down").font(.footnote.weight(.semibold)).foregroundStyle(Color(uiColor: .tertiaryLabel))
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityHint("Choose another reciter")
        .sheet(isPresented: $showReciters) { ReciterPickerSheet(selection: $setup.reciter) }
        VStack(alignment: .leading, spacing: 8) {
            Text("Speed")
            Picker("Speed", selection: $setup.speed) {
                Text("0.5×").tag(0.5)
                Text("0.75×").tag(0.75)
                Text("1×").tag(1.0)
            }
            .pickerStyle(.segmented)
        }
        .padding(.vertical, 4)
        VStack(alignment: .leading, spacing: 8) {
            Text("Mode")
            Picker("Mode", selection: $setup.tajweed) {
                Text(CheckMode.basic.title).tag(false)
                Text(CheckMode.tajweed.title).tag(true)
            }
            .pickerStyle(.segmented)
            Text((setup.tajweed ? CheckMode.tajweed : .basic).about).font(.caption).foregroundStyle(Palette.muted)
        }
        .padding(.vertical, 4)
        VStack(alignment: .leading, spacing: 8) {
            Text("Repeat")
            Picker("Repeat", selection: $setup.repeats) {
                ForEach([1, 2, 3, 5], id: \.self) { Text($0 == 1 ? "1 time" : "\($0) times").tag($0) }
            }
            .pickerStyle(.segmented)
            Text("How many times each ayah is listened to and recited. The best recitation counts.").font(.caption).foregroundStyle(Palette.muted)
        }
        .padding(.vertical, 4)
        Stepper(value: Binding { Int((setup.minimum * 100).rounded()) } set: { setup.minimum = Double($0) / 100 }, in: 40...100, step: 5) {
            LabeledContent("Score to pass") {
                Text(QaidaLessonReport.percent(setup.minimum)).monospacedDigit().foregroundStyle(Palette.goldDeep)
            }
        }
    }
}

/// Assigns the next lessons, one for each practice day, each about as many lines of the mushaf.
struct QuranPlanView: View {
    let practice: QuranPractice
    let child: Child?
    @Environment(\.dismiss) private var dismiss
    @State private var store = QuranLessonStore.shared
    @State private var surah = 1
    @State private var ayah = 1
    /// Tenths of a line each day.
    @State private var amount = 50
    @State private var amounts: [Date: Int] = [:]
    @State private var count = 5
    @State private var firstDay = Calendar.current.startOfDay(for: .now)
    @State private var daysOff: Set<Int> = []
    @State private var skipped: Set<Date> = []
    @State private var setup = QuranLessonSetup()
    @State private var taken: Set<Date> = []
    @State private var ready = false

    /// Tenths of a line a day. Memorising takes far longer than reading.
    private var paces: [(title: String, amount: Int)] {
        practice == .hifz ? [("Easy", 10), ("Steady", 20), ("More", 30)] : [("Easy", 30), ("Steady", 50), ("More", 100)]
    }

    /// The amount to suggest, and why: how the last lessons went, or else the child's age.
    private var suggestion: (amount: Int, reason: String) {
        let last = store.lessons(practice, of: child?.id).flatMap(\.fullAttempts).sorted { $0.date < $1.date }.suffix(3)
        if last.count == 3 {
            let average = last.reduce(0) { $0 + $1.score } / 3
            if average < 0.65 { return (paces[0].amount, "the last lessons were hard") }
            if average >= 0.9 { return (paces[2].amount, "the last lessons went very well") }
            return (paces[1].amount, "the last lessons went well")
        }
        guard let age = child?.age else { return (paces[1].amount, "a good start for most") }
        return (paces[age <= 6 ? 0 : age <= 10 ? 1 : 2].amount, "age \(age)")
    }

    private func days(_ lines: QuranLines, start: Int) -> [QaidaPlanner.Day] {
        QaidaPlanner.days(count: count, from: firstDay, weights: Array(lines.weights[start...]), groups: Array(lines.surahs[start...]),
                          amount: amount, amounts: amounts, daysOff: daysOff, taken: taken, skipped: skipped, strict: true)
    }

    var body: some View {
        NavigationStack {
            Group {
                if ready, let lines = store.lines(practice) { form(lines) } else { ProgressView() }
            }
            .navigationTitle(child.map { "Plan for \($0.firstName)" } ?? "Plan Lessons")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
            .task { await prepare() }
        }
        .presentationDetents([.large])
    }

    private func prepare() async {
        await store.prepare()
        guard !ready, let lines = store.lines(practice) else { return }
        let calendar = Calendar.current, track = store.track(practice, of: child?.id)
        taken = Set(store.planned(practice, for: child?.id).compactMap(\.due).map(calendar.startOfDay))
        var first = calendar.startOfDay(for: .now)
        if case .done = store.today(practice, for: child?.id) { first = QaidaPlanner.following(first) } // today is over
        if let last = taken.max(), last >= first { first = QaidaPlanner.following(last) }
        firstDay = first
        amount = track.amount ?? suggestion.amount
        daysOff = track.daysOff ?? []
        setup = track.setup ?? QuranLessonSetup()
        let place = store.position(practice, of: child?.id)
        surah = lines.surahs[place]
        // After the surah, as changing it goes back to its first ayah.
        Task { ayah = lines.ayahs[place]; ready = true }
    }

    private func form(_ lines: QuranLines) -> some View {
        let start = lines.place(surah: surah, ayah: ayah), days = days(lines, start: start)
        let lessons = days.count { $0.items != nil }
        return Form {
            Section {
                QuranPlaceRows(title: "Start from", surah: $surah, ayah: $ayah)
            } footer: {
                Text(child.map { "Goes on from where \($0.firstName) is. Change it to repeat something or jump ahead." } ?? "Goes on from where you are. Change it to repeat something or jump ahead.")
            }

            Section {
                HStack(spacing: 8) {
                    ForEach(paces, id: \.amount) { pace in paceCard(pace.title, pace.amount, lines: lines, start: start) }
                }
                .alignmentGuide(.listRowSeparatorLeading) { _ in 8 }
                .listRowInsets(EdgeInsets(top: 12, leading: 12, bottom: 12, trailing: 12))
                Stepper(value: Binding { amount / 10 } set: { amount = $0 * 10; amounts = [:] }, in: 1...30) {
                    LabeledContent("Lines a day") { Text("\(amount / 10)").monospacedDigit().foregroundStyle(Palette.goldDeep) }
                }
            } header: {
                Text("Each day")
            } footer: {
                Text("Suggested: \(paces.first { $0.amount == suggestion.amount }?.title ?? "Steady"), \(suggestion.reason). Lines are those of the 15-line mushaf. A lesson always ends at the end of an ayah, and stays within one surah.")
            }

            Section("Days") {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Number of lessons")
                    Picker("Number of lessons", selection: $count) {
                        ForEach([1, 3, 5, 7, 14], id: \.self) { Text("\($0)").tag($0) }
                    }
                    .pickerStyle(.segmented)
                }
                .padding(.vertical, 4)
                DatePicker("First day", selection: $firstDay, in: Calendar.current.startOfDay(for: .now)..., displayedComponents: .date)
                VStack(alignment: .leading, spacing: 10) {
                    Text("Practice days")
                    QaidaWeekdayPicker(daysOff: $daysOff)
                }
                .padding(.vertical, 4)
            }

            Section {
                ForEach(days) { day in dayRow(day, lines: lines, start: start) }
                if days.isEmpty { Text("Choose at least one practice day.").foregroundStyle(Palette.muted) }
            } header: {
                Text("Lessons")
            } footer: {
                Text("Tap ••• on a day to skip it or change how much there is. Nothing is lost: the rest moves on.")
            }

            Section("Lesson setup") {
                QuranSetupRows(practice: practice, setup: $setup)
            }
        }
        .safeAreaInset(edge: .bottom) {
            Button { assign(days, lines: lines, start: start) } label: {
                Text("Assign \(lessons) \(lessons == 1 ? "Lesson" : "Lessons")")
                    .font(.headline)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
            }
            .buttonStyle(.borderedProminent)
            .tint(Palette.gold)
            .disabled(lessons == 0)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(.bar)
        }
        .onChange(of: firstDay) { firstDay = Calendar.current.startOfDay(for: firstDay) }
    }

    private func paceCard(_ title: String, _ pace: Int, lines: QuranLines, start: Int) -> some View {
        let chosen = amount == pace
        let end = QaidaPlanner.end(from: start, amount: pace, weights: lines.weights, groups: lines.surahs, strict: true)
        return Button { withAnimation(.snappy) { amount = pace; amounts = [:] } } label: {
            VStack(spacing: 4) {
                Text(title).font(.subheadline.weight(.bold)).foregroundStyle(chosen ? Palette.green : Palette.ink)
                Text(pace == 10 ? "1 line" : "\(pace / 10) lines").font(.caption.weight(.medium)).foregroundStyle(Palette.ink)
                // Memorising takes as long as it takes: only how many ayat there are is said.
                Text(practice == .hifz ? (end - start == 1 ? "1 ayah" : "\(end - start) ayat") : "~\(lines.minutes(start..<end, repeats: setup.repeats)) min").font(.caption).foregroundStyle(Palette.muted)
                Text(pace == suggestion.amount ? "Suggested" : " ").font(.caption2.weight(.bold)).foregroundStyle(Palette.goldDeep)
            }
            .lineLimit(1)
            .minimumScaleFactor(0.8)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 10)
            .background(chosen ? Palette.green.opacity(0.12) : Palette.ink.opacity(0.04), in: RoundedRectangle(cornerRadius: 14))
            .overlay { if chosen { RoundedRectangle(cornerRadius: 14).strokeBorder(Palette.green, lineWidth: 1.5) } }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(chosen ? .isSelected : [])
    }

    private func name(_ surah: Int) -> String { MushafModel.shared.text?.chapter(surah)?.name ?? "Surah \(surah)" }

    @ViewBuilder
    private func dayRow(_ day: QaidaPlanner.Day, lines: QuranLines, start: Int) -> some View {
        HStack(spacing: 12) {
            QaidaDateBlock(date: day.date, faded: day.items == nil)
            if let items = day.items {
                let range = (items.lowerBound + start)..<(items.upperBound + start)
                let from = lines.ayahs[range.lowerBound], to = lines.ayahs[range.upperBound - 1]
                VStack(alignment: .leading, spacing: 3) {
                    Text("\(name(lines.surahs[range.lowerBound])) · \(from == to ? "Ayah \(from)" : "Ayat \(from)–\(to)")")
                        .font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink).lineLimit(1).minimumScaleFactor(0.75)
                    Text(practice == .hifz ? QuranLines.describe(lines.lines(range)) : "\(QuranLines.describe(lines.lines(range))) · ~\(lines.minutes(range, repeats: setup.repeats)) min")
                        .font(.caption).foregroundStyle(Palette.muted).lineLimit(1)
                }
                Spacer(minLength: 4)
                Menu {
                    Button { withAnimation { _ = skipped.insert(day.date) } } label: { Label("Skip This Day", systemImage: "moon.zzz") }
                    Picker("Amount", selection: Binding { amounts[day.date] ?? amount } set: { amounts[day.date] = $0 }) {
                        ForEach(Array(Set((practice == .hifz ? [10, 20, 30, 50, 70] : [20, 30, 50, 70, 100, 150]) + [amount, amounts[day.date] ?? amount])).sorted(), id: \.self) { Text($0 == 10 ? "1 line" : "\($0 / 10) lines").tag($0) }
                    }
                } label: {
                    Image(systemName: "ellipsis").font(.subheadline.weight(.semibold)).foregroundStyle(Palette.muted).frame(width: 30, height: 40).contentShape(Rectangle())
                }
                .accessibilityLabel("Options for \(day.date.formatted(.dateTime.weekday(.wide)))")
            } else {
                Text("Day off").font(.subheadline).foregroundStyle(Palette.muted)
                Spacer()
                Button("Undo") { withAnimation { _ = skipped.remove(day.date) } }
                    .font(.subheadline.weight(.semibold))
                    .buttonStyle(.borderless)
                    .tint(Palette.goldDeep)
            }
        }
        .alignmentGuide(.listRowSeparatorLeading) { _ in 54 }
    }

    private func assign(_ days: [QaidaPlanner.Day], lines: QuranLines, start: Int) {
        let now = Date()
        let new: [QuranLessonPlan] = days.compactMap { day in
            guard let items = day.items, !items.isEmpty else { return nil }
            let range = (items.lowerBound + start)..<(items.upperBound + start), surah = lines.surahs[range.lowerBound]
            return QuranLessonPlan(created: now, practice: practice, child: child?.name ?? "", childID: child?.id, surah: surah, surahName: name(surah),
                                   from: lines.ayahs[range.lowerBound], to: lines.ayahs[range.upperBound - 1], lines: lines.lines(range),
                                   repeats: setup.repeats, minimum: setup.minimum, reciter: setup.reciter, speed: setup.speed,
                                   tajweed: setup.tajweed, shown: setup.shown, due: QaidaLessonStore.noon(day.date))
        }
        store.assign(new, practice: practice, amount: amount, daysOff: daysOff, setup: setup, for: child?.id)
        dismiss()
    }
}

// MARK: - One lesson

/// Makes a single lesson, or changes one.
struct QuranLessonEditor: View {
    let practice: QuranPractice
    let child: Child?
    var onSave: (QuranLessonPlan) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var surah: Int
    @State private var from: Int
    @State private var to: Int
    @State private var due: Date?
    @State private var setup: QuranLessonSetup
    @State private var ready = false
    private let old: QuranLessonPlan?

    init(practice: QuranPractice, child: Child?, lesson: QuranLessonPlan?, onSave: @escaping (QuranLessonPlan) -> Void) {
        self.practice = practice
        self.child = child
        self.onSave = onSave
        old = lesson
        _surah = State(initialValue: lesson?.surah ?? 1)
        _from = State(initialValue: lesson?.from ?? 1)
        _to = State(initialValue: lesson?.to ?? 1)
        _due = State(initialValue: lesson?.due)
        _setup = State(initialValue: lesson?.setup ?? QuranLessonStore.shared.track(practice, of: child?.id).setup ?? QuranLessonSetup())
    }

    private var count: Int { MushafModel.shared.text?.chapter(surah)?.ayahs ?? 1 }
    /// The ayat cannot change once practised: the history would no longer match them.
    private var locked: Bool { !(old?.attempts.isEmpty ?? true) }

    var body: some View {
        NavigationStack {
            Form {
                if ready {
                    Section {
                        QuranPlaceRows(title: "Surah", surah: $surah, ayah: $from)
                        Stepper(value: $to, in: from...max(from, count)) {
                            LabeledContent("To ayah") { Text("\(to) of \(count)").monospacedDigit().foregroundStyle(Palette.goldDeep) }
                        }
                    } footer: {
                        Text(locked ? "The ayat cannot change once the lesson has been practised." : length)
                    }
                    .disabled(locked)
                    Section {
                        Toggle("For a certain day", isOn: Binding { due != nil } set: { due = $0 ? QaidaLessonStore.noon(.now) : nil }).tint(Palette.green)
                        if let day = due {
                            DatePicker("Day", selection: Binding { day } set: { due = QaidaLessonStore.noon($0) }, displayedComponents: .date)
                        }
                    }
                    Section("Lesson setup") { QuranSetupRows(practice: practice, setup: $setup) }
                } else {
                    ProgressView().frame(maxWidth: .infinity)
                }
            }
            .navigationTitle(old == nil ? "New Lesson" : "Edit Lesson")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(old == nil ? "Make" : "Save") {
                        save()
                        dismiss()
                    }
                    .disabled(!ready)
                }
            }
            .onChange(of: from) { if to < from { to = from } }
            .onChange(of: surah) { if ready { to = 1 } }
            .task { await prepare() }
        }
        .presentationDetents([.large])
    }

    private var length: String {
        guard let lines = QuranLessonStore.shared.lines(practice) else { return "" }
        let range = lines.place(surah: surah, ayah: from)..<(lines.place(surah: surah, ayah: max(from, to)) + 1)
        if practice == .hifz { return QuranLines.describe(lines.lines(range)) }
        return "\(QuranLines.describe(lines.lines(range))) · about \(lines.minutes(range, repeats: setup.repeats)) min"
    }

    private func prepare() async {
        let store = QuranLessonStore.shared
        await store.prepare()
        guard !ready, let lines = store.lines(practice) else { return }
        guard old == nil else { ready = true; return }
        // The next lesson, from where the child is.
        let start = store.position(practice, of: child?.id)
        let amount = store.track(practice, of: child?.id).amount ?? 50
        let end = QaidaPlanner.end(from: start, amount: amount, weights: lines.weights, groups: lines.surahs, strict: true)
        surah = lines.surahs[start]
        Task {
            from = lines.ayahs[start]
            to = lines.ayahs[max(start, end - 1)]
            ready = true
        }
    }

    private func save() {
        let lines = QuranLessonStore.shared.lines(practice)
        var lesson = old ?? QuranLessonPlan(practice: practice, child: child?.name ?? "", childID: child?.id, surah: surah, surahName: "", from: from, to: to)
        lesson.surah = surah
        lesson.surahName = MushafModel.shared.text?.chapter(surah)?.name ?? "Surah \(surah)"
        lesson.from = from
        lesson.to = max(from, to)
        lesson.lines = lines.map { $0.lines($0.place(surah: surah, ayah: from)..<($0.place(surah: surah, ayah: max(from, to)) + 1)) }
        lesson.due = due
        lesson.setup = setup
        onSave(lesson)
    }
}

struct QuranLessonDetailView: View {
    let id: UUID
    @State private var store = QuranLessonStore.shared
    @State private var running: NazraLessonRun?
    @State private var reviewing = false
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        if let lesson = store.lesson(id) {
            content(lesson)
        } else {
            ContentUnavailableView("Lesson deleted", systemImage: "trash")
        }
    }

    private func content(_ lesson: QuranLessonPlan) -> some View {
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
                    .fullScreenCover(isPresented: $reviewing) { QuranAttemptContent(lessonID: id, attemptID: best.id, reviewOnly: true) }
                }
                Button { running = NazraLessonRun(lesson) } label: {
                    Label(lesson.attempts.isEmpty ? "Start Lesson" : "Practise Again", systemImage: "play.fill")
                        .font(.headline)
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent)
                .tint(Palette.gold)
                .listRowSeparator(.hidden)
                let missed = lesson.missed
                if !missed.isEmpty {
                    Button { running = NazraLessonRun(lesson, kind: .missed) } label: {
                        Label(missed.count == 1 ? "Practise the Missed Ayah (\(missed[0]))" : "Practise the Missed Ayat (\(missed.count))", systemImage: "target")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 4)
                    }
                    .buttonStyle(.bordered)
                    .tint(Palette.goldDeep)
                }
            }

            if lesson.attempts.count == 1 {
                // One attempt is shown as it is, without a list to open it from.
                Section {
                    QuranAttemptContent(lessonID: lesson.id, attemptID: lesson.attempts[0].id, review: !lesson.passed)
                        .listRowInsets(EdgeInsets())
                        .listRowBackground(Color.clear)
                } footer: {
                    Text(FamilySession.shared.recordingsOn
                        ? "Your child’s best recitation of each ayah is kept on this \(Device.name), and synced to the family’s parents."
                        : "Your child’s best recitation of each ayah is kept on this \(Device.name) only, and leaves it only when you tap Share.")
                }
            } else if !lesson.attempts.isEmpty {
                Section {
                    ForEach(lesson.attempts.reversed()) { attempt in
                        NavigationLink {
                            QuranAttemptView(lessonID: lesson.id, attemptID: attempt.id)
                        } label: {
                            attemptRow(lesson, attempt)
                        }
                    }
                } header: {
                    Text("History")
                } footer: {
                    Text(FamilySession.shared.recordingsOn
                        ? "Your child’s best recitation of each ayah is kept on this \(Device.name), and synced to the family’s parents."
                        : "Your child’s best recitation of each ayah is kept on this \(Device.name) only, and leaves it only when you tap Share.")
                }
            }
        }
        .dauraScreen()
        .navigationTitle(lesson.child.isEmpty ? "Lesson" : lesson.child)
        .navigationBarTitleDisplayMode(.inline)
        .fullScreenCover(item: $running) { QuranLessonPractice(run: $0) }
    }

    private func summary(_ lesson: QuranLessonPlan) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("\(lesson.status.title)\(lesson.due.map { " · \(QaidaPlanDate.name($0))" } ?? "")")
                    .font(.caption.weight(.bold)).textCase(.uppercase)
                    .foregroundStyle(lesson.passed ? Palette.green : Palette.goldDeep)
                Spacer()
                if let best = lesson.best { QaidaStars(score: best.score) }
            }
            Text(lesson.surahName).font(.title3.weight(.bold)).foregroundStyle(Palette.ink)
            Text(lesson.range).font(.subheadline.weight(.medium)).foregroundStyle(Palette.ink)
            Text("\(QuranLessonRow.length(lesson)) · pass at \(QaidaLessonReport.percent(lesson.minimum))").font(.subheadline).foregroundStyle(Palette.muted)
            if let best = lesson.best {
                Text("Best \(QaidaLessonReport.percent(best.score))").font(.subheadline.weight(.semibold))
                    .foregroundStyle(lesson.passed ? Palette.green : PracticeSummaryCard.color(best.score))
            }
        }
        .padding(.vertical, 4)
        .listRowSeparator(.hidden)
    }

    private func attemptRow(_ lesson: QuranLessonPlan, _ attempt: QuranAttempt) -> some View {
        let whole = lesson.complete(attempt)
        return HStack {
            VStack(alignment: .leading, spacing: 3) {
                Text(lesson.title(of: attempt)).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink)
                HStack(spacing: 6) {
                    Text("\(attempt.date.formatted(date: .omitted, time: .shortened)) · \(QaidaLessonReport.duration(attempt.seconds))")
                    if whole.hasRecordings { Image(systemName: "waveform").accessibilityLabel("Has recordings") }
                }
                .font(.caption)
                .foregroundStyle(Palette.muted)
            }
            Spacer()
            Text(QaidaLessonReport.percent(whole.score))
                .font(.subheadline.weight(.bold).monospacedDigit())
                .foregroundStyle(whole.score >= lesson.minimum - 0.0001 ? Palette.green : PracticeSummaryCard.color(whole.score))
        }
    }
}

/// The report of one attempt: the whole lesson as it stood after it, to look at and to share.
struct QuranAttemptView: View {
    let lessonID: UUID
    let attemptID: UUID
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let lesson = QuranLessonStore.shared.lesson(lessonID)
        ScrollView {
            QuranAttemptContent(lessonID: lessonID, attemptID: attemptID) { dismiss() }
                .padding(16)
                .frame(maxWidth: 680)
                .frame(maxWidth: .infinity)
        }
        .dauraScreen(readable: false)
        .navigationTitle(lesson.flatMap { lesson in lesson.attempts.first { $0.id == attemptID }.map { lesson.title(of: $0) } } ?? "Attempt")
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// How an attempt went, the ways to share it, and deleting it: on its own screen, or on the lesson's when it is the only one.
struct QuranAttemptContent: View {
    let lessonID: UUID
    let attemptID: UUID
    /// After it is deleted.
    var deleted: () -> Void = {}
    /// Only the playing back of the attempt, over the whole screen.
    var reviewOnly = false
    /// Whether it has its own button to play it back; not where the screen around it has one.
    var review = true
    @State private var store = QuranLessonStore.shared
    @State private var sounds: SurahSounds?
    @State private var reviewing = false
    @State private var confirmDelete = false
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue

    var body: some View {
        Group {
            if reviewOnly, let lesson = store.lesson(lessonID), let attempt = lesson.attempts.first(where: { $0.id == attemptID }), let sounds {
                QuranReviewView(report: report(lesson, attempt, sounds, sound: false), voices: { QuranVideoExporter.sounds(lesson, attempt) }, name: lesson.child)
            } else if let lesson = store.lesson(lessonID), let attempt = lesson.attempts.first(where: { $0.id == attemptID }), let sounds {
                let whole = lesson.complete(attempt)
                VStack(spacing: 16) {
                    PracticeSummaryCard(report: report(lesson, attempt, sounds, sound: false),
                                        share: { report(lesson, attempt, sounds, sound: true) }, hasRecording: whole.hasRecordings, showsShare: false)
                    if whole.hasRecordings, review {
                        Button { reviewing = true } label: {
                        Label("Review the Recitation", systemImage: "play.rectangle.fill").foregroundStyle(.white).font(.body.weight(.semibold))
                            .frame(maxWidth: .infinity).padding(.vertical, 6)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(Palette.green)
                    .accessibilityHint("Plays the recording over the whole screen, with the words in their colours")
                        .fullScreenCover(isPresented: $reviewing) {
                            QuranReviewView(report: report(lesson, attempt, sounds, sound: false), voices: { QuranVideoExporter.sounds(lesson, attempt) }, name: lesson.child)
                        }
                    }
                    QuranAttemptShare(report: { report(lesson, attempt, sounds, sound: false) },
                                      sounds: { QuranVideoExporter.sounds(lesson, attempt) }, name: lesson.child, hasRecording: whole.hasRecordings)
                    FamilyCommentsSection(attempt: attempt.id, child: lesson.childID)
                    // The answer to a quiz question goes with the quiz result, and is deleted there.
                    if lesson.quiz == nil {
                        Button(role: .destructive) { confirmDelete = true } label: {
                            Label("Delete Attempt", systemImage: "trash").font(.body.weight(.semibold)).foregroundStyle(.red)
                                .frame(maxWidth: .infinity).padding(.vertical, 4)
                        }
                        .buttonStyle(.bordered)
                        .tint(.red)
                        .parentOnly() // only a parent deletes results
                    }
                }
            } else {
                ProgressView().frame(maxWidth: .infinity).padding(60)
            }
        }
        .task {
            await MushafModel.shared.loadText()
            if let surah = store.lesson(lessonID)?.surah { sounds = try? await RecitationChecker.surah(surah) }
        }
        .alert("Delete this attempt?", isPresented: $confirmDelete) {
            Button("Delete Attempt", role: .destructive) {
                store.deleteAttempt(attemptID, in: lessonID)
                deleted()
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Its score and recordings are deleted, with the missed ayat practised after it.")
        }
    }

    private func report(_ lesson: QuranLessonPlan, _ attempt: QuranAttempt, _ sounds: SurahSounds, sound withSound: Bool) -> PracticeReport {
        let whole = lesson.complete(attempt)
        let words = whole.ayat.reduce(0) { $0 + $1.levels.count }, right = whole.ayat.reduce(0) { $0 + $1.correct }
        let passed = whole.score >= lesson.minimum - 0.0001
        func count(_ level: Follower.Level) -> Int { whole.ayat.reduce(0) { $0 + $1.levels.count { $0 == level.rawValue } } }
        var recording = Data()
        let flow = lesson.isFlow(attempt)
        for ayah in whole.ayat where withSound {
            guard let url = QuranLessonStore.recordingURL(ayah, attempt: attempt.id), let data = try? Data(contentsOf: url), data.count > 44 else { continue }
            recording += data.dropFirst(44) + Data(count: flow ? 0 : 16000) // half a second between ayat, unless it is one take
        }
        var lines = ["\(right) of \(words) words correct", "\(passed ? "Passed" : "Not passed yet") · \(QaidaLessonReport.percent(lesson.minimum)) passes"]
        if !lesson.child.isEmpty { lines.insert(lesson.child, at: 0) }
        lines.append("\(lesson.title(of: attempt)) · \(QaidaLessonReport.duration(whole.seconds))")
        let tajweed = attempt.tajweed == true
        return PracticeReport(
            title: lesson.practice == .nazra ? "Nazra Quran Lesson" : "Hifz Lesson", surah: lesson.surahName, ayat: lesson.range, date: attempt.date,
            score: QaidaLessonReport.percent(whole.score), ratio: whole.score,
            headline: passed ? (right == words ? "Masha'Allah! All correct" : "Masha'Allah! Lesson passed") : whole.score >= 0.6 ? "Good, keep going" : "Keep practising",
            lines: lines,
            tallies: [.init(count: count(.ok), title: "correct", color: Palette.green)]
                + (tajweed ? [.init(count: count(.tip), title: "with a tip", color: Palette.tip)] : [])
                + [.init(count: count(.maybe), title: "to improve", color: Palette.goldDeep), .init(count: count(.likely), title: "missed", color: .red)],
            rows: whole.ayat.map { ayah in
                let plain = sounds.ayat.indices.contains(ayah.ayah - 1) ? sounds.ayat[ayah.ayah - 1] : []
                var levels: [Int: Follower.Level] = [:]
                for (index, name) in ayah.levels.enumerated() { levels[index] = Follower.Level(rawValue: name) ?? .likely }
                return .init(id: ayah.ayah, number: ayah.ayah, note: "Ayah \(ayah.ayah)",
                             words: MushafModel.shared.spelled(plain, surah: lesson.surah, ayah: ayah.ayah, font: arabicFont),
                             levels: levels, tips: (ayah.tips ?? [:]).mapValues { $0.compactMap(Rule.init(rawValue:)) })
            },
            recording: recording.isEmpty ? nil : Recording(sound: recording), mode: tajweed ? .tajweed : .basic)
    }
}
