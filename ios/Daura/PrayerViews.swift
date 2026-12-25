import Combine
import CoreLocation
import MapKit
import SwiftUI
import UIKit

extension PrayerKind {
    var tint: Color {
        switch self {
        case .fajr: .indigo
        case .sunrise: .orange
        case .dhuhr: .yellow
        case .asr: .orange
        case .maghrib: .pink
        case .isha: .purple
        }
    }
}

/// The top of the Prayer screen: a ring that fills up to the next prayer, with the countdown in it and the day's other
/// prayers in the corners. Those that have passed are dimmed, and the one whose time it is now has a gold name.
struct PrayerRingCard: View {
    @Environment(AppModel.self) private var model
    private static let diameter: CGFloat = 224
    private static let line: CGFloat = 15

    var body: some View {
        HeroCard(patternSize: 400, patternOffset: CGSize(width: 0, height: 24)) {
            TimelineView(.periodic(from: .now, by: 1)) { context in
                content(now: context.date, place: PrayerPlace.current(model))
            }
        }
        // The ring keeps its size, so the text in it can only grow so far.
        .dynamicTypeSize(...DynamicTypeSize.xLarge)
    }

    private func content(now: Date, place: PrayerPlace) -> some View {
        let span = PrayerSpan(now: now, place: place)
        let others = others(now: now, place: place, next: span.to.kind)
        return VStack(spacing: 14) {
            VStack(spacing: 3) {
                Text(PrayerCalculator.hijri(now)).font(.headline).foregroundStyle(Palette.goldOnGreen)
                // Not a Label: a list spreads its icon and text apart.
                HStack(spacing: 4) {
                    Image(systemName: place.isEstimate ? "clock" : "location.fill")
                    Text(place.name)
                }
                .font(.caption.weight(.medium))
                .foregroundStyle(.white.opacity(0.75))
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(place.isEstimate ? "Times for \(place.name), from your time zone" : "Times for \(place.name)")
            }
            .lineLimit(1)
            .minimumScaleFactor(0.7)
            .padding(.horizontal, 64) // clear of the corners
            ring(span, now: now)
        }
        .frame(maxWidth: .infinity)
        .overlay {
            VStack {
                HStack { corner(others[0], .leading, span, now); Spacer(); corner(others[1], .trailing, span, now) }
                Spacer()
                HStack { corner(others[2], .leading, span, now); Spacer(); corner(others[3], .trailing, span, now) }
            }
        }
    }

    /// Four of today's prayers, without the next one, which is in the ring. While that is sunrise, Fajr is left out too.
    private func others(now: Date, place: PrayerPlace, next: PrayerKind) -> [PrayerMoment] {
        PrayerCalculator.times(latitude: place.latitude, longitude: place.longitude, on: now)
            .filter { $0.kind != .sunrise && $0.kind != next }.suffix(4)
    }

    private func ring(_ span: PrayerSpan, now: Date) -> some View {
        let progress = span.progress(now)
        return ZStack {
            Circle().inset(by: Self.line / 2).stroke(.white.opacity(0.14), lineWidth: Self.line)
            Circle().inset(by: Self.line / 2)
                .trim(from: 0, to: max(0.001, progress))
                .stroke(Palette.goldOnGreen, style: StrokeStyle(lineWidth: Self.line, lineCap: .round))
                .rotationEffect(.degrees(-90))
            Circle().fill(.white)
                .frame(width: Self.line + 8, height: Self.line + 8)
                .shadow(color: .black.opacity(0.25), radius: 3)
                .offset(y: -(Self.diameter - Self.line) / 2)
                .rotationEffect(.degrees(progress * 360))
            VStack(spacing: 1) {
                Text(span.countdown(now))
                    .font(.title.weight(.bold))
                    .monospacedDigit()
                    .contentTransition(.numericText(countsDown: true))
                    .foregroundStyle(Palette.goldOnGreen)
                Text("left until").font(.subheadline).foregroundStyle(.white.opacity(0.8))
                Text(span.to.kind.title).font(.largeTitle.weight(.bold))
                Text(span.to.date.shortTime).font(.headline.weight(.medium)).foregroundStyle(.white.opacity(0.85))
            }
            .lineLimit(1)
            .minimumScaleFactor(0.7)
            .padding(.horizontal, Self.line + 12)
        }
        .frame(width: Self.diameter, height: Self.diameter)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Next is \(span.to.kind.title) at \(span.to.date.shortTime), in \(span.spoken(now))")
    }

