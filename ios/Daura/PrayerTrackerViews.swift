import SwiftUI

/// The prayer day being tracked now, and which of its prayers have come in.
private struct TrackedDay {
    var day: Date
    var opens: [PrayerKind: Date]
    var isLastNight: Bool

    init(now: Date, place: PrayerPlace, log: PrayerLog) {
        func times(_ day: Date) -> [PrayerKind: Date] {
            let moments = PrayerCalculator.times(latitude: place.latitude, longitude: place.longitude, on: day)
            return Dictionary(uniqueKeysWithValues: moments.map { ($0.kind, $0.date) })
        }
        let today = times(now)
        day = log.prayerDay(at: now, fajr: today[.fajr] ?? now)
        isLastNight = day != now
        opens = isLastNight ? times(day) : today
    }

    func hasOpened(_ kind: PrayerKind, now: Date) -> Bool { (opens[kind] ?? now) <= now }
}

/// Tick off the five daily prayers on Today, with the current streak. The header opens earlier days.
struct PrayerTrackerCard: View {
    @Environment(AppModel.self) private var model
    private var log: PrayerLog { .shared }

    var body: some View {
        TimelineView(.everyMinute) { context in
            content(now: context.date)
        }
        .card(padding: 16)
    }

    private func content(now: Date) -> some View {
        let tracked = TrackedDay(now: now, place: PrayerPlace.current(model), log: log)
        let count = log.count(on: tracked.day)
        let excused = log.isExcused(tracked.day)
        return VStack(spacing: 14) {
            NavigationLink { PrayerHistoryView() } label: {
                HStack(spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(excused ? "Excused today" : count == 5 ? "All five prayed" : "\(count) of 5 prayed")
                            .font(.headline)
                            .foregroundStyle(Palette.ink)
                            .contentTransition(.numericText())
                        if tracked.isLastNight {
                            Text("Yesterday's prayers, until Fajr")
                                .font(.footnote)
                                .foregroundStyle(Palette.muted)
                        }
                    }
                    Spacer(minLength: 4)
                    StreakBadge(days: log.streak(today: tracked.day))
                    Chevron()
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityHint("Opens earlier days")

            HStack(spacing: 0) {
                ForEach(PrayerKind.daily) { kind in
                    PrayerTick(kind: kind, day: tracked.day, isOpen: tracked.hasOpened(kind, now: now), size: 46, showsTitle: true)
                        .frame(maxWidth: .infinity)
                }
            }
        }
        .animation(.snappy, value: count)
        .sensoryFeedback(.success, trigger: count) { old, new in new == 5 && old < 5 }
    }
}

private struct StreakBadge: View {
    var days: Int

    var body: some View {
        if days > 0 {
            Label("\(days) \(days == 1 ? "day" : "days")", systemImage: "flame.fill")
                .font(.footnote.weight(.semibold))
                .foregroundStyle(Palette.goldDeep)
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(Palette.gold.opacity(0.15), in: Capsule())
                .accessibilityLabel("Streak: \(days) \(days == 1 ? "day" : "days")")
        }
    }
}

/// One prayer's round tick. It can't be ticked before its time comes in.
private struct PrayerTick: View {
    var kind: PrayerKind
    var day: Date
    var isOpen: Bool
    var size: CGFloat
    var showsTitle = false
    private var log: PrayerLog { .shared }

    var body: some View {
        let prayed = log.isPrayed(kind, on: day)
        Button { log.toggle(kind, on: day) } label: {
            VStack(spacing: 6) {
                ZStack {
                    Circle().fill(prayed ? Palette.green : Palette.green.opacity(0.1))
                    Image(systemName: prayed ? "checkmark" : kind.symbol)
                        .font(.system(size: size * 0.38, weight: prayed ? .bold : .medium))
                        .foregroundStyle(prayed ? Palette.card : Palette.green)
                        .contentTransition(.symbolEffect(.replace))
                }
                .frame(width: size, height: size)
                if showsTitle {
                    Text(kind.title)
                        .font(.caption.weight(.medium))
                        .foregroundStyle(Palette.ink)
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                }
            }
            .frame(minWidth: 44, minHeight: 44)
            .contentShape(Rectangle())
            .opacity(isOpen || prayed ? 1 : 0.35)
        }
        .buttonStyle(.plain)
        .disabled(!isOpen && !prayed)
        .sensoryFeedback(.selection, trigger: prayed)
        .accessibilityLabel(kind.title)
        .accessibilityValue(prayed ? "Prayed" : isOpen ? "Not ticked" : "Not time yet")
        .accessibilityAddTraits(prayed ? .isSelected : [])
    }
}

/// The last two weeks, where missed ticks can be filled in and days marked as excused.
struct PrayerHistoryView: View {
    @Environment(AppModel.self) private var model
    private var log: PrayerLog { .shared }
    private static let shownDays = 14

    var body: some View {
        TimelineView(.everyMinute) { context in
            let now = context.date
            let tracked = TrackedDay(now: now, place: PrayerPlace.current(model), log: log)
            List {
                Section {
                    HStack {
                        Text("Current streak").foregroundStyle(Palette.ink)
                        Spacer()
                        let streak = log.streak(today: tracked.day)
                        Text("\(streak) \(streak == 1 ? "day" : "days")")
                            .font(.body.weight(.semibold))
                            .foregroundStyle(Palette.goldDeep)
                    }
                } footer: {
                    Text("Days in a row with all five prayers ticked.")
                }
                Section {
                    ForEach(0..<Self.shownDays, id: \.self) { offset in
                        let day = log.day(before: tracked.day, by: offset)
                        row(day: day) { offset > 0 || tracked.hasOpened($0, now: now) }
                    }
                } header: {
                    Text("Last two weeks")
                } footer: {
                    Text("Left to right: Fajr, Dhuhr, Asr, Maghrib, Isha. Use the menu to mark a day as excused, such as for a period or illness. It keeps your streak. Your prayers are saved only on this \(Device.name).")
                }
            }
        }
        .dauraScreen()
        .navigationTitle("Prayer Tracker")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func row(day: Date, isOpen: @escaping (PrayerKind) -> Bool) -> some View {
        let excused = log.isExcused(day)
        return HStack(spacing: 4) {
            VStack(alignment: .leading, spacing: 1) {
                Text(day.formatted(.dateTime.weekday(.abbreviated)))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Palette.ink)
                Text(day.formatted(.dateTime.day().month(.abbreviated)))
                    .font(.caption)
                    .foregroundStyle(Palette.muted)
            }
            .lineLimit(1)
            .accessibilityElement(children: .combine)
            Spacer(minLength: 0)
            if excused {
                Text("Excused").font(.subheadline).foregroundStyle(Palette.muted).frame(minHeight: 44)
                Spacer(minLength: 0)
            } else {
                ForEach(PrayerKind.daily) { kind in
                    PrayerTick(kind: kind, day: day, isOpen: isOpen(kind), size: 34)
                }
            }
            Menu {
                Button(excused ? "Remove Excused" : "Mark as Excused",
                       systemImage: excused ? "arrow.uturn.backward" : "pause.circle") {
                    withAnimation { log.toggleExcused(day) }
                }
            } label: {
                Image(systemName: "ellipsis").frame(width: 32, height: 44).contentShape(Rectangle())
            }
            .accessibilityLabel("Options for \(day.formatted(.dateTime.weekday(.wide).day().month(.wide)))")
        }
    }
}
