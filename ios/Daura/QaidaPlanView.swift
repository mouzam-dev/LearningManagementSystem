import SwiftUI

// MARK: - Lesson setup

/// Repeat, tries, passing score and speed.
struct QaidaSetupFields: View {
    @Binding var setup: QaidaLessonSetup
    @State private var cameraRefused = false

    var body: some View {
        choice("Repeat", "How many times each item plays before your child recites", value: $setup.repeats, unit: "time")
        choice("Tries", "After a try that is not right, it plays once more. The best try counts", value: $setup.tries, unit: "try")
        // In whole percents, as steps of 0.05 drift and 70% might not pass 70%.
        Stepper(value: Binding { Int((setup.minimum * 100).rounded()) } set: { setup.minimum = Double($0) / 100 }, in: 40...100, step: 5) {
            LabeledContent("Score to pass") {
                Text(QaidaLessonReport.percent(setup.minimum)).monospacedDigit().foregroundStyle(Palette.goldDeep)
            }
        }
        Picker("Speed", selection: $setup.speed) {
            ForEach(QaidaLessonPlan.Speed.allCases, id: \.self) { Text($0.title).tag($0) }
        }
        // Off until a parent turns it on, which is when the camera is asked for.
        Toggle(isOn: Binding { setup.camera == true } set: { on in
            guard on else { return setup.camera = nil }
            setup.camera = true
            Task {
                guard !(await QaidaCamera.request()) else { return }
                setup.camera = nil
                cameraRefused = true
            }
        }) {
            VStack(alignment: .leading, spacing: 4) {
                Text("Record video")
                Text("Films your child on the front camera while they recite, to show in a corner of the shared video. The clips stay on this \(Device.name).")
                    .font(.caption).foregroundStyle(Palette.muted)
            }
        }
        .tint(Palette.green)
        .alert("Daura cannot use the camera", isPresented: $cameraRefused) {
            if QaidaCamera.front != nil, let settings = URL(string: UIApplication.openSettingsURLString) {
                Button("Open Settings") { UIApplication.shared.open(settings) }
            }
            Button("OK", role: .cancel) {}
        } message: {
            Text(QaidaCamera.front == nil ? "This \(Device.name) has no front camera." : "Allow the camera for Daura in Settings, then turn this on again.")
        }
    }

    private func choice(_ title: String, _ detail: String, value: Binding<Int>, unit: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
            Picker(title, selection: value) {
                ForEach(1...3, id: \.self) { count in
                    Text(unit == "time" ? "\(count) \(count == 1 ? "time" : "times")" : "\(count) \(count == 1 ? "try" : "tries")").tag(count)
                }
            }
            .pickerStyle(.segmented)
            Text(detail).font(.caption).foregroundStyle(Palette.muted)
        }
        .padding(.vertical, 4)
    }
}

/// The setup used by every lesson without its own, in Settings and from the Qaida.
struct QaidaDefaultsView: View {
    @State private var store = QaidaLessonStore.shared