    private func corner(_ prayer: PrayerMoment, _ side: HorizontalAlignment, _ span: PrayerSpan, _ now: Date) -> some View {
        let isNow = prayer.kind == span.from.kind && prayer.date <= now
        let passed = prayer.date <= now && !isNow
        return VStack(alignment: side, spacing: 1) {
            Text(prayer.kind.title)
                .font(.footnote.weight(.medium))
                .foregroundStyle(isNow ? Palette.goldOnGreen : .white.opacity(0.75))
            Text(prayer.date.formatted(.dateTime.hour(.defaultDigits(amPM: .omitted)).minute()))
                .font(.headline.monospacedDigit())
        }
        .opacity(passed ? 0.6 : 1)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(prayer.kind.title), \(prayer.date.shortTime)\(isNow ? ", now" : passed ? ", passed" : "")")
    }
}

struct PrayerTimesView: View {
    @Environment(AppModel.self) private var model
    @State private var dayOffset = 0
    @State private var now = Date()

    private var day: Date { Calendar.current.date(byAdding: .day, value: dayOffset, to: Date()) ?? Date() }

    var body: some View {
        List {
            Section {
                PrayerRingCard()
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
            }

            if let error = model.locationError, model.location == nil {
                Section {
                    Label(error, systemImage: "location.slash")
                    Button("Try Again") { model.locate(asked: true) }
                    if model.locationDenied { OpenSettingsButton() }
                }
            }

            if let location = model.location {
                Section {
                    let rows = PrayerCalculator.times(latitude: location.coordinate.latitude, longitude: location.coordinate.longitude, on: day)
                    let next = PrayerCalculator.next(after: now, latitude: location.coordinate.latitude, longitude: location.coordinate.longitude)
                    ForEach(rows) { row in
                            let isNext = dayOffset == 0 && row.kind == next.kind && Calendar.current.isDate(next.date, inSameDayAs: day)
                            HStack(spacing: 14) {
                                Image(systemName: row.kind.symbol)
                                    .symbolRenderingMode(.hierarchical)
                                    .foregroundStyle(row.kind.tint)
                                    .font(.title3)
                                    .frame(width: 30)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(row.kind.title)
                                        .font(.body.weight(isNext ? .bold : .medium))
                                        .foregroundStyle(row.kind == .sunrise ? .secondary : Palette.ink)
                                    if isNext {
                                        Text("Next").font(.caption.weight(.semibold)).foregroundStyle(Palette.green)
                                    }
                                }
                                Spacer()
                                Text(row.kind.arabic).arabicFont(size: 16, relativeTo: .subheadline).foregroundStyle(Palette.muted)
                                Text(row.date.formatted(date: .omitted, time: .shortened))
                                    .font(.body.weight(isNext ? .bold : .regular).monospacedDigit())
                                    .frame(minWidth: 76, alignment: .trailing)
                            }
                            .padding(.vertical, 4)
                            .listRowBackground(isNext ? Palette.green.opacity(0.14) : Palette.card)
                            .accessibilityElement(children: .combine)
                    }
                } header: {
                    HStack {
                        Button { dayOffset -= 1 } label: { Image(systemName: "chevron.left") }
                            .accessibilityLabel("Previous day")
                        Spacer()
                        VStack(spacing: 1) {
                            Text(dayOffset == 0 ? "Today" : day.formatted(.dateTime.weekday(.wide).day().month()))
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(Palette.ink)
                            Text(PrayerCalculator.hijri(day)).font(.caption)
                        }
                        .textCase(nil)
                        .onTapGesture { dayOffset = 0 }
                        Spacer()
                        Button { dayOffset += 1 } label: { Image(systemName: "chevron.right") }
                            .accessibilityLabel("Next day")
                    }
                    .font(.body.weight(.semibold))
                    .padding(.bottom, 4)
                }

                Section {
                    Toggle(isOn: Binding(
                        get: { model.azanEnabled },
                        set: { value in Task { await model.setAzan(value) } }
                    )) {
                        FeatureRow(title: "Prayer reminders", subtitle: nil, symbol: "bell.badge.fill", tint: .red)
                    }
                    .tint(Palette.green)
                } footer: {
                    Text("A notification at each prayer time, even when Daura is closed.")
                }
            }

            Section("Prayer") {
                NavigationLink { QiblaView() } label: {
                    FeatureRow(title: "Qibla", subtitle: "Face the Kaaba", symbol: "location.north.line.fill", tint: Palette.green)
                }
            }

            Section {
                UpdateLocationButton()
            } footer: {
                Text("Umm al-Qura method, worked out on this \(Device.name) from \(model.placeName == AppModel.unnamedPlace ? "your location" : model.placeName). Your local mosque may differ by a few minutes.")
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle("Prayer")
        .onAppear { if model.location == nil { model.locate() } }
        .remindersBlockedAlert()
        .locationFailedAlert()
        .refreshable { model.locate(asked: true) }
        .task {
            while !Task.isCancelled {
                now = Date()
                try? await Task.sleep(for: .seconds(30))
            }
        }
    }
}

struct QiblaView: View {
    @Environment(AppModel.self) private var model
    @StateObject private var compass = Compass()

