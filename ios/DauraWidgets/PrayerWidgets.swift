import AppIntents
import SwiftUI
import WidgetKit

// MARK: - Prayer times

struct PrayerTimesWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "PrayerTimes", provider: DauraProvider()) { entry in
            PrayerTimesView(entry: entry)
                .widgetURL(DauraLink.prayer.url)
        }
        .configurationDisplayName("Prayer Times")
        .description("The next prayer with a countdown, and today's times.")
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryCircular, .accessoryRectangular, .accessoryInline])
    }
}

struct PrayerTimesView: View {
    var entry: DauraEntry
    @Environment(\.widgetFamily) private var family

    var body: some View {
        Group {
            if let next = entry.next {
                switch family {
                case .accessoryCircular: circular(next)
                case .accessoryRectangular: rectangular(next)
                case .accessoryInline: Label("\(next.kind.title) \(next.date.shortTime)", systemImage: next.kind.symbol)
                case .systemMedium: medium(next)
                default: small(next)
                }
            } else if family.isAccessory {
                Image(systemName: "moon.stars.fill")
            } else {
                OpenAppPrompt()
            }
        }
        .widgetCard()
    }

    private func small(_ next: PrayerMoment) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 4) {
                Image(systemName: "location.fill").font(.system(size: 9))
                Text(entry.place?.name ?? "").lineLimit(1)
            }
            .font(.caption2.weight(.medium))
            .foregroundStyle(.secondary)
            Spacer(minLength: 0)
            Image(systemName: next.kind.symbol)
                .font(.title2)
                .foregroundStyle(WidgetPalette.gold)
            Text(next.kind.title)
                .font(.title2.weight(.bold))
                .foregroundStyle(WidgetPalette.green)
            Text(next.date.shortTime).font(.headline)
            Text(next.date, style: .relative)
                .font(.caption.weight(.medium))
                .foregroundStyle(.secondary)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func medium(_ next: PrayerMoment) -> some View {
        HStack(spacing: 10) {
            small(next).frame(width: 112)
            VStack(spacing: 2) {
                ForEach(entry.prayers) { prayer in
                    let isNext = prayer.kind == next.kind
                    HStack(spacing: 6) {
                        Image(systemName: prayer.kind.symbol).frame(width: 16)
                        Text(prayer.kind.title).lineLimit(1)
                        Spacer(minLength: 4)
                        Text(prayer.date.shortTime).monospacedDigit().lineLimit(1)
                    }
                    .font(.footnote.weight(isNext ? .semibold : .regular))
                    .foregroundStyle(isNext ? WidgetPalette.green : prayer.date < entry.date ? .secondary : .primary)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(isNext ? WidgetPalette.green.opacity(0.12) : .clear, in: Capsule())
                }
            }
            .frame(maxWidth: .infinity)
        }
    }

    private func circular(_ next: PrayerMoment) -> some View {
        ZStack {
            AccessoryWidgetBackground()
            VStack(spacing: 1) {
                Image(systemName: next.kind.symbol).font(.caption)
                Text(next.kind.title).font(.system(size: 11, weight: .semibold)).lineLimit(1).minimumScaleFactor(0.7)
                Text(next.date.formatted(.dateTime.hour(.defaultDigits(amPM: .omitted)).minute()))
                    .font(.system(size: 12, weight: .bold))
            }
        }
    }

    private func rectangular(_ next: PrayerMoment) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Label(next.kind.title, systemImage: next.kind.symbol).font(.headline).widgetAccentable()
            Text(next.date.shortTime).font(.body.weight(.medium))
            Text(next.date, style: .relative).font(.caption).foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

// MARK: - Salah tracker

struct SalahTrackerWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "SalahTracker", provider: DauraProvider()) { entry in
            SalahTrackerView(entry: entry)
                .widgetURL(DauraLink.tracker.url)
        }
        .configurationDisplayName("Salah Tracker")
        .description("Tick off today's prayers and keep your streak.")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge, .accessoryCircular, .accessoryRectangular])
    }
}

struct SalahTrackerView: View {
    var entry: DauraEntry
    @Environment(\.widgetFamily) private var family