    var body: some View {
        @Bindable var store = store
        Form {
            Section {
                QaidaSetupFields(setup: $store.defaults)
            } footer: {
                Text("Used by every lesson, unless you give one its own setup. Lessons already practised keep the setup they had. Checking was tested on adult voices, so with a child start with 60–70% to pass.")
            }
            Section {
                Button("Reset to Daura’s Defaults") { store.defaults = QaidaLessonSetup() }
                    .disabled(store.defaults == QaidaLessonSetup())
            }
        }
        .dauraScreen()
        .navigationTitle("Lesson Setup")
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// The setup inside a lesson: closed, it says what applies; open, it can be changed for this lesson.
struct QaidaSetupPanel: View {
    /// nil while the defaults apply.
    @Binding var own: QaidaLessonSetup?
    @State private var open = false

    var body: some View {
        Section {
            DisclosureGroup(isExpanded: $open) {
                // It starts as the default setup, and is the lesson's own once anything in it is changed.
                QaidaSetupFields(setup: Binding { own ?? QaidaLessonStore.shared.defaults } set: { changed in
                    own = changed == QaidaLessonStore.shared.defaults ? nil : changed
                })
            } label: {
                VStack(alignment: .leading, spacing: 3) {
                    Label("Lesson setup", systemImage: "slider.horizontal.3").foregroundStyle(Palette.ink)
                    Text((own ?? QaidaLessonStore.shared.defaults).summary).font(.caption).foregroundStyle(Palette.muted)
                }
            }
            .tint(Palette.goldDeep)
        }
    }
}

// MARK: - Planning lessons

/// How much to do each day.
struct QaidaPace: Identifiable {
    var title: String
    var amount: Int
    var id: Int { amount }

    static let all = [QaidaPace(title: "Easy", amount: 5), QaidaPace(title: "Steady", amount: 10), QaidaPace(title: "More", amount: 15)]

    /// The one to suggest, and why: how the last lessons went, or else the child's age.
    @MainActor static func suggested(for child: Child?) -> (amount: Int, reason: String) {
        let last = QaidaLessonStore.shared.lessons
            .filter { $0.quick == nil && $0.childID == child?.id }
            .flatMap(\.fullAttempts).sorted { $0.date < $1.date }.suffix(3)
        if last.count == 3 {
            let average = last.reduce(0) { $0 + $1.score } / 3
            if average < 0.65 { return (5, "the last lessons were hard") }
            if average >= 0.9 { return (15, "the last lessons went very well") }
            return (10, "the last lessons went well")
        }
        guard let age = child?.age else { return (10, "a good start for most") }
        return (age <= 5 ? 5 : age <= 9 ? 10 : 15, "age \(age)")
    }
}

/// Assigns the next lessons, one for each practice day.
struct QaidaPlanView: View {
    let child: Child?
    @Environment(\.dismiss) private var dismiss
    @State private var store = QaidaLessonStore.shared
    @State private var from: String
    @State private var amount: Int
    @State private var amounts: [Date: Int] = [:]
    @State private var count = 5
    @State private var firstDay: Date
    @State private var daysOff: Set<Int>
    @State private var skipped: Set<Date> = []
    @State private var own: QaidaLessonSetup?
    private let taken: Set<Date>
    private let suggestion: (amount: Int, reason: String)

    init(child: Child?) {
        self.child = child
        let store = QaidaLessonStore.shared, calendar = Calendar.current
        let track = store.track(of: child?.id), planned = store.planned(for: child?.id)
        suggestion = QaidaPace.suggested(for: child)
        taken = Set(planned.compactMap(\.due).map(calendar.startOfDay))
        let today = calendar.startOfDay(for: .now)
        // Today is over once its lesson is done.
        var first = today
        if case .done = store.today(for: child?.id) { first = QaidaPlanner.following(today) }
        if let last = taken.max(), last >= first { first = QaidaPlanner.following(last) }
        _from = State(initialValue: QaidaBook.all[store.position(of: child?.id)].id)
        _amount = State(initialValue: track.amount ?? suggestion.amount)
        _daysOff = State(initialValue: track.daysOff ?? [])
        _firstDay = State(initialValue: first)
    }

    private var start: Int { QaidaBook.place(of: from) ?? 0 }

    private var days: [QaidaPlanner.Day] {
        let start = start
        return QaidaPlanner.days(count: count, from: firstDay, weights: Array(QaidaBook.weights[start...]), groups: Array(QaidaBook.numbers[start...]),
                                 amount: amount, amounts: amounts, daysOff: daysOff, taken: taken, skipped: skipped)
    }

    private func marks(_ range: Range<Int>, from start: Int) -> [QaidaMark] { Array(QaidaBook.all[(range.lowerBound + start)..<(range.upperBound + start)]) }

    var body: some View {
        let days = days, start = start
        let lessons = days.count { $0.items != nil }
        NavigationStack {
            Form {
                Section {
                    QaidaMarkChooser(title: "Start from", selection: $from)
                } footer: {
                    Text(child.map { "Goes on from where \($0.firstName) is. Change it to repeat something or jump ahead." } ?? "Goes on from where you are. Change it to repeat something or jump ahead.")
                }

                Section {
                    HStack(spacing: 8) {
                        ForEach(QaidaPace.all) { pace in paceCard(pace, start: start) }
                    }
                    .alignmentGuide(.listRowSeparatorLeading) { _ in 8 }
                    .listRowInsets(EdgeInsets(top: 12, leading: 12, bottom: 12, trailing: 12))
                    Stepper(value: $amount, in: 2...30) {
                        LabeledContent(QaidaBook.numbers[start] == 1 ? "Letters a day" : "Words a day") {
                            Text("\(amount)").monospacedDigit().foregroundStyle(Palette.goldDeep)
                        }
                    }
                } header: {
                    Text("Each day")
                } footer: {
                    Text("Suggested: \(QaidaPace.all.first { $0.amount == suggestion.amount }?.title ?? "Steady"), \(suggestion.reason). A long phrase counts as three words.")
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
                    ForEach(days) { day in
                        dayRow(day, start: start)
                    }
                    if days.isEmpty { Text("Choose at least one practice day.").foregroundStyle(Palette.muted) }
                } header: {
                    Text("Lessons")
                } footer: {
                    Text("Tap ••• on a day to skip it or change how much there is. Nothing is lost: the rest moves on.")
                }

                QaidaSetupPanel(own: $own)
            }
            .navigationTitle(child.map { "Plan for \($0.firstName)" } ?? "Plan Lessons")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
            .safeAreaInset(edge: .bottom) {
                Button { assign(days, start: start) } label: {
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
        .presentationDetents([.large])
    }

    private func paceCard(_ pace: QaidaPace, start: Int) -> some View {
        let chosen = amount == pace.amount
        let end = QaidaPlanner.end(from: start, amount: pace.amount, weights: QaidaBook.weights, groups: QaidaBook.numbers)
        let marks = Array(QaidaBook.all[start..<end])
        return Button { withAnimation(.snappy) { amount = pace.amount; amounts = [:] } } label: {
            VStack(spacing: 4) {
                Text(pace.title).font(.subheadline.weight(.bold)).foregroundStyle(chosen ? Palette.green : Palette.ink)
                Text("\(pace.amount) \(QaidaBook.numbers[start] == 1 ? "letters" : "words")").font(.caption.weight(.medium)).foregroundStyle(Palette.ink)
                Text("~\(QaidaBook.minutes(marks, repeats: (own ?? store.defaults).repeats)) min").font(.caption).foregroundStyle(Palette.muted)
                Text(pace.amount == suggestion.amount ? "Suggested" : " ")
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(Palette.goldDeep)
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

    @ViewBuilder
    private func dayRow(_ day: QaidaPlanner.Day, start: Int) -> some View {
        HStack(spacing: 12) {
            QaidaDateBlock(date: day.date, faded: day.items == nil)
            if let range = day.items {
                let marks = marks(range, from: start)
                VStack(alignment: .leading, spacing: 3) {
                    Text(QaidaBook.describe(marks)).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink).lineLimit(1).minimumScaleFactor(0.75)
                    Text("~\(QaidaBook.minutes(marks, repeats: (own ?? store.defaults).repeats)) min · \(topic(marks))")
                        .font(.caption)
                        .foregroundStyle(Palette.muted)
                        .lineLimit(1)
                }
                Spacer(minLength: 4)
                QaidaEnds(marks: marks)
                Menu {
                    Button { withAnimation { _ = skipped.insert(day.date) } } label: { Label("Skip This Day", systemImage: "moon.zzz") }
                    Picker("Amount", selection: Binding { amounts[day.date] ?? amount } set: { amounts[day.date] = $0 }) {
                        ForEach(Array(Set([3, 5, 8, 10, 12, 15, 20, amount, amounts[day.date] ?? amount])).sorted(), id: \.self) { Text("\($0) \(QaidaBook.numbers[start] == 1 ? "letters" : "words")").tag($0) }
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

    private func topic(_ marks: [QaidaMark]) -> String {
        let number = marks.first.map(QaidaBook.number)
        return QaidaBook.lessons.first { $0.number == number }?.english ?? ""
    }

    private func assign(_ days: [QaidaPlanner.Day], start: Int) {
        let now = Date()
        let new: [QaidaLessonPlan] = days.compactMap { day in
            guard let range = day.items, let first = marks(range, from: start).first, let last = marks(range, from: start).last else { return nil }
            var lesson = QaidaLessonPlan(created: now, child: child?.name ?? "", childID: child?.id, from: first.id, to: last.id)
            lesson.setup = own ?? store.defaults
            lesson.own = own != nil
            lesson.due = QaidaLessonStore.noon(day.date)
            return lesson
        }
        store.assign(new, amount: amount, daysOff: daysOff, for: child?.id)
        dismiss()
    }
}

/// The week as seven circles; tapping one makes it a day off, or a practice day again.
struct QaidaWeekdayPicker: View {
    @Binding var daysOff: Set<Int>

    var body: some View {
        let calendar = Calendar.current
        HStack(spacing: 0) {
            ForEach(0..<7, id: \.self) { offset in
                let day = (calendar.firstWeekday - 1 + offset) % 7 + 1
                let off = daysOff.contains(day)
                Button { if off { daysOff.remove(day) } else { daysOff.insert(day) } } label: {
                    Text(calendar.veryShortStandaloneWeekdaySymbols[day - 1])
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(off ? Palette.muted : Palette.card)
                        .frame(width: 38, height: 38)
                        .background(off ? Palette.line.opacity(0.5) : Palette.green, in: Circle())
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(calendar.standaloneWeekdaySymbols[day - 1])
                .accessibilityValue(off ? "Day off" : "Practice day")
            }
        }
    }
}

/// A day as in a calendar: "Tue" over "22".
struct QaidaDateBlock: View {
    let date: Date
    var faded = false

    var body: some View {
        let today = Calendar.current.isDateInToday(date)
        VStack(spacing: 0) {
            Text(today ? "Today" : date.formatted(.dateTime.weekday(.abbreviated))).font(.caption2.weight(.bold)).foregroundStyle(today ? Palette.goldDeep : Palette.muted)
            Text(date.formatted(.dateTime.day())).font(.headline.monospacedDigit()).foregroundStyle(faded ? Palette.muted : Palette.ink)
        }
        .lineLimit(1)
        .minimumScaleFactor(0.7)
        .frame(width: 42, height: 42)
        .background((today ? Palette.gold : Palette.ink).opacity(faded ? 0.03 : 0.07), in: RoundedRectangle(cornerRadius: 11))
        .accessibilityElement()
        .accessibilityLabel(date.formatted(.dateTime.weekday(.wide).day().month(.wide)))
    }
}

/// The first and last item of a lesson, in reading order.
struct QaidaEnds: View {
    let marks: [QaidaMark]

    var body: some View {
        HStack(spacing: 4) {
            if let first = marks.first { QaidaItemTile(mark: first, size: 27) }
            if marks.count > 1, let last = marks.last {
                Text("…").font(.caption).foregroundStyle(Palette.muted)
                QaidaItemTile(mark: last, size: 27)
            }
        }
        .environment(\.layoutDirection, .rightToLeft)
        .accessibilityHidden(true)
    }
}

// MARK: - The plan on the Qaida screen

/// What the child does today: the lesson, or what comes next.
struct QaidaTodayCard: View {
    let child: Child?
    let today: QaidaToday
    /// Whether anything says yet where the child is.
    let placed: Bool
    var start: (QaidaLessonPlan) -> Void
    var open: (QaidaLessonPlan) -> Void
    var plan: () -> Void
    var setStart: () -> Void

    private var store: QaidaLessonStore { .shared }
    private var name: String { child?.firstName ?? "you" }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            switch today {
            case .lesson(let lesson, let late): lessonContent(lesson, late: late)
            case .done(let lesson):
                Button { open(lesson) } label: {
                    HStack(spacing: 10) {
                        heading("Today", "Done for today!", "\(lesson.topic) · \(QaidaLessonReport.percent(lesson.best?.score ?? 0))", symbol: "checkmark.seal.fill")
                        Image(systemName: "chevron.right").font(.subheadline.weight(.semibold)).foregroundStyle(.white.opacity(0.75)).accessibilityHidden(true)
                    }
                    .multilineTextAlignment(.leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityHint("Opens the lesson")
                if let next = store.planned(for: child?.id).first {
                    main("Do the Next One Early", symbol: "play.fill") { start(next) }
                } else if Family.canPlan {
                    main("Plan the Next Lessons", symbol: "calendar.badge.plus", action: plan)
                }
            case .free(let next):
                heading("Today", "Day off", "Next: \(QaidaPlanDate.name(next.due)) · \(next.topic)", symbol: "moon.zzz.fill")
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
                            "Choose the first letter or word not learnt yet. Lessons go on from there.", symbol: "mappin.and.ellipse")
                    main("Set Where \(child == nil ? "I Am" : "\(name) Is")", symbol: "mappin", action: setStart)
                    Button("Start from the beginning") { plan() }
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
    private func lessonContent(_ lesson: QaidaLessonPlan, late: Int) -> some View {
        let items = lesson.items
        HStack(alignment: .top) {
            Button { open(lesson) } label: {
                VStack(alignment: .leading, spacing: 5) {
                    caption(late > 0 ? "From \(QaidaPlanDate.name(lesson.due))" : "Today’s lesson")
                    Text(lesson.topic).font(.title2.weight(.bold))
                    if let arabic = lesson.arabic { Text(arabic).arabicFont(size: 24).lineLimit(1).minimumScaleFactor(0.7) }
                    Text("\(QaidaBook.describe(items)) · ~\(QaidaBook.minutes(items, repeats: lesson.repeats)) min")
                        .font(.subheadline)
                        .foregroundStyle(.white.opacity(0.85))
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityHint("Opens the lesson")
            Menu {
                Button { withAnimation { store.takeOff(.now, for: child?.id) } } label: { Label("Day Off Today", systemImage: "moon.zzz") }.parentOnly()
                Button { open(lesson) } label: { Label("Lesson Details", systemImage: "info.circle") }
            } label: {
                Image(systemName: "ellipsis").font(.body.weight(.semibold)).frame(width: 40, height: 40).background(.white.opacity(0.14), in: Circle())
            }
            .accessibilityLabel("Options for today’s lesson")
        }
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                ForEach(items.prefix(12), id: \.id) { QaidaItemTile(mark: $0, size: 40) }
            }
        }
        .environment(\.layoutDirection, .rightToLeft)
        main(lesson.unfinished.map { "Continue · \($0.progress)" } ?? (lesson.attempts.isEmpty ? "Start Lesson" : "Try Again · best \(QaidaLessonReport.percent(lesson.best?.score ?? 0))"), symbol: "play.fill") { start(lesson) }
        if late > 0, Family.canPlan {
            Button { withAnimation { store.catchUp(for: child?.id) } } label: {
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

enum QaidaPlanDate {
    /// "today", "tomorrow", or "Tue 22 Dec".
    static func name(_ date: Date?) -> String {
        guard let date else { return "" }
        let calendar = Calendar.current
        if calendar.isDateInToday(date) { return "today" }
        if calendar.isDateInTomorrow(date) { return "tomorrow" }
        if calendar.isDateInYesterday(date) { return "yesterday" }
        return date.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated))
    }
}

/// The days ahead: each with its lesson, or free.
struct QaidaScheduleCard: View {
    let child: Child?
    let planned: [QaidaLessonPlan]
    /// The lesson already on the card above.
    let shownAbove: UUID?
    var open: (QaidaLessonPlan) -> Void
    @State private var all = false

    private struct Row: Identifiable {
        var date: Date
        var lesson: QaidaLessonPlan?
        var id: String { lesson?.id.uuidString ?? "\(date.timeIntervalSince1970)" }
    }

    private var rows: [Row] {
        let calendar = Calendar.current
        var rows: [Row] = [], day = calendar.startOfDay(for: .now)
        let ahead = planned.filter { calendar.startOfDay(for: $0.due!) >= day }
        for lesson in ahead {
            let due = calendar.startOfDay(for: lesson.due!)
            while day < due, rows.count < 60 {
                // Today without a lesson shows on the card above.
                if !calendar.isDateInToday(day) { rows.append(Row(date: day)) }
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
    private func content(_ lesson: QaidaLessonPlan) -> some View {
        let items = lesson.items
        Button { open(lesson) } label: {
            HStack(spacing: 8) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(lesson.topic).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink)
                    Text(QaidaBook.describe(items) + (lesson.own == true ? " · own setup" : "")).font(.caption).foregroundStyle(Palette.muted)
                }
                .lineLimit(1)
                Spacer(minLength: 4)
                QaidaEnds(marks: items)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        Menu {
            Button { open(lesson) } label: { Label("Open Lesson", systemImage: "book") }
            Button { withAnimation { QaidaLessonStore.shared.takeOff(lesson.due!, for: child?.id) } } label: { Label("Make It a Day Off", systemImage: "moon.zzz") }.parentOnly()
            // One with history is deleted from its own screen, which asks first.
            if lesson.attempts.isEmpty, lesson.unfinished == nil, Family.canPlan {
                Button(role: .destructive) { withAnimation { QaidaLessonStore.shared.delete(lesson.id) } } label: { Label("Delete Lesson", systemImage: "trash") }
            }
        } label: {
            Image(systemName: "ellipsis").font(.subheadline.weight(.semibold)).foregroundStyle(Palette.muted).frame(width: 30, height: 40).contentShape(Rectangle())
        }
        .accessibilityLabel("Options for \(QaidaPlanDate.name(lesson.due))")
    }
}

/// Sets where the child is today, on its own sheet.
struct QaidaStartSheet: View {
    let child: Child?
    /// Called as soon as the place is set.
    var placed: () -> Void
    /// Closes the sheet.
    var done: () -> Void
    /// What comes before the place just set, to offer a quiz on.
    @State private var earlier: EarlierContent?

    var body: some View {
        if let child, let earlier {
            NavigationStack { EarlierQuizOffer(child: child, earlier: [earlier], done: done) }
        } else {
            chooser
        }
    }

    private var chooser: some View {
        let store = QaidaLessonStore.shared
        let selection = Binding {
            store.track(of: child?.id).start ?? QaidaBook.all[0].id
        } set: { mark in
            let before = store.track(of: child?.id).start
            store.setStart(mark, for: child?.id)
            placed()
            if let child, mark != before, let content = EarlierContent.qaida(before: mark), !content.isAsked(of: child.id) {
                earlier = content
            } else {
                done()
            }
        }
        return QaidaMarkSheet(title: child.map { "Where Is \($0.firstName)?" } ?? "Where Are You?", selection: selection, atEnd: false, close: {})
    }
}