    var body: some View {
        VStack(spacing: 24) {
            if let error = model.locationError, model.location == nil {
                ContentUnavailableView {
                    Label("Location needed", systemImage: "location.slash")
                } description: {
                    Text(error)
                } actions: {
                    Button("Try Again") { model.locate(asked: true) }.buttonStyle(.borderedProminent)
                    if model.locationDenied { OpenSettingsButton() }
                }
            } else if let location = model.location {
                let bearing = Geo.qibla(lat: location.coordinate.latitude, lng: location.coordinate.longitude)
                let heading = compass.heading
                let turn = ((bearing - heading + 540).truncatingRemainder(dividingBy: 360)) - 180
                let aligned = abs(turn) < 5

                Spacer()
                QiblaDial(bearing: bearing, heading: heading, aligned: aligned)
                    .frame(width: 300, height: 300)
                    .sensoryFeedback(.success, trigger: aligned) { _, new in new }

                VStack(spacing: 6) {
                    Text(aligned ? "You are facing the Qibla" : (turn > 0 ? "Turn right" : "Turn left"))
                        .font(.title2.weight(.bold))
                        .foregroundStyle(aligned ? Palette.green : Palette.ink)
                        .contentTransition(.opacity)
                        .animation(.default, value: aligned)
                    if !aligned {
                        Text("\(Int(abs(turn).rounded()))° \(turn > 0 ? "to the right" : "to the left")")
                            .font(.headline.monospacedDigit())
                            .foregroundStyle(Palette.muted)
                    }
                }
                .accessibilityElement(children: .combine)
                Spacer()

                HStack(spacing: 0) {
                    stat("Qibla", String(format: "%.0f°", bearing))
                    Divider().frame(height: 36)
                    stat("Heading", String(format: "%.0f°", heading))
                    Divider().frame(height: 36)
                    stat("Kaaba", String(format: "%.0f km", Geo.distanceKm(location.coordinate.latitude, location.coordinate.longitude, Geo.kaaba.lat, Geo.kaaba.lng)))
                }
                .card(padding: 14)
                Text("Hold your \(Device.name) flat, away from metal and magnets.")
                    .font(.footnote)
                    .foregroundStyle(Palette.muted)
            } else {
                LoadingState(text: "Finding your location…")
            }
        }
        .padding()
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .dauraScreen()
        .navigationTitle("Qibla")
        .locationFailedAlert()
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            if model.location == nil { model.locate() }
            compass.start()
        }
        .onDisappear { compass.stop() }
    }