    var body: some View {
        Group {
            if entry.place == nil {
                if family.isAccessory { Image(systemName: "checkmark.circle") } else { OpenAppPrompt(symbol: "checkmark.circle.fill") }
            } else {
                switch family {
                case .accessoryCircular:
                    Gauge(value: Double(entry.count), in: 0...5) {
                        Image(systemName: "checkmark")
                    } currentValueLabel: {
                        Text("\(entry.count)/5")
                    }
                    .gaugeStyle(.accessoryCircularCapacity)
                case .accessoryRectangular:
                    VStack(alignment: .leading, spacing: 2) {
                        Text(status).font(.headline).widgetAccentable()
                        HStack(spacing: 3) {
                            ForEach(PrayerKind.daily) { kind in
                                Image(systemName: entry.prayed.contains(kind) ? "checkmark.circle.fill" : "circle")
                            }
                        }
                        if entry.streak > 0 { Text(streakText).font(.caption) }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                case .systemSmall: small
                case .systemLarge: large
                default: medium
                }
            }
        }
        .widgetCard()
    }

    private var status: String {
        entry.excused ? "Excused today" : entry.count == 5 ? "All five prayed" : "\(entry.count) of 5 prayed"
    }

    private var streakText: String { "\(entry.streak) \(entry.streak == 1 ? "day" : "days") streak" }

    private var small: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Prayer tracker").font(.caption.weight(.semibold)).foregroundStyle(.secondary)
            ZStack {
                Circle().stroke(WidgetPalette.green.opacity(0.15), lineWidth: 9)
                Circle()
                    .trim(from: 0, to: Double(entry.count) / 5)
                    .stroke(WidgetPalette.green, style: StrokeStyle(lineWidth: 9, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                VStack(spacing: 0) {
                    Text("\(entry.count)").font(.title.weight(.bold)).foregroundStyle(WidgetPalette.green)
                    Text("of 5").font(.caption2).foregroundStyle(.secondary)
                }
            }
            .frame(maxWidth: .infinity)
            streak
        }
    }

    private var medium: some View {
        VStack(spacing: 10) {
            header
            HStack(spacing: 0) {
                ForEach(PrayerKind.daily) { kind in
                    tick(kind, size: 40).frame(maxWidth: .infinity)
                }
            }
        }
    }

    private var large: some View {
        VStack(spacing: 10) {
            header
            ForEach(entry.prayers) { prayer in
                HStack(spacing: 12) {
                    tick(prayer.kind, size: 38, showsTitle: false)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(prayer.kind.title).font(.headline)
                        Text(prayer.kind.arabic).font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Text(prayer.date.shortTime).font(.subheadline.weight(.medium)).monospacedDigit()
                        .foregroundStyle(entry.hasOpened(prayer.kind) ? .primary : .secondary)
                }
            }
            Spacer(minLength: 0)
        }
    }

    private var header: some View {
        HStack {
            VStack(alignment: .leading, spacing: 1) {
                Text(status).font(.headline)
                if entry.isLastNight {
                    Text("Yesterday's prayers, until Fajr").font(.caption2).foregroundStyle(.secondary)
                }
            }
            Spacer()
            streak
        }
    }

    @ViewBuilder
    private var streak: some View {
        if entry.streak > 0 {
            Label(streakText, systemImage: "flame.fill")
                .font(.caption.weight(.semibold))
                .foregroundStyle(WidgetPalette.gold)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
        }
    }

    /// A prayer's tick. Tapping it ticks the prayer without opening the app; it can't be ticked before its time.
    private func tick(_ kind: PrayerKind, size: CGFloat, showsTitle: Bool = true) -> some View {
        let prayed = entry.prayed.contains(kind)
        let open = entry.hasOpened(kind) || prayed
        return Button(intent: TogglePrayerIntent(prayer: kind, day: entry.prayerDay)) {
            VStack(spacing: 4) {
                ZStack {
                    Circle().fill(prayed ? WidgetPalette.green : WidgetPalette.green.opacity(0.12))
                    Image(systemName: prayed ? "checkmark" : kind.symbol)
                        .font(.system(size: size * 0.38, weight: prayed ? .bold : .medium))
                        .foregroundStyle(prayed ? .white : WidgetPalette.green)
                }
                .frame(width: size, height: size)
                if showsTitle {
                    Text(kind.title).font(.caption2.weight(.medium)).lineLimit(1).minimumScaleFactor(0.8)
                }
            }
            .opacity(open ? 1 : 0.35)
        }
        .buttonStyle(.plain)
        .disabled(!open)
        .accessibilityLabel(kind.title)
        .accessibilityValue(prayed ? "Prayed" : open ? "Not ticked" : "Not time yet")
    }
}

extension WidgetFamily {
    var isAccessory: Bool {
        self == .accessoryCircular || self == .accessoryRectangular || self == .accessoryInline
    }
}

#Preview("Tracker", as: .systemMedium) {
    SalahTrackerWidget()
} timeline: {
    DauraEntry.preview
}