    private func stat(_ title: String, _ value: String) -> some View {
        VStack(spacing: 2) {
            Text(value).font(.headline.monospacedDigit()).foregroundStyle(Palette.ink)
            Text(title).font(.caption).foregroundStyle(Palette.muted)
        }
        .frame(maxWidth: .infinity)
    }
}

/// A small Kaaba: a black block with a gold band. On the dark card it has a light edge, or it could not be seen.
private struct KaabaGlyph: View {
    var highlighted: Bool
    private static let edge = Palette.adaptive(light: .clear, dark: UIColor(white: 0.92, alpha: 1))

    var body: some View {
        RoundedRectangle(cornerRadius: 4, style: .continuous)
            .fill(Palette.adaptive(light: UIColor(white: 0.1, alpha: 1), dark: .black))
            .frame(width: 26, height: 26)
            .overlay(alignment: .top) {
                Rectangle().fill(Palette.gold).frame(height: 4).padding(.top, 6)
            }
            .overlay(RoundedRectangle(cornerRadius: 4, style: .continuous).strokeBorder(Self.edge, lineWidth: 1.5))
            .overlay(
                RoundedRectangle(cornerRadius: 4, style: .continuous)
                    .strokeBorder(highlighted ? Palette.green : .clear, lineWidth: 2)
                    .padding(-3)
            )
    }
}

/// A compass card that turns with the phone. North and the Kaaba sit on the card; the arrow at the top is where the phone points.
private struct QiblaDial: View {
    let bearing: Double
    let heading: Double
    let aligned: Bool

    var body: some View {
        ZStack {
            Circle().fill(Palette.card)
                .shadow(color: .black.opacity(0.08), radius: 16, y: 6)
            Circle().strokeBorder(aligned ? Palette.green : Palette.line, lineWidth: aligned ? 4 : 1.5)

            ZStack {
                ForEach(0..<72) { tick in
                    Rectangle()
                        .fill(tick % 18 == 0 ? Palette.ink : Color.secondary.opacity(0.5))
                        .frame(width: tick % 6 == 0 ? 2 : 1, height: tick % 6 == 0 ? 12 : 6)
                        .offset(y: -132)
                        .rotationEffect(.degrees(Double(tick) * 5))
                }
                ForEach(Array(["N", "E", "S", "W"].enumerated()), id: \.offset) { index, letter in
                    Text(letter)
                        .font(.footnote.weight(.bold))
                        .foregroundStyle(letter == "N" ? .red : .secondary)
                        .rotationEffect(.degrees(-Double(index) * 90 + heading))
                        .offset(y: -108)
                        .rotationEffect(.degrees(Double(index) * 90))
                }
                // The Kaaba on the card, at the Qibla bearing.
                VStack(spacing: 4) {
                    KaabaGlyph(highlighted: aligned)
                        .rotationEffect(.degrees(-bearing + heading))
                    Rectangle()
                        .fill(LinearGradient(colors: [(aligned ? Palette.green : Palette.gold), .clear], startPoint: .top, endPoint: .bottom))
                        .frame(width: 3, height: 44)
                }
                .offset(y: -42)
                .rotationEffect(.degrees(bearing))
            }
            .rotationEffect(.degrees(-heading))

            // Where the phone points.
            Image(systemName: "arrowtriangle.up.fill")
                .font(.system(size: 18))
                .foregroundStyle(aligned ? Palette.green : Palette.ink)
                .offset(y: -162)
            Circle().fill(Palette.ink).frame(width: 10, height: 10)
        }
        .accessibilityHidden(true)
    }
}

final class Compass: NSObject, ObservableObject, CLLocationManagerDelegate {
    @Published var heading: Double = 0
    private let manager = CLLocationManager()

    override init() {
        super.init()
        manager.delegate = self
        manager.headingFilter = 1
    }

    func start() { manager.startUpdatingHeading() }
    func stop() { manager.stopUpdatingHeading() }

    func locationManager(_ manager: CLLocationManager, didUpdateHeading newHeading: CLHeading) {
        let value = newHeading.trueHeading >= 0 ? newHeading.trueHeading : newHeading.magneticHeading
        DispatchQueue.main.async { self.heading = value }
    }
}

struct DuasView: View {
    @State private var category: String?
    @State private var query: String
    private let duas: [Dua] = Bundle.main.decode("duas.json")
    private let categories = ["Morning & evening", "After salah", "Mosque", "Home", "Food", "Travel", "Sleep", "Knowledge", "From the Qur'an"]

    /// Opens with a search already made, to show one dua.
    init(query: String = "") { _query = State(initialValue: query) }

    private var shown: [Dua] {
        duas.filter { dua in
            (category == nil || dua.category == category)
                && (query.isEmpty || dua.title.localizedCaseInsensitiveContains(query) || dua.meaning.localizedCaseInsensitiveContains(query))
        }
    }

    var body: some View {
        List {
            ForEach(shown) { dua in
                VStack(alignment: .leading, spacing: 12) {
                    HStack(alignment: .firstTextBaseline) {
                        Text(dua.title).font(.headline)
                        Spacer()
                        if let times = dua.times { Badge(text: times, tint: Palette.goldDeep) }
                    }
                    ArabicVerseText(dua.arabic, size: 24, relativeTo: .title2)
                    Text(dua.translit).font(.subheadline).italic().foregroundStyle(Palette.muted)
                    Text(dua.meaning).font(.body)
                    Text(dua.source).font(.caption).foregroundStyle(Color(uiColor: .tertiaryLabel))
                }
                .padding(.vertical, 8)
                .textSelection(.enabled)
                .contextMenu {
                    Button {
                        UIPasteboard.general.string = "\(dua.arabic)\n\(dua.meaning)"
                    } label: { Label("Copy", systemImage: "doc.on.doc") }
                    ShareLink(item: "\(dua.title)\n\n\(dua.arabic)\n\n\(dua.meaning)\n— \(dua.source)") {
                        Label("Share", systemImage: "square.and.arrow.up")
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle("Duas")
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Search duas")
        .safeAreaInset(edge: .top, spacing: 0) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    chip("All", selected: category == nil) { category = nil }
                    ForEach(categories, id: \.self) { item in
                        chip(item, selected: category == item) { category = item }
                    }
                }
                .padding(.horizontal)
                .padding(.vertical, 8)
            }
            .background(Palette.canvas.opacity(0.95))
        }
        .overlay {
            if shown.isEmpty { ContentUnavailableView.search(text: query) }
        }
        .sensoryFeedback(.selection, trigger: category)
    }

    private func chip(_ title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.subheadline.weight(.medium))
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(selected ? AnyShapeStyle(Palette.green) : AnyShapeStyle(Palette.card), in: Capsule())
                .overlay(Capsule().strokeBorder(selected ? .clear : Palette.line))
                .foregroundStyle(selected ? .white : Palette.ink)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

struct Dua: Decodable, Identifiable {
    var title: String
    var category: String
    var arabic: String
    var translit: String
    var meaning: String
    var source: String
    var times: String?
    var id: String { title }
}

extension Bundle {
    func decode<T: Decodable>(_ name: String) -> T {
        let url = self.url(forResource: name, withExtension: nil)
            ?? self.url(forResource: (name as NSString).deletingPathExtension, withExtension: (name as NSString).pathExtension)
        guard let url, let data = try? Data(contentsOf: url), let value = try? JSONDecoder().decode(T.self, from: data) else {
            preconditionFailure("Missing \(name)")
        }
        return value
    }
}
